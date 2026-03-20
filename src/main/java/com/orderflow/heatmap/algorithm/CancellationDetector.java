package com.orderflow.heatmap.algorithm;

import com.orderflow.heatmap.config.AlgorithmProperties;
import com.orderflow.heatmap.model.DepthLevel;
import com.orderflow.heatmap.model.MarketDepthSnapshot;
import com.orderflow.heatmap.model.MarketSignal;
import com.orderflow.heatmap.model.OrderEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Order Cancellation & Spoofing Detection Engine.
 *
 * Detects:
 * 1. LARGE ORDER CANCELLATIONS - When a significant bid/ask disappears without
 *    a corresponding trade (price movement without execution).
 *
 * 2. SPOOFING PATTERNS - Placing and rapidly cancelling large orders to
 *    manipulate market perception. Regulatory refs: SEC Rule 10b-5, SEBI Circular.
 *    Detection based on: "Spoofing in Equilibrium" - Comerton-Forde & Putniņš (2015)
 *
 * 3. LAYERING - Multiple orders at different price levels cancelled together,
 *    creating false impression of depth.
 *
 * Method:
 *   - Track large order appearances (PlacedOrder map)
 *   - On each snapshot, diff the book:
 *     a. If qty decreased at a price level AND LTP didn't change → cancellation
 *     b. If qty decreased AND LTP moved through that price → execution (not tracked)
 *   - Tag fast cancellations as spoofing suspects
 *
 * The Lee-Ready (1991) tick rule helps distinguish trades from cancellations:
 *   If LTP went up through price level: buy trade happened
 *   If LTP went down through: sell trade
 *   Otherwise: cancellation
 */
@Component
public class CancellationDetector {

    private static final Logger log = LoggerFactory.getLogger(CancellationDetector.class);

    private final AlgorithmProperties algorithmProperties;

    public CancellationDetector(AlgorithmProperties algorithmProperties) {
        this.algorithmProperties = algorithmProperties;
    }

    // Tracked placed orders: key = "token:price:side" → placed order info
    private final Map<String, PlacedOrder> trackedOrders = new ConcurrentHashMap<>();

    // Previous snapshots for diffing
    private final Map<Long, MarketDepthSnapshot> prevSnapshots = new ConcurrentHashMap<>();

    // Cancellation history for layering detection (last 100 per token)
    private final Map<Long, Deque<CancellationRecord>> cancellationHistory = new ConcurrentHashMap<>();

    /**
     * Process snapshot and detect cancellations.
     *
     * @return Detected cancellation signals
     */
    public List<MarketSignal> detect(MarketDepthSnapshot current) {
        List<MarketSignal> signals = new ArrayList<>();

        MarketDepthSnapshot previous = prevSnapshots.get(current.getToken());
        prevSnapshots.put(current.getToken(), current);

        if (previous == null || current.getBids() == null) return signals;

        long now = System.currentTimeMillis();
        AlgorithmProperties.CancellationConfig cfg = algorithmProperties.getCancellation();

        // Clean up stale tracked orders older than 5 minutes
        trackedOrders.entrySet().removeIf(e ->
                (now - e.getValue().placedAt) > 300_000 && e.getKey().startsWith(current.getToken() + ":"));

        // === BID SIDE ===
        for (int i = 0; i < Math.min(previous.getBids().size(), current.getBids().size()); i++) {
            DepthLevel prevLevel = previous.getBids().get(i);
            DepthLevel currLevel = current.getBids().get(i);

            // Same price level
            if (Math.abs(prevLevel.getPrice() - currLevel.getPrice()) < 0.001) {
                String key = current.getToken() + ":" + String.format("%.2f", prevLevel.getPrice()) + ":BID";

                // Quantity appeared or increased → track it as placed
                if (currLevel.getQuantity() > prevLevel.getQuantity()) {
                    long addedQty = currLevel.getQuantity() - prevLevel.getQuantity();
                    if (addedQty >= cfg.getMinTrackSize()) {
                        trackedOrders.put(key, new PlacedOrder(
                                prevLevel.getPrice(), addedQty, OrderEvent.Side.BID, now
                        ));
                    }
                }

                // Quantity decreased without a trade (LTP not at this level)
                long decreased = prevLevel.getQuantity() - currLevel.getQuantity();
                if (decreased >= cfg.getMinTrackSize()) {
                    boolean tradeOccurred = isTradeAtLevel(previous, current, prevLevel.getPrice(), true);

                    if (!tradeOccurred) {
                        // This is a cancellation
                        MarketSignal signal = buildCancellationSignal(
                                current, prevLevel, decreased, OrderEvent.Side.BID,
                                key, now, cfg
                        );
                        if (signal != null) {
                            signals.add(signal);
                            recordCancellation(current.getToken(), prevLevel.getPrice(),
                                    decreased, OrderEvent.Side.BID, now);
                        }
                    }
                }
            }
        }

        // === ASK SIDE ===
        for (int i = 0; i < Math.min(previous.getAsks().size(), current.getAsks().size()); i++) {
            DepthLevel prevLevel = previous.getAsks().get(i);
            DepthLevel currLevel = current.getAsks().get(i);

            if (Math.abs(prevLevel.getPrice() - currLevel.getPrice()) < 0.001) {
                String key = current.getToken() + ":" + String.format("%.2f", prevLevel.getPrice()) + ":ASK";

                if (currLevel.getQuantity() > prevLevel.getQuantity()) {
                    long addedQty = currLevel.getQuantity() - prevLevel.getQuantity();
                    if (addedQty >= cfg.getMinTrackSize()) {
                        trackedOrders.put(key, new PlacedOrder(
                                prevLevel.getPrice(), addedQty, OrderEvent.Side.ASK, now
                        ));
                    }
                }

                long decreased = prevLevel.getQuantity() - currLevel.getQuantity();
                if (decreased >= cfg.getMinTrackSize()) {
                    boolean tradeOccurred = isTradeAtLevel(previous, current, prevLevel.getPrice(), false);

                    if (!tradeOccurred) {
                        MarketSignal signal = buildCancellationSignal(
                                current, prevLevel, decreased, OrderEvent.Side.ASK,
                                key, now, cfg
                        );
                        if (signal != null) {
                            signals.add(signal);
                            recordCancellation(current.getToken(), prevLevel.getPrice(),
                                    decreased, OrderEvent.Side.ASK, now);
                        }
                    }
                }
            }
        }

        // === LAYERING DETECTION ===
        signals.addAll(detectLayering(current.getToken(), now));

        return signals;
    }

    // ── Helpers ──────────────────────────────────────────────────────────

    /**
     * Lee-Ready tick rule: determine if a trade occurred at this price level.
     * A bid is consumed by a sell trade (LTP going down); ask by buy trade (up).
     */
    private boolean isTradeAtLevel(MarketDepthSnapshot prev, MarketDepthSnapshot current,
                                    double price, boolean isBid) {
        double ltpChange = current.getLtp() - prev.getLtp();
        long volumeChange = current.getVolume() - prev.getVolume();

        if (volumeChange <= 0) return false; // No trade happened

        if (isBid) {
            // Sell trade executed against bid: LTP should be at or below bid
            return current.getLtp() <= price + 0.01 && ltpChange <= 0;
        } else {
            // Buy trade executed against ask: LTP at or above ask
            return current.getLtp() >= price - 0.01 && ltpChange >= 0;
        }
    }

    private MarketSignal buildCancellationSignal(MarketDepthSnapshot snapshot,
                                                  DepthLevel level, long cancelledQty,
                                                  OrderEvent.Side side, String trackKey,
                                                  long now, AlgorithmProperties.CancellationConfig cfg) {
        PlacedOrder placed = trackedOrders.remove(trackKey);
        long liveDurationMs = placed != null ? (now - placed.placedAt) : -1L;

        boolean isFastCancel = liveDurationMs >= 0
                && liveDurationMs < cfg.getSpoofDetectionThresholdMs();

        MarketSignal.SignalType type = isFastCancel
                ? MarketSignal.SignalType.SPOOFING_SUSPECTED
                : (side == OrderEvent.Side.BID
                        ? MarketSignal.SignalType.LARGE_CANCEL_BID
                        : MarketSignal.SignalType.LARGE_CANCEL_ASK);

        double confidence = isFastCancel ? 0.8 : 0.65;
        if (cancelledQty > 1000) confidence = Math.min(confidence + 0.1, 0.95);

        String desc = isFastCancel
                ? String.format("⚠️ SPOOF? %s cancel at %.2f: %d qty in %dms",
                        side, level.getPrice(), cancelledQty, liveDurationMs)
                : String.format("Large %s cancel at %.2f: %d qty", side, level.getPrice(), cancelledQty);

        log.info(desc);

        return MarketSignal.builder()
                .signalType(type)
                .token(snapshot.getToken())
                .price(level.getPrice())
                .quantity(cancelledQty)
                .confidence(confidence)
                .timestamp(Instant.now())
                .orderLiveDurationMs(liveDurationMs >= 0 ? liveDurationMs : null)
                .description(desc)
                .build();
    }

    private void recordCancellation(long token, double price, long qty,
                                     OrderEvent.Side side, long timestamp) {
        Deque<CancellationRecord> history = cancellationHistory
                .computeIfAbsent(token, k -> new ArrayDeque<>());
        history.addLast(new CancellationRecord(price, qty, side, timestamp));
        if (history.size() > 100) history.pollFirst();
    }

    /**
     * Detect layering: multiple price levels cancelled near-simultaneously.
     * Layering pattern: 3+ cancellations within 500ms at different price levels.
     */
    private List<MarketSignal> detectLayering(long token, long now) {
        List<MarketSignal> signals = new ArrayList<>();
        Deque<CancellationRecord> history = cancellationHistory.get(token);
        if (history == null || history.size() < 3) return signals;

        // Count cancellations in last 500ms
        List<CancellationRecord> recent = history.stream()
                .filter(r -> now - r.timestamp < 500)
                .toList();

        if (recent.size() >= 3) {
            // Check they're at different prices (true layering vs single large order)
            long distinctPrices = recent.stream()
                    .map(r -> Math.round(r.price * 100))
                    .distinct()
                    .count();

            if (distinctPrices >= 3) {
                long totalCancelled = recent.stream().mapToLong(r -> r.qty).sum();
                log.warn("⚠️ Layering detected for token {}: {} cancellations at {} price levels in 500ms",
                        token, recent.size(), distinctPrices);

                // We add a layering signal at the midpoint price
                double midPrice = recent.stream().mapToDouble(r -> r.price).average().orElse(0);
                signals.add(MarketSignal.builder()
                        .signalType(MarketSignal.SignalType.SPOOFING_SUSPECTED)
                        .token(token)
                        .price(midPrice)
                        .quantity(totalCancelled)
                        .confidence(0.75)
                        .timestamp(Instant.now())
                        .description(String.format(
                                "Layering: %d cancels at %d levels in <500ms, total %d qty",
                                recent.size(), distinctPrices, totalCancelled))
                        .build());
            }
        }

        return signals;
    }

    // ── Inner types ──────────────────────────────────────────────────────

    private static class PlacedOrder {
        final double price;
        final long quantity;
        final OrderEvent.Side side;
        final long placedAt;

        PlacedOrder(double price, long quantity, OrderEvent.Side side, long placedAt) {
            this.price = price;
            this.quantity = quantity;
            this.side = side;
            this.placedAt = placedAt;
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

        public long getPlacedAt() {
            return placedAt;
        }
    }

    private static class CancellationRecord {
        final double price;
        final long qty;
        final OrderEvent.Side side;
        final long timestamp;

        CancellationRecord(double price, long qty, OrderEvent.Side side, long timestamp) {
            this.price = price;
            this.qty = qty;
            this.side = side;
            this.timestamp = timestamp;
        }

        public double getPrice() {
            return price;
        }

        public long getQty() {
            return qty;
        }

        public OrderEvent.Side getSide() {
            return side;
        }

        public long getTimestamp() {
            return timestamp;
        }
    }
}
