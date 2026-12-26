package com.tomato.live.dispatch;

import com.tomato.live.config.AppProperties;
import com.tomato.live.location.RiderGeoStore;
import com.tomato.live.offer.OfferStatus;
import com.tomato.live.offer.RiderOffer;
import com.tomato.live.offer.RiderOfferRepository;
import com.tomato.live.order.Order;
import com.tomato.live.order.OrderRepository;
import com.tomato.live.order.OrderStatus;
import com.tomato.live.restaurant.Restaurant;
import com.tomato.live.restaurant.RestaurantRepository;
import com.tomato.live.rider.Rider;
import com.tomato.live.rider.RiderRepository;
import com.tomato.live.rider.RiderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DispatchService {

    private static final Logger log = LoggerFactory.getLogger(DispatchService.class);

    public enum DispatchOutcome {
        OFFERED,
        RETRY,
        NO_ACTION
    }

    private final OrderRepository orderRepository;
    private final RestaurantRepository restaurantRepository;
    private final RiderRepository riderRepository;
    private final RiderOfferRepository riderOfferRepository;
    private final RiderGeoStore riderGeoStore;
    private final AppProperties properties;

    public DispatchService(
            OrderRepository orderRepository,
            RestaurantRepository restaurantRepository,
            RiderRepository riderRepository,
            RiderOfferRepository riderOfferRepository,
            RiderGeoStore riderGeoStore,
            AppProperties properties) {
        this.orderRepository = orderRepository;
        this.restaurantRepository = restaurantRepository;
        this.riderRepository = riderRepository;
        this.riderOfferRepository = riderOfferRepository;
        this.riderGeoStore = riderGeoStore;
        this.properties = properties;
    }

    @Transactional
    public DispatchOutcome dispatchOrder(String orderId) {
        Order order = orderRepository.lockById(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.READY || order.getRiderId() != null) {
            return DispatchOutcome.NO_ACTION;
        }

        Instant now = Instant.now();
        Optional<RiderOffer> existingPending = riderOfferRepository.findPendingByOrderId(orderId);
        if (existingPending.isPresent()) {
            RiderOffer pending = existingPending.get();
            if (pending.getExpiresAt().isAfter(now)) {
                return DispatchOutcome.NO_ACTION;
            }
            pending.closeWithStatus(OfferStatus.EXPIRED, now);
            riderOfferRepository.saveAndFlush(pending);
        }

        Restaurant restaurant = restaurantRepository.findById(order.getRestaurantId()).orElse(null);
        if (restaurant == null) {
            return DispatchOutcome.NO_ACTION;
        }

        List<RiderGeoStore.NearbyRider> nearby = riderGeoStore.findNearestRiders(
                restaurant.getLat(),
                restaurant.getLng(),
                properties.getDispatch().getRadiusKm(),
                properties.getDispatch().getMaxCandidates()
        );
        if (nearby.isEmpty()) {
            return DispatchOutcome.RETRY;
        }

        Set<String> alreadyTried = new HashSet<>(riderOfferRepository.findTriedRiderIdsByOrderId(orderId));
        List<RiderGeoStore.NearbyRider> untriedNearby = nearby.stream()
                .filter(nr -> !alreadyTried.contains(nr.riderId()))
                .toList();
        if (untriedNearby.isEmpty()) {
            return DispatchOutcome.RETRY;
        }

        List<String> untriedIds = untriedNearby.stream().map(RiderGeoStore.NearbyRider::riderId).toList();
        Instant staleCutoff = now.minusSeconds(properties.getRider().getOfflineSeconds());

        Map<String, Rider> eligibleById = riderRepository.findEligibleByIds(untriedIds).stream()
                .filter(r -> r.getLastSeenAt() == null || !r.getLastSeenAt().isBefore(staleCutoff))
                .collect(Collectors.toMap(Rider::getId, Function.identity()));

        if (eligibleById.isEmpty()) {
            return DispatchOutcome.RETRY;
        }

        Set<String> busyWithPendingOffer = new HashSet<>(
                riderOfferRepository.findRiderIdsWithPendingOffer(eligibleById.keySet(), now)
        );

        // Preserve distance ordering while preferring riders who do not currently hold another pending offer.
        List<RiderGeoStore.NearbyRider> prioritized = new ArrayList<>();
        for (RiderGeoStore.NearbyRider nr : untriedNearby) {
            if (eligibleById.containsKey(nr.riderId()) && !busyWithPendingOffer.contains(nr.riderId())) {
                prioritized.add(nr);
            }
        }
        for (RiderGeoStore.NearbyRider nr : untriedNearby) {
            if (eligibleById.containsKey(nr.riderId()) && busyWithPendingOffer.contains(nr.riderId())) {
                prioritized.add(nr);
            }
        }

        for (RiderGeoStore.NearbyRider candidate : prioritized) {
            // Consistent lock order: Order (already locked) -> Rider
            Rider rider = riderRepository.lockById(candidate.riderId()).orElse(null);
            if (rider == null || !rider.hasRemainingCapacity()) {
                continue;
            }
            if (rider.getLastSeenAt() != null && rider.getLastSeenAt().isBefore(staleCutoff)) {
                continue;
            }
            if (rider.getStatus() != RiderStatus.ONLINE) {
                continue;
            }

            try {
                Instant expiresAt = now.plusSeconds(properties.getDispatch().getOfferTimeoutSeconds());
                RiderOffer offer = new RiderOffer(orderId, rider.getId(), expiresAt);
                riderOfferRepository.saveAndFlush(offer);
                log.debug("Created offer {} for order {} -> rider {} (dist={}km)",
                        offer.getId(), orderId, rider.getId(), String.format("%.2f", candidate.distanceKm()));
                return DispatchOutcome.OFFERED;
            } catch (DataIntegrityViolationException conflict) {
                log.debug("Concurrent active offer conflict for order {}: {}", orderId, conflict.getMessage());
                return DispatchOutcome.NO_ACTION;
            }
        }

        return DispatchOutcome.RETRY;
    }
}
