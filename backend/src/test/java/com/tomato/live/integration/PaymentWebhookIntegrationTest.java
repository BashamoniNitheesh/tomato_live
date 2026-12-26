package com.tomato.live.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class PaymentWebhookIntegrationTest extends BaseIntegrationTest {

    @Test
    void verifiesWebhookSignatureRejectsStaleAndAmountMismatchAndDuplicates() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "Pay Cust", 17.39, 78.49, null);
        TestActor restaurant = registerActor("RESTAURANT", "Pay Rest", 17.385, 78.486, null);

        JsonNode order = createOrder(customer.token(), restaurant.actorId(), BigDecimal.valueOf(250), UUID.randomUUID().toString());
        String orderId = order.get("id").asText();

        String rawValid = objectMapper.writeValueAsString(Map.of(
                "id", "evt-" + UUID.randomUUID(),
                "type", "payment.succeeded",
                "data", Map.of("order_id", orderId, "amount", 250)
        ));

        // 1. Invalid signature -> 401
        HttpHeaders badHeaders = new HttpHeaders();
        badHeaders.setContentType(MediaType.APPLICATION_JSON);
        badHeaders.set("X-Signature", "t=" + Instant.now().getEpochSecond() + ",v1=" + "0".repeat(64));
        ResponseEntity<JsonNode> badSig = rest.exchange(
                "/api/payments/webhook", HttpMethod.POST, new HttpEntity<>(rawValid, badHeaders), JsonNode.class);
        assertEquals(HttpStatus.UNAUTHORIZED, badSig.getStatusCode());

        // 2. Stale timestamp -> 401
        long staleTs = Instant.now().minusSeconds(1200).getEpochSecond();
        HttpHeaders staleHeaders = new HttpHeaders();
        staleHeaders.setContentType(MediaType.APPLICATION_JSON);
        staleHeaders.set("X-Signature", signWebhook(rawValid, staleTs));
        ResponseEntity<JsonNode> staleResp = rest.exchange(
                "/api/payments/webhook", HttpMethod.POST, new HttpEntity<>(rawValid, staleHeaders), JsonNode.class);
        assertEquals(HttpStatus.UNAUTHORIZED, staleResp.getStatusCode());

        // 3. Amount mismatch -> 400 and order remains PLACED
        ResponseEntity<JsonNode> mismatch = sendSignedPaymentWebhook(
                "evt-mismatch-" + UUID.randomUUID(), "payment.succeeded", orderId, BigDecimal.valueOf(199));
        assertEquals(HttpStatus.BAD_REQUEST, mismatch.getStatusCode());
        assertEquals("PLACED", orderRepository.findById(orderId).orElseThrow().getStatus().name());

        // 4. Valid signature + matching amount -> 200 and order becomes ACCEPTED
        String eventId = "evt-ok-" + UUID.randomUUID();
        ResponseEntity<JsonNode> ok = sendSignedPaymentWebhook(eventId, "payment.succeeded", orderId, BigDecimal.valueOf(250));
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertEquals("ACCEPTED", ok.getBody().get("orderStatus").asText());

        // 5. Duplicate webhook event ID -> 409
        ResponseEntity<JsonNode> dup = sendSignedPaymentWebhook(eventId, "payment.succeeded", orderId, BigDecimal.valueOf(250));
        assertEquals(HttpStatus.CONFLICT, dup.getStatusCode());
    }

    @Test
    void concurrentDuplicateWebhookProcessingOnlySucceedsOnce() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "Race Cust", 17.39, 78.49, null);
        TestActor restaurant = registerActor("RESTAURANT", "Race Rest", 17.385, 78.486, null);
        JsonNode order = createOrder(customer.token(), restaurant.actorId(), BigDecimal.valueOf(250), UUID.randomUUID().toString());
        String orderId = order.get("id").asText();

        String sharedEventId = "evt-race-" + UUID.randomUUID();
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<HttpStatusCode>> results = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return sendSignedPaymentWebhook(sharedEventId, "payment.succeeded", orderId, BigDecimal.valueOf(250)).getStatusCode();
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        go.countDown();

        int okCount = 0;
        int conflictCount = 0;
        for (Future<HttpStatusCode> f : results) {
            HttpStatusCode code = f.get(10, TimeUnit.SECONDS);
            if (code == HttpStatus.OK) okCount++;
            if (code == HttpStatus.CONFLICT) conflictCount++;
        }
        pool.shutdown();

        assertEquals(1, okCount);
        assertEquals(threads - 1, conflictCount);
    }
}
