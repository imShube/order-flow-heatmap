package com.orderflow.heatmap.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Complete heatmap frame sent to WebSocket clients on each update.
 * This is the primary data contract with the frontend.
 */
public class HeatmapData {

    public static final String TYPE_HEATMAP_UPDATE = "HEATMAP_UPDATE";
    public static final String TYPE_SIGNAL = "SIGNAL";
    public static final String TYPE_INIT = "INIT";

    /** Message type for routing on client */
    private String type = TYPE_HEATMAP_UPDATE;

    /** Instrument token */
    private long token;

    /** Instrument symbol */
    private String symbol;

    /** Current LTP */
    private double ltp;

    /** Best bid price */
    private double bestBid;

    /** Best ask price */
    private double bestAsk;

    /** Spread */
    private double spread;

    /** Order book imbalance [-1, 1] */
    private double imbalance;

    /**
     * Heatmap grid: priceLevel → cells across time.
     * Key format: price formatted to tick precision (e.g., "1234.05")
     */
    private List<HeatmapRow> rows;

    /** Recent order events (large orders, cancellations, icebergs) */
    private List<OrderEvent> recentEvents;

    /** Current OFI value (positive = buy pressure, negative = sell pressure) */
    private double ofi;

    /** Current VPIN value [0,1] - high means toxic order flow */
    private double vpin;

    /** Delta volume (buyer-initiated minus seller-initiated) in last window */
    private long deltaVolume;

    /** Timestamp of this frame */
    private Instant timestamp;

    /** Price range this heatmap covers */
    private double priceMin;
    private double priceMax;

    /** Tick size for this instrument */
    private double tickSize;

    /** Cumulative delta for current bar */
    private long cumulativeDelta;

    /** Max bid quantity seen (for normalization reference) */
    private long maxBidQuantity;

    /** Max ask quantity seen (for normalization reference) */
    private long maxAskQuantity;

    // Getters and setters
    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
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

    public double getLtp() {
        return ltp;
    }

    public void setLtp(double ltp) {
        this.ltp = ltp;
    }

    public double getBestBid() {
        return bestBid;
    }

    public void setBestBid(double bestBid) {
        this.bestBid = bestBid;
    }

    public double getBestAsk() {
        return bestAsk;
    }

    public void setBestAsk(double bestAsk) {
        this.bestAsk = bestAsk;
    }

    public double getSpread() {
        return spread;
    }

    public void setSpread(double spread) {
        this.spread = spread;
    }

    public double getImbalance() {
        return imbalance;
    }

    public void setImbalance(double imbalance) {
        this.imbalance = imbalance;
    }

    public List<HeatmapRow> getRows() {
        return rows;
    }

    public void setRows(List<HeatmapRow> rows) {
        this.rows = rows;
    }

    public List<OrderEvent> getRecentEvents() {
        return recentEvents;
    }

    public void setRecentEvents(List<OrderEvent> recentEvents) {
        this.recentEvents = recentEvents;
    }

    public double getOfi() {
        return ofi;
    }

    public void setOfi(double ofi) {
        this.ofi = ofi;
    }

    public double getVpin() {
        return vpin;
    }

    public void setVpin(double vpin) {
        this.vpin = vpin;
    }

    public long getDeltaVolume() {
        return deltaVolume;
    }

    public void setDeltaVolume(long deltaVolume) {
        this.deltaVolume = deltaVolume;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public double getPriceMin() {
        return priceMin;
    }

    public void setPriceMin(double priceMin) {
        this.priceMin = priceMin;
    }

    public double getPriceMax() {
        return priceMax;
    }

    public void setPriceMax(double priceMax) {
        this.priceMax = priceMax;
    }

    public double getTickSize() {
        return tickSize;
    }

    public void setTickSize(double tickSize) {
        this.tickSize = tickSize;
    }

    public long getCumulativeDelta() {
        return cumulativeDelta;
    }

    public void setCumulativeDelta(long cumulativeDelta) {
        this.cumulativeDelta = cumulativeDelta;
    }

    public long getMaxBidQuantity() {
        return maxBidQuantity;
    }

    public void setMaxBidQuantity(long maxBidQuantity) {
        this.maxBidQuantity = maxBidQuantity;
    }

    public long getMaxAskQuantity() {
        return maxAskQuantity;
    }

    public void setMaxAskQuantity(long maxAskQuantity) {
        this.maxAskQuantity = maxAskQuantity;
    }

    // Builder
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String type = TYPE_HEATMAP_UPDATE;
        private long token;
        private String symbol;
        private double ltp;
        private double bestBid;
        private double bestAsk;
        private double spread;
        private double imbalance;
        private List<HeatmapRow> rows;
        private List<OrderEvent> recentEvents;
        private double ofi;
        private double vpin;
        private long deltaVolume;
        private Instant timestamp;
        private double priceMin;
        private double priceMax;
        private double tickSize;
        private long cumulativeDelta;
        private long maxBidQuantity;
        private long maxAskQuantity;

        public Builder type(String type) {
            this.type = type;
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

        public Builder ltp(double ltp) {
            this.ltp = ltp;
            return this;
        }

        public Builder bestBid(double bestBid) {
            this.bestBid = bestBid;
            return this;
        }

        public Builder bestAsk(double bestAsk) {
            this.bestAsk = bestAsk;
            return this;
        }

        public Builder spread(double spread) {
            this.spread = spread;
            return this;
        }

        public Builder imbalance(double imbalance) {
            this.imbalance = imbalance;
            return this;
        }

        public Builder rows(List<HeatmapRow> rows) {
            this.rows = rows;
            return this;
        }

        public Builder recentEvents(List<OrderEvent> recentEvents) {
            this.recentEvents = recentEvents;
            return this;
        }

        public Builder ofi(double ofi) {
            this.ofi = ofi;
            return this;
        }

        public Builder vpin(double vpin) {
            this.vpin = vpin;
            return this;
        }

        public Builder deltaVolume(long deltaVolume) {
            this.deltaVolume = deltaVolume;
            return this;
        }

        public Builder timestamp(Instant timestamp) {
            this.timestamp = timestamp;
            return this;
        }

        public Builder priceMin(double priceMin) {
            this.priceMin = priceMin;
            return this;
        }

        public Builder priceMax(double priceMax) {
            this.priceMax = priceMax;
            return this;
        }

        public Builder tickSize(double tickSize) {
            this.tickSize = tickSize;
            return this;
        }

        public Builder cumulativeDelta(long cumulativeDelta) {
            this.cumulativeDelta = cumulativeDelta;
            return this;
        }

        public Builder maxBidQuantity(long maxBidQuantity) {
            this.maxBidQuantity = maxBidQuantity;
            return this;
        }

        public Builder maxAskQuantity(long maxAskQuantity) {
            this.maxAskQuantity = maxAskQuantity;
            return this;
        }

        public HeatmapData build() {
            HeatmapData data = new HeatmapData();
            data.type = this.type;
            data.token = this.token;
            data.symbol = this.symbol;
            data.ltp = this.ltp;
            data.bestBid = this.bestBid;
            data.bestAsk = this.bestAsk;
            data.spread = this.spread;
            data.imbalance = this.imbalance;
            data.rows = this.rows;
            data.recentEvents = this.recentEvents;
            data.ofi = this.ofi;
            data.vpin = this.vpin;
            data.deltaVolume = this.deltaVolume;
            data.timestamp = this.timestamp;
            data.priceMin = this.priceMin;
            data.priceMax = this.priceMax;
            data.tickSize = this.tickSize;
            data.cumulativeDelta = this.cumulativeDelta;
            data.maxBidQuantity = this.maxBidQuantity;
            data.maxAskQuantity = this.maxAskQuantity;
            return data;
        }
    }

    public static class HeatmapRow {
        /** Price of this row */
        private double price;
        /** Formatted price string */
        private String priceLabel;
        /** Is this the current LTP row? */
        private boolean currentPrice;
        /** Cells from oldest (left) to newest (right) */
        private List<HeatmapCell> cells;
        /** Total bid quantity in this row */
        private long totalBidQty;
        /** Total ask quantity in this row */
        private long totalAskQty;
        /** Whether this row has large orders */
        private boolean hasLargeOrder;

        // Getters and setters
        public double getPrice() {
            return price;
        }

        public void setPrice(double price) {
            this.price = price;
        }

        public String getPriceLabel() {
            return priceLabel;
        }

        public void setPriceLabel(String priceLabel) {
            this.priceLabel = priceLabel;
        }

        public boolean isCurrentPrice() {
            return currentPrice;
        }

        public void setCurrentPrice(boolean currentPrice) {
            this.currentPrice = currentPrice;
        }

        public List<HeatmapCell> getCells() {
            return cells;
        }

        public void setCells(List<HeatmapCell> cells) {
            this.cells = cells;
        }

        public long getTotalBidQty() {
            return totalBidQty;
        }

        public void setTotalBidQty(long totalBidQty) {
            this.totalBidQty = totalBidQty;
        }

        public long getTotalAskQty() {
            return totalAskQty;
        }

        public void setTotalAskQty(long totalAskQty) {
            this.totalAskQty = totalAskQty;
        }

        public boolean isHasLargeOrder() {
            return hasLargeOrder;
        }

        public void setHasLargeOrder(boolean hasLargeOrder) {
            this.hasLargeOrder = hasLargeOrder;
        }

        // Builder
        public static Builder builder() {
            return new Builder();
        }

        public static class Builder {
            private double price;
            private String priceLabel;
            private boolean currentPrice;
            private List<HeatmapCell> cells;
            private long totalBidQty;
            private long totalAskQty;
            private boolean hasLargeOrder;

            public Builder price(double price) {
                this.price = price;
                return this;
            }

            public Builder priceLabel(String priceLabel) {
                this.priceLabel = priceLabel;
                return this;
            }

            public Builder currentPrice(boolean currentPrice) {
                this.currentPrice = currentPrice;
                return this;
            }

            public Builder cells(List<HeatmapCell> cells) {
                this.cells = cells;
                return this;
            }

            public Builder totalBidQty(long totalBidQty) {
                this.totalBidQty = totalBidQty;
                return this;
            }

            public Builder totalAskQty(long totalAskQty) {
                this.totalAskQty = totalAskQty;
                return this;
            }

            public Builder hasLargeOrder(boolean hasLargeOrder) {
                this.hasLargeOrder = hasLargeOrder;
                return this;
            }

            public HeatmapRow build() {
                HeatmapRow row = new HeatmapRow();
                row.price = this.price;
                row.priceLabel = this.priceLabel;
                row.currentPrice = this.currentPrice;
                row.cells = this.cells;
                row.totalBidQty = this.totalBidQty;
                row.totalAskQty = this.totalAskQty;
                row.hasLargeOrder = this.hasLargeOrder;
                return row;
            }
        }
    }
}
