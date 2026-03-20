package com.orderflow.heatmap.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents a detected order event inferred from order book changes.
 *
 * Since Kite Connect (like most retail APIs) does not expose individual
 * order IDs, we infer order events by diffing consecutive snapshots.
 *
 * Algorithm basis: Order Book Reconstruction (Cao, Chen & Griffin, 2004)
 */
public class OrderEvent {

    public enum Side { BID, ASK }

    public enum Type {
        /** New order appeared at a price level */
        PLACE,
        /** Order quantity decreased without a matching trade → cancellation */
        CANCEL,
        /** Order quantity decreased due to a trade */
        EXECUTE,
        /** Order quantity at a price was partially cancelled */
        PARTIAL_CANCEL,
        /** Iceberg order detected - hidden reserve quantity */
        ICEBERG_SLICE,
        /** Large parent order broken into smaller child orders */
        BREAKDOWN_CHILD
    }

    /** Internal ID for tracking this event */
    private String eventId = UUID.randomUUID().toString().substring(0, 8);

    /** Instrument token */
    private long token;

    /** Price at which this event occurred */
    private double price;

    /** Quantity involved in this event */
    private long quantity;

    /** Bid or ask side */
    private Side side;

    /** Event type */
    private Type type;

    /** Depth level (0-4) where this occurred */
    private int level;

    /** Timestamp */
    private Instant timestamp;

    /** Confidence score [0,1] - how confident are we this is a real signal */
    private double confidence;

    /** For breakdown orders: estimated parent order total size */
    private long estimatedParentSize;

    /** For iceberg: estimated total hidden size */
    private long estimatedHiddenSize;

    /** For spoofing detection: if cancelled within threshold time */
    private boolean suspectedSpoof;

    /** Reference to related event (e.g., CANCEL references original PLACE) */
    private String relatedEventId;

    /** Time elapsed since the related PLACE event (ms) - for cancellations */
    private Long millisSincePlaced;

    // Getters and setters
    public String getEventId() {
        return eventId;
    }

    public void setEventId(String eventId) {
        this.eventId = eventId;
    }

    public long getToken() {
        return token;
    }

    public void setToken(long token) {
        this.token = token;
    }

    public double getPrice() {
        return price;
    }

    public void setPrice(double price) {
        this.price = price;
    }

    public long getQuantity() {
        return quantity;
    }

    public void setQuantity(long quantity) {
        this.quantity = quantity;
    }

    public Side getSide() {
        return side;
    }

    public void setSide(Side side) {
        this.side = side;
    }

    public Type getType() {
        return type;
    }

    public void setType(Type type) {
        this.type = type;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public double getConfidence() {
        return confidence;
    }

    public void setConfidence(double confidence) {
        this.confidence = confidence;
    }

    public long getEstimatedParentSize() {
        return estimatedParentSize;
    }

    public void setEstimatedParentSize(long estimatedParentSize) {
        this.estimatedParentSize = estimatedParentSize;
    }

    public long getEstimatedHiddenSize() {
        return estimatedHiddenSize;
    }

    public void setEstimatedHiddenSize(long estimatedHiddenSize) {
        this.estimatedHiddenSize = estimatedHiddenSize;
    }

    public boolean isSuspectedSpoof() {
        return suspectedSpoof;
    }

    public void setSuspectedSpoof(boolean suspectedSpoof) {
        this.suspectedSpoof = suspectedSpoof;
    }

    public String getRelatedEventId() {
        return relatedEventId;
    }

    public void setRelatedEventId(String relatedEventId) {
        this.relatedEventId = relatedEventId;
    }

    public Long getMillisSincePlaced() {
        return millisSincePlaced;
    }

    public void setMillisSincePlaced(Long millisSincePlaced) {
        this.millisSincePlaced = millisSincePlaced;
    }

    // ── Convenience ──────────────────────────────────────────────────

    public boolean isCancellation() {
        return type == Type.CANCEL || type == Type.PARTIAL_CANCEL;
    }

    public boolean isLargeOrder() {
        return estimatedParentSize > 0 || type == Type.BREAKDOWN_CHILD;
    }

    /** True if this cancellation happened fast enough to be suspected spoofing */
    public boolean isFastCancellation(long thresholdMs) {
        return isCancellation() && millisSincePlaced != null && millisSincePlaced < thresholdMs;
    }

    // Builder
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String eventId = UUID.randomUUID().toString().substring(0, 8);
        private long token;
        private double price;
        private long quantity;
        private Side side;
        private Type type;
        private int level;
        private Instant timestamp;
        private double confidence;
        private long estimatedParentSize;
        private long estimatedHiddenSize;
        private boolean suspectedSpoof;
        private String relatedEventId;
        private Long millisSincePlaced;

        public Builder eventId(String eventId) {
            this.eventId = eventId;
            return this;
        }

        public Builder token(long token) {
            this.token = token;
            return this;
        }

        public Builder price(double price) {
            this.price = price;
            return this;
        }

        public Builder quantity(long quantity) {
            this.quantity = quantity;
            return this;
        }

        public Builder side(Side side) {
            this.side = side;
            return this;
        }

        public Builder type(Type type) {
            this.type = type;
            return this;
        }

        public Builder level(int level) {
            this.level = level;
            return this;
        }

        public Builder timestamp(Instant timestamp) {
            this.timestamp = timestamp;
            return this;
        }

        public Builder confidence(double confidence) {
            this.confidence = confidence;
            return this;
        }

        public Builder estimatedParentSize(long estimatedParentSize) {
            this.estimatedParentSize = estimatedParentSize;
            return this;
        }

        public Builder estimatedHiddenSize(long estimatedHiddenSize) {
            this.estimatedHiddenSize = estimatedHiddenSize;
            return this;
        }

        public Builder suspectedSpoof(boolean suspectedSpoof) {
            this.suspectedSpoof = suspectedSpoof;
            return this;
        }

        public Builder relatedEventId(String relatedEventId) {
            this.relatedEventId = relatedEventId;
            return this;
        }

        public Builder millisSincePlaced(Long millisSincePlaced) {
            this.millisSincePlaced = millisSincePlaced;
            return this;
        }

        public OrderEvent build() {
            OrderEvent event = new OrderEvent();
            event.eventId = this.eventId;
            event.token = this.token;
            event.price = this.price;
            event.quantity = this.quantity;
            event.side = this.side;
            event.type = this.type;
            event.level = this.level;
            event.timestamp = this.timestamp;
            event.confidence = this.confidence;
            event.estimatedParentSize = this.estimatedParentSize;
            event.estimatedHiddenSize = this.estimatedHiddenSize;
            event.suspectedSpoof = this.suspectedSpoof;
            event.relatedEventId = this.relatedEventId;
            event.millisSincePlaced = this.millisSincePlaced;
            return event;
        }
    }
}
