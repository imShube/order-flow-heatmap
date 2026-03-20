package com.orderflow.heatmap.model;

/**
 * A single cell in the price×time heatmap grid.
 *
 * Rendering semantics (matching Bookmap):
 *  - Blue shades = bids (buy-side interest), darker = more quantity
 *  - Red/Orange shades = asks (sell-side interest)
 *  - Yellow = large order marker
 *  - Flashing white = cancellation detected
 *  - Purple = iceberg detected
 */
public class HeatmapCell {

    /** Price represented by this cell (rounded to tick size) */
    private double price;

    /** Column index (0 = oldest, timeColumns-1 = newest) */
    private int timeIndex;

    /** Accumulated bid quantity at this price×time */
    private long bidQuantity;

    /** Accumulated ask quantity at this price×time */
    private long askQuantity;

    /** Normalized bid intensity [0, 1] for color rendering */
    private double bidIntensity;

    /** Normalized ask intensity [0, 1] for color rendering */
    private double askIntensity;

    /** True if a large order was detected here */
    private boolean largeOrderPresent;

    /** True if a cancellation was detected here */
    private boolean cancellationPresent;

    /** True if iceberg order was detected at this price */
    private boolean icebergPresent;

    /** True if potential spoofing (large order cancelled quickly) */
    private boolean spoofingAlert;

    /** OFI contribution at this level */
    private double ofiContribution;

    /** Heat score [0,1] - decays over time, used for visual fading */
    private double heatScore = 0.0;

    // No-args constructor
    public HeatmapCell() {
    }

    // All-args constructor
    public HeatmapCell(double price, int timeIndex, long bidQuantity, long askQuantity,
                       double bidIntensity, double askIntensity, boolean largeOrderPresent,
                       boolean cancellationPresent, boolean icebergPresent, boolean spoofingAlert,
                       double ofiContribution, double heatScore) {
        this.price = price;
        this.timeIndex = timeIndex;
        this.bidQuantity = bidQuantity;
        this.askQuantity = askQuantity;
        this.bidIntensity = bidIntensity;
        this.askIntensity = askIntensity;
        this.largeOrderPresent = largeOrderPresent;
        this.cancellationPresent = cancellationPresent;
        this.icebergPresent = icebergPresent;
        this.spoofingAlert = spoofingAlert;
        this.ofiContribution = ofiContribution;
        this.heatScore = heatScore;
    }

    // Getters
    public double getPrice() {
        return price;
    }

    public int getTimeIndex() {
        return timeIndex;
    }

    public long getBidQuantity() {
        return bidQuantity;
    }

    public long getAskQuantity() {
        return askQuantity;
    }

    public double getBidIntensity() {
        return bidIntensity;
    }

    public double getAskIntensity() {
        return askIntensity;
    }

    public boolean isLargeOrderPresent() {
        return largeOrderPresent;
    }

    public boolean isCancellationPresent() {
        return cancellationPresent;
    }

    public boolean isIcebergPresent() {
        return icebergPresent;
    }

    public boolean isSpoofingAlert() {
        return spoofingAlert;
    }

    public double getOfiContribution() {
        return ofiContribution;
    }

    public double getHeatScore() {
        return heatScore;
    }

    // Setters
    public void setPrice(double price) {
        this.price = price;
    }

    public void setTimeIndex(int timeIndex) {
        this.timeIndex = timeIndex;
    }

    public void setBidQuantity(long bidQuantity) {
        this.bidQuantity = bidQuantity;
    }

    public void setAskQuantity(long askQuantity) {
        this.askQuantity = askQuantity;
    }

    public void setBidIntensity(double bidIntensity) {
        this.bidIntensity = bidIntensity;
    }

    public void setAskIntensity(double askIntensity) {
        this.askIntensity = askIntensity;
    }

    public void setLargeOrderPresent(boolean largeOrderPresent) {
        this.largeOrderPresent = largeOrderPresent;
    }

    public void setCancellationPresent(boolean cancellationPresent) {
        this.cancellationPresent = cancellationPresent;
    }

    public void setIcebergPresent(boolean icebergPresent) {
        this.icebergPresent = icebergPresent;
    }

    public void setSpoofingAlert(boolean spoofingAlert) {
        this.spoofingAlert = spoofingAlert;
    }

    public void setOfiContribution(double ofiContribution) {
        this.ofiContribution = ofiContribution;
    }

    public void setHeatScore(double heatScore) {
        this.heatScore = heatScore;
    }

    // Builder pattern
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private double price;
        private int timeIndex;
        private long bidQuantity;
        private long askQuantity;
        private double bidIntensity;
        private double askIntensity;
        private boolean largeOrderPresent;
        private boolean cancellationPresent;
        private boolean icebergPresent;
        private boolean spoofingAlert;
        private double ofiContribution;
        private double heatScore = 0.0;

        public Builder price(double price) {
            this.price = price;
            return this;
        }

        public Builder timeIndex(int timeIndex) {
            this.timeIndex = timeIndex;
            return this;
        }

        public Builder bidQuantity(long bidQuantity) {
            this.bidQuantity = bidQuantity;
            return this;
        }

        public Builder askQuantity(long askQuantity) {
            this.askQuantity = askQuantity;
            return this;
        }

        public Builder bidIntensity(double bidIntensity) {
            this.bidIntensity = bidIntensity;
            return this;
        }

        public Builder askIntensity(double askIntensity) {
            this.askIntensity = askIntensity;
            return this;
        }

        public Builder largeOrderPresent(boolean largeOrderPresent) {
            this.largeOrderPresent = largeOrderPresent;
            return this;
        }

        public Builder cancellationPresent(boolean cancellationPresent) {
            this.cancellationPresent = cancellationPresent;
            return this;
        }

        public Builder icebergPresent(boolean icebergPresent) {
            this.icebergPresent = icebergPresent;
            return this;
        }

        public Builder spoofingAlert(boolean spoofingAlert) {
            this.spoofingAlert = spoofingAlert;
            return this;
        }

        public Builder ofiContribution(double ofiContribution) {
            this.ofiContribution = ofiContribution;
            return this;
        }

        public Builder heatScore(double heatScore) {
            this.heatScore = heatScore;
            return this;
        }

        public HeatmapCell build() {
            return new HeatmapCell(price, timeIndex, bidQuantity, askQuantity, bidIntensity,
                    askIntensity, largeOrderPresent, cancellationPresent, icebergPresent,
                    spoofingAlert, ofiContribution, heatScore);
        }
    }

    /** Dominant side: true = bid dominated, false = ask dominated */
    public boolean isBidDominated() {
        return bidQuantity > askQuantity;
    }

    /** True if this cell has any notable activity */
    public boolean hasActivity() {
        return bidQuantity > 0 || askQuantity > 0 || largeOrderPresent || cancellationPresent;
    }
}
