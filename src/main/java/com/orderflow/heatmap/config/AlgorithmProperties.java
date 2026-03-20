package com.orderflow.heatmap.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "algorithm")
public class AlgorithmProperties {

    private LargeOrderConfig largeOrder = new LargeOrderConfig();
    private CancellationConfig cancellation = new CancellationConfig();
    private IcebergConfig iceberg = new IcebergConfig();
    private OfiConfig ofi = new OfiConfig();
    private VpinConfig vpin = new VpinConfig();

    public LargeOrderConfig getLargeOrder() {
        return largeOrder;
    }

    public void setLargeOrder(LargeOrderConfig largeOrder) {
        this.largeOrder = largeOrder;
    }

    public CancellationConfig getCancellation() {
        return cancellation;
    }

    public void setCancellation(CancellationConfig cancellation) {
        this.cancellation = cancellation;
    }

    public IcebergConfig getIceberg() {
        return iceberg;
    }

    public void setIceberg(IcebergConfig iceberg) {
        this.iceberg = iceberg;
    }

    public OfiConfig getOfi() {
        return ofi;
    }

    public void setOfi(OfiConfig ofi) {
        this.ofi = ofi;
    }

    public VpinConfig getVpin() {
        return vpin;
    }

    public void setVpin(VpinConfig vpin) {
        this.vpin = vpin;
    }

    public static class LargeOrderConfig {
        private int rollingWindowSize = 100;
        private double zScoreThreshold = 3.0;
        private int minQuantityThreshold = 500;
        private long breakdownDetectionWindowMs = 30000;
        private int breakdownPriceTolerance = 2;

        public int getRollingWindowSize() {
            return rollingWindowSize;
        }

        public void setRollingWindowSize(int rollingWindowSize) {
            this.rollingWindowSize = rollingWindowSize;
        }

        public double getZScoreThreshold() {
            return zScoreThreshold;
        }

        public void setZScoreThreshold(double zScoreThreshold) {
            this.zScoreThreshold = zScoreThreshold;
        }

        public int getMinQuantityThreshold() {
            return minQuantityThreshold;
        }

        public void setMinQuantityThreshold(int minQuantityThreshold) {
            this.minQuantityThreshold = minQuantityThreshold;
        }

        public long getBreakdownDetectionWindowMs() {
            return breakdownDetectionWindowMs;
        }

        public void setBreakdownDetectionWindowMs(long breakdownDetectionWindowMs) {
            this.breakdownDetectionWindowMs = breakdownDetectionWindowMs;
        }

        public int getBreakdownPriceTolerance() {
            return breakdownPriceTolerance;
        }

        public void setBreakdownPriceTolerance(int breakdownPriceTolerance) {
            this.breakdownPriceTolerance = breakdownPriceTolerance;
        }
    }

    public static class CancellationConfig {
        private long confirmationWindowMs = 2000;
        private int minTrackSize = 200;
        private long spoofDetectionThresholdMs = 5000;

        public long getConfirmationWindowMs() {
            return confirmationWindowMs;
        }

        public void setConfirmationWindowMs(long confirmationWindowMs) {
            this.confirmationWindowMs = confirmationWindowMs;
        }

        public int getMinTrackSize() {
            return minTrackSize;
        }

        public void setMinTrackSize(int minTrackSize) {
            this.minTrackSize = minTrackSize;
        }

        public long getSpoofDetectionThresholdMs() {
            return spoofDetectionThresholdMs;
        }

        public void setSpoofDetectionThresholdMs(long spoofDetectionThresholdMs) {
            this.spoofDetectionThresholdMs = spoofDetectionThresholdMs;
        }
    }

    public static class IcebergConfig {
        private int minReplenishments = 3;
        private double sizeVariationTolerance = 0.15;
        private long replenishmentWindowMs = 60000;

        public int getMinReplenishments() {
            return minReplenishments;
        }

        public void setMinReplenishments(int minReplenishments) {
            this.minReplenishments = minReplenishments;
        }

        public double getSizeVariationTolerance() {
            return sizeVariationTolerance;
        }

        public void setSizeVariationTolerance(double sizeVariationTolerance) {
            this.sizeVariationTolerance = sizeVariationTolerance;
        }

        public long getReplenishmentWindowMs() {
            return replenishmentWindowMs;
        }

        public void setReplenishmentWindowMs(long replenishmentWindowMs) {
            this.replenishmentWindowMs = replenishmentWindowMs;
        }
    }

    public static class OfiConfig {
        private int depthLevels = 5;
        private double levelWeightDecay = 0.5;
        private double emaAlpha = 0.1;

        public int getDepthLevels() {
            return depthLevels;
        }

        public void setDepthLevels(int depthLevels) {
            this.depthLevels = depthLevels;
        }

        public double getLevelWeightDecay() {
            return levelWeightDecay;
        }

        public void setLevelWeightDecay(double levelWeightDecay) {
            this.levelWeightDecay = levelWeightDecay;
        }

        public double getEmaAlpha() {
            return emaAlpha;
        }

        public void setEmaAlpha(double emaAlpha) {
            this.emaAlpha = emaAlpha;
        }
    }

    public static class VpinConfig {
        private double bucketSizeFraction = 0.01;
        private int rollingWindowBuckets = 50;
        private double alertThreshold = 0.7;

        public double getBucketSizeFraction() {
            return bucketSizeFraction;
        }

        public void setBucketSizeFraction(double bucketSizeFraction) {
            this.bucketSizeFraction = bucketSizeFraction;
        }

        public int getRollingWindowBuckets() {
            return rollingWindowBuckets;
        }

        public void setRollingWindowBuckets(int rollingWindowBuckets) {
            this.rollingWindowBuckets = rollingWindowBuckets;
        }

        public double getAlertThreshold() {
            return alertThreshold;
        }

        public void setAlertThreshold(double alertThreshold) {
            this.alertThreshold = alertThreshold;
        }
    }
}
