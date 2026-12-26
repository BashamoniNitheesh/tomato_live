package com.tomato.live.offer;

import com.tomato.live.common.IdValidator;
import com.tomato.live.dispatch.DispatchEventPublisher;
import com.tomato.live.exception.ApiException;
import com.tomato.live.order.*;
import com.tomato.live.rider.Rider;
import com.tomato.live.rider.RiderRepository;
import com.tomato.live.rider.RiderStatus;
import com.tomato.live.security.AuthenticatedPrincipal;
import com.tomato.live.tracking.TrackingPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OfferService {

    private final RiderOfferRepository riderOfferRepository;
    private final RiderAssignmentRepository riderAssignmentRepository;
    private final OrderRepository orderRepository;
    private final RiderRepository riderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final DispatchEventPublisher dispatchEventPublisher;
    private final TrackingPublisher trackingPublisher;
    private final TransactionTemplate txTemplate;

    public OfferService(
            RiderOfferRepository riderOfferRepository,
            RiderAssignmentRepository riderAssignmentRepository,
            OrderRepository orderRepository,
            RiderRepository riderRepository,
            OrderStatusHistoryRepository historyRepository,
            DispatchEventPublisher dispatchEventPublisher,
            TrackingPublisher trackingPublisher,
            PlatformTransactionManager txManager) {
        this.riderOfferRepository = riderOfferRepository;
        this.riderAssignmentRepository = riderAssignmentRepository;
        this.orderRepository = orderRepository;
        this.riderRepository = riderRepository;
        this.historyRepository = historyRepository;
        this.dispatchEventPublisher = dispatchEventPublisher;
        this.trackingPublisher = trackingPublisher;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    @Transactional(readOnly = true)
    public OfferDtos.RiderOffersResponse getActiveOffers(String riderId, AuthenticatedPrincipal principal) {
        IdValidator.requireValidId(riderId, "rider id");
        ensureRiderAccess(riderId, principal);
        if (!riderRepository.existsById(riderId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Rider not found");
        }
        Instant now = Instant.now();
        List<RiderOffer> offers = riderOfferRepository.findActiveByRider(riderId, now);
        Map<String, Order> ordersById = orderRepository.findAllById(
                offers.stream().map(RiderOffer::getOrderId).toList()
        ).stream().collect(Collectors.toMap(Order::getId, Function.identity()));

        List<OfferDtos.OfferItem> items = offers.stream().map(o -> {
            Order order = ordersById.get(o.getOrderId());
            return new OfferDtos.OfferItem(
                    o.getId(),
                    o.getOrderId(),
                    o.getRiderId(),
                    order != null ? order.getRestaurantId() : null,
                    order != null ? order.getDeliveryAddress() : null,
                    o.getExpiresAt(),
                    o.getStatus().name()
            );
        }).toList();
        return new OfferDtos.RiderOffersResponse(items);
    }

    public OfferDtos.OfferAcceptResponse acceptOffer(String riderId, String offerId, AuthenticatedPrincipal principal) {
        IdValidator.requireValidId(riderId, "rider id");
        IdValidator.requireValidId(offerId, "offer id");
        ensureRiderAccess(riderId, principal);

        RiderOffer lookup = riderOfferRepository.findById(offerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Offer not found"));
        if (!lookup.getRiderId().equals(riderId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Offer does not belong to this rider");
        }

        String orderId = lookup.getOrderId();

        record AcceptAttempt(OfferDtos.OfferAcceptResponse response, boolean expired) {}

        AcceptAttempt attempt = txTemplate.execute(status -> {
            Instant now = Instant.now();
            // Consistent global lock ordering: Order -> Rider -> RiderOffer
            Order order = orderRepository.lockById(orderId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));
            Rider rider = riderRepository.lockById(riderId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Rider not found"));
            RiderOffer offer = riderOfferRepository.lockById(offerId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Offer not found"));

            if (!offer.getRiderId().equals(riderId) || !offer.getOrderId().equals(orderId)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Offer ownership mismatch");
            }
            if (offer.getStatus() != OfferStatus.PENDING) {
                throw new ApiException(HttpStatus.CONFLICT, "Offer is no longer active (" + offer.getStatus() + ")");
            }
            if (!offer.getExpiresAt().isAfter(now)) {
                offer.closeWithStatus(OfferStatus.EXPIRED, now);
                riderOfferRepository.saveAndFlush(offer);
                if (order.getStatus() == OrderStatus.READY && order.getRiderId() == null) {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            dispatchEventPublisher.enqueueOrder(orderId, 1);
                        }
                    });
                }
                return new AcceptAttempt(null, true);
            }
            if (order.getStatus() != OrderStatus.READY || order.getRiderId() != null) {
                throw new ApiException(HttpStatus.CONFLICT, "Order is no longer available for assignment");
            }
            if (rider.getStatus() != RiderStatus.ONLINE) {
                throw new ApiException(HttpStatus.CONFLICT, "Rider is currently OFFLINE");
            }
            if (rider.getActiveOrderCount() >= rider.getMaxCapacity()) {
                throw new ApiException(HttpStatus.CONFLICT, "Rider has reached maximum carrying capacity");
            }

            rider.setActiveOrderCount(rider.getActiveOrderCount() + 1);
            riderRepository.saveAndFlush(rider);

            order.setRiderId(riderId);
            order.setAssignedAt(now);
            orderRepository.saveAndFlush(order);

            offer.closeWithStatus(OfferStatus.ACCEPTED, now);
            riderOfferRepository.saveAndFlush(offer);

            riderAssignmentRepository.saveAndFlush(new RiderAssignment(orderId, riderId, now));
            historyRepository.save(new OrderStatusHistory(
                    orderId,
                    OrderStatus.READY,
                    OrderStatus.READY,
                    riderId,
                    "Offer accepted and rider assigned"
            ));

            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    trackingPublisher.publish(order);
                }
            });

            return new AcceptAttempt(new OfferDtos.OfferAcceptResponse(
                    offer.getId(),
                    order.getId(),
                    rider.getId(),
                    offer.getStatus().name(),
                    order.getStatus().name(),
                    order.getAssignedAt()
            ), false);
        });

        if (attempt != null && attempt.expired()) {
            throw new ApiException(HttpStatus.CONFLICT, "Offer has expired");
        }
        return attempt != null ? attempt.response() : null;
    }

    public OfferDtos.OfferAcceptResponse declineOffer(String riderId, String offerId, AuthenticatedPrincipal principal) {
        IdValidator.requireValidId(riderId, "rider id");
        IdValidator.requireValidId(offerId, "offer id");
        ensureRiderAccess(riderId, principal);

        RiderOffer lookup = riderOfferRepository.findById(offerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Offer not found"));
        if (!lookup.getRiderId().equals(riderId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Offer does not belong to this rider");
        }
        String orderId = lookup.getOrderId();

        return txTemplate.execute(status -> {
            Instant now = Instant.now();
            Order order = orderRepository.lockById(orderId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));
            RiderOffer offer = riderOfferRepository.lockById(offerId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Offer not found"));

            if (offer.getStatus() != OfferStatus.PENDING) {
                throw new ApiException(HttpStatus.CONFLICT, "Offer is no longer pending");
            }
            offer.closeWithStatus(OfferStatus.DECLINED, now);
            riderOfferRepository.saveAndFlush(offer);

            if (order.getStatus() == OrderStatus.READY && order.getRiderId() == null) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        dispatchEventPublisher.enqueueOrder(orderId, 1);
                    }
                });
            }

            return new OfferDtos.OfferAcceptResponse(
                    offer.getId(),
                    orderId,
                    riderId,
                    offer.getStatus().name(),
                    order.getStatus().name(),
                    null
            );
        });
    }

    private void ensureRiderAccess(String riderId, AuthenticatedPrincipal principal) {
        if (principal.isAdmin()) {
            return;
        }
        if (principal.role() != com.tomato.live.auth.Role.RIDER || !riderId.equals(principal.actorId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Not authorized for this rider");
        }
    }
}
