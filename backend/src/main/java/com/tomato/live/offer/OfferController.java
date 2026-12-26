package com.tomato.live.offer;

import com.tomato.live.security.AuthenticatedPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/riders")
@Tag(name = "Rider Offers", description = "Rider dispatch offers and acceptance")
public class OfferController {

    private final OfferService offerService;

    public OfferController(OfferService offerService) {
        this.offerService = offerService;
    }

    @GetMapping("/{id}/offers")
    @PreAuthorize("hasAnyRole('RIDER','ADMIN')")
    @Operation(summary = "List active pending offers for a rider")
    public OfferDtos.RiderOffersResponse getOffers(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return offerService.getActiveOffers(id, principal);
    }

    @PostMapping("/{id}/offers/{offerId}/accept")
    @PreAuthorize("hasAnyRole('RIDER','ADMIN')")
    @Operation(summary = "Atomically accept a dispatch offer")
    public OfferDtos.OfferAcceptResponse acceptOffer(
            @PathVariable String id,
            @PathVariable String offerId,
            @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return offerService.acceptOffer(id, offerId, principal);
    }

    @PostMapping("/{id}/offers/{offerId}/decline")
    @PreAuthorize("hasAnyRole('RIDER','ADMIN')")
    @Operation(summary = "Decline a dispatch offer so the engine re-offers immediately")
    public OfferDtos.OfferAcceptResponse declineOffer(
            @PathVariable String id,
            @PathVariable String offerId,
            @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return offerService.declineOffer(id, offerId, principal);
    }
}
