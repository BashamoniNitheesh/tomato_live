package com.tomato.live.dispatch;

import com.tomato.live.offer.OfferStatus;
import com.tomato.live.offer.RiderOffer;
import com.tomato.live.offer.RiderOfferRepository;
import com.tomato.live.order.Order;
import com.tomato.live.order.OrderRepository;
import com.tomato.live.order.OrderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

@Component
public class OfferTimeoutWorker {

    private static final Logger log = LoggerFactory.getLogger(OfferTimeoutWorker.class);

    private final RiderOfferRepository riderOfferRepository;
    private final OrderRepository orderRepository;
    private final DispatchEventPublisher dispatchEventPublisher;
    private final TransactionTemplate transactionTemplate;

    public OfferTimeoutWorker(
            RiderOfferRepository riderOfferRepository,
            OrderRepository orderRepository,
            DispatchEventPublisher dispatchEventPublisher,
            PlatformTransactionManager txManager) {
        this.riderOfferRepository = riderOfferRepository;
        this.orderRepository = orderRepository;
        this.dispatchEventPublisher = dispatchEventPublisher;
        this.transactionTemplate = new TransactionTemplate(txManager);
    }

    @Scheduled(fixedDelay = 1000)
    public void expireTimedOutOffers() {
        Instant now = Instant.now();
        List<String> expiredIds = riderOfferRepository.findExpiredOfferIds(now);
        for (String offerId : expiredIds) {
            try {
                expireSingleOffer(offerId, now);
            } catch (Exception ex) {
                log.warn("Failed to expire offer {}: {}", offerId, ex.getMessage());
            }
        }
    }

    public void expireSingleOffer(String offerId, Instant now) {
        RiderOffer preview = riderOfferRepository.findById(offerId).orElse(null);
        if (preview == null || preview.getStatus() != OfferStatus.PENDING || preview.getExpiresAt().isAfter(now)) {
            return;
        }
        String orderId = preview.getOrderId();

        transactionTemplate.executeWithoutResult(status -> {
            Order order = orderRepository.lockById(orderId).orElse(null);
            RiderOffer offer = riderOfferRepository.lockById(offerId).orElse(null);
            if (offer == null || offer.getStatus() != OfferStatus.PENDING || offer.getExpiresAt().isAfter(now)) {
                return;
            }
            offer.closeWithStatus(OfferStatus.EXPIRED, now);
            riderOfferRepository.saveAndFlush(offer);

            if (order != null && order.getStatus() == OrderStatus.READY && order.getRiderId() == null) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        dispatchEventPublisher.enqueueOrder(orderId, 1);
                    }
                });
            }
        });
    }
}
