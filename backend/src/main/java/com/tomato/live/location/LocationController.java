package com.tomato.live.location;

import com.tomato.live.security.AuthenticatedPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/riders")
@Tag(name = "Rider Location", description = "Real-time GPS location ingestion via Redis GEO")
public class LocationController {

    private final LocationService locationService;

    public LocationController(LocationService locationService) {
        this.locationService = locationService;
    }

    @PostMapping("/{id}/location")
    @PreAuthorize("hasAnyRole('RIDER','ADMIN')")
    @Operation(summary = "Ingest rider GPS ping into Redis GEO and broadcast live tracking")
    public LocationDtos.LocationPingResponse updateLocation(
            @PathVariable String id,
            @Valid @RequestBody LocationDtos.LocationPingRequest request,
            @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return locationService.ingestLocation(id, request, principal);
    }
}
