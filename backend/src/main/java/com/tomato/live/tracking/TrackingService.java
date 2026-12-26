package com.tomato.live.tracking;

import com.tomato.live.auth.Role;
import com.tomato.live.common.IdValidator;
import com.tomato.live.exception.ApiException;
import com.tomato.live.order.Order;
import com.tomato.live.order.OrderRepository;
import com.tomato.live.security.AuthenticatedPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class TrackingService {

    private final OrderRepository orderRepository;
    private final TrackingPublisher trackingPublisher;
    private final TrackingSseRegistry sseRegistry;

    public TrackingService(
            OrderRepository orderRepository,
            TrackingPublisher trackingPublisher,
            TrackingSseRegistry sseRegistry) {
        this.orderRepository = orderRepository;
        this.trackingPublisher = trackingPublisher;
        this.sseRegistry = sseRegistry;
    }

    @Transactional(readOnly = true)
    public SseEmitter subscribe(String orderId, AuthenticatedPrincipal principal) {
        IdValidator.requireValidId(orderId, "order id");
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));

        boolean authorized = switch (principal.role()) {
            case ADMIN -> true;
            case CUSTOMER -> order.getCustomerId().equals(principal.actorId());
            case RESTAURANT -> order.getRestaurantId().equals(principal.actorId());
            case RIDER -> order.getRiderId() != null && order.getRiderId().equals(principal.actorId());
        };
        if (!authorized) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Not authorized to track this order");
        }

        TrackingPayload snapshot = trackingPublisher.buildSnapshot(order);
        return sseRegistry.add(orderId, snapshot);
    }
}
