package com.orderflow.heatmap.model;

import java.time.Instant;
import java.util.List;

/**
 * Complete 5-level market depth snapshot for one instrument.
 * Received from Kite Connect WebSocket in "full" subscription mode.
 *
 * Memory layout from Kite binary protocol:
 *  Token(4) + LTP(4) + LastQty(4) + AvgPrice(4) + Volume(4) + BuyQty(4) +
 *  SellQty(4) + Open(4) + High(4) + Low(4) + Close(4) + NetChange(4) +
 *  OI(4) + OIHigh(4) + OILow(4) + LastTradeTime(4) + ExchangeTime(4) +
 *  Depth[10 levels × 12 bytes]
 */
public class MarketDepthSnapshot {

    /** Kite instrument token */
    private long token;

    /** Trading symbol (e.g., "RELIANCE", "NIFTY50") */
    private String symbol;

    /** Last Traded Price */
    private double ltp;

    /** Last traded quantity */
    private long lastTradedQuantity;

    /** Volume-weighted average price */
    private double averagePrice;

    /** Total volume traded today */
    private long volume;

    /** Total buy quantity in order book */
    private long totalBuyQuantity;

    /** Total sell quantity in order book */
    private long totalSellQuantity;

    /** OHLC */
    private double open;
    private double high;
    private double low;
    private double close;

    /** Net change from previous close */
    private double netChange;

    /** Open Interest (for F&O) */
    private long openInterest;

    /** 5 bid levels (index 0 = best bid) */
    private List<DepthLevel> bids;

    /** 5 ask levels (index 0 = best ask) */
    private List<DepthLevel> asks;

    /** Timestamp when this snapshot was received */
    private Instant receivedAt;

    /** Exchange timestamp */
    private Instant exchangeTimestamp;

    // Getters and setters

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

    public long getLastTradedQuantity() {
        return lastTradedQuantity;
    }

    public void setLastTradedQuantity(long lastTradedQuantity) {
        this.lastTradedQuantity = lastTradedQuantity;
    }

    public double getAveragePrice() {
        return averagePrice;
    }

    public void setAveragePrice(double averagePrice) {
        this.averagePrice = averagePrice;
    }

    public long getVolume() {
        return volume;
    }

    public void setVolume(long volume) {
        this.volume = volume;
    }

    public long getTotalBuyQuantity() {
        return totalBuyQuantity;
    }

    public void setTotalBuyQuantity(long totalBuyQuantity) {
        this.totalBuyQuantity = totalBuyQuantity;
    }

    public long getTotalSellQuantity() {
        return totalSellQuantity;
    }

    public void setTotalSellQuantity(long totalSellQuantity) {
        this.totalSellQuantity = totalSellQuantity;
    }

    public double getOpen() {
        return open;
    }

    public void setOpen(double open) {
        this.open = open;
    }

    public double getHigh() {
        return high;
    }

    public void setHigh(double high) {
        this.high = high;
    }

    public double getLow() {
        return low;
    }

    public void setLow(double low) {
        this.low = low;
    }

    public double getClose() {
        return close;
    }

    public void setClose(double close) {
        this.close = close;
    }

    public double getNetChange() {
        return netChange;
    }

    public void setNetChange(double netChange) {
        this.netChange = netChange;
    }

    public long getOpenInterest() {
        return openInterest;
    }

    public void setOpenInterest(long openInterest) {
        this.openInterest = openInterest;
    }

    public List<DepthLevel> getBids() {
        return bids;
    }

    public void setBids(List<DepthLevel> bids) {
        this.bids = bids;
    }

    public List<DepthLevel> getAsks() {
        return asks;
    }

    public void setAsks(List<DepthLevel> asks) {
        this.asks = asks;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }

    public Instant getExchangeTimestamp() {
        return exchangeTimestamp;
    }

    public void setExchangeTimestamp(Instant exchangeTimestamp) {
        this.exchangeTimestamp = exchangeTimestamp;
    }

    // ── Convenience accessors ──────────────────────────────────────────

    public double getBestBid() {
        return bids != null && !bids.isEmpty() ? bids.get(0).getPrice() : 0;
    }

    public double getBestAsk() {
        return asks != null && !asks.isEmpty() ? asks.get(0).getPrice() : 0;
    }

    public long getBestBidQty() {
        return bids != null && !bids.isEmpty() ? bids.get(0).getQuantity() : 0;
    }

    public long getBestAskQty() {
        return asks != null && !asks.isEmpty() ? asks.get(0).getQuantity() : 0;
    }

    public double getMidPrice() {
        return (getBestBid() + getBestAsk()) / 2.0;
    }

    public double getSpread() {
        return getBestAsk() - getBestBid();
    }

    /** Order book imbalance: >0 means more bids, <0 means more asks */
    public double getImbalance() {
        long total = totalBuyQuantity + totalSellQuantity;
        if (total == 0) return 0;
        return (double)(totalBuyQuantity - totalSellQuantity) / total;
    }

    // Builder
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private long token;
        private String symbol;
        private double ltp;
        private long lastTradedQuantity;
        private double averagePrice;
        private long volume;
        private long totalBuyQuantity;
        private long totalSellQuantity;
        private double open;
        private double high;
        private double low;
        private double close;
        private double netChange;
        private long openInterest;
        private List<DepthLevel> bids;
        private List<DepthLevel> asks;
        private Instant receivedAt;
        private Instant exchangeTimestamp;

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

        public Builder lastTradedQuantity(long lastTradedQuantity) {
            this.lastTradedQuantity = lastTradedQuantity;
            return this;
        }

        public Builder averagePrice(double averagePrice) {
            this.averagePrice = averagePrice;
            return this;
        }

        public Builder volume(long volume) {
            this.volume = volume;
            return this;
        }

        public Builder totalBuyQuantity(long totalBuyQuantity) {
            this.totalBuyQuantity = totalBuyQuantity;
            return this;
        }

        public Builder totalSellQuantity(long totalSellQuantity) {
            this.totalSellQuantity = totalSellQuantity;
            return this;
        }

        public Builder open(double open) {
            this.open = open;
            return this;
        }

        public Builder high(double high) {
            this.high = high;
            return this;
        }

        public Builder low(double low) {
            this.low = low;
            return this;
        }

        public Builder close(double close) {
            this.close = close;
            return this;
        }

        public Builder netChange(double netChange) {
            this.netChange = netChange;
            return this;
        }

        public Builder openInterest(long openInterest) {
            this.openInterest = openInterest;
            return this;
        }

        public Builder bids(List<DepthLevel> bids) {
            this.bids = bids;
            return this;
        }

        public Builder asks(List<DepthLevel> asks) {
            this.asks = asks;
            return this;
        }

        public Builder receivedAt(Instant receivedAt) {
            this.receivedAt = receivedAt;
            return this;
        }

        public Builder exchangeTimestamp(Instant exchangeTimestamp) {
            this.exchangeTimestamp = exchangeTimestamp;
            return this;
        }

        public MarketDepthSnapshot build() {
            MarketDepthSnapshot snapshot = new MarketDepthSnapshot();
            snapshot.token = this.token;
            snapshot.symbol = this.symbol;
            snapshot.ltp = this.ltp;
            snapshot.lastTradedQuantity = this.lastTradedQuantity;
            snapshot.averagePrice = this.averagePrice;
            snapshot.volume = this.volume;
            snapshot.totalBuyQuantity = this.totalBuyQuantity;
            snapshot.totalSellQuantity = this.totalSellQuantity;
            snapshot.open = this.open;
            snapshot.high = this.high;
            snapshot.low = this.low;
            snapshot.close = this.close;
            snapshot.netChange = this.netChange;
            snapshot.openInterest = this.openInterest;
            snapshot.bids = this.bids;
            snapshot.asks = this.asks;
            snapshot.receivedAt = this.receivedAt;
            snapshot.exchangeTimestamp = this.exchangeTimestamp;
            return snapshot;
        }
    }
}
