package com.tomato.live.order;

import com.tomato.live.auth.Role;
import com.tomato.live.common.GeoUtils;
import com.tomato.live.common.HmacUtils;
import com.tomato.live.common.IdValidator;
import com.tomato.live.customer.Customer;
import com.tomato.live.customer.CustomerRepository;
import com.tomato.live.dispatch.DispatchEventPublisher;
import com.tomato.live.exception.ApiException;
import com.tomato.live.offer.*;
import com.tomato.live.restaurant.Restaurant;
import com.tomato.live.restaurant.RestaurantRepository;
import com.tomato.live.rider.Rider;
import com.tomato.live.rider.RiderRepository;
import com.tomato.live.security.AuthenticatedPrincipal;
import com.tomato.live.tracking.TrackingPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final CustomerRepository customerRepository;
    private final RestaurantRepository restaurantRepository;
    private final RiderRepository riderRepository;
    private final RiderOfferRepository riderOfferRepository;
    private final RiderAssignmentRepository riderAssignmentRepository;
    private final DispatchEventPublisher dispatchEventPublisher;
    private final TrackingPublisher trackingPublisher;
    private final TransactionTemplate requiresNewTx;

    public OrderService(
            OrderRepository orderRepository,
            OrderItemRepository orderItemRepository,
            IdempotencyKeyRepository idempotencyKeyRepository,
            OrderStatusHistoryRepository historyRepository,
            CustomerRepository customerRepository,
            RestaurantRepository restaurantRepository,
            RiderRepository riderRepository,
            RiderOfferRepository riderOfferRepository,
            RiderAssignmentRepository riderAssignmentRepository,
            DispatchEventPublisher dispatchEventPublisher,
            TrackingPublisher trackingPublisher,
            PlatformTransactionManager txManager) {
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.historyRepository = historyRepository;
        this.customerRepository = customerRepository;
        this.restaurantRepository = restaurantRepository;
        this.riderRepository = riderRepository;
        this.riderOfferRepository = riderOfferRepository;
        this.riderAssignmentRepository = riderAssignmentRepository;
        this.dispatchEventPublisher = dispatchEventPublisher;
        this.trackingPublisher = trackingPublisher;
        this.requiresNewTx = new TransactionTemplate(txManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public record CreateOrderResult(OrderDtos.OrderView order, boolean created) {}

    public CreateOrderResult createOrder(
            OrderDtos.CreateOrderRequest req,
            String idempotencyKey,
            AuthenticatedPrincipal principal) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Idempotency-Key header is required");
        }
        String trimmedKey = idempotencyKey.trim();
        if (trimmedKey.length() > 150) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Idempotency-Key exceeds maximum length");
        }

        String customerId;
        if (principal.role() == Role.CUSTOMER) {
            customerId = principal.actorId();
        } else if (principal.isAdmin() && req.customerId() != null && !req.customerId().isBlank()) {
            customerId = IdValidator.requireValidId(req.customerId(), "customerId");
        } else {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only customers can create orders");
        }

        IdValidator.requireValidId(req.restaurantId(), "restaurantId");
        Customer customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Customer not found"));
        Restaurant restaurant = restaurantRepository.findById(req.restaurantId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Restaurant not found"));
        if (!restaurant.isOpen()) {
            throw new ApiException(HttpStatus.CONFLICT, "Restaurant is currently closed");
        }

        BigDecimal computedTotal = computeValidatedTotal(req);
        double deliveryLat = resolveLat(req, customer);
        double deliveryLng = resolveLng(req, customer);
        String deliveryAddress = (req.deliveryAddress() != null && !req.deliveryAddress().isBlank())
                ? req.deliveryAddress().trim()
                : (customer.getDefaultAddress() != null ? customer.getDefaultAddress() : "Delivery Address");

        String requestHash = computeRequestHash(req.restaurantId(), computedTotal, req.items());

        Optional<IdempotencyKey> existing = idempotencyKeyRepository.findByCustomerIdAndIdempotencyKey(customerId, trimmedKey);
        if (existing.isPresent()) {
            return replayExistingOrder(existing.get(), requestHash);
        }

        try {
            OrderDtos.OrderView created = requiresNewTx.execute(status -> {
                Order order = orderRepository.saveAndFlush(new Order(
                        customer.getId(),
                        restaurant.getId(),
                        computedTotal,
                        deliveryAddress,
                        deliveryLat,
                        deliveryLng
                ));

                List<OrderItem> savedItems = new ArrayList<>();
                if (req.items() != null && !req.items().isEmpty()) {
                    for (OrderDtos.OrderItemRequest item : req.items()) {
                        savedItems.add(orderItemRepository.save(new OrderItem(
                                order.getId(),
                                item.name().trim(),
                                item.quantity(),
                                item.price()
                        )));
                    }
                } else {
                    savedItems.add(orderItemRepository.save(new OrderItem(
                            order.getId(),
                            "Tomato Live Order",
                            1,
                            computedTotal
                    )));
                }

                OrderStatusHistory history = historyRepository.save(new OrderStatusHistory(
                        order.getId(),
                        null,
                        OrderStatus.PLACED,
                        customer.getId(),
                        "Order placed"
                ));

                idempotencyKeyRepository.saveAndFlush(new IdempotencyKey(
                        customer.getId(),
                        trimmedKey,
                        requestHash,
                        order.getId()
                ));

                return toView(order, savedItems, List.of(history));
            });
            return new CreateOrderResult(created, true);
        } catch (DataIntegrityViolationException race) {
            IdempotencyKey raced = idempotencyKeyRepository
                    .findByCustomerIdAndIdempotencyKey(customerId, trimmedKey)
                    .orElseThrow(() -> race);
            return replayExistingOrder(raced, requestHash);
        }
    }

    @Transactional(readOnly = true)
    public OrderDtos.OrderView getOrder(String orderId, AuthenticatedPrincipal principal) {
        IdValidator.requireValidId(orderId, "order id");
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));
        ensureReadAccess(order, principal);
        return buildFullView(order);
    }

    @Transactional(readOnly = true)
    public List<OrderDtos.OrderView> listOrders(AuthenticatedPrincipal principal) {
        List<Order> list = switch (principal.role()) {
            case ADMIN -> orderRepository.findAllByOrderByCreatedAtDesc();
            case CUSTOMER -> orderRepository.findByCustomerIdOrderByCreatedAtDesc(principal.actorId());
            case RESTAURANT -> orderRepository.findByRestaurantIdOrderByCreatedAtDesc(principal.actorId());
            case RIDER -> orderRepository.findByRiderIdOrderByCreatedAtDesc(principal.actorId());
        };
        return list.stream().map(this::buildFullView).toList();
    }

    @Transactional
    public OrderDtos.OrderView updateStatus(
            String orderId,
            OrderDtos.UpdateOrderStatusRequest req,
            AuthenticatedPrincipal principal) {

        IdValidator.requireValidId(orderId, "order id");
        Order order = orderRepository.lockById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));

        OrderStatus current = order.getStatus();
        OrderStatus next = req.status();
        Instant now = Instant.now();

        if (next == OrderStatus.ACCEPTED) {
            throw new ApiException(HttpStatus.CONFLICT, "Orders can only transition to ACCEPTED via verified payment webhook");
        }

        switch (next) {
            case READY -> {
                if (!principal.isAdmin() && !(principal.role() == Role.RESTAURANT && order.getRestaurantId().equals(principal.actorId()))) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "Only the owning restaurant or admin can mark an order READY");
                }
                if (current != OrderStatus.ACCEPTED) {
                    throw new ApiException(HttpStatus.CONFLICT, "Invalid order status transition from " + current + " to READY");
                }
                order.setStatus(OrderStatus.READY);
                order.setReadyAt(now);
                orderRepository.saveAndFlush(order);
                historyRepository.save(new OrderStatusHistory(
                        orderId, current, OrderStatus.READY, principal.actorId(),
                        req.reason() != null ? req.reason() : "Kitchen marked order READY"
                ));

                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        trackingPublisher.publish(order);
                        dispatchEventPublisher.enqueueOrder(orderId, 1);
                    }
                });
            }
            case PICKED_UP -> {
                if (!principal.isAdmin() && principal.role() != Role.RIDER) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "Only the assigned rider or admin can mark an order PICKED_UP");
                }
                if (order.getRiderId() == null) {
                    throw new ApiException(HttpStatus.CONFLICT, "Order does not have an assigned rider");
                }
                if (!principal.isAdmin() && !order.getRiderId().equals(principal.actorId())) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "Order is assigned to a different rider");
                }
                if (current != OrderStatus.READY) {
                    throw new ApiException(HttpStatus.CONFLICT, "Invalid order status transition from " + current + " to PICKED_UP");
                }
                order.setStatus(OrderStatus.PICKED_UP);
                order.setPickedUpAt(now);
                orderRepository.saveAndFlush(order);
                historyRepository.save(new OrderStatusHistory(
                        orderId, current, OrderStatus.PICKED_UP, principal.actorId(),
                        req.reason() != null ? req.reason() : "Rider picked up order"
                ));
                registerTrackingPublishAfterCommit(order);
            }
            case DELIVERED -> {
                if (!principal.isAdmin() && principal.role() != Role.RIDER) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "Only the assigned rider or admin can mark an order DELIVERED");
                }
                if (order.getRiderId() == null) {
                    throw new ApiException(HttpStatus.CONFLICT, "Order does not have an assigned rider");
                }
                if (!principal.isAdmin() && !order.getRiderId().equals(principal.actorId())) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "Order is assigned to a different rider");
                }
                if (current != OrderStatus.PICKED_UP) {
                    throw new ApiException(HttpStatus.CONFLICT, "Invalid order status transition from " + current + " to DELIVERED");
                }

                // Consistent global lock order: Order (locked) -> Rider
                Rider rider = riderRepository.lockById(order.getRiderId()).orElse(null);
                if (rider != null && rider.getActiveOrderCount() > 0) {
                    rider.setActiveOrderCount(rider.getActiveOrderCount() - 1);
                    riderRepository.saveAndFlush(rider);
                }

                riderAssignmentRepository.findByOrderIdAndStatus(orderId, AssignmentStatus.ACTIVE)
                        .ifPresent(a -> {
                            a.complete(now);
                            riderAssignmentRepository.saveAndFlush(a);
                        });

                order.setStatus(OrderStatus.DELIVERED);
                order.setDeliveredAt(now);
                orderRepository.saveAndFlush(order);
                historyRepository.save(new OrderStatusHistory(
                        orderId, current, OrderStatus.DELIVERED, principal.actorId(),
                        req.reason() != null ? req.reason() : "Order delivered"
                ));
                registerTrackingPublishAfterCommit(order);
            }
            case CANCELLED -> {
                boolean allowedActor = principal.isAdmin()
                        || (principal.role() == Role.CUSTOMER && order.getCustomerId().equals(principal.actorId()))
                        || (principal.role() == Role.RESTAURANT && order.getRestaurantId().equals(principal.actorId()));
                if (!allowedActor) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "Not authorized to cancel this order");
                }
                if (current != OrderStatus.PLACED && current != OrderStatus.ACCEPTED && current != OrderStatus.READY) {
                    throw new ApiException(HttpStatus.CONFLICT, "Order cannot be cancelled from status " + current);
                }

                if (order.getRiderId() != null) {
                    Rider rider = riderRepository.lockById(order.getRiderId()).orElse(null);
                    if (rider != null && rider.getActiveOrderCount() > 0) {
                        rider.setActiveOrderCount(rider.getActiveOrderCount() - 1);
                        riderRepository.saveAndFlush(rider);
                    }
                    riderAssignmentRepository.findByOrderIdAndStatus(orderId, AssignmentStatus.ACTIVE)
                            .ifPresent(a -> {
                                a.cancel(now);
                                riderAssignmentRepository.saveAndFlush(a);
                            });
                }

                riderOfferRepository.findPendingByOrderId(orderId).ifPresent(offer -> {
                    offer.closeWithStatus(OfferStatus.CANCELLED, now);
                    riderOfferRepository.saveAndFlush(offer);
                });

                order.setStatus(OrderStatus.CANCELLED);
                order.setCancelledAt(now);
                orderRepository.saveAndFlush(order);
                historyRepository.save(new OrderStatusHistory(
                        orderId, current, OrderStatus.CANCELLED, principal.actorId(),
                        req.reason() != null ? req.reason() : "Order cancelled"
                ));
                registerTrackingPublishAfterCommit(order);
            }
            default -> throw new ApiException(HttpStatus.CONFLICT, "Invalid order status transition from " + current + " to " + next);
        }

        return buildFullView(order);
    }

    private CreateOrderResult replayExistingOrder(IdempotencyKey existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "Idempotency-Key reused with different order parameters");
        }
        Order order = orderRepository.findById(existing.getOrderId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Original order not found"));
        return new CreateOrderResult(buildFullView(order), false);
    }

    private void registerTrackingPublishAfterCommit(Order order) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                trackingPublisher.publish(order);
            }
        });
    }

    private void ensureReadAccess(Order order, AuthenticatedPrincipal principal) {
        if (principal.isAdmin()) {
            return;
        }
        boolean allowed = switch (principal.role()) {
            case CUSTOMER -> order.getCustomerId().equals(principal.actorId());
            case RESTAURANT -> order.getRestaurantId().equals(principal.actorId());
            case RIDER -> (order.getRiderId() != null && order.getRiderId().equals(principal.actorId()))
                    || riderOfferRepository.findPendingByOrderId(order.getId())
                    .map(o -> o.getRiderId().equals(principal.actorId()))
                    .orElse(false);
            case ADMIN -> true;
        };
        if (!allowed) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Not authorized to access this order");
        }
    }

    private BigDecimal computeValidatedTotal(OrderDtos.CreateOrderRequest req) {
        if (req.items() != null && !req.items().isEmpty()) {
            BigDecimal sum = BigDecimal.ZERO;
            for (OrderDtos.OrderItemRequest item : req.items()) {
                sum = sum.add(item.price().multiply(BigDecimal.valueOf(item.quantity())));
            }
            if (req.total() != null && req.total().compareTo(sum) != 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Provided total does not match sum of order items");
            }
            return sum;
        }
        if (req.total() != null && req.total().compareTo(BigDecimal.ZERO) > 0) {
            return req.total();
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, "Order must specify items or a positive total");
    }

    private double resolveLat(OrderDtos.CreateOrderRequest req, Customer customer) {
        if (req.deliveryLat() != null || req.deliveryLng() != null) {
            if (req.deliveryLat() == null || req.deliveryLng() == null
                    || !GeoUtils.isValidCoordinates(req.deliveryLat(), req.deliveryLng())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid delivery coordinates");
            }
            return req.deliveryLat();
        }
        if (customer.getDefaultLat() != null && customer.getDefaultLng() != null) {
            return customer.getDefaultLat();
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, "Delivery latitude and longitude are required");
    }

    private double resolveLng(OrderDtos.CreateOrderRequest req, Customer customer) {
        if (req.deliveryLng() != null) {
            return req.deliveryLng();
        }
        return customer.getDefaultLng();
    }

    private String computeRequestHash(String restaurantId, BigDecimal total, List<OrderDtos.OrderItemRequest> items) {
        String itemSig = items == null ? "" : items.stream()
                .map(i -> i.name().trim() + ":" + i.quantity() + ":" + i.price().stripTrailingZeros().toPlainString())
                .collect(Collectors.joining(","));
        String raw = restaurantId + "|" + total.stripTrailingZeros().toPlainString() + "|" + itemSig;
        return HmacUtils.sha256Hex(raw.getBytes(StandardCharsets.UTF_8));
    }

    public OrderDtos.OrderView buildFullView(Order order) {
        List<OrderItem> items = orderItemRepository.findByOrderId(order.getId());
        List<OrderStatusHistory> history = historyRepository.findByOrderIdOrderByCreatedAtAsc(order.getId());
        return toView(order, items, history);
    }

    private OrderDtos.OrderView toView(Order order, List<OrderItem> items, List<OrderStatusHistory> history) {
        return new OrderDtos.OrderView(
                order.getId(),
                order.getStatus(),
                order.getTotal(),
                order.getPaymentStatus(),
                order.getCustomerId(),
                order.getRestaurantId(),
                order.getRiderId(),
                order.getDeliveryAddress(),
                order.getDeliveryLat(),
                order.getDeliveryLng(),
                order.getPlacedAt(),
                order.getAcceptedAt(),
                order.getReadyAt(),
                order.getAssignedAt(),
                order.getPickedUpAt(),
                order.getDeliveredAt(),
                order.getCancelledAt(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                items.stream().map(i -> new OrderDtos.OrderItemView(
                        i.getId(), i.getItemName(), i.getQuantity(), i.getUnitPrice(), i.getLineTotal()
                )).toList(),
                history.stream().map(h -> new OrderDtos.TimelineEntryView(
                        h.getFromStatus(), h.getToStatus(), h.getChangedBy(), h.getReason(), h.getCreatedAt()
                )).toList()
        );
    }
}
