package com.orderflow.heatmap.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "heatmap")
public class HeatmapProperties {
    private int priceLevels = 50;
    private double defaultTickSize = 0.05;
    private int timeColumns = 200;
    private long updateIntervalMs = 100;
    private double heatDecayFactor = 0.95;
    private int normalizationWindow = 50;

    // Getters and setters
    public int getPriceLevels() {
        return priceLevels;
    }

    public void setPriceLevels(int priceLevels) {
        this.priceLevels = priceLevels;
    }

    public double getDefaultTickSize() {
        return defaultTickSize;
    }

    public void setDefaultTickSize(double defaultTickSize) {
        this.defaultTickSize = defaultTickSize;
    }

    public int getTimeColumns() {
        return timeColumns;
    }

    public void setTimeColumns(int timeColumns) {
        this.timeColumns = timeColumns;
    }

    public long getUpdateIntervalMs() {
        return updateIntervalMs;
    }

    public void setUpdateIntervalMs(long updateIntervalMs) {
        this.updateIntervalMs = updateIntervalMs;
    }

    public double getHeatDecayFactor() {
        return heatDecayFactor;
    }

    public void setHeatDecayFactor(double heatDecayFactor) {
        this.heatDecayFactor = heatDecayFactor;
    }

    public int getNormalizationWindow() {
        return normalizationWindow;
    }

    public void setNormalizationWindow(int normalizationWindow) {
        this.normalizationWindow = normalizationWindow;
    }
}
