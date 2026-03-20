package com.orderflow.heatmap.model;

import java.time.Instant;

/**
 * A detected market signal - large order, iceberg, cancellation cluster, etc.
 * Displayed as overlay annotations on the heatmap.
 */
public class MarketSignal {

    public enum SignalType {
        LARGE_BID_ORDER,
        LARGE_ASK_ORDER,
        ICEBERG_BID,
        ICEBERG_ASK,
        LARGE_CANCEL_BID,
        LARGE_CANCEL_ASK,
        SPOOFING_SUSPECTED,
        /** Parent order being broken down (TWAP/VWAP execution) */
        ORDER_BREAKDOWN_BID,
        ORDER_BREAKDOWN_ASK,
        /** OFI divergence - price may be about to move */
        OFI_DIVERGENCE,
        /** VPIN spike - high probability of informed trading */
        VPIN_ALERT,
        /** Strong support/resistance level forming */
        LIQUIDITY_WALL
    }

    private SignalType signalType;
    private long token;
    private String symbol;
    private double price;
    private long quantity;
    private double confidence;
    private Instant timestamp;
    private String description;

    /** For breakdown orders: number of child slices detected */
    private int breakdownSlices;
    /** For breakdown orders: total accumulated volume */
    private long breakdownTotalVolume;

    /** For iceberg: confirmed hidden quantity */
    private long icebergHiddenVolume;
    /** For iceberg: number of replenishments seen */
    private int icebergReplenishments;

    /** For cancellations: how long the order was live (ms) */
    private Long orderLiveDurationMs;

    /** OFI value at time of signal */
    private double ofiAtSignal;

    /** VPIN value at time of signal */
    private double vpinAtSignal;

    // No-args constructor
    public MarketSignal() {
    }

    // Getters and setters

    public SignalType getSignalType() {
        return signalType;
    }

    public void setSignalType(SignalType signalType) {
        this.signalType = signalType;
    }

    public long getToken() {
        return token;
    }

    public void setToken(long token) {
        this.token = token;
    }

    public String getSymbol() {
        return symbol;
    }

    public void setSymbol(String symbol) {
        this.symbol = symbol;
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

    public double getConfidence() {
        return confidence;
    }

    public void setConfidence(double confidence) {
        this.confidence = confidence;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public int getBreakdownSlices() {
        return breakdownSlices;
    }

    public void setBreakdownSlices(int breakdownSlices) {
        this.breakdownSlices = breakdownSlices;
    }

    public long getBreakdownTotalVolume() {
        return breakdownTotalVolume;
    }

    public void setBreakdownTotalVolume(long breakdownTotalVolume) {
        this.breakdownTotalVolume = breakdownTotalVolume;
    }

    public long getIcebergHiddenVolume() {
        return icebergHiddenVolume;
    }

    public void setIcebergHiddenVolume(long icebergHiddenVolume) {
        this.icebergHiddenVolume = icebergHiddenVolume;
    }

    public int getIcebergReplenishments() {
        return icebergReplenishments;
    }

    public void setIcebergReplenishments(int icebergReplenishments) {
        this.icebergReplenishments = icebergReplenishments;
    }

    public Long getOrderLiveDurationMs() {
        return orderLiveDurationMs;
    }

    public void setOrderLiveDurationMs(Long orderLiveDurationMs) {
        this.orderLiveDurationMs = orderLiveDurationMs;
    }

    public double getOfiAtSignal() {
        return ofiAtSignal;
    }

    public void setOfiAtSignal(double ofiAtSignal) {
        this.ofiAtSignal = ofiAtSignal;
    }

    public double getVpinAtSignal() {
        return vpinAtSignal;
    }

    public void setVpinAtSignal(double vpinAtSignal) {
        this.vpinAtSignal = vpinAtSignal;
    }

    // Builder
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private SignalType signalType;
        private long token;
        private String symbol;
        private double price;
        private long quantity;
        private double confidence;
        private Instant timestamp;
        private String description;
        private int breakdownSlices;
        private long breakdownTotalVolume;
        private long icebergHiddenVolume;
        private int icebergReplenishments;
        private Long orderLiveDurationMs;
        private double ofiAtSignal;
        private double vpinAtSignal;

        public Builder signalType(SignalType signalType) {
            this.signalType = signalType;
            return this;
        }

        public Builder token(long token) {
            this.token = token;
            return this;
        }

        public Builder symbol(String symbol) {
            this.symbol = symbol;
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

        public Builder confidence(double confidence) {
            this.confidence = confidence;
            return this;
        }

        public Builder timestamp(Instant timestamp) {
            this.timestamp = timestamp;
            return this;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder breakdownSlices(int breakdownSlices) {
            this.breakdownSlices = breakdownSlices;
            return this;
        }

        public Builder breakdownTotalVolume(long breakdownTotalVolume) {
            this.breakdownTotalVolume = breakdownTotalVolume;
            return this;
        }

        public Builder icebergHiddenVolume(long icebergHiddenVolume) {
            this.icebergHiddenVolume = icebergHiddenVolume;
            return this;
        }

        public Builder icebergReplenishments(int icebergReplenishments) {
            this.icebergReplenishments = icebergReplenishments;
            return this;
        }

        public Builder orderLiveDurationMs(Long orderLiveDurationMs) {
            this.orderLiveDurationMs = orderLiveDurationMs;
            return this;
        }

        public Builder ofiAtSignal(double ofiAtSignal) {
            this.ofiAtSignal = ofiAtSignal;
            return this;
        }

        public Builder vpinAtSignal(double vpinAtSignal) {
            this.vpinAtSignal = vpinAtSignal;
            return this;
        }

        public MarketSignal build() {
            MarketSignal signal = new MarketSignal();
            signal.signalType = this.signalType;
            signal.token = this.token;
            signal.symbol = this.symbol;
            signal.price = this.price;
            signal.quantity = this.quantity;
            signal.confidence = this.confidence;
            signal.timestamp = this.timestamp;
            signal.description = this.description;
            signal.breakdownSlices = this.breakdownSlices;
            signal.breakdownTotalVolume = this.breakdownTotalVolume;
            signal.icebergHiddenVolume = this.icebergHiddenVolume;
            signal.icebergReplenishments = this.icebergReplenishments;
            signal.orderLiveDurationMs = this.orderLiveDurationMs;
            signal.ofiAtSignal = this.ofiAtSignal;
            signal.vpinAtSignal = this.vpinAtSignal;
            return signal;
        }
    }

    public String getSeverity() {
        if (confidence >= 0.85) return "HIGH";
        if (confidence >= 0.65) return "MEDIUM";
        return "LOW";
    }

    public boolean isBearish() {
        return signalType == SignalType.LARGE_ASK_ORDER
                || signalType == SignalType.ICEBERG_ASK
                || signalType == SignalType.LARGE_CANCEL_BID
                || signalType == SignalType.ORDER_BREAKDOWN_ASK;
    }

    public boolean isBullish() {
        return signalType == SignalType.LARGE_BID_ORDER
                || signalType == SignalType.ICEBERG_BID
                || signalType == SignalType.LARGE_CANCEL_ASK
                || signalType == SignalType.ORDER_BREAKDOWN_BID;
    }
}
