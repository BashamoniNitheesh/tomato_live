package com.tomato.live.support;

import com.tomato.live.config.AppProperties;
import com.tomato.live.location.LocationDtos;
import com.tomato.live.location.RiderGeoStore;
import com.tomato.live.offer.RiderOffer;
import com.tomato.live.offer.RiderOfferRepository;
import com.tomato.live.order.*;
import com.tomato.live.restaurant.Restaurant;
import com.tomato.live.restaurant.RestaurantRepository;
import com.tomato.live.rider.Rider;
import com.tomato.live.rider.RiderRepository;
import com.tomato.live.rider.RiderStatus;
import com.tomato.live.tracking.TrackingPayload;
import com.tomato.live.tracking.TrackingPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class SupportToolsService {

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final RestaurantRepository restaurantRepository;
    private final RiderRepository riderRepository;
    private final RiderOfferRepository offerRepository;
    private final RiderGeoStore riderGeoStore;
    private final TrackingPublisher trackingPublisher;
    private final AppProperties properties;

    public SupportToolsService(
            OrderRepository orderRepository,
            OrderStatusHistoryRepository historyRepository,
            RestaurantRepository restaurantRepository,
            RiderRepository riderRepository,
            RiderOfferRepository offerRepository,
            RiderGeoStore riderGeoStore,
            TrackingPublisher trackingPublisher,
            AppProperties properties) {
        this.orderRepository = orderRepository;
        this.historyRepository = historyRepository;
        this.restaurantRepository = restaurantRepository;
        this.riderRepository = riderRepository;
        this.offerRepository = offerRepository;
        this.riderGeoStore = riderGeoStore;
        this.trackingPublisher = trackingPublisher;
        this.properties = properties;
    }

    public record OrderDetailsSnapshot(
            Order order,
            Restaurant restaurant,
            TrackingPayload tracking
    ) {}

    @Transactional(readOnly = true)
    public Optional<OrderDetailsSnapshot> getOrderDetails(String orderId) {
        if (orderId == null || orderId.isBlank()) {
            return Optional.empty();
        }
        return orderRepository.findById(orderId.trim()).map(order -> {
            Restaurant restaurant = restaurantRepository.findById(order.getRestaurantId()).orElse(null);
            TrackingPayload tracking = trackingPublisher.buildSnapshot(order);
            return new OrderDetailsSnapshot(order, restaurant, tracking);
        });
    }

    @Transactional(readOnly = true)
    public SupportDtos.RiderLocationToolResult getRiderLocation(String riderId) {
        if (riderId == null || riderId.isBlank()) {
            return new SupportDtos.RiderLocationToolResult(false, null, null, null, null, null, null);
        }
        Rider rider = riderRepository.findById(riderId).orElse(null);
        Optional<LocationDtos.RiderGeoSnapshot> geo = riderGeoStore.getLocation(riderId);
        if (geo.isEmpty()) {
            return new SupportDtos.RiderLocationToolResult(
                    false,
                    riderId,
                    rider != null ? rider.getStatus().name() : null,
                    null,
                    null,
                    null,
                    rider != null ? rider.getLastSeenAt() : null
            );
        }
        LocationDtos.RiderGeoSnapshot snap = geo.get();
        return new SupportDtos.RiderLocationToolResult(
                true,
                riderId,
                rider != null ? rider.getStatus().name() : null,
                snap.lat(),
                snap.lng(),
                snap.speed(),
                snap.updatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<SupportDtos.TimelineEvent> getOrderTimeline(String orderId) {
        return historyRepository.findByOrderIdOrderByCreatedAtAsc(orderId).stream()
                .map(h -> new SupportDtos.TimelineEvent(
                        h.getFromStatus() != null ? h.getFromStatus().name() : null,
                        h.getToStatus().name(),
                        h.getChangedBy(),
                        h.getReason(),
                        h.getCreatedAt()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public SupportDtos.DelayClassificationResult classifyDelay(Order order) {
        Instant now = Instant.now();
        long totalElapsed = Duration.between(order.getPlacedAt(), now).toMinutes();

        if (order.getStatus() == OrderStatus.DELIVERED || order.getStatus() == OrderStatus.CANCELLED) {
            return new SupportDtos.DelayClassificationResult(
                    false,
                    DelayCategory.UNKNOWN,
                    totalElapsed,
                    "Order is already " + order.getStatus().name()
            );
        }

        if (order.getStatus() == OrderStatus.PLACED) {
            long mins = Duration.between(order.getPlacedAt(), now).toMinutes();
            boolean delayed = order.getPaymentStatus() == PaymentStatus.FAILED
                    || mins >= properties.getSupport().getPaymentDelayMinutes();
            return new SupportDtos.DelayClassificationResult(
                    delayed,
                    delayed ? DelayCategory.PAYMENT_DELAY : DelayCategory.UNKNOWN,
                    mins,
                    delayed
                            ? "Payment confirmation has not completed (" + order.getPaymentStatus() + ", " + mins + "m elapsed)"
                            : "Order is awaiting payment confirmation"
            );
        }

        if (order.getStatus() == OrderStatus.ACCEPTED) {
            Instant start = order.getAcceptedAt() != null ? order.getAcceptedAt() : order.getPlacedAt();
            long mins = Duration.between(start, now).toMinutes();
            boolean delayed = mins >= properties.getSupport().getPrepDelayMinutes();
            return new SupportDtos.DelayClassificationResult(
                    delayed,
                    delayed ? DelayCategory.RESTAURANT_PREPARATION_DELAY : DelayCategory.UNKNOWN,
                    mins,
                    delayed
                            ? "Restaurant preparation has taken " + mins + " minutes"
                            : "Restaurant is preparing your order"
            );
        }

        if (order.getStatus() == OrderStatus.READY && order.getRiderId() == null) {
            Instant start = order.getReadyAt() != null ? order.getReadyAt() : order.getPlacedAt();
            long mins = Duration.between(start, now).toMinutes();
            List<RiderOffer> offers = offerRepository.findByOrderIdOrderByCreatedAtAsc(order.getId());
            boolean delayed = mins >= properties.getSupport().getAssignmentDelayMinutes() || offers.size() >= 2;
            return new SupportDtos.DelayClassificationResult(
                    delayed,
                    delayed ? DelayCategory.RIDER_ASSIGNMENT_DELAY : DelayCategory.UNKNOWN,
                    mins,
                    delayed
                            ? "Waiting to assign an available rider (" + mins + "m ready, " + offers.size() + " offer attempts)"
                            : "Order is ready and searching for a nearby rider"
            );
        }

        if (order.getRiderId() != null && (order.getStatus() == OrderStatus.READY || order.getStatus() == OrderStatus.PICKED_UP)) {
            Rider rider = riderRepository.findById(order.getRiderId()).orElse(null);
            SupportDtos.RiderLocationToolResult loc = getRiderLocation(order.getRiderId());
            Instant stageStart = order.getStatus() == OrderStatus.PICKED_UP
                    ? (order.getPickedUpAt() != null ? order.getPickedUpAt() : order.getPlacedAt())
                    : (order.getAssignedAt() != null ? order.getAssignedAt() : order.getPlacedAt());
            long stageMins = Duration.between(stageStart, now).toMinutes();

            boolean staleLocation = loc.updatedAt() == null
                    || Duration.between(loc.updatedAt(), now).toSeconds() > properties.getSupport().getMovementStaleSeconds();
            boolean riderOffline = rider == null || rider.getStatus() == RiderStatus.OFFLINE;
            boolean stationary = loc.speed() != null && loc.speed() < 2.0 && stageMins >= 5;

            if (riderOffline || staleLocation || stationary) {
                return new SupportDtos.DelayClassificationResult(
                        true,
                        DelayCategory.RIDER_MOVEMENT_DELAY,
                        stageMins,
                        riderOffline
                                ? "Assigned rider is currently OFFLINE"
                                : (staleLocation ? "Rider GPS signal is stale" : "Rider appears stationary for " + stageMins + " minutes")
                );
            }

            if (order.getStatus() == OrderStatus.PICKED_UP) {
                boolean slowTraffic = (loc.speed() != null && loc.speed() < 12.0 && stageMins >= 5) || stageMins >= 25;
                if (slowTraffic) {
                    return new SupportDtos.DelayClassificationResult(
                            true,
                            DelayCategory.TRAFFIC_DELAY,
                            stageMins,
                            "Rider is in transit with reduced speed (" + stageMins + "m since pickup)"
                    );
                }
            }

            return new SupportDtos.DelayClassificationResult(
                    false,
                    DelayCategory.UNKNOWN,
                    stageMins,
                    order.getStatus() == OrderStatus.PICKED_UP
                            ? "Rider is actively on the way to the delivery address"
                            : "Rider is heading to the restaurant for pickup"
            );
        }

        return new SupportDtos.DelayClassificationResult(false, DelayCategory.UNKNOWN, totalElapsed, "Status tracked normally");
    }
}
