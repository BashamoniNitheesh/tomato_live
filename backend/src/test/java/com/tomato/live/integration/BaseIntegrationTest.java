package com.tomato.live.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.auth.UserRepository;
import com.tomato.live.common.HmacUtils;
import com.tomato.live.config.AppProperties;
import com.tomato.live.customer.CustomerRepository;
import com.tomato.live.dispatch.DispatchEventPublisher;
import com.tomato.live.dispatch.DispatchStreamWorker;
import com.tomato.live.location.RiderGeoStore;
import com.tomato.live.offer.RiderAssignmentRepository;
import com.tomato.live.offer.RiderOfferRepository;
import com.tomato.live.order.*;
import com.tomato.live.payment.PaymentRepository;
import com.tomato.live.payment.PaymentWebhookEventRepository;
import com.tomato.live.restaurant.RestaurantRepository;
import com.tomato.live.rider.RiderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class BaseIntegrationTest {

    @LocalServerPort
    protected int port;

    @Autowired
    protected TestRestTemplate rest;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected AppProperties properties;

    @Autowired
    protected StringRedisTemplate redisTemplate;

    @Autowired
    protected DispatchStreamWorker dispatchStreamWorker;

    @Autowired
    protected UserRepository userRepository;
    @Autowired
    protected CustomerRepository customerRepository;
    @Autowired
    protected RestaurantRepository restaurantRepository;
    @Autowired
    protected RiderRepository riderRepository;
    @Autowired
    protected OrderRepository orderRepository;
    @Autowired
    protected OrderItemRepository orderItemRepository;
    @Autowired
    protected IdempotencyKeyRepository idempotencyKeyRepository;
    @Autowired
    protected OrderStatusHistoryRepository historyRepository;
    @Autowired
    protected RiderOfferRepository offerRepository;
    @Autowired
    protected RiderAssignmentRepository assignmentRepository;
    @Autowired
    protected PaymentRepository paymentRepository;
    @Autowired
    protected PaymentWebhookEventRepository webhookEventRepository;

    @BeforeEach
    void cleanState() {
        idempotencyKeyRepository.deleteAllInBatch();
        orderItemRepository.deleteAllInBatch();
        historyRepository.deleteAllInBatch();
        offerRepository.deleteAllInBatch();
        assignmentRepository.deleteAllInBatch();
        paymentRepository.deleteAllInBatch();
        webhookEventRepository.deleteAllInBatch();
        orderRepository.deleteAllInBatch();
        riderRepository.deleteAllInBatch();
        restaurantRepository.deleteAllInBatch();
        customerRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();

        redisTemplate.delete(List.of(
                RiderGeoStore.GEO_KEY,
                RiderGeoStore.LAST_SEEN_KEY,
                DispatchEventPublisher.RETRY_ZSET_KEY,
                properties.getDispatch().getStreamKey()
        ));
        Set<String> metaKeys = redisTemplate.keys("rider:meta:*");
        if (metaKeys != null && !metaKeys.isEmpty()) {
            redisTemplate.delete(metaKeys);
        }
        dispatchStreamWorker.ensureConsumerGroupExists();
    }

    protected record TestActor(String userId, String actorId, String email, String token) {}

    protected TestActor registerActor(String role, String name, Double lat, Double lng, Integer capacity) {
        String email = role.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8) + "@tomato.live";
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("email", email);
        body.put("password", "SecretPass123!");
        body.put("role", role);
        body.put("name", name);
        if (lat != null) body.put("lat", lat);
        if (lng != null) body.put("lng", lng);
        if (capacity != null) body.put("capacity", capacity);

        ResponseEntity<JsonNode> resp = rest.postForEntity("/api/auth/register", body, JsonNode.class);
        assertEquals(HttpStatus.CREATED, resp.getStatusCode(), () -> "Register failed: " + resp.getBody());
        JsonNode json = resp.getBody();
        assertNotNull(json);
        return new TestActor(
                json.get("userId").asText(),
                json.get("actorId").asText(),
                json.get("email").asText(),
                json.get("token").asText()
        );
    }

    protected HttpHeaders authHeaders(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(token);
        return headers;
    }

    protected JsonNode createOrder(String customerToken, String restaurantId, BigDecimal price, String idemKey) {
        return createOrderAt(customerToken, restaurantId, price, 17.392, 78.492, idemKey);
    }

    protected JsonNode createOrderAt(String customerToken, String restaurantId, BigDecimal price, double lat, double lng, String idemKey) {
        HttpHeaders headers = authHeaders(customerToken);
        headers.set("Idempotency-Key", idemKey);
        Map<String, Object> body = Map.of(
                "restaurantId", restaurantId,
                "deliveryAddress", "42 Tomato Avenue",
                "deliveryLat", lat,
                "deliveryLng", lng,
                "items", List.of(Map.of("name", "Tomato Biryani", "quantity", 1, "price", price))
        );
        ResponseEntity<JsonNode> resp = rest.exchange("/api/orders", HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
        assertTrue(resp.getStatusCode().is2xxSuccessful(), () -> "Order creation failed: " + resp.getBody());
        return resp.getBody();
    }

    protected String signWebhook(String rawBody, long timestampSeconds) {
        String signed = timestampSeconds + "." + rawBody;
        String hmac = HmacUtils.hmacSha256Hex(properties.getPayment().getWebhookSecret(), signed);
        return "t=" + timestampSeconds + ",v1=" + hmac;
    }

    protected ResponseEntity<JsonNode> sendSignedPaymentWebhook(String eventId, String type, String orderId, BigDecimal amount) throws Exception {
        String raw = objectMapper.writeValueAsString(Map.of(
                "id", eventId,
                "type", type,
                "data", Map.of("order_id", orderId, "amount", amount)
        ));
        String sig = signWebhook(raw, Instant.now().getEpochSecond());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Signature", sig);
        return rest.exchange("/api/payments/webhook", HttpMethod.POST, new HttpEntity<>(raw, headers), JsonNode.class);
    }
}
