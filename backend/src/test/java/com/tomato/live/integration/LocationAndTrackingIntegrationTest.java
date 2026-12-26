package com.tomato.live.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.tomato.live.location.RiderGeoStore;
import com.tomato.live.location.RiderOfflineMonitor;
import com.tomato.live.order.Order;
import com.tomato.live.rider.Rider;
import com.tomato.live.rider.RiderStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class LocationAndTrackingIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private RiderGeoStore riderGeoStore;

    @Autowired
    private RiderOfflineMonitor offlineMonitor;

    @Test
    void ingestsLocationIntoRedisGeoAndMarksStaleRidersOffline() {
        TestActor rider = registerActor("RIDER", "Ravi", null, null, 2);
        TestActor otherRider = registerActor("RIDER", "Other", null, null, 2);

        // Unauthorized rider update -> 403
        ResponseEntity<JsonNode> forbidden = rest.exchange(
                "/api/riders/" + rider.actorId() + "/location",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("lat", 17.385, "lng", 78.486, "heading", 90, "speed", 25), authHeaders(otherRider.token())),
                JsonNode.class
        );
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

        // Valid location ping updates Redis GEO & brings rider ONLINE
        ResponseEntity<JsonNode> ok = rest.exchange(
                "/api/riders/" + rider.actorId() + "/location",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("lat", 17.385, "lng", 78.486, "heading", 90, "speed", 25), authHeaders(rider.token())),
                JsonNode.class
        );
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertEquals("ONLINE", ok.getBody().get("status").asText());
        assertTrue(riderGeoStore.getLocation(rider.actorId()).isPresent());
        assertFalse(riderGeoStore.findNearestRiders(17.385, 78.486, 5.0, 10).isEmpty());

        // Simulate > 60 seconds without pings
        Instant staleAt = Instant.now().minusSeconds(75);
        Rider r = riderRepository.findById(rider.actorId()).orElseThrow();
        r.setLastSeenAt(staleAt);
        riderRepository.saveAndFlush(r);
        redisTemplate.opsForZSet().add(RiderGeoStore.LAST_SEEN_KEY, rider.actorId(), (double) staleAt.toEpochMilli());

        offlineMonitor.sweepOfflineRiders();

        Rider updated = riderRepository.findById(rider.actorId()).orElseThrow();
        assertEquals(RiderStatus.OFFLINE, updated.getStatus());
        assertTrue(riderGeoStore.findNearestRiders(17.385, 78.486, 5.0, 10).isEmpty());
    }

    @Test
    void streamsSseTrackingSnapshotsAndLiveLocationUpdates() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "Track Cust", 17.400, 78.500, null);
        TestActor otherCustomer = registerActor("CUSTOMER", "Intruder", 17.400, 78.500, null);
        TestActor restaurant = registerActor("RESTAURANT", "Track Rest", 17.385, 78.486, null);
        TestActor rider = registerActor("RIDER", "Track Rider", 17.386, 78.487, 2);

        JsonNode orderJson = createOrder(customer.token(), restaurant.actorId(), BigDecimal.valueOf(250), UUID.randomUUID().toString());
        String orderId = orderJson.get("id").asText();

        // Unauthorized subscriber gets 403
        ResponseEntity<String> unauthSse = rest.exchange(
                "/api/orders/" + orderId + "/track",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders(otherCustomer.token())),
                String.class
        );
        assertEquals(HttpStatus.FORBIDDEN, unauthSse.getStatusCode());

        // Connect SSE subscriber using HttpClient
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/orders/" + orderId + "/track"))
                .header("Authorization", "Bearer " + customer.token())
                .GET()
                .build();

        List<JsonNode> events = new CopyOnWriteArrayList<>();
        CompletableFuture<Void> streamFuture = client.sendAsync(req, HttpResponse.BodyHandlers.ofInputStream())
                .thenAccept(resp -> {
                    assertEquals(200, resp.statusCode());
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(resp.body()))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            if (line.startsWith("data:")) {
                                String json = line.substring(5).trim();
                                events.add(objectMapper.readTree(json));
                            }
                        }
                    } catch (Exception ignored) {
                    }
                });

        // Wait for initial snapshot (should have null ETA since unassigned)
        long waitDeadline = System.currentTimeMillis() + 5000;
        while (events.isEmpty() && System.currentTimeMillis() < waitDeadline) {
            Thread.sleep(50);
        }
        assertFalse(events.isEmpty(), "Expected initial SSE tracking snapshot");
        assertTrue(events.get(0).get("etaMinutes").isNull());
        assertEquals("AWAITING_RIDER", events.get(0).get("trackingStatus").asText());

        // Pay and mark READY -> dispatch assigns rider -> rider accepts -> rider sends GPS ping -> live SSE event arrives
        assertEquals(HttpStatus.OK, sendSignedPaymentWebhook("evt-sse-" + orderId, "payment.succeeded", orderId, BigDecimal.valueOf(250)).getStatusCode());
        rest.exchange("/api/orders/" + orderId + "/status", HttpMethod.POST,
                new HttpEntity<>(Map.of("status", "READY"), authHeaders(restaurant.token())), JsonNode.class);

        String offerId = awaitSingleOffer(rider.actorId(), rider.token());
        rest.exchange("/api/riders/" + rider.actorId() + "/offers/" + offerId + "/accept",
                HttpMethod.POST, new HttpEntity<>(authHeaders(rider.token())), JsonNode.class);

        rest.exchange("/api/riders/" + rider.actorId() + "/location",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("lat", 17.390, "lng", 78.490, "heading", 45, "speed", 25), authHeaders(rider.token())),
                JsonNode.class);

        long liveDeadline = System.currentTimeMillis() + 5000;
        boolean receivedLiveEta = false;
        while (System.currentTimeMillis() < liveDeadline) {
            for (JsonNode ev : events) {
                if (!ev.get("lat").isNull() && !ev.get("etaMinutes").isNull()) {
                    receivedLiveEta = true;
                    assertEquals("LIVE", ev.get("trackingStatus").asText());
                    assertEquals(rider.actorId(), ev.get("riderId").asText());
                    break;
                }
            }
            if (receivedLiveEta) break;
            Thread.sleep(50);
        }
        assertTrue(receivedLiveEta, "Expected live SSE tracking event with coordinates and ETA");
        streamFuture.cancel(true);
    }

    @Test
    void aiCustomerSupportUsesRealOrderAndDelayData() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "Support Cust", 17.40, 78.50, null);
        TestActor intruder = registerActor("CUSTOMER", "Other Cust", 17.40, 78.50, null);
        TestActor restaurant = registerActor("RESTAURANT", "Support Rest", 17.385, 78.486, null);

        // 1. Missing order explicitly reports not found
        ResponseEntity<JsonNode> missing = rest.exchange(
                "/api/support/ask",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("orderId", "non-existent-order-123", "question", "Where is my order?"), authHeaders(customer.token())),
                JsonNode.class
        );
        assertEquals(HttpStatus.OK, missing.getStatusCode());
        assertFalse(missing.getBody().get("found").asBoolean());
        assertTrue(missing.getBody().get("answer").asText().toLowerCase().contains("could not be found"),
                () -> "Unexpected missing-order response: " + missing.getBody());

        // 2. Real delayed order returns grounded delay category
        JsonNode orderJson = createOrder(customer.token(), restaurant.actorId(), BigDecimal.valueOf(250), UUID.randomUUID().toString());
        String orderId = orderJson.get("id").asText();

        assertEquals(HttpStatus.OK, sendSignedPaymentWebhook("evt-sup-" + orderId, "payment.succeeded", orderId, BigDecimal.valueOf(250)).getStatusCode());

        // Backdate acceptedAt by 25 minutes to simulate RESTAURANT_PREPARATION_DELAY
        Order order = orderRepository.findById(orderId).orElseThrow();
        order.setAcceptedAt(Instant.now().minusSeconds(25 * 60));
        orderRepository.saveAndFlush(order);

        ResponseEntity<JsonNode> ask = rest.exchange(
                "/api/support/ask",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("orderId", orderId, "question", "Why is my order late?"), authHeaders(customer.token())),
                JsonNode.class
        );
        assertEquals(HttpStatus.OK, ask.getStatusCode());
        assertTrue(ask.getBody().get("found").asBoolean());
        assertEquals("RESTAURANT_PREPARATION_DELAY", ask.getBody().get("delayCategory").asText());
        assertTrue(ask.getBody().get("etaMinutes").isNull());
        assertTrue(ask.getBody().get("toolsInvoked").toString().contains("classifyDelay"));

        // 3. Another user cannot query this order via AI support -> 403
        ResponseEntity<JsonNode> forbidden = rest.exchange(
                "/api/support/ask",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("orderId", orderId, "question", "Where is my order?"), authHeaders(intruder.token())),
                JsonNode.class
        );
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());
    }

    private String awaitSingleOffer(String riderId, String riderToken) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            ResponseEntity<JsonNode> resp = rest.exchange(
                    "/api/riders/" + riderId + "/offers",
                    HttpMethod.GET,
                    new HttpEntity<>(authHeaders(riderToken)),
                    JsonNode.class
            );
            if (resp.getStatusCode() == HttpStatus.OK && resp.getBody().get("offers").size() > 0) {
                return resp.getBody().get("offers").get(0).get("offer_id").asText();
            }
            Thread.sleep(50);
        }
        fail("Timed out waiting for offer for rider " + riderId);
        return null;
    }
}
