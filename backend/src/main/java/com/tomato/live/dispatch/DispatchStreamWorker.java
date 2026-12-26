package com.tomato.live.dispatch;

import com.tomato.live.config.AppProperties;
import io.lettuce.core.RedisBusyException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class DispatchStreamWorker {

    private static final Logger log = LoggerFactory.getLogger(DispatchStreamWorker.class);

    private final StringRedisTemplate redisTemplate;
    private final DispatchService dispatchService;
    private final DispatchEventPublisher eventPublisher;
    private final AppProperties properties;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private ExecutorService executor;

    public DispatchStreamWorker(
            StringRedisTemplate redisTemplate,
            DispatchService dispatchService,
            DispatchEventPublisher eventPublisher,
            AppProperties properties) {
        this.redisTemplate = redisTemplate;
        this.dispatchService = dispatchService;
        this.eventPublisher = eventPublisher;
        this.properties = properties;
    }

    @PostConstruct
    public void start() {
        ensureConsumerGroupExists();
        int concurrency = Math.max(1, properties.getDispatch().getWorkerConcurrency());
        running.set(true);
        executor = Executors.newFixedThreadPool(concurrency, r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        });
        for (int i = 0; i < concurrency; i++) {
            final String consumerName = "dispatch-worker-" + (i + 1);
            executor.submit(() -> consumeLoop(consumerName));
        }
        log.info("Started {} Redis Stream dispatch workers on stream={} group={}",
                concurrency, properties.getDispatch().getStreamKey(), properties.getDispatch().getConsumerGroup());
    }

    @PreDestroy
    public void stop() {
        running.set(false);
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    public void ensureConsumerGroupExists() {
        String streamKey = properties.getDispatch().getStreamKey();
        String group = properties.getDispatch().getConsumerGroup();
        try {
            redisTemplate.opsForStream().createGroup(streamKey, ReadOffset.from("0-0"), group);
        } catch (RedisSystemException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RedisBusyException || (ex.getMessage() != null && ex.getMessage().contains("BUSYGROUP"))) {
                return;
            }
            if (cause != null && cause.getMessage() != null && cause.getMessage().contains("BUSYGROUP")) {
                return;
            }
            log.warn("Could not initialize consumer group {}: {}", group, ex.getMessage());
        } catch (Exception ex) {
            if (ex.getMessage() == null || !ex.getMessage().contains("BUSYGROUP")) {
                log.warn("Redis stream initialization warning: {}", ex.getMessage());
            }
        }
    }

    private void consumeLoop(String consumerName) {
        String streamKey = properties.getDispatch().getStreamKey();
        String group = properties.getDispatch().getConsumerGroup();
        StreamOperations<String, String, String> ops = redisTemplate.opsForStream();

        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                List<MapRecord<String, String, String>> records = ops.read(
                        Consumer.from(group, consumerName),
                        StreamReadOptions.empty().count(10).block(Duration.ofMillis(500)),
                        StreamOffset.create(streamKey, ReadOffset.lastConsumed())
                );
                if (records == null || records.isEmpty()) {
                    continue;
                }
                for (MapRecord<String, String, String> record : records) {
                    processRecord(record, ops, streamKey, group);
                }
            } catch (Exception ex) {
                if (!running.get()) {
                    break;
                }
                if (ex.getMessage() != null && ex.getMessage().contains("NOGROUP")) {
                    ensureConsumerGroupExists();
                } else {
                    log.debug("Dispatch stream consumer {} error: {}", consumerName, ex.getMessage());
                }
                try {
                    Thread.sleep(300);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    private void processRecord(
            MapRecord<String, String, String> record,
            StreamOperations<String, String, String> ops,
            String streamKey,
            String group) {
        Map<String, String> value = record.getValue();
        String orderId = value.get("orderId");
        int attempt = 1;
        try {
            attempt = Integer.parseInt(value.getOrDefault("attempt", "1"));
        } catch (NumberFormatException ignored) {}

        try {
            if (orderId != null && !orderId.isBlank()) {
                DispatchService.DispatchOutcome outcome = dispatchService.dispatchOrder(orderId);
                if (outcome == DispatchService.DispatchOutcome.RETRY) {
                    long delay = Math.min(10_000L, properties.getDispatch().getRetryDelayMs() * Math.min(5, attempt));
                    eventPublisher.scheduleRetry(orderId, attempt + 1, delay);
                }
            }
            ops.acknowledge(streamKey, group, record.getId());
        } catch (Exception ex) {
            log.warn("Error dispatching order {} from stream {}: {}", orderId, record.getId(), ex.getMessage());
            if (orderId != null && !orderId.isBlank()) {
                eventPublisher.scheduleRetry(orderId, attempt + 1, properties.getDispatch().getRetryDelayMs());
            }
            ops.acknowledge(streamKey, group, record.getId());
        }
    }

    @Scheduled(fixedDelay = 1000)
    public void drainRetries() {
        long nowMillis = Instant.now().toEpochMilli();
        Set<String> due = redisTemplate.opsForZSet().rangeByScore(
                DispatchEventPublisher.RETRY_ZSET_KEY, 0, (double) nowMillis, 0, 100);
        if (due == null || due.isEmpty()) {
            return;
        }
        for (String entry : due) {
            Long removed = redisTemplate.opsForZSet().remove(DispatchEventPublisher.RETRY_ZSET_KEY, entry);
            if (removed != null && removed > 0) {
                int idx = entry.lastIndexOf(':');
                if (idx > 0) {
                    String orderId = entry.substring(0, idx);
                    int attempt = 1;
                    try {
                        attempt = Integer.parseInt(entry.substring(idx + 1));
                    } catch (NumberFormatException ignored) {}
                    eventPublisher.enqueueOrder(orderId, attempt);
                }
            }
        }
    }

    @Scheduled(fixedDelay = 15000)
    public void recoverPendingMessages() {
        String streamKey = properties.getDispatch().getStreamKey();
        String group = properties.getDispatch().getConsumerGroup();
        try {
            PendingMessages pending = redisTemplate.opsForStream()
                    .pending(streamKey, group, Range.unbounded(), 50);
            if (pending == null || pending.isEmpty()) {
                return;
            }
            for (PendingMessage pm : pending) {
                if (pm.getElapsedTimeSinceLastDelivery().toSeconds() >= 15) {
                    redisTemplate.opsForStream().claim(streamKey, group, "recovery-worker", Duration.ofSeconds(15), pm.getId());
                }
            }
        } catch (Exception ignored) {
        }
    }
}
