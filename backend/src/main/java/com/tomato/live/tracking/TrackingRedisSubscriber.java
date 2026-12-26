package com.tomato.live.tracking;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

@Component
public class TrackingRedisSubscriber implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(TrackingRedisSubscriber.class);

    private final TrackingSseRegistry registry;
    private final ObjectMapper objectMapper;

    public TrackingRedisSubscriber(TrackingSseRegistry registry, ObjectMapper objectMapper) {
        this.registry = registry;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            TrackingPayload payload = objectMapper.readValue(message.getBody(), TrackingPayload.class);
            registry.dispatch(payload);
        } catch (Exception ex) {
            log.warn("Failed to decode tracking event from Redis Pub/Sub: {}", ex.getMessage());
        }
    }
}
