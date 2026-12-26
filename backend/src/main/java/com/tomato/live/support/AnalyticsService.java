package com.tomato.live.support;

import com.tomato.live.offer.AssignmentStatus;
import com.tomato.live.offer.OfferStatus;
import com.tomato.live.offer.RiderAssignmentRepository;
import com.tomato.live.offer.RiderOfferRepository;
import com.tomato.live.order.Order;
import com.tomato.live.order.OrderRepository;
import com.tomato.live.order.OrderStatus;
import com.tomato.live.rider.Rider;
import com.tomato.live.rider.RiderRepository;
import com.tomato.live.rider.RiderStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class AnalyticsService {

    private final OrderRepository orderRepository;
    private final RiderRepository riderRepository;
    private final RiderOfferRepository offerRepository;
    private final RiderAssignmentRepository assignmentRepository;
    private final SupportToolsService supportTools;

    public AnalyticsService(
            OrderRepository orderRepository,
            RiderRepository riderRepository,
            RiderOfferRepository offerRepository,
            RiderAssignmentRepository assignmentRepository,
            SupportToolsService supportTools) {
        this.orderRepository = orderRepository;
        this.riderRepository = riderRepository;
        this.offerRepository = offerRepository;
        this.assignmentRepository = assignmentRepository;
        this.supportTools = supportTools;
    }

    @Transactional(readOnly = true)
    public SupportDtos.AdminAnalyticsResponse getOperationsAnalytics() {
        List<Order> allOrders = orderRepository.findAllByOrderByCreatedAtDesc();
        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (OrderStatus s : OrderStatus.values()) {
            statusCounts.put(s.name(), 0L);
        }

        Map<String, Long> delayCounts = new LinkedHashMap<>();
        for (DelayCategory cat : DelayCategory.values()) {
            delayCounts.put(cat.name(), 0L);
        }
        List<SupportDtos.DelayedOrderSummary> delayedOrders = new ArrayList<>();

        for (Order order : allOrders) {
            statusCounts.merge(order.getStatus().name(), 1L, Long::sum);
            if (order.getStatus() != OrderStatus.DELIVERED && order.getStatus() != OrderStatus.CANCELLED) {
                SupportDtos.DelayClassificationResult delay = supportTools.classifyDelay(order);
                if (delay.delayed()) {
                    delayCounts.merge(delay.category().name(), 1L, Long::sum);
                    delayedOrders.add(new SupportDtos.DelayedOrderSummary(
                            order.getId(),
                            order.getStatus().name(),
                            delay.category(),
                            delay.elapsedMinutes(),
                            delay.reason()
                    ));
                }
            }
        }

        List<Rider> riders = riderRepository.findAll();
        long online = riders.stream().filter(r -> r.getStatus() == RiderStatus.ONLINE).count();
        long offline = riders.size() - online;
        int totalCap = riders.stream().mapToInt(Rider::getMaxCapacity).sum();
        int usedCap = riders.stream().mapToInt(Rider::getActiveOrderCount).sum();

        long pendingOffers = offerRepository.findAll().stream()
                .filter(o -> o.getStatus() == OfferStatus.PENDING)
                .count();
        long activeAssignments = assignmentRepository.findAll().stream()
                .filter(a -> a.getStatus() == AssignmentStatus.ACTIVE)
                .count();

        return new SupportDtos.AdminAnalyticsResponse(
                allOrders.size(),
                statusCounts,
                riders.size(),
                online,
                offline,
                totalCap,
                usedCap,
                pendingOffers,
                activeAssignments,
                delayCounts,
                delayedOrders
        );
    }
}
