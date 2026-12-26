package com.tomato.live.location;

import org.springframework.data.geo.*;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;

@Component
public class RiderGeoStore {

    public static final String GEO_KEY = "riders:geo";
    public static final String LAST_SEEN_KEY = "riders:last_seen";
    private static final String META_PREFIX = "rider:meta:";

    private final StringRedisTemplate redisTemplate;

    public RiderGeoStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public void upsertLocation(String riderId, double lat, double lng, Double heading, Double speed, Instant at) {
        redisTemplate.opsForGeo().add(GEO_KEY, new Point(lng, lat), riderId);
        redisTemplate.opsForZSet().add(LAST_SEEN_KEY, riderId, (double) at.toEpochMilli());

        Map<String, String> meta = new HashMap<>();
        meta.put("lat", Double.toString(lat));
        meta.put("lng", Double.toString(lng));
        meta.put("updatedAt", at.toString());
        if (heading != null) meta.put("heading", Double.toString(heading));
        if (speed != null) meta.put("speed", Double.toString(speed));
        redisTemplate.opsForHash().putAll(META_PREFIX + riderId, meta);
    }

    public void markOffline(String riderId) {
        redisTemplate.opsForGeo().remove(GEO_KEY, riderId);
        redisTemplate.opsForZSet().remove(LAST_SEEN_KEY, riderId);
    }

    public List<String> findStaleRiderIds(Instant cutoff) {
        Set<String> stale = redisTemplate.opsForZSet().rangeByScore(LAST_SEEN_KEY, 0, (double) cutoff.toEpochMilli());
        if (stale == null || stale.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(stale);
    }

    public List<NearbyRider> findNearestRiders(double lat, double lng, double radiusKm, int limit) {
        GeoResults<RedisGeoCommands.GeoLocation<String>> results = redisTemplate.opsForGeo().search(
                GEO_KEY,
                GeoReference.fromCoordinate(lng, lat),
                new Distance(radiusKm, Metrics.KILOMETERS),
                RedisGeoCommands.GeoSearchCommandArgs.newGeoSearchArgs()
                        .includeDistance()
                        .includeCoordinates()
                        .sortAscending()
                        .limit(limit)
        );
        if (results == null) {
            return List.of();
        }
        List<NearbyRider> out = new ArrayList<>();
        for (GeoResult<RedisGeoCommands.GeoLocation<String>> result : results) {
            String riderId = result.getContent().getName();
            double distanceKm = result.getDistance() != null ? result.getDistance().getValue() : 0.0;
            Point point = result.getContent().getPoint();
            out.add(new NearbyRider(
                    riderId,
                    point != null ? point.getY() : 0.0,
                    point != null ? point.getX() : 0.0,
                    distanceKm
            ));
        }
        return out;
    }

    public Optional<LocationDtos.RiderGeoSnapshot> getLocation(String riderId) {
        HashOperations<String, String, String> ops = redisTemplate.opsForHash();
        Map<String, String> entries = ops.entries(META_PREFIX + riderId);
        if (entries == null || entries.isEmpty() || !entries.containsKey("lat") || !entries.containsKey("lng")) {
            return Optional.empty();
        }
        try {
            double lat = Double.parseDouble(entries.get("lat"));
            double lng = Double.parseDouble(entries.get("lng"));
            Double heading = entries.containsKey("heading") ? Double.parseDouble(entries.get("heading")) : null;
            Double speed = entries.containsKey("speed") ? Double.parseDouble(entries.get("speed")) : null;
            Instant updatedAt = entries.containsKey("updatedAt") ? Instant.parse(entries.get("updatedAt")) : null;
            return Optional.of(new LocationDtos.RiderGeoSnapshot(riderId, lat, lng, heading, speed, updatedAt));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public record NearbyRider(String riderId, double lat, double lng, double distanceKm) {}
}
