package com.tomato.live.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tomato.live.common.HmacUtils;
import com.tomato.live.common.IdValidator;
import com.tomato.live.config.AppProperties;
import com.tomato.live.exception.ApiException;
import com.tomato.live.order.*;
import com.tomato.live.tracking.TrackingPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class PaymentWebhookService {

    private static final Pattern SIGNATURE_PATTERN = Pattern.compile("t=(\\d+),\\s*v1=([0-9a-fA-F]{64})");

    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentWebhookEventRepository webhookEventRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final TrackingPublisher trackingPublisher;
    private final TransactionTemplate txTemplate;

    public PaymentWebhookService(
            AppProperties properties,
            ObjectMapper objectMapper,
            OrderRepository orderRepository,
            PaymentRepository paymentRepository,
            PaymentWebhookEventRepository webhookEventRepository,
            OrderStatusHistoryRepository historyRepository,
            TrackingPublisher trackingPublisher,
            PlatformTransactionManager txManager) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.historyRepository = historyRepository;
        this.trackingPublisher = trackingPublisher;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    public PaymentDtos.WebhookResponse processWebhook(byte[] rawBody, String signatureHeader) {
        String secret = properties.getPayment().getWebhookSecret();
        if (secret == null || secret.isBlank()) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Payment webhook secret is not configured");
        }
        if (rawBody == null || rawBody.length == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Empty webhook payload");
        }
        if (signatureHeader == null || signatureHeader.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Missing X-Signature header");
        }

        Matcher matcher = SIGNATURE_PATTERN.matcher(signatureHeader.trim());
        if (!matcher.matches()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid X-Signature format");
        }

        long timestampSeconds;
        try {
            timestampSeconds = Long.parseLong(matcher.group(1));
        } catch (NumberFormatException ex) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid signature timestamp");
        }
        String providedHmac = matcher.group(2);

        long nowSeconds = Instant.now().getEpochSecond();
        long tolerance = properties.getPayment().getWebhookToleranceSeconds();
        if (Math.abs(nowSeconds - timestampSeconds) > tolerance) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Webhook signature timestamp outside allowed tolerance");
        }

        String rawPayload = new String(rawBody, StandardCharsets.UTF_8);
        String signedContent = timestampSeconds + "." + rawPayload;
        String expectedHmac = HmacUtils.hmacSha256Hex(secret, signedContent);
        if (!HmacUtils.constantTimeEquals(expectedHmac, providedHmac)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid webhook signature");
        }

        PaymentDtos.WebhookEventPayload event;
        try {
            event = objectMapper.readValue(rawBody, PaymentDtos.WebhookEventPayload.class);
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Malformed webhook JSON body");
        }

        if (event.id() == null || event.id().isBlank() || event.type() == null || event.type().isBlank()
                || event.data() == null || event.data().orderId() == null || event.data().orderId().isBlank()
                || event.data().amount() == null || event.data().amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid webhook payload fields");
        }

        IdValidator.requireValidId(event.data().orderId(), "order_id");
        String payloadHash = HmacUtils.sha256Hex(rawBody);

        if (webhookEventRepository.existsByEventId(event.id())) {
            throw new ApiException(HttpStatus.CONFLICT, "Duplicate webhook event ID");
        }

        try {
            return txTemplate.execute(status -> {
                PaymentWebhookEvent record = new PaymentWebhookEvent(
                        event.id(),
                        event.type(),
                        event.data().orderId(),
                        event.data().amount(),
                        timestampSeconds,
                        "PROCESSING",
                        payloadHash
                );
                webhookEventRepository.saveAndFlush(record);

                Order order = orderRepository.lockById(event.data().orderId())
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));

                if (event.data().amount().compareTo(order.getTotal()) != 0) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "Payment amount does not match order total");
                }

                if ("payment.succeeded".equals(event.type())) {
                    if (order.getPaymentStatus() == PaymentStatus.SUCCEEDED || order.getStatus() != OrderStatus.PLACED) {
                        throw new ApiException(HttpStatus.CONFLICT, "Order payment already processed or order status is not PLACED");
                    }

                    Instant now = Instant.now();
                    order.setPaymentStatus(PaymentStatus.SUCCEEDED);
                    order.setStatus(OrderStatus.ACCEPTED);
                    order.setAcceptedAt(now);
                    orderRepository.saveAndFlush(order);

                    Payment payment = paymentRepository.findByOrderId(order.getId())
                            .orElseGet(() -> new Payment(order.getId(), event.data().amount(), PaymentStatus.SUCCEEDED, event.id(), now));
                    payment.setStatus(PaymentStatus.SUCCEEDED);
                    payment.setProviderEventId(event.id());
                    payment.setPaidAt(now);
                    paymentRepository.saveAndFlush(payment);

                    historyRepository.save(new OrderStatusHistory(
                            order.getId(),
                            OrderStatus.PLACED,
                            OrderStatus.ACCEPTED,
                            "PAYMENT_WEBHOOK",
                            "Verified payment event " + event.id()
                    ));

                    record.setStatus("PROCESSED");
                    webhookEventRepository.saveAndFlush(record);

                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            trackingPublisher.publish(order);
                        }
                    });
                } else if ("payment.failed".equals(event.type())) {
                    if (order.getPaymentStatus() == PaymentStatus.SUCCEEDED) {
                        throw new ApiException(HttpStatus.CONFLICT, "Order has already succeeded payment");
                    }
                    order.setPaymentStatus(PaymentStatus.FAILED);
                    orderRepository.saveAndFlush(order);

                    Payment payment = paymentRepository.findByOrderId(order.getId())
                            .orElseGet(() -> new Payment(order.getId(), event.data().amount(), PaymentStatus.FAILED, event.id(), null));
                    payment.setStatus(PaymentStatus.FAILED);
                    payment.setProviderEventId(event.id());
                    paymentRepository.saveAndFlush(payment);

                    record.setStatus("FAILED_PAYMENT");
                    webhookEventRepository.saveAndFlush(record);
                } else {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported payment webhook event type: " + event.type());
                }

                return new PaymentDtos.WebhookResponse(
                        event.id(),
                        order.getId(),
                        order.getStatus().name(),
                        order.getPaymentStatus().name()
                );
            });
        } catch (DataIntegrityViolationException duplicate) {
            throw new ApiException(HttpStatus.CONFLICT, "Duplicate webhook event ID");
        }
    }
}
