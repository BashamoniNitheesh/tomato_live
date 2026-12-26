package com.tomato.live.tracking;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.config.AppProperties;
import com.tomato.live.location.LocationDtos;
import com.tomato.live.location.RiderGeoStore;
import com.tomato.live.order.Order;
import com.tomato.live.order.OrderStatus;
import com.tomato.live.restaurant.Restaurant;
import com.tomato.live.restaurant.RestaurantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

@Component
public class TrackingPublisher {

    private static final Logger log = LoggerFactory.getLogger(TrackingPublisher.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final EtaCalculator etaCalculator;
    private final RiderGeoStore riderGeoStore;
    private final RestaurantRepository restaurantRepository;
    private final AppProperties properties;

    public TrackingPublisher(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            EtaCalculator etaCalculator,
            RiderGeoStore riderGeoStore,
            RestaurantRepository restaurantRepository,
            AppProperties properties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.etaCalculator = etaCalculator;
        this.riderGeoStore = riderGeoStore;
        this.restaurantRepository = restaurantRepository;
        this.properties = properties;
    }

    public TrackingPayload buildSnapshot(Order order) {
        Double lat = null;
        Double lng = null;
        Double speed = null;
        Instant lastUpdatedAt = null;
        Integer etaMinutes = null;
        String trackingStatus;

        if (order.getStatus() == OrderStatus.DELIVERED) {
            trackingStatus = "DELIVERED";
            etaMinutes = 0;
        } else if (order.getStatus() == OrderStatus.CANCELLED) {
            trackingStatus = "CANCELLED";
        } else if (order.getRiderId() == null) {
            trackingStatus = "AWAITING_RIDER";
        } else {
            Optional<LocationDtos.RiderGeoSnapshot> geo = riderGeoStore.getLocation(order.getRiderId());
            if (geo.isEmpty()) {
                trackingStatus = "LOCATION_UNAVAILABLE";
            } else {
                LocationDtos.RiderGeoSnapshot snap = geo.get();
                lat = snap.lat();
                lng = snap.lng();
                speed = snap.speed();
                lastUpdatedAt = snap.updatedAt();
                Restaurant restaurant = restaurantRepository.findById(order.getRestaurantId()).orElse(null);
                if (restaurant != null) {
                    etaMinutes = etaCalculator.calculateEtaMinutes(
                            order.getStatus(),
                            lat,
                            lng,
                            speed,
                            restaurant.getLat(),
                            restaurant.getLng(),
                            order.getDeliveryLat(),
                            order.getDeliveryLng()
                    );
                }
                trackingStatus = etaMinutes != null ? "LIVE" : "LOCATION_UNAVAILABLE";
            }
        }

        return new TrackingPayload(
                order.getId(),
                order.getStatus().name(),
                order.getRiderId(),
                lat,
                lng,
                etaMinutes,
                lastUpdatedAt,
                trackingStatus
        );
    }

    public void publish(Order order) {
        try {
            TrackingPayload payload = buildSnapshot(order);
            String json = objectMapper.writeValueAsString(payload);
            redisTemplate.convertAndSend(properties.getTracking().getPubsubChannel(), json);
        } catch (Exception ex) {
            log.warn("Failed to publish tracking event for order {}: {}", order.getId(), ex.getMessage());
        }
    }
}
