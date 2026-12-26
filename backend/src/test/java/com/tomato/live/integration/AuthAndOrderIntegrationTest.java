package com.tomato.live.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.tomato.live.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class AuthAndOrderIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private AppProperties appProperties;

    @Test
    void customerRegistrationLoginAndJwtAuthorization() {
        TestActor customerA = registerActor("CUSTOMER", "Asha", 17.39, 78.49, null);
        TestActor customerB = registerActor("CUSTOMER", "Vikram", 17.39, 78.49, null);
        TestActor restaurant = registerActor("RESTAURANT", "Spice Hub", 17.385, 78.486, null);

        // Login works with valid password and fails with wrong password
        ResponseEntity<JsonNode> loginOk = rest.postForEntity("/api/auth/login",
                Map.of("email", customerA.email(), "password", "SecretPass123!"), JsonNode.class);
        assertEquals(HttpStatus.OK, loginOk.getStatusCode());
        assertNotNull(loginOk.getBody().get("token").asText());

        ResponseEntity<JsonNode> loginBad = rest.postForEntity("/api/auth/login",
                Map.of("email", customerA.email(), "password", "WrongPassword"), JsonNode.class);
        assertEquals(HttpStatus.UNAUTHORIZED, loginBad.getStatusCode());

        // Customer A creates order
        JsonNode order = createOrder(customerA.token(), restaurant.actorId(), BigDecimal.valueOf(250), UUID.randomUUID().toString());
        String orderId = order.get("id").asText();
        assertEquals("PLACED", order.get("status").asText());
        assertEquals(0, BigDecimal.valueOf(250).compareTo(order.get("total").decimalValue()));

        // Customer B cannot access Customer A's order
        ResponseEntity<JsonNode> forbiddenRead = rest.exchange(
                "/api/orders/" + orderId, HttpMethod.GET, new HttpEntity<>(authHeaders(customerB.token())), JsonNode.class);
        assertEquals(HttpStatus.FORBIDDEN, forbiddenRead.getStatusCode());

        // Unauthenticated request returns 401 in standard JSON format
        ResponseEntity<JsonNode> unauth = rest.getForEntity("/api/orders/" + orderId, JsonNode.class);
        assertEquals(HttpStatus.UNAUTHORIZED, unauth.getStatusCode());
        assertNotNull(unauth.getBody().get("timestamp"));
        assertEquals(401, unauth.getBody().get("status").asInt());
    }

    @Test
    void duplicateIdempotencyKeyReturnsSameOrderEvenUnderConcurrency() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "Idem User", 17.39, 78.49, null);
        TestActor restaurant = registerActor("RESTAURANT", "Idem Kitchen", 17.385, 78.486, null);
        String idemKey = "idem-" + UUID.randomUUID();

        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                JsonNode order = createOrder(customer.token(), restaurant.actorId(), BigDecimal.valueOf(300), idemKey);
                return order.get("id").asText();
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        start.countDown();

        Set<String> orderIds = new HashSet<>();
        for (Future<String> f : futures) {
            orderIds.add(f.get(10, TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertEquals(1, orderIds.size());
        assertEquals(1, orderRepository.count());
    }

    @Test
    void illegalOrderStateTransitionsReturnConflict() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "State User", 17.39, 78.49, null);
        TestActor restaurant = registerActor("RESTAURANT", "State Kitchen", 17.385, 78.486, null);

        JsonNode order = createOrder(customer.token(), restaurant.actorId(), BigDecimal.valueOf(250), UUID.randomUUID().toString());
        String orderId = order.get("id").asText();

        // Cannot mark PLACED order READY before payment
        ResponseEntity<JsonNode> earlyReady = rest.exchange(
                "/api/orders/" + orderId + "/status",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("status", "READY"), authHeaders(restaurant.token())),
                JsonNode.class
        );
        assertEquals(HttpStatus.CONFLICT, earlyReady.getStatusCode());

        // Cannot directly mark ACCEPTED via status endpoint
        ResponseEntity<JsonNode> directAccept = rest.exchange(
                "/api/orders/" + orderId + "/status",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("status", "ACCEPTED"), authHeaders(restaurant.token())),
                JsonNode.class
        );
        assertEquals(HttpStatus.CONFLICT, directAccept.getStatusCode());

        // Customer cannot mark order READY (403)
        ResponseEntity<JsonNode> customerReady = rest.exchange(
                "/api/orders/" + orderId + "/status",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("status", "READY"), authHeaders(customer.token())),
                JsonNode.class
        );
        assertEquals(HttpStatus.FORBIDDEN, customerReady.getStatusCode());
    }

    @Test
    void evalActorsProvisionsDatabaseActorsAndRespectsToggle() {
        ResponseEntity<JsonNode> resp = rest.postForEntity("/api/eval/actors", Map.of(
                "riders", 3,
                "restaurants", 2,
                "customers", 2,
                "near", Map.of("lat", 17.385, "lng", 78.486),
                "rider_capacity", 3
        ), JsonNode.class);

        assertEquals(HttpStatus.CREATED, resp.getStatusCode());
        JsonNode body = resp.getBody();
        assertEquals(3, body.get("riders").size());
        assertEquals(2, body.get("restaurants").size());
        assertEquals(2, body.get("customers").size());
        assertEquals(3, body.get("riders").get(0).get("capacity").asInt());

        String riderId = body.get("riders").get(0).get("id").asText();
        String riderToken = body.get("riders").get(0).get("token").asText();

        ResponseEntity<JsonNode> offersResp = rest.exchange(
                "/api/riders/" + riderId + "/offers",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders(riderToken)),
                JsonNode.class
        );
        assertEquals(HttpStatus.OK, offersResp.getStatusCode());
        assertTrue(offersResp.getBody().has("offers"));

        // Verify disabling flag blocks /api/eval/actors
        appProperties.getEval().setActorsEnabled(false);
        try {
            ResponseEntity<JsonNode> disabled = rest.postForEntity("/api/eval/actors", Map.of(
                    "riders", 1, "restaurants", 1, "customers", 1,
                    "near", Map.of("lat", 17.385, "lng", 78.486), "rider_capacity", 2
            ), JsonNode.class);
            assertEquals(HttpStatus.FORBIDDEN, disabled.getStatusCode());
        } finally {
            appProperties.getEval().setActorsEnabled(true);
        }
    }
}
