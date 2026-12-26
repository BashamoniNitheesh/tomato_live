package com.tomato.live.location;

import com.tomato.live.config.AppProperties;
import com.tomato.live.rider.Rider;
import com.tomato.live.rider.RiderRepository;
import com.tomato.live.rider.RiderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Component
public class RiderOfflineMonitor {

    private static final Logger log = LoggerFactory.getLogger(RiderOfflineMonitor.class);

    private final RiderGeoStore riderGeoStore;
    private final RiderRepository riderRepository;
    private final AppProperties properties;

    public RiderOfflineMonitor(
            RiderGeoStore riderGeoStore,
            RiderRepository riderRepository,
            AppProperties properties) {
        this.riderGeoStore = riderGeoStore;
        this.riderRepository = riderRepository;
        this.properties = properties;
    }

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void sweepOfflineRiders() {
        Instant cutoff = Instant.now().minusSeconds(properties.getRider().getOfflineSeconds());
        Set<String> staleIds = new LinkedHashSet<>(riderGeoStore.findStaleRiderIds(cutoff));

        List<Rider> dbStale = riderRepository.findStaleOnlineRiders(cutoff);
        for (Rider r : dbStale) {
            staleIds.add(r.getId());
        }

        if (staleIds.isEmpty()) {
            return;
        }

        // Verify against DB lastSeenAt so a freshly pinged rider isn't wrongly evicted.
        List<Rider> candidates = riderRepository.findAllById(staleIds);
        List<String> confirmedOffline = candidates.stream()
                .filter(r -> r.getStatus() == RiderStatus.ONLINE)
                .filter(r -> r.getLastSeenAt() == null || r.getLastSeenAt().isBefore(cutoff))
                .map(Rider::getId)
                .toList();

        if (!confirmedOffline.isEmpty()) {
            riderRepository.markOfflineByIds(confirmedOffline);
            log.info("Marked {} stale riders OFFLINE (cutoff={})", confirmedOffline.size(), cutoff);
        }

        for (String id : staleIds) {
            boolean stillOnline = candidates.stream()
                    .anyMatch(r -> r.getId().equals(id)
                            && r.getStatus() == RiderStatus.ONLINE
                            && r.getLastSeenAt() != null
                            && !r.getLastSeenAt().isBefore(cutoff)
                            && !confirmedOffline.contains(id));
            if (!stillOnline) {
                riderGeoStore.markOffline(id);
            }
        }
    }
}
