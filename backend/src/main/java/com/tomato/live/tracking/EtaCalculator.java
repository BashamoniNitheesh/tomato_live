package com.tomato.live.tracking;

import com.tomato.live.common.GeoUtils;
import com.tomato.live.config.AppProperties;
import com.tomato.live.order.OrderStatus;
import org.springframework.stereotype.Component;

@Component
public class EtaCalculator {

    private final AppProperties properties;

    public EtaCalculator(AppProperties properties) {
        this.properties = properties;
    }

    public Integer calculateEtaMinutes(
            OrderStatus status,
            Double riderLat,
            Double riderLng,
            Double riderSpeedKmh,
            double restaurantLat,
            double restaurantLng,
            double customerLat,
            double customerLng) {

        if (status == OrderStatus.DELIVERED) {
            return 0;
        }
        if (status == OrderStatus.CANCELLED || riderLat == null || riderLng == null) {
            return null;
        }

        double speed = properties.getTracking().getAverageSpeedKmh();
        if (riderSpeedKmh != null && riderSpeedKmh >= 5.0 && riderSpeedKmh <= 60.0) {
            speed = (speed + riderSpeedKmh) / 2.0;
        }

        if (status == OrderStatus.PICKED_UP) {
            double toCustomerKm = GeoUtils.distanceKm(riderLat, riderLng, customerLat, customerLng);
            double minutes = (toCustomerKm / speed) * 60.0 + properties.getTracking().getDropoffBufferMinutes();
            return Math.max(1, (int) Math.ceil(minutes));
        }

        if (status == OrderStatus.READY) {
            double toRestaurantKm = GeoUtils.distanceKm(riderLat, riderLng, restaurantLat, restaurantLng);
            double restaurantToCustomerKm = GeoUtils.distanceKm(restaurantLat, restaurantLng, customerLat, customerLng);
            double totalKm = toRestaurantKm + restaurantToCustomerKm;
            double minutes = (totalKm / speed) * 60.0 + properties.getTracking().getPickupBufferMinutes();
            return Math.max(1, (int) Math.ceil(minutes));
        }

        return null;
    }
}
