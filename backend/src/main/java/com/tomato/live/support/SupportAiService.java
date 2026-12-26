package com.tomato.live.support;

import com.tomato.live.auth.Role;
import com.tomato.live.common.IdValidator;
import com.tomato.live.exception.ApiException;
import com.tomato.live.order.Order;
import com.tomato.live.security.AuthenticatedPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class SupportAiService {

    private final SupportToolsService tools;

    public SupportAiService(SupportToolsService tools) {
        this.tools = tools;
    }

    public SupportDtos.SupportAskResponse ask(SupportDtos.SupportAskRequest req, AuthenticatedPrincipal principal) {
        List<String> toolsInvoked = new ArrayList<>();
        toolsInvoked.add("getOrderDetails");

        if (req.orderId() == null || req.orderId().isBlank()) {
            return new SupportDtos.SupportAskResponse(
                    null,
                    false,
                    null,
                    null,
                    DelayCategory.UNKNOWN,
                    false,
                    null,
                    null,
                    List.of(),
                    toolsInvoked,
                    "Please provide a valid orderId so I can check your real-time Tomato Live order records."
            );
        }

        IdValidator.requireValidId(req.orderId(), "orderId");
        Optional<SupportToolsService.OrderDetailsSnapshot> detailsOpt = tools.getOrderDetails(req.orderId());
        if (detailsOpt.isEmpty()) {
            return new SupportDtos.SupportAskResponse(
                    req.orderId(),
                    false,
                    null,
                    null,
                    DelayCategory.UNKNOWN,
                    false,
                    null,
                    null,
                    List.of(),
                    toolsInvoked,
                    "Order " + req.orderId() + " could not be found in Tomato Live records."
            );
        }

        SupportToolsService.OrderDetailsSnapshot snapshot = detailsOpt.get();
        Order order = snapshot.order();
        ensureOrderAccess(order, principal);

        toolsInvoked.add("getOrderTimeline");
        List<SupportDtos.TimelineEvent> timeline = tools.getOrderTimeline(order.getId());

        toolsInvoked.add("getRiderLocation");
        SupportDtos.RiderLocationToolResult riderLoc = tools.getRiderLocation(order.getRiderId());

        toolsInvoked.add("classifyDelay");
        SupportDtos.DelayClassificationResult delay = tools.classifyDelay(order);

        Integer eta = snapshot.tracking().etaMinutes();
        String answer = composeGroundedAnswer(req.question(), snapshot, riderLoc, timeline, delay, eta);

        return new SupportDtos.SupportAskResponse(
                order.getId(),
                true,
                order.getStatus().name(),
                order.getTotal(),
                delay.category(),
                delay.delayed(),
                eta,
                riderLoc,
                timeline,
                toolsInvoked,
                answer
        );
    }

    private void ensureOrderAccess(Order order, AuthenticatedPrincipal principal) {
        if (principal.isAdmin()) {
            return;
        }
        boolean allowed = switch (principal.role()) {
            case CUSTOMER -> order.getCustomerId().equals(principal.actorId());
            case RESTAURANT -> order.getRestaurantId().equals(principal.actorId());
            case RIDER -> order.getRiderId() != null && order.getRiderId().equals(principal.actorId());
            case ADMIN -> true;
        };
        if (!allowed) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Not authorized to inspect support details for this order");
        }
    }

    private String composeGroundedAnswer(
            String question,
            SupportToolsService.OrderDetailsSnapshot snapshot,
            SupportDtos.RiderLocationToolResult riderLoc,
            List<SupportDtos.TimelineEvent> timeline,
            SupportDtos.DelayClassificationResult delay,
            Integer eta) {

        Order order = snapshot.order();
        String q = question.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();

        sb.append("Order ").append(order.getId())
                .append(" is currently ").append(order.getStatus().name())
                .append(" (payment: ").append(order.getPaymentStatus().name()).append("). ");

        if (q.contains("where") || q.contains("location") || q.contains("rider")) {
            if (order.getRiderId() == null) {
                sb.append("No rider is assigned yet, so rider location is currently unavailable. ");
            } else if (!riderLoc.available()) {
                sb.append("Rider ").append(order.getRiderId())
                        .append(" is assigned, but live GPS coordinates are currently unavailable. ");
            } else {
                sb.append("Assigned rider ").append(order.getRiderId())
                        .append(" was last seen at (")
                        .append(String.format(Locale.US, "%.5f", riderLoc.lat()))
                        .append(", ")
                        .append(String.format(Locale.US, "%.5f", riderLoc.lng()))
                        .append(") at ").append(riderLoc.updatedAt()).append(". ");
            }
        }

        if (q.contains("long") || q.contains("eta") || q.contains("time") || q.contains("when")) {
            if (eta != null) {
                sb.append("Estimated delivery time is ").append(eta).append(" minutes. ");
            } else {
                sb.append("Estimated delivery time is currently unavailable because live rider location is not available. ");
            }
        }

        if (q.contains("late") || q.contains("delay") || q.contains("why") || delay.delayed()) {
            sb.append("Delay assessment: ").append(delay.category().name())
                    .append(" — ").append(delay.reason()).append(". ");
        } else if (eta != null && !q.contains("long") && !q.contains("eta") && !q.contains("time")) {
            sb.append("Current ETA is ").append(eta).append(" minutes. ");
        }

        if (!timeline.isEmpty()) {
            SupportDtos.TimelineEvent latest = timeline.get(timeline.size() - 1);
            sb.append("Latest recorded event: ").append(latest.toStatus())
                    .append(" at ").append(latest.timestamp()).append(".");
        }

        return sb.toString().trim();
    }
}
