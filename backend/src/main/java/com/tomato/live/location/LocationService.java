package com.tomato.live.location;

import com.tomato.live.auth.Role;
import com.tomato.live.common.GeoUtils;
import com.tomato.live.common.IdValidator;
import com.tomato.live.config.AppProperties;
import com.tomato.live.exception.ApiException;
import com.tomato.live.order.Order;
import com.tomato.live.order.OrderRepository;
import com.tomato.live.order.OrderStatus;
import com.tomato.live.rider.Rider;
import com.tomato.live.rider.RiderRepository;
import com.tomato.live.rider.RiderStatus;
import com.tomato.live.security.AuthenticatedPrincipal;
import com.tomato.live.tracking.TrackingPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class LocationService {

    private final RiderRepository riderRepository;
    private final RiderGeoStore riderGeoStore;
    private final OrderRepository orderRepository;
    private final TrackingPublisher trackingPublisher;
    private final AppProperties properties;

    public LocationService(
            RiderRepository riderRepository,
            RiderGeoStore riderGeoStore,
            OrderRepository orderRepository,
            TrackingPublisher trackingPublisher,
            AppProperties properties) {
        this.riderRepository = riderRepository;
        this.riderGeoStore = riderGeoStore;
        this.orderRepository = orderRepository;
        this.trackingPublisher = trackingPublisher;
        this.properties = properties;
    }

    @Transactional
    public LocationDtos.LocationPingResponse ingestLocation(
            String riderId,
            LocationDtos.LocationPingRequest req,
            AuthenticatedPrincipal principal) {

        IdValidator.requireValidId(riderId, "rider id");
        if (!principal.isAdmin() && !(principal.role() == Role.RIDER && riderId.equals(principal.actorId()))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Not authorized to update this rider's location");
        }
        if (!GeoUtils.isValidCoordinates(req.lat(), req.lng())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid coordinates");
        }

        Rider rider = riderRepository.findById(riderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Rider not found"));

        Instant now = Instant.now();
        // Always write latest location to Redis GEO and metadata without inserting ping rows in MySQL.
        riderGeoStore.upsertLocation(riderId, req.lat(), req.lng(), req.heading(), req.speed(), now);

        // Only update MySQL rider availability / heartbeat periodically or on state change.
        long syncInterval = properties.getRider().getDbSyncIntervalSeconds();
        boolean needsDbSync = rider.getStatus() != RiderStatus.ONLINE
                || rider.getLastSeenAt() == null
                || rider.getLastSeenAt().plusSeconds(syncInterval).isBefore(now);
        if (needsDbSync) {
            rider.setStatus(RiderStatus.ONLINE);
            rider.setLastSeenAt(now);
            riderRepository.save(rider);
        }

        List<Order> activeOrders = orderRepository.findByRiderIdAndStatusIn(
                riderId, List.of(OrderStatus.READY, OrderStatus.PICKED_UP));
        for (Order active : activeOrders) {
            trackingPublisher.publish(active);
        }

        return new LocationDtos.LocationPingResponse(
                riderId,
                req.lat(),
                req.lng(),
                req.heading(),
                req.speed(),
                RiderStatus.ONLINE.name(),
                now
        );
    }
}
