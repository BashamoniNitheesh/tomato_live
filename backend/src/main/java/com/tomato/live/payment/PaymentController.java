package com.tomato.live.payment;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments")
@Tag(name = "Payments", description = "Verified payment webhook processing")
public class PaymentController {

    private final PaymentWebhookService webhookService;

    public PaymentController(PaymentWebhookService webhookService) {
        this.webhookService = webhookService;
    }

    @PostMapping("/webhook")
    @Operation(summary = "Process signed payment webhook event using raw body HMAC-SHA256")
    public PaymentDtos.WebhookResponse webhook(
            @RequestHeader(value = "X-Signature", required = false) String signature,
            @RequestBody byte[] rawBody) {
        return webhookService.processWebhook(rawBody, signature);
    }
}
