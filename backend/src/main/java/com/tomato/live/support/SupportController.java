package com.tomato.live.support;

import com.tomato.live.security.AuthenticatedPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/support")
@Tag(name = "AI Support", description = "Database-grounded order support assistant")
public class SupportController {

    private final SupportAiService supportAiService;

    public SupportController(SupportAiService supportAiService) {
        this.supportAiService = supportAiService;
    }

    @PostMapping("/ask")
    @Operation(summary = "Ask customer support about an order using real DB/Redis tool data")
    public SupportDtos.SupportAskResponse ask(
            @Valid @RequestBody SupportDtos.SupportAskRequest request,
            @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return supportAiService.ask(request, principal);
    }
}
