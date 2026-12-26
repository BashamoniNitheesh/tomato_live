package com.tomato.live.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.tomato.live.dispatch.DispatchEventPublisher;
import com.tomato.live.dispatch.OfferTimeoutWorker;
import com.tomato.live.offer.*;
import com.tomato.live.order.Order;
import com.tomato.live.rider.Rider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class DispatchAndConcurrencyIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private OfferTimeoutWorker offerTimeoutWorker;

    @Autowired
    private DispatchEventPublisher dispatchEventPublisher;

    @Test
    void selectsNearestEligibleRiderAndRespectsCapacityLifecycle() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "Nearest Cust", 17.390, 78.490, null);
        TestActor restaurant = registerActor("RESTAURANT", "Nearest Rest", 17.385, 78.486, null);

        // Far rider (~4km away) and Near rider (~0.2km away)
        TestActor farRider = registerActor("RIDER", "Far Rider", 17.420, 78.510, 1);
        TestActor nearRider = registerActor("RIDER", "Near Rider", 17.386, 78.487, 1);

        JsonNode order1 = createAndPrepareOrder(customer.token(), restaurant.actorId(), restaurant.token(), 250);
        String order1Id = order1.get("id").asText();

        String nearOfferId = awaitOfferForRider(nearRider.actorId(), nearRider.token());
        assertEquals(0, offerRepository.findActiveByRider(farRider.actorId(), Instant.now()).size());

        // Near rider accepts order 1 (now at capacity 1/1)
        ResponseEntity<JsonNode> accept1 = rest.exchange(
                "/api/riders/" + nearRider.actorId() + "/offers/" + nearOfferId + "/accept",
                HttpMethod.POST, new HttpEntity<>(authHeaders(nearRider.token())), JsonNode.class);
        assertEquals(HttpStatus.OK, accept1.getStatusCode());
        assertEquals(1, riderRepository.findById(nearRider.actorId()).orElseThrow().getActiveOrderCount());

        // Second order should now skip full nearRider and offer to farRider
        JsonNode order2 = createAndPrepareOrder(customer.token(), restaurant.actorId(), restaurant.token(), 250);
        String farOfferId = awaitOfferForRider(farRider.actorId(), farRider.token());
        assertNotNull(farOfferId);

        // Near rider delivers order 1 -> capacity released back to 0/1
        rest.exchange("/api/orders/" + order1Id + "/status", HttpMethod.POST,
                new HttpEntity<>(Map.of("status", "PICKED_UP"), authHeaders(nearRider.token())), JsonNode.class);
        rest.exchange("/api/orders/" + order1Id + "/status", HttpMethod.POST,
                new HttpEntity<>(Map.of("status", "DELIVERED"), authHeaders(nearRider.token())), JsonNode.class);
        assertEquals(0, riderRepository.findById(nearRider.actorId()).orElseThrow().getActiveOrderCount());
    }

    @Test
    void offerExpirationReoffersToNextRiderAndRejectsLateAcceptance() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "Exp Cust", 17.39, 78.49, null);
        TestActor restaurant = registerActor("RESTAURANT", "Exp Rest", 17.385, 78.486, null);
        TestActor rider1 = registerActor("RIDER", "Rider One", 17.3855, 78.4865, 1);
        TestActor rider2 = registerActor("RIDER", "Rider Two", 17.395, 78.495, 1);

        JsonNode order = createAndPrepareOrder(customer.token(), restaurant.actorId(), restaurant.token(), 250);
        String orderId = order.get("id").asText();

        String offer1Id = awaitOfferForRider(rider1.actorId(), rider1.token());

        // Force offer1 expiration timestamp into the past
        RiderOffer offer1 = offerRepository.findById(offer1Id).orElseThrow();
        Instant past = Instant.now().minusSeconds(5);
        offerRepository.delete(offer1);
        offerRepository.flush();
        RiderOffer expiredStub = new RiderOffer(orderId, rider1.actorId(), past);
        RiderOffer savedExpired = offerRepository.saveAndFlush(expiredStub);

        // Late acceptance attempt returns 409 Conflict
        ResponseEntity<JsonNode> lateAccept = rest.exchange(
                "/api/riders/" + rider1.actorId() + "/offers/" + savedExpired.getId() + "/accept",
                HttpMethod.POST, new HttpEntity<>(authHeaders(rider1.token())), JsonNode.class);
        assertEquals(HttpStatus.CONFLICT, lateAccept.getStatusCode());

        // Next eligible rider (rider2) receives the re-dispatched offer
        String offer2Id = awaitOfferForRider(rider2.actorId(), rider2.token());
        assertNotNull(offer2Id);
        assertNotEquals(savedExpired.getId(), offer2Id);

        // Verify timeout worker also cleanly expires timed-out offers
        RiderOffer offer2 = offerRepository.findById(offer2Id).orElseThrow();
        offerTimeoutWorker.expireSingleOffer(offer2.getId(), offer2.getExpiresAt().plusSeconds(1));
        assertEquals(OfferStatus.EXPIRED, offerRepository.findById(offer2Id).orElseThrow().getStatus());
        dispatchEventPublisher.enqueueOrder(orderId, 1);
    }

    @Test
    void singleRiderAcceptingMultipleOffersConcurrentlyNeverExceedsCapacity() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "Cap Cust", 17.39, 78.49, null);
        TestActor restaurant = registerActor("RESTAURANT", "Cap Rest", 17.385, 78.486, null);
        TestActor soloRider = registerActor("RIDER", "Solo Rider", 17.3855, 78.4865, 1);

        JsonNode orderA = createAndPrepareOrder(customer.token(), restaurant.actorId(), restaurant.token(), 250);
        JsonNode orderB = createAndPrepareOrder(customer.token(), restaurant.actorId(), restaurant.token(), 250);

        List<String> offerIds = awaitOffersCountForRider(soloRider.actorId(), soloRider.token(), 2);
        assertEquals(2, offerIds.size());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        List<Future<HttpStatusCode>> results = new ArrayList<>();
        for (String oid : offerIds) {
            results.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return rest.exchange(
                        "/api/riders/" + soloRider.actorId() + "/offers/" + oid + "/accept",
                        HttpMethod.POST,
                        new HttpEntity<>(authHeaders(soloRider.token())),
                        JsonNode.class
                ).getStatusCode();
            }));
        }

        ready.await(5, TimeUnit.SECONDS);
        go.countDown();

        int ok = 0;
        int conflict = 0;
        for (Future<HttpStatusCode> f : results) {
            HttpStatusCode st = f.get(10, TimeUnit.SECONDS);
            if (st == HttpStatus.OK) ok++;
            else if (st == HttpStatus.CONFLICT) conflict++;
        }
        pool.shutdown();

        assertEquals(1, ok);
        assertEquals(1, conflict);
        Rider r = riderRepository.findById(soloRider.actorId()).orElseThrow();
        assertEquals(1, r.getActiveOrderCount());
        assertTrue(r.getActiveOrderCount() <= r.getMaxCapacity());
    }

    @Test
    void twoRidersConcurrentAcceptanceAndCompetingOrdersZeroDoubleAssignment() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "Race Cust", 17.39, 78.49, null);
        TestActor restaurant = registerActor("RESTAURANT", "Race Rest", 17.385, 78.486, null);
        TestActor riderA = registerActor("RIDER", "Rider A", 17.3852, 78.4862, 1);
        TestActor riderB = registerActor("RIDER", "Rider B", 17.3853, 78.4863, 1);

        // Two concurrent threads attempting to accept the same offer as riderA (and riderB trying with its own token -> 403/409)
        JsonNode order = createAndPrepareOrder(customer.token(), restaurant.actorId(), restaurant.token(), 250);
        String orderId = order.get("id").asText();
        String offerId = awaitAnyOfferForOrder(orderId);
        RiderOffer offer = offerRepository.findById(offerId).orElseThrow();
        TestActor owner = offer.getRiderId().equals(riderA.actorId()) ? riderA : riderB;
        TestActor other = offer.getRiderId().equals(riderA.actorId()) ? riderB : riderA;

        ExecutorService pool = Executors.newFixedThreadPool(3);
        CountDownLatch ready = new CountDownLatch(3);
        CountDownLatch go = new CountDownLatch(1);

        Callable<HttpStatusCode> ownerCall1 = () -> {
            ready.countDown();
            go.await();
            return rest.exchange("/api/riders/" + owner.actorId() + "/offers/" + offerId + "/accept",
                    HttpMethod.POST, new HttpEntity<>(authHeaders(owner.token())), JsonNode.class).getStatusCode();
        };
        Callable<HttpStatusCode> ownerCall2 = () -> {
            ready.countDown();
            go.await();
            return rest.exchange("/api/riders/" + owner.actorId() + "/offers/" + offerId + "/accept",
                    HttpMethod.POST, new HttpEntity<>(authHeaders(owner.token())), JsonNode.class).getStatusCode();
        };
        Callable<HttpStatusCode> otherRiderCall = () -> {
            ready.countDown();
            go.await();
            return rest.exchange("/api/riders/" + other.actorId() + "/offers/" + offerId + "/accept",
                    HttpMethod.POST, new HttpEntity<>(authHeaders(other.token())), JsonNode.class).getStatusCode();
        };

        Future<HttpStatusCode> f1 = pool.submit(ownerCall1);
        Future<HttpStatusCode> f2 = pool.submit(ownerCall2);
        Future<HttpStatusCode> f3 = pool.submit(otherRiderCall);
        ready.await(5, TimeUnit.SECONDS);
        go.countDown();

        List<HttpStatusCode> codes = List.of(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS), f3.get(10, TimeUnit.SECONDS));
        pool.shutdown();

        assertEquals(1, codes.stream().filter(c -> c == HttpStatus.OK).count());
        assertEquals(1, assignmentRepository.findByOrderIdOrderByAssignedAtAsc(orderId).size());
        assertEquals(HttpStatus.FORBIDDEN, codes.get(2));
    }

    @Test
    void highConcurrencyLoadTest300Orders100RidersZeroDoubleAssignmentsZeroCapacityViolations() throws Exception {
        // Provision 100 riders (capacity 2), 10 restaurants, 100 customers via evaluation hook
        ResponseEntity<JsonNode> actorsResp = rest.postForEntity("/api/eval/actors", Map.of(
                "riders", 100,
                "restaurants", 10,
                "customers", 100,
                "near", Map.of("lat", 17.385, "lng", 78.486),
                "rider_capacity", 2
        ), JsonNode.class);
        assertEquals(HttpStatus.CREATED, actorsResp.getStatusCode());
        JsonNode actors = actorsResp.getBody();

        List<JsonNode> riders = new ArrayList<>();
        actors.get("riders").forEach(riders::add);
        List<JsonNode> restaurants = new ArrayList<>();
        actors.get("restaurants").forEach(restaurants::add);
        List<JsonNode> customers = new ArrayList<>();
        actors.get("customers").forEach(customers::add);

        int totalOrders = 300;
        ExecutorService orderPool = Executors.newFixedThreadPool(16);
        List<Future<String>> orderFutures = new ArrayList<>();

        for (int i = 0; i < totalOrders; i++) {
            final int idx = i;
            orderFutures.add(orderPool.submit(() -> {
                JsonNode cust = customers.get(idx % customers.size());
                JsonNode r = restaurants.get(idx % restaurants.size());
                JsonNode created = createOrder(
                        cust.get("token").asText(),
                        r.get("id").asText(),
                        BigDecimal.valueOf(250),
                        "load-" + idx + "-" + UUID.randomUUID()
                );
                String oid = created.get("id").asText();
                ResponseEntity<JsonNode> paid = sendSignedPaymentWebhook(
                        "evt-load-" + oid, "payment.succeeded", oid, BigDecimal.valueOf(250));
                assertEquals(HttpStatus.OK, paid.getStatusCode());

                ResponseEntity<JsonNode> readyResp = rest.exchange(
                        "/api/orders/" + oid + "/status",
                        HttpMethod.POST,
                        new HttpEntity<>(Map.of("status", "READY"), authHeaders(r.get("token").asText())),
                        JsonNode.class
                );
                assertEquals(HttpStatus.OK, readyResp.getStatusCode());
                return oid;
            }));
        }

        // Concurrently run rider offer acceptors + lifecycle completion so capacity recycles realistically
        ExecutorService riderPool = Executors.newFixedThreadPool(24);
        CountDownLatch stopRiders = new CountDownLatch(1);
        AtomicInteger deliveredCount = new AtomicInteger(0);
        AtomicInteger capacityViolationCount = new AtomicInteger(0);

        List<Future<?>> riderWorkers = new ArrayList<>();
        for (int w = 0; w < 24; w++) {
            final int workerIdx = w;
            riderWorkers.add(riderPool.submit(() -> {
                while (stopRiders.getCount() > 0 && !Thread.currentThread().isInterrupted()) {
                    for (int rIdx = workerIdx; rIdx < riders.size(); rIdx += 24) {
                        if (stopRiders.getCount() == 0) break;
                        JsonNode rider = riders.get(rIdx);
                        String rid = rider.get("id").asText();
                        String rtok = rider.get("token").asText();
                        try {
                            ResponseEntity<JsonNode> offersResp = rest.exchange(
                                    "/api/riders/" + rid + "/offers",
                                    HttpMethod.GET,
                                    new HttpEntity<>(authHeaders(rtok)),
                                    JsonNode.class
                            );
                            if (offersResp.getStatusCode() == HttpStatus.OK) {
                                for (JsonNode off : offersResp.getBody().get("offers")) {
                                    String oid = off.get("order_id").asText();
                                    String offerId = off.get("offer_id").asText();
                                    ResponseEntity<JsonNode> acc = rest.exchange(
                                            "/api/riders/" + rid + "/offers/" + offerId + "/accept",
                                            HttpMethod.POST,
                                            new HttpEntity<>(authHeaders(rtok)),
                                            JsonNode.class
                                    );
                                    if (acc.getStatusCode() == HttpStatus.OK) {
                                        Rider dbRider = riderRepository.findById(rid).orElseThrow();
                                        if (dbRider.getActiveOrderCount() > dbRider.getMaxCapacity()) {
                                            capacityViolationCount.incrementAndGet();
                                        }
                                        rest.exchange("/api/orders/" + oid + "/status", HttpMethod.POST,
                                                new HttpEntity<>(Map.of("status", "PICKED_UP"), authHeaders(rtok)), JsonNode.class);
                                        ResponseEntity<JsonNode> del = rest.exchange("/api/orders/" + oid + "/status", HttpMethod.POST,
                                                new HttpEntity<>(Map.of("status", "DELIVERED"), authHeaders(rtok)), JsonNode.class);
                                        if (del.getStatusCode() == HttpStatus.OK) {
                                            deliveredCount.incrementAndGet();
                                        }
                                    }
                                }
                            }
                        } catch (Exception ignored) {
                        }
                    }
                    try {
                        Thread.sleep(25);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }));
        }

        for (Future<String> f : orderFutures) {
            f.get(30, TimeUnit.SECONDS);
        }
        orderPool.shutdown();

        long deadline = System.currentTimeMillis() + 45_000;
        while (deliveredCount.get() < totalOrders && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
        }

        stopRiders.countDown();
        riderPool.shutdownNow();
        riderPool.awaitTermination(5, TimeUnit.SECONDS);

        // Assert invariants across all 300 orders and 100 riders
        assertEquals(0, capacityViolationCount.get(), "Detected rider capacity violation");

        List<Order> allOrders = orderRepository.findAll();
        assertEquals(totalOrders, allOrders.size());

        Map<String, Long> assignmentsPerOrder = new HashMap<>();
        for (RiderAssignment a : assignmentRepository.findAll()) {
            assignmentsPerOrder.merge(a.getOrderId(), 1L, Long::sum);
        }
        for (Map.Entry<String, Long> entry : assignmentsPerOrder.entrySet()) {
            assertEquals(1L, entry.getValue(), "Double assignment detected for order " + entry.getKey());
        }

        for (Rider r : riderRepository.findAll()) {
            assertTrue(r.getActiveOrderCount() >= 0 && r.getActiveOrderCount() <= r.getMaxCapacity(),
                    "Rider " + r.getId() + " violated capacity bounds: " + r.getActiveOrderCount());
        }

        assertTrue(deliveredCount.get() >= 250,
                "Expected high dispatch throughput across 300 orders, delivered=" + deliveredCount.get());
    }

    @Test
    void twoConcurrentOrdersCompetingForSingleRiderCapacityAndCancellationReleasesCapacity() throws Exception {
        TestActor customer = registerActor("CUSTOMER", "Compete Cust", 17.39, 78.49, null);
        TestActor restaurant = registerActor("RESTAURANT", "Compete Rest", 17.385, 78.486, null);
        TestActor rider = registerActor("RIDER", "Compete Rider", 17.3855, 78.4865, 1);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<String>> orderIds = new ArrayList<>();

        for (int i = 0; i < 2; i++) {
            orderIds.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                JsonNode created = createAndPrepareOrder(customer.token(), restaurant.actorId(), restaurant.token(), 250);
                return created.get("id").asText();
            }));
        }
        ready.await(5, TimeUnit.SECONDS);
        go.countDown();
        String orderId1 = orderIds.get(0).get(10, TimeUnit.SECONDS);
        String orderId2 = orderIds.get(1).get(10, TimeUnit.SECONDS);
        pool.shutdown();

        List<String> offers = awaitOffersCountForRider(rider.actorId(), rider.token(), 2);
        assertEquals(2, offers.size());

        // Rider accepts the first offer -> activeOrderCount == 1
        ResponseEntity<JsonNode> firstAcc = rest.exchange(
                "/api/riders/" + rider.actorId() + "/offers/" + offers.get(0) + "/accept",
                HttpMethod.POST, new HttpEntity<>(authHeaders(rider.token())), JsonNode.class);
        assertEquals(HttpStatus.OK, firstAcc.getStatusCode());

        // Second offer cannot exceed capacity=1
        ResponseEntity<JsonNode> secondAcc = rest.exchange(
                "/api/riders/" + rider.actorId() + "/offers/" + offers.get(1) + "/accept",
                HttpMethod.POST, new HttpEntity<>(authHeaders(rider.token())), JsonNode.class);
        assertEquals(HttpStatus.CONFLICT, secondAcc.getStatusCode());
        assertEquals(1, riderRepository.findById(rider.actorId()).orElseThrow().getActiveOrderCount());

        // Cancelling the assigned READY order releases rider capacity back to 0
        String assignedOrderId = firstAcc.getBody().get("order_id").asText();
        ResponseEntity<JsonNode> cancelResp = rest.exchange(
                "/api/orders/" + assignedOrderId + "/status",
                HttpMethod.POST, new HttpEntity<>(Map.of("status", "CANCELLED"), authHeaders(customer.token())), JsonNode.class);
        assertEquals(HttpStatus.OK, cancelResp.getStatusCode());
        assertEquals("CANCELLED", cancelResp.getBody().get("status").asText());
        assertEquals(0, riderRepository.findById(rider.actorId()).orElseThrow().getActiveOrderCount());

        // Cannot cancel an already cancelled order or transition further
        ResponseEntity<JsonNode> illegalAfterCancel = rest.exchange(
                "/api/orders/" + assignedOrderId + "/status",
                HttpMethod.POST, new HttpEntity<>(Map.of("status", "PICKED_UP"), authHeaders(rider.token())), JsonNode.class);
        assertEquals(HttpStatus.CONFLICT, illegalAfterCancel.getStatusCode());
        assertNotNull(orderId1);
        assertNotNull(orderId2);
    }

    private JsonNode createAndPrepareOrder(String customerToken, String restaurantId, String restaurantToken, int amount) throws Exception {
        JsonNode order = createOrder(customerToken, restaurantId, BigDecimal.valueOf(amount), UUID.randomUUID().toString());
        String orderId = order.get("id").asText();
        ResponseEntity<JsonNode> paid = sendSignedPaymentWebhook(
                "evt-" + UUID.randomUUID(), "payment.succeeded", orderId, BigDecimal.valueOf(amount));
        assertEquals(HttpStatus.OK, paid.getStatusCode());

        ResponseEntity<JsonNode> ready = rest.exchange(
                "/api/orders/" + orderId + "/status",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("status", "READY"), authHeaders(restaurantToken)),
                JsonNode.class
        );
        assertEquals(HttpStatus.OK, ready.getStatusCode());
        return ready.getBody();
    }

    private String awaitOfferForRider(String riderId, String riderToken) throws InterruptedException {
        return awaitOffersCountForRider(riderId, riderToken, 1).get(0);
    }

    private List<String> awaitOffersCountForRider(String riderId, String riderToken, int count) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 6000;
        while (System.currentTimeMillis() < deadline) {
            ResponseEntity<JsonNode> resp = rest.exchange(
                    "/api/riders/" + riderId + "/offers",
                    HttpMethod.GET,
                    new HttpEntity<>(authHeaders(riderToken)),
                    JsonNode.class
            );
            if (resp.getStatusCode() == HttpStatus.OK && resp.getBody().get("offers").size() >= count) {
                List<String> ids = new ArrayList<>();
                for (JsonNode n : resp.getBody().get("offers")) {
                    ids.add(n.get("offer_id").asText());
                }
                return ids;
            }
            Thread.sleep(50);
        }
        fail("Timed out waiting for " + count + " offers for rider " + riderId);
        return List.of();
    }

    private String awaitAnyOfferForOrder(String orderId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 6000;
        while (System.currentTimeMillis() < deadline) {
            Optional<RiderOffer> pending = offerRepository.findPendingByOrderId(orderId);
            if (pending.isPresent()) {
                return pending.get().getId();
            }
            Thread.sleep(50);
        }
        fail("Timed out waiting for any offer for order " + orderId);
        return null;
    }
}
