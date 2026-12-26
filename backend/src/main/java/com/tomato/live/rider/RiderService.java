package com.tomato.live.rider;

import com.tomato.live.auth.Role;
import com.tomato.live.common.IdValidator;
import com.tomato.live.exception.ApiException;
import com.tomato.live.location.LocationDtos;
import com.tomato.live.location.RiderGeoStore;
import com.tomato.live.security.AuthenticatedPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class RiderService {

    private final RiderRepository riderRepository;
    private final RiderGeoStore riderGeoStore;

    public RiderService(RiderRepository riderRepository, RiderGeoStore riderGeoStore) {
        this.riderRepository = riderRepository;
        this.riderGeoStore = riderGeoStore;
    }

    public record RiderView(
            String id,
            String name,
            String phone,
            RiderStatus status,
            int maxCapacity,
            int activeOrderCount,
            Instant lastSeenAt,
            Double lat,
            Double lng
    ) {}

    @Transactional(readOnly = true)
    public List<RiderView> listAll() {
        return riderRepository.findAll().stream().map(this::toView).toList();
    }

    @Transactional(readOnly = true)
    public RiderView getById(String riderId, AuthenticatedPrincipal principal) {
        IdValidator.requireValidId(riderId, "rider id");
        if (!principal.isAdmin() && !(principal.role() == Role.RIDER && riderId.equals(principal.actorId()))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Not authorized to access this rider profile");
        }
        Rider rider = riderRepository.findById(riderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Rider not found"));
        return toView(rider);
    }

    private RiderView toView(Rider r) {
        LocationDtos.RiderGeoSnapshot snap = riderGeoStore.getLocation(r.getId()).orElse(null);
        return new RiderView(
                r.getId(),
                r.getName(),
                r.getPhone(),
                r.getStatus(),
                r.getMaxCapacity(),
                r.getActiveOrderCount(),
                r.getLastSeenAt(),
                snap != null ? snap.lat() : null,
                snap != null ? snap.lng() : null
        );
    }
}
