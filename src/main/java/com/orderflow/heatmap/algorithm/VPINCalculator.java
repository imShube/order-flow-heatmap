package com.orderflow.heatmap.algorithm;

import com.orderflow.heatmap.config.AlgorithmProperties;
import com.orderflow.heatmap.model.MarketDepthSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Volume-Synchronized Probability of Informed Trading (VPIN) Calculator.
 *
 * Based on: "Flow Toxicity and Liquidity in a High-Frequency World"
 *            - Easley, Lopez de Prado & O'Hara (2012), Review of Financial Studies
 *
 * VPIN is a high-frequency version of PIN (Glosten-Milgrom, 1985) that:
 *  1. Partitions trading into equal-volume "buckets"
 *  2. Classifies each bucket's volume into buy/sell using bulk volume classification (BVC)
 *  3. Estimates VPIN = |V_buy - V_sell| / V_bucket (averaged over tau buckets)
 *
 * High VPIN (> 0.7) indicates toxic order flow from informed traders.
 * Validated: VPIN predicted the May 6, 2010 Flash Crash 1 hour in advance.
 */
@Component
public class VPINCalculator {

    private static final Logger log = LoggerFactory.getLogger(VPINCalculator.class);

    private final AlgorithmProperties algorithmProperties;

    public VPINCalculator(AlgorithmProperties algorithmProperties) {
        this.algorithmProperties = algorithmProperties;
    }
    private final Map<Long, VPINState> states = new ConcurrentHashMap<>();

    public double update(MarketDepthSnapshot snapshot) {
        VPINState state = states.computeIfAbsent(
                snapshot.getToken(), t -> new VPINState(algorithmProperties.getVpin())
        );
        return state.update(snapshot);
    }

    public double getVpin(long token) {
        VPINState state = states.get(token);
        return state != null ? state.getCurrentVpin() : 0.0;
    }

    public void reset(long token) {
        states.remove(token);
    }

    private static class VPINState {
        private final AlgorithmProperties.VpinConfig config;
        private final Deque<Double> bucketImbalances = new ArrayDeque<>();
        private final Deque<Double> priceChanges = new ArrayDeque<>();
        private static final int PRICE_CHANGE_WINDOW = 50;

        private double currentBucketVolume = 0;
        private double currentBucketBuyVolume = 0;
        private double bucketSize = 0;
        private MarketDepthSnapshot previous;
        private double currentVpin = 0;

        VPINState(AlgorithmProperties.VpinConfig config) {
            this.config = config;
        }

        double update(MarketDepthSnapshot snapshot) {
            if (previous == null) {
                previous = snapshot;
                return 0.0;
            }

            long volumeDelta = snapshot.getVolume() - previous.getVolume();
            if (volumeDelta <= 0) {
                previous = snapshot;
                return currentVpin;
            }

            if (snapshot.getVolume() > 0 && bucketSize == 0) {
                bucketSize = Math.max(1000, snapshot.getVolume() * config.getBucketSizeFraction());
            }

            double priceChange = snapshot.getLtp() - previous.getLtp();
            priceChanges.addLast(priceChange);
            if (priceChanges.size() > PRICE_CHANGE_WINDOW) priceChanges.pollFirst();

            double sigmaDP = computeStdDev(priceChanges);
            double buyFraction = (sigmaDP > 0) ? normalCDF(priceChange / sigmaDP) : 0.5;

            currentBucketVolume += volumeDelta;
            currentBucketBuyVolume += volumeDelta * buyFraction;

            while (bucketSize > 0 && currentBucketVolume >= bucketSize) {
                double sellVol = currentBucketVolume - currentBucketBuyVolume;
                bucketImbalances.addLast(Math.abs(currentBucketBuyVolume - sellVol));

                if (bucketImbalances.size() > config.getRollingWindowBuckets()) {
                    bucketImbalances.pollFirst();
                }

                double excess = currentBucketVolume - bucketSize;
                currentBucketVolume = excess;
                currentBucketBuyVolume = excess * buyFraction;
            }

            if (!bucketImbalances.isEmpty() && bucketSize > 0) {
                double sumImbalance = bucketImbalances.stream().mapToDouble(Double::doubleValue).sum();
                currentVpin = Math.min(1.0, sumImbalance / (bucketImbalances.size() * bucketSize));
            }

            previous = snapshot;

            if (currentVpin >= config.getAlertThreshold()) {
                log.warn("High VPIN alert for token {}: {} (threshold: {})",
                        snapshot.getToken(), String.format("%.3f", currentVpin), config.getAlertThreshold());
            }

            return currentVpin;
        }

        double getCurrentVpin() { return currentVpin; }

        private double normalCDF(double z) {
            if (z < -6) return 0;
            if (z > 6) return 1;
            double k = 1.0 / (1.0 + 0.2316419 * Math.abs(z));
            double poly = k * (0.319381530 + k * (-0.356563782
                    + k * (1.781477937 + k * (-1.821255978 + k * 1.330274429))));
            double pdf = Math.exp(-0.5 * z * z) / Math.sqrt(2 * Math.PI);
            double cdf = 1.0 - pdf * poly;
            return z >= 0 ? cdf : 1.0 - cdf;
        }

        private double computeStdDev(Deque<Double> values) {
            if (values.size() < 2) return 1.0;
            double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            double variance = values.stream()
                    .mapToDouble(v -> (v - mean) * (v - mean))
                    .average().orElse(1.0);
            return Math.sqrt(variance);
        }
    }
}
