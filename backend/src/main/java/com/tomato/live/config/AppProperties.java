package com.tomato.live.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private final Cors cors = new Cors();
    private final Security security = new Security();
    private final Payment payment = new Payment();
    private final Dispatch dispatch = new Dispatch();
    private final Rider rider = new Rider();
    private final Tracking tracking = new Tracking();
    private final Support support = new Support();
    private final Eval eval = new Eval();

    public Cors getCors() { return cors; }
    public Security getSecurity() { return security; }
    public Payment getPayment() { return payment; }
    public Dispatch getDispatch() { return dispatch; }
    public Rider getRider() { return rider; }
    public Tracking getTracking() { return tracking; }
    public Support getSupport() { return support; }
    public Eval getEval() { return eval; }

    public static class Cors {
        private List<String> allowedOrigins = List.of("http://localhost:5173", "http://localhost:3000");
        public List<String> getAllowedOrigins() { return allowedOrigins; }
        public void setAllowedOrigins(List<String> allowedOrigins) { this.allowedOrigins = allowedOrigins; }
    }

    public static class Security {
        private String jwtSecret = "";
        private long jwtExpirationSeconds = 86400;
        public String getJwtSecret() { return jwtSecret; }
        public void setJwtSecret(String jwtSecret) { this.jwtSecret = jwtSecret; }
        public long getJwtExpirationSeconds() { return jwtExpirationSeconds; }
        public void setJwtExpirationSeconds(long jwtExpirationSeconds) { this.jwtExpirationSeconds = jwtExpirationSeconds; }
    }

    public static class Payment {
        private String webhookSecret = "";
        private long webhookToleranceSeconds = 300;
        public String getWebhookSecret() { return webhookSecret; }
        public void setWebhookSecret(String webhookSecret) { this.webhookSecret = webhookSecret; }
        public long getWebhookToleranceSeconds() { return webhookToleranceSeconds; }
        public void setWebhookToleranceSeconds(long webhookToleranceSeconds) { this.webhookToleranceSeconds = webhookToleranceSeconds; }
    }

    public static class Dispatch {
        private double radiusKm = 10.0;
        private long offerTimeoutSeconds = 30;
        private int workerConcurrency = 4;
        private long retryDelayMs = 2000;
        private int maxCandidates = 50;
        private String streamKey = "dispatch:orders";
        private String consumerGroup = "dispatch-workers";
        public double getRadiusKm() { return radiusKm; }
        public void setRadiusKm(double radiusKm) { this.radiusKm = radiusKm; }
        public long getOfferTimeoutSeconds() { return offerTimeoutSeconds; }
        public void setOfferTimeoutSeconds(long offerTimeoutSeconds) { this.offerTimeoutSeconds = offerTimeoutSeconds; }
        public int getWorkerConcurrency() { return workerConcurrency; }
        public void setWorkerConcurrency(int workerConcurrency) { this.workerConcurrency = workerConcurrency; }
        public long getRetryDelayMs() { return retryDelayMs; }
        public void setRetryDelayMs(long retryDelayMs) { this.retryDelayMs = retryDelayMs; }
        public int getMaxCandidates() { return maxCandidates; }
        public void setMaxCandidates(int maxCandidates) { this.maxCandidates = maxCandidates; }
        public String getStreamKey() { return streamKey; }
        public void setStreamKey(String streamKey) { this.streamKey = streamKey; }
        public String getConsumerGroup() { return consumerGroup; }
        public void setConsumerGroup(String consumerGroup) { this.consumerGroup = consumerGroup; }
    }

    public static class Rider {
        private long offlineSeconds = 60;
        private long dbSyncIntervalSeconds = 15;
        public long getOfflineSeconds() { return offlineSeconds; }
        public void setOfflineSeconds(long offlineSeconds) { this.offlineSeconds = offlineSeconds; }
        public long getDbSyncIntervalSeconds() { return dbSyncIntervalSeconds; }
        public void setDbSyncIntervalSeconds(long dbSyncIntervalSeconds) { this.dbSyncIntervalSeconds = dbSyncIntervalSeconds; }
    }

    public static class Tracking {
        private double averageSpeedKmh = 25.0;
        private int pickupBufferMinutes = 3;
        private int dropoffBufferMinutes = 1;
        private String pubsubChannel = "tracking:orders";
        public double getAverageSpeedKmh() { return averageSpeedKmh; }
        public void setAverageSpeedKmh(double averageSpeedKmh) { this.averageSpeedKmh = averageSpeedKmh; }
        public int getPickupBufferMinutes() { return pickupBufferMinutes; }
        public void setPickupBufferMinutes(int pickupBufferMinutes) { this.pickupBufferMinutes = pickupBufferMinutes; }
        public int getDropoffBufferMinutes() { return dropoffBufferMinutes; }
        public void setDropoffBufferMinutes(int dropoffBufferMinutes) { this.dropoffBufferMinutes = dropoffBufferMinutes; }
        public String getPubsubChannel() { return pubsubChannel; }
        public void setPubsubChannel(String pubsubChannel) { this.pubsubChannel = pubsubChannel; }
    }

    public static class Support {
        private long paymentDelayMinutes = 5;
        private long prepDelayMinutes = 15;
        private long assignmentDelayMinutes = 5;
        private long movementStaleSeconds = 60;
        public long getPaymentDelayMinutes() { return paymentDelayMinutes; }
        public void setPaymentDelayMinutes(long paymentDelayMinutes) { this.paymentDelayMinutes = paymentDelayMinutes; }
        public long getPrepDelayMinutes() { return prepDelayMinutes; }
        public void setPrepDelayMinutes(long prepDelayMinutes) { this.prepDelayMinutes = prepDelayMinutes; }
        public long getAssignmentDelayMinutes() { return assignmentDelayMinutes; }
        public void setAssignmentDelayMinutes(long assignmentDelayMinutes) { this.assignmentDelayMinutes = assignmentDelayMinutes; }
        public long getMovementStaleSeconds() { return movementStaleSeconds; }
        public void setMovementStaleSeconds(long movementStaleSeconds) { this.movementStaleSeconds = movementStaleSeconds; }
    }

    public static class Eval {
        private boolean actorsEnabled = false;
        public boolean isActorsEnabled() { return actorsEnabled; }
        public void setActorsEnabled(boolean actorsEnabled) { this.actorsEnabled = actorsEnabled; }
    }
}
