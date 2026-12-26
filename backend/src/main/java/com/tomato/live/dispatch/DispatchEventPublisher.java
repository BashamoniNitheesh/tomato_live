package com.tomato.live.dispatch;

import com.tomato.live.config.AppProperties;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

@Component
public class DispatchEventPublisher {

    public static final String RETRY_ZSET_KEY = "dispatch:retry";

    private final StringRedisTemplate redisTemplate;
    private final AppProperties properties;

    public DispatchEventPublisher(StringRedisTemplate redisTemplate, AppProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    public void enqueueOrder(String orderId, int attempt) {
        MapRecord<String, String, String> record = StreamRecords.newRecord()
                .in(properties.getDispatch().getStreamKey())
                .ofMap(Map.of(
                        "orderId", orderId,
                        "attempt", Integer.toString(attempt),
                        "enqueuedAt", Instant.now().toString()
                ));
        redisTemplate.opsForStream().add(record);
    }

    public void scheduleRetry(String orderId, int nextAttempt, long delayMs) {
        long dueAtMillis = Instant.now().toEpochMilli() + delayMs;
        redisTemplate.opsForZSet().add(RETRY_ZSET_KEY, orderId + ":" + nextAttempt, (double) dueAtMillis);
    }
}
