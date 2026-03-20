package com.orderflow.heatmap.model;

/**
 * Represents a single level in the order book (bid or ask side).
 * Kite Connect provides 5 levels per side.
 */
public class DepthLevel {
    /** Price at this level */
    private double price;

    /** Total quantity available at this price */
    private long quantity;

    /** Number of individual orders comprising this quantity */
    private int orders;

    /** Level index (0 = best bid/ask, 4 = 5th level) */
    private int level;

    public DepthLevel() {}

    public DepthLevel(double price, long quantity, int orders, int level) {
        this.price = price;
        this.quantity = quantity;
        this.orders = orders;
        this.level = level;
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

    public int getOrders() {
        return orders;
    }

    public void setOrders(int orders) {
        this.orders = orders;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    /**
     * Returns average order size at this level.
     * Large avg size = institutional, small avg size = retail.
     */
    public double getAverageOrderSize() {
        if (orders == 0) return 0;
        return (double) quantity / orders;
    }

    /**
     * Clone with updated quantity (for diff calculation)
     */
    public DepthLevel withQuantity(long newQuantity) {
        return new DepthLevel(this.price, newQuantity, this.orders, this.level);
    }

    // Builder
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private double price;
        private long quantity;
        private int orders;
        private int level;

        public Builder price(double price) {
            this.price = price;
            return this;
        }

        public Builder quantity(long quantity) {
            this.quantity = quantity;
            return this;
        }

        public Builder orders(int orders) {
            this.orders = orders;
            return this;
        }

        public Builder level(int level) {
            this.level = level;
            return this;
        }

        public DepthLevel build() {
            return new DepthLevel(this.price, this.quantity, this.orders, this.level);
        }
    }
}
