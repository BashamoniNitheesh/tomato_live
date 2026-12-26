package com.tomato.live.rider;

import com.tomato.live.security.AuthenticatedPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/riders")
@Tag(name = "Riders", description = "Rider profile and fleet status")
public class RiderController {

    private final RiderService riderService;

    public RiderController(RiderService riderService) {
        this.riderService = riderService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List all riders with capacity and live coordinates (Admin only)")
    public List<RiderService.RiderView> listAll() {
        return riderService.listAll();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('RIDER','ADMIN')")
    @Operation(summary = "Get rider details and current capacity")
    public RiderService.RiderView getRider(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return riderService.getById(id, principal);
    }
}
