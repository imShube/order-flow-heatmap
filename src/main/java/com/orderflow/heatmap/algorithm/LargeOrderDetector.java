package com.orderflow.heatmap.algorithm;

import com.orderflow.heatmap.config.AlgorithmProperties;
import com.orderflow.heatmap.model.DepthLevel;
import com.orderflow.heatmap.model.MarketDepthSnapshot;
import com.orderflow.heatmap.model.MarketSignal;
import com.orderflow.heatmap.model.OrderEvent;
import org.apache.commons.math3.stat.descriptive.DescriptiveStatistics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Large Order Detection Engine.
 *
 * Detects three categories of large institutional order activity:
 *
 * 1. DIRECT LARGE ORDERS - Rolling Z-Score (Madhavan, 2002).
 *    A quantity is "large" if Z-score > threshold (default 3.0 sigma).
 *
 * 2. ORDER BREAKDOWN (TWAP/VWAP slicing) - Almgren & Chriss (2001).
 *    Clusters child slices in time/price window; low CV = algorithmic.
 *
 * 3. ICEBERG ORDERS - Hautsch & Huang (2011).
 *    Detects price levels whose quantity repeatedly replenishes after fills.
 */
@Component
public class LargeOrderDetector {

    private static final Logger log = LoggerFactory.getLogger(LargeOrderDetector.class);

    private final AlgorithmProperties algorithmProperties;

    public LargeOrderDetector(AlgorithmProperties algorithmProperties) {
        this.algorithmProperties = algorithmProperties;
    }

    private final Map<Long, DescriptiveStatistics> quantityStats = new ConcurrentHashMap<>();
    private final Map<Long, Map<Double, List<OrderSlice>>> orderSlices = new ConcurrentHashMap<>();
    private final Map<String, IcebergState> icebergStates = new ConcurrentHashMap<>();
    private final Map<Long, MarketDepthSnapshot> prevSnapshots = new ConcurrentHashMap<>();

    public List<MarketSignal> detect(MarketDepthSnapshot current) {
        List<MarketSignal> signals = new ArrayList<>();

        MarketDepthSnapshot previous = prevSnapshots.get(current.getToken());
        prevSnapshots.put(current.getToken(), current);

        updateStats(current);

        if (previous == null || current.getBids() == null || current.getAsks() == null) {
            return signals;
        }

        signals.addAll(detectDirectLargeOrders(current));
        signals.addAll(detectIcebergOrders(previous, current));
        signals.addAll(detectOrderBreakdown(current));

        return signals;
    }

    // ── 1. Direct Large Order Detection (Z-Score) ──────────────────────

    private List<MarketSignal> detectDirectLargeOrders(MarketDepthSnapshot snapshot) {
        List<MarketSignal> signals = new ArrayList<>();
        AlgorithmProperties.LargeOrderConfig cfg = algorithmProperties.getLargeOrder();

        DescriptiveStatistics stats = quantityStats.get(snapshot.getToken());
        if (stats == null || stats.getN() < cfg.getRollingWindowSize() / 2) return signals;

        double mean = stats.getMean();
        double stdDev = stats.getStandardDeviation();
        if (stdDev == 0) return signals;

        for (DepthLevel bid : snapshot.getBids()) {
            if (bid.getQuantity() < cfg.getMinQuantityThreshold()) continue;
            double z = (bid.getQuantity() - mean) / stdDev;
            if (z >= cfg.getZScoreThreshold()) {
                double confidence = computeConfidence(z, cfg.getZScoreThreshold());
                signals.add(MarketSignal.builder()
                        .signalType(MarketSignal.SignalType.LARGE_BID_ORDER)
                        .token(snapshot.getToken())
                        .price(bid.getPrice())
                        .quantity(bid.getQuantity())
                        .confidence(confidence)
                        .timestamp(Instant.now())
                        .description(String.format("Large bid: %d units at %.2f (Z=%.2f)",
                                bid.getQuantity(), bid.getPrice(), z))
                        .build());
                trackSlice(snapshot.getToken(), bid.getPrice(), bid.getQuantity(), OrderEvent.Side.BID);
                log.debug("Large bid detected at {}: {} units (Z={})",
                        bid.getPrice(), bid.getQuantity(), String.format("%.2f", z));
            }
        }

        for (DepthLevel ask : snapshot.getAsks()) {
            if (ask.getQuantity() < cfg.getMinQuantityThreshold()) continue;
            double z = (ask.getQuantity() - mean) / stdDev;
            if (z >= cfg.getZScoreThreshold()) {
                double confidence = computeConfidence(z, cfg.getZScoreThreshold());
                signals.add(MarketSignal.builder()
                        .signalType(MarketSignal.SignalType.LARGE_ASK_ORDER)
                        .token(snapshot.getToken())
                        .price(ask.getPrice())
                        .quantity(ask.getQuantity())
                        .confidence(confidence)
                        .timestamp(Instant.now())
                        .description(String.format("Large ask: %d units at %.2f (Z=%.2f)",
                                ask.getQuantity(), ask.getPrice(), z))
                        .build());
                trackSlice(snapshot.getToken(), ask.getPrice(), ask.getQuantity(), OrderEvent.Side.ASK);
                log.debug("Large ask detected at {}: {} units (Z={})",
                        ask.getPrice(), ask.getQuantity(), String.format("%.2f", z));
            }
        }

        return signals;
    }

    // ── 2. Iceberg Order Detection (Hautsch & Huang, 2011) ─────────────

    private List<MarketSignal> detectIcebergOrders(MarketDepthSnapshot prev,
                                                    MarketDepthSnapshot current) {
        List<MarketSignal> signals = new ArrayList<>();
        AlgorithmProperties.IcebergConfig cfg = algorithmProperties.getIceberg();

        List<DepthLevel> prevBids = prev.getBids();
        List<DepthLevel> currBids = current.getBids();
        if (prevBids == null || currBids == null) return signals;

        for (int i = 0; i < Math.min(prevBids.size(), currBids.size()); i++) {
            DepthLevel prevBid = prevBids.get(i);
            DepthLevel currBid = currBids.get(i);

            if (Math.abs(prevBid.getPrice() - currBid.getPrice()) > 0.001) continue;

            String key = current.getToken() + ":" + String.format("%.2f", currBid.getPrice()) + ":BID";
            IcebergState state = icebergStates.computeIfAbsent(key, k -> new IcebergState());

            boolean wasConsumed = state.lastQuantity < state.previousQuantity && state.previousQuantity > 0;
            boolean replenished = state.lastQuantity > 0 && currBid.getQuantity() >= state.lastQuantity * 0.85;

            if (wasConsumed && replenished) {
                state.replenishmentCount++;
                state.totalConsumed += Math.abs(state.lastQuantity - state.previousQuantity);

                if (state.typicalSize == 0) state.typicalSize = currBid.getQuantity();
                double sizeVariation = Math.abs(currBid.getQuantity() - state.typicalSize)
                        / (state.typicalSize + 1);

                if (state.replenishmentCount >= cfg.getMinReplenishments()
                        && sizeVariation <= cfg.getSizeVariationTolerance()) {
                    double confidence = Math.min(0.95, 0.5 + 0.1 * state.replenishmentCount);
                    signals.add(MarketSignal.builder()
                            .signalType(MarketSignal.SignalType.ICEBERG_BID)
                            .token(current.getToken())
                            .price(currBid.getPrice())
                            .quantity(currBid.getQuantity())
                            .confidence(confidence)
                            .timestamp(Instant.now())
                            .icebergHiddenVolume(state.totalConsumed)
                            .icebergReplenishments(state.replenishmentCount)
                            .description(String.format(
                                    "Iceberg bid at %.2f: %d replenishments, ~%d hidden",
                                    currBid.getPrice(), state.replenishmentCount, state.totalConsumed))
                            .build());
                    log.info("Iceberg BID at {}: {} replenishments, ~{} hidden",
                            currBid.getPrice(), state.replenishmentCount, state.totalConsumed);
                }
            }

            state.previousQuantity = state.lastQuantity;
            state.lastQuantity = currBid.getQuantity();
        }

        return signals;
    }

    // ── 3. Order Breakdown Detection (TWAP/VWAP slicing) ───────────────

    private List<MarketSignal> detectOrderBreakdown(MarketDepthSnapshot snapshot) {
        List<MarketSignal> signals = new ArrayList<>();
        AlgorithmProperties.LargeOrderConfig cfg = algorithmProperties.getLargeOrder();
        long now = System.currentTimeMillis();

        Map<Double, List<OrderSlice>> tokenSlices =
                orderSlices.getOrDefault(snapshot.getToken(), Collections.emptyMap());

        for (Map.Entry<Double, List<OrderSlice>> entry : tokenSlices.entrySet()) {
            double price = entry.getKey();
            List<OrderSlice> slices = entry.getValue();
            slices.removeIf(s -> (now - s.timestamp) > cfg.getBreakdownDetectionWindowMs());

            if (slices.size() < 3) continue;

            long avgSliceSize = (long) slices.stream().mapToLong(s -> s.quantity).average().orElse(0);
            double sizeVariance = slices.stream()
                    .mapToDouble(s -> Math.pow(s.quantity - avgSliceSize, 2))
                    .average().orElse(0);
            double sizeCV = avgSliceSize > 0 ? Math.sqrt(sizeVariance) / avgSliceSize : 1.0;

            if (sizeCV < 0.25 && slices.size() >= 4) {
                long totalSize = slices.stream().mapToLong(s -> s.quantity).sum();
                OrderEvent.Side side = slices.get(0).side;
                MarketSignal.SignalType type = side == OrderEvent.Side.BID
                        ? MarketSignal.SignalType.ORDER_BREAKDOWN_BID
                        : MarketSignal.SignalType.ORDER_BREAKDOWN_ASK;

                signals.add(MarketSignal.builder()
                        .signalType(type)
                        .token(snapshot.getToken())
                        .price(price)
                        .quantity(avgSliceSize)
                        .confidence(Math.min(0.9, 0.5 + slices.size() * 0.07))
                        .timestamp(Instant.now())
                        .breakdownSlices(slices.size())
                        .breakdownTotalVolume(totalSize)
                        .description(String.format(
                                "Order breakdown at %.2f: %d slices, ~%d each, total ~%d (CV=%.2f)",
                                price, slices.size(), avgSliceSize, totalSize, sizeCV))
                        .build());
                log.info("Order breakdown at {}: {} slices x ~{} = total {}",
                        price, slices.size(), avgSliceSize, totalSize);
            }
        }
        return signals;
    }

    // ── Helpers ──────────────────────────────────────────────────────────

    private void updateStats(MarketDepthSnapshot snapshot) {
        DescriptiveStatistics stats = quantityStats.computeIfAbsent(
                snapshot.getToken(),
                k -> new DescriptiveStatistics(algorithmProperties.getLargeOrder().getRollingWindowSize())
        );
        if (snapshot.getBids() != null) {
            snapshot.getBids().forEach(b -> { if (b.getQuantity() > 0) stats.addValue(b.getQuantity()); });
        }
        if (snapshot.getAsks() != null) {
            snapshot.getAsks().forEach(a -> { if (a.getQuantity() > 0) stats.addValue(a.getQuantity()); });
        }
    }

    private void trackSlice(long token, double price, long quantity, OrderEvent.Side side) {
        Map<Double, List<OrderSlice>> tokenMap =
                orderSlices.computeIfAbsent(token, k -> new ConcurrentHashMap<>());
        double roundedPrice = Math.round(price * 20.0) / 20.0;
        List<OrderSlice> slices =
                tokenMap.computeIfAbsent(roundedPrice, k -> Collections.synchronizedList(new ArrayList<>()));
        slices.add(new OrderSlice(roundedPrice, quantity, side, System.currentTimeMillis()));
        if (slices.size() > 100) slices.remove(0);
    }

    private double computeConfidence(double zScore, double threshold) {
        double excess = zScore - threshold;
        return 0.6 + 0.35 * (1.0 - Math.exp(-excess / threshold));
    }

    // ── Inner types ───────────────────────────────────────────────────────

    private static class OrderSlice {
        final double price;
        final long quantity;
        final OrderEvent.Side side;
        final long timestamp;

        OrderSlice(double price, long quantity, OrderEvent.Side side, long timestamp) {
            this.price = price;
            this.quantity = quantity;
            this.side = side;
            this.timestamp = timestamp;
        }

        public double getPrice() {
            return price;
        }

        public long getQuantity() {
            return quantity;
        }

        public OrderEvent.Side getSide() {
            return side;
        }

        public long getTimestamp() {
            return timestamp;
        }
    }

    private static class IcebergState {
        long lastQuantity = 0;
        long previousQuantity = 0;
        int replenishmentCount = 0;
        long totalConsumed = 0;
        long typicalSize = 0;
    }
}
