package com.tomato.live.order;

import com.tomato.live.security.AuthenticatedPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Orders", description = "Order placement, status lifecycle, and lookup")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @Operation(summary = "Create an idempotent order (requires Idempotency-Key header)")
    public ResponseEntity<OrderDtos.OrderView> createOrder(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody OrderDtos.CreateOrderRequest request,
            @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        OrderService.CreateOrderResult result = orderService.createOrder(request, idempotencyKey, principal);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.order());
    }

    @GetMapping
    @Operation(summary = "List orders scoped to the authenticated actor")
    public List<OrderDtos.OrderView> listOrders(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return orderService.listOrders(principal);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get order details")
    public OrderDtos.OrderView getOrder(
            @PathVariable String id,
            @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return orderService.getOrder(id, principal);
    }

    @PostMapping("/{id}/status")
    @Operation(summary = "Transition order status according to role and state machine rules")
    public OrderDtos.OrderView updateStatus(
            @PathVariable String id,
            @Valid @RequestBody OrderDtos.UpdateOrderStatusRequest request,
            @AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return orderService.updateStatus(id, request, principal);
    }
}
