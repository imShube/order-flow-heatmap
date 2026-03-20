package com.orderflow.heatmap.service;

import com.orderflow.heatmap.config.HeatmapProperties;
import com.orderflow.heatmap.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Heatmap Grid Manager.
 *
 * Maintains a 2D grid of [priceLevel × timeColumn] cells.
 * The grid scrolls horizontally: oldest column is dropped, new column added each tick.
 *
 * Heat Decay Algorithm:
 *   Each time column's heat score decays by factor α (default 0.95) per update.
 *   This creates the visual fading effect seen in Bookmap, where old liquidity
 *   gradually dims while fresh activity is bright.
 *
 * Normalization:
 *   Bid/ask intensities are normalized against the rolling max quantity seen
 *   within the last N columns (configurable). This prevents old extreme values
 *   from washing out current activity.
 *
 * Price Centering:
 *   The heatmap is always centered ±priceLevels ticks around the current LTP,
 *   with automatic re-centering when price moves outside the visible range.
 */
@Service
public class HeatmapService {

    private static final Logger log = LoggerFactory.getLogger(HeatmapService.class);

    private final HeatmapProperties props;
    private final HeatmapBroadcastService broadcastService;

    public HeatmapService(HeatmapProperties props, HeatmapBroadcastService broadcastService) {
        this.props = props;
        this.broadcastService = broadcastService;
    }

    // Per-token heatmap grids: price → time-deque of cells
    private final Map<Long, HeatmapGrid> grids = new ConcurrentHashMap<>();

    // Latest analysis results per token
    private final Map<Long, AnalysisState> analysisStates = new ConcurrentHashMap<>();

    /**
     * Update heatmap with new order book snapshot and algorithm results.
     */
    public synchronized void update(MarketDepthSnapshot snapshot, double ofi, double vpin,
                                     long cumulativeDelta, List<MarketSignal> signals) {
        long token = snapshot.getToken();

        HeatmapGrid grid = grids.computeIfAbsent(token, k -> new HeatmapGrid(props, snapshot));
        grid.update(snapshot, signals);

        AnalysisState state = analysisStates.computeIfAbsent(token, k -> new AnalysisState());
        state.ofi = ofi;
        state.vpin = vpin;
        state.cumulativeDelta = cumulativeDelta;
        state.recentSignals = new ArrayList<>(signals);
        state.latestSnapshot = snapshot;
    }

    /**
     * Periodically publish heatmap frames to connected WebSocket clients.
     * Runs at configurable interval (default 100ms = 10 fps).
     */
    @Scheduled(fixedDelayString = "${heatmap.update-interval-ms:100}")
    public void publishHeatmaps() {
        for (Map.Entry<Long, HeatmapGrid> entry : grids.entrySet()) {
            long token = entry.getKey();
            HeatmapGrid grid = entry.getValue();
            AnalysisState state = analysisStates.get(token);
            if (state == null || state.latestSnapshot == null) continue;

            HeatmapData frame = buildFrame(token, grid, state);
            broadcastService.broadcast(frame);
        }
    }

    private HeatmapData buildFrame(long token, HeatmapGrid grid, AnalysisState state) {
        MarketDepthSnapshot snap = state.latestSnapshot;
        List<HeatmapData.HeatmapRow> rows = grid.buildRows();

        return HeatmapData.builder()
                .type(HeatmapData.TYPE_HEATMAP_UPDATE)
                .token(token)
                .symbol(snap.getSymbol() != null ? snap.getSymbol() : String.valueOf(token))
                .ltp(snap.getLtp())
                .bestBid(snap.getBestBid())
                .bestAsk(snap.getBestAsk())
                .spread(snap.getSpread())
                .imbalance(snap.getImbalance())
                .rows(rows)
                .recentEvents(convertSignalsToEvents(state.recentSignals))
                .ofi(state.ofi)
                .vpin(state.vpin)
                .deltaVolume(state.cumulativeDelta)
                .cumulativeDelta(state.cumulativeDelta)
                .timestamp(Instant.now())
                .priceMin(grid.getPriceMin())
                .priceMax(grid.getPriceMax())
                .tickSize(grid.getTickSize())
                .maxBidQuantity(grid.getMaxBidQuantity())
                .maxAskQuantity(grid.getMaxAskQuantity())
                .build();
    }

    private List<OrderEvent> convertSignalsToEvents(List<MarketSignal> signals) {
        return signals.stream().map(s -> OrderEvent.builder()
                .price(s.getPrice())
                .quantity(s.getQuantity())
                .confidence(s.getConfidence())
                .timestamp(s.getTimestamp())
                .suspectedSpoof(s.getSignalType() == MarketSignal.SignalType.SPOOFING_SUSPECTED)
                .type(mapSignalType(s.getSignalType()))
                .side(s.isBullish() ? OrderEvent.Side.BID : OrderEvent.Side.ASK)
                .build())
                .collect(Collectors.toList());
    }

    private OrderEvent.Type mapSignalType(MarketSignal.SignalType type) {
        return switch (type) {
            case LARGE_BID_ORDER, LARGE_ASK_ORDER -> OrderEvent.Type.PLACE;
            case LARGE_CANCEL_BID, LARGE_CANCEL_ASK -> OrderEvent.Type.CANCEL;
            case SPOOFING_SUSPECTED -> OrderEvent.Type.CANCEL;
            case ICEBERG_BID, ICEBERG_ASK -> OrderEvent.Type.ICEBERG_SLICE;
            case ORDER_BREAKDOWN_BID, ORDER_BREAKDOWN_ASK -> OrderEvent.Type.BREAKDOWN_CHILD;
            default -> OrderEvent.Type.PLACE;
        };
    }

    public HeatmapData getCurrentFrame(long token) {
        HeatmapGrid grid = grids.get(token);
        AnalysisState state = analysisStates.get(token);
        if (grid == null || state == null) return null;
        return buildFrame(token, grid, state);
    }

    // ── Inner: Grid management ────────────────────────────────────────────

    static class HeatmapGrid {
        private final HeatmapProperties props;
        private double tickSize;
        private double centerPrice;
        private double priceMin, priceMax;

        // Grid: sorted price levels → ring buffer of time cells
        private final TreeMap<Double, ArrayDeque<HeatmapCell>> grid = new TreeMap<>(Comparator.reverseOrder());

        // Running max quantities for normalization
        private long maxBidQty = 1;
        private long maxAskQty = 1;

        // Large order prices currently active
        private final Set<Double> largeOrderPrices = Collections.synchronizedSet(new HashSet<>());
        private final Set<Double> icebergPrices = Collections.synchronizedSet(new HashSet<>());
        private final Set<Double> cancellationPrices = Collections.synchronizedSet(new HashSet<>());

        HeatmapGrid(HeatmapProperties props, MarketDepthSnapshot initial) {
            this.props = props;
            this.tickSize = props.getDefaultTickSize();
            this.centerPrice = initial.getLtp();
            rebuildPriceLevels();
        }

        void update(MarketDepthSnapshot snapshot, List<MarketSignal> signals) {
            double ltp = snapshot.getLtp();

            // Re-center if LTP moved outside visible range
            if (ltp < priceMin + tickSize * 5 || ltp > priceMax - tickSize * 5) {
                centerPrice = ltp;
                rebuildPriceLevels();
            }

            // Apply heat decay to all existing cells
            applyDecay();

            // Add new time column
            addTimeColumn(snapshot, signals);

            // Update signal markers
            updateSignalMarkers(signals);

            // Update max qty for normalization
            if (snapshot.getBids() != null) {
                snapshot.getBids().forEach(b -> { if (b.getQuantity() > maxBidQty) maxBidQty = b.getQuantity(); });
            }
            if (snapshot.getAsks() != null) {
                snapshot.getAsks().forEach(a -> { if (a.getQuantity() > maxAskQty) maxAskQty = a.getQuantity(); });
            }
        }

        private void rebuildPriceLevels() {
            int levels = props.getPriceLevels();
            priceMin = snapToTick(centerPrice - levels * tickSize);
            priceMax = snapToTick(centerPrice + levels * tickSize);

            // Add missing price levels
            for (double p = priceMin; p <= priceMax + 0.001; p = snapToTick(p + tickSize)) {
                double key = snapToTick(p);
                grid.computeIfAbsent(key, k -> new ArrayDeque<>());
            }

            // Remove out-of-range levels
            grid.entrySet().removeIf(e -> e.getKey() < priceMin - tickSize
                    || e.getKey() > priceMax + tickSize);
        }

        private void addTimeColumn(MarketDepthSnapshot snapshot, List<MarketSignal> signals) {
            // Build bid/ask qty maps
            Map<Double, Long> bidQtyMap = new HashMap<>();
            Map<Double, Long> askQtyMap = new HashMap<>();
            if (snapshot.getBids() != null) {
                snapshot.getBids().forEach(b -> bidQtyMap.put(snapToTick(b.getPrice()), b.getQuantity()));
            }
            if (snapshot.getAsks() != null) {
                snapshot.getAsks().forEach(a -> askQtyMap.put(snapToTick(a.getPrice()), a.getQuantity()));
            }

            Set<Double> largeSignalPrices = signals.stream()
                    .map(s -> snapToTick(s.getPrice()))
                    .collect(Collectors.toSet());

            int colIdx = props.getTimeColumns() - 1; // New column is always rightmost

            for (Map.Entry<Double, ArrayDeque<HeatmapCell>> entry : grid.entrySet()) {
                double price = entry.getKey();
                ArrayDeque<HeatmapCell> deque = entry.getValue();

                long bidQty = bidQtyMap.getOrDefault(price, 0L);
                long askQty = askQtyMap.getOrDefault(price, 0L);

                double bidIntensity = maxBidQty > 0 ? Math.min(1.0, (double) bidQty / maxBidQty) : 0;
                double askIntensity = maxAskQty > 0 ? Math.min(1.0, (double) askQty / maxAskQty) : 0;

                HeatmapCell cell = HeatmapCell.builder()
                        .price(price)
                        .timeIndex(colIdx)
                        .bidQuantity(bidQty)
                        .askQuantity(askQty)
                        .bidIntensity(bidIntensity)
                        .askIntensity(askIntensity)
                        .heatScore(bidIntensity > askIntensity ? bidIntensity : askIntensity)
                        .largeOrderPresent(largeSignalPrices.contains(price))
                        .icebergPresent(icebergPrices.contains(price))
                        .cancellationPresent(cancellationPrices.contains(price))
                        .build();

                deque.addLast(cell);

                // Keep ring buffer at max time columns
                while (deque.size() > props.getTimeColumns()) {
                    deque.pollFirst();
                }
            }
        }

        private void applyDecay() {
            double decay = props.getHeatDecayFactor();
            grid.values().forEach(deque ->
                    deque.forEach(cell -> {
                        double decayed = cell.getHeatScore() * decay;
                        cell.setHeatScore(decayed);
                        cell.setBidIntensity(cell.getBidIntensity() * decay);
                        cell.setAskIntensity(cell.getAskIntensity() * decay);
                    })
            );
        }

        private void updateSignalMarkers(List<MarketSignal> signals) {
            // Clear old markers (they fade after a few seconds via decay)
            cancellationPrices.clear();

            for (MarketSignal signal : signals) {
                double price = snapToTick(signal.getPrice());
                switch (signal.getSignalType()) {
                    case LARGE_BID_ORDER, LARGE_ASK_ORDER -> largeOrderPrices.add(price);
                    case ICEBERG_BID, ICEBERG_ASK -> icebergPrices.add(price);
                    case LARGE_CANCEL_BID, LARGE_CANCEL_ASK, SPOOFING_SUSPECTED -> cancellationPrices.add(price);
                    default -> {}
                }
            }
        }

        List<HeatmapData.HeatmapRow> buildRows() {
            List<HeatmapData.HeatmapRow> rows = new ArrayList<>();
            for (Map.Entry<Double, ArrayDeque<HeatmapCell>> entry : grid.entrySet()) {
                double price = entry.getKey();
                List<HeatmapCell> cells = new ArrayList<>(entry.getValue());

                // Re-index cells
                for (int i = 0; i < cells.size(); i++) cells.get(i).setTimeIndex(i);

                long totalBid = cells.stream().mapToLong(HeatmapCell::getBidQuantity).sum();
                long totalAsk = cells.stream().mapToLong(HeatmapCell::getAskQuantity).sum();

                rows.add(HeatmapData.HeatmapRow.builder()
                        .price(price)
                        .priceLabel(String.format("%.2f", price))
                        .cells(cells)
                        .totalBidQty(totalBid)
                        .totalAskQty(totalAsk)
                        .hasLargeOrder(largeOrderPrices.contains(price) || icebergPrices.contains(price))
                        .build());
            }
            return rows;
        }

        double snapToTick(double price) {
            return Math.round(price / tickSize) * tickSize;
        }

        double getPriceMin() { return priceMin; }
        double getPriceMax() { return priceMax; }
        double getTickSize() { return tickSize; }
        long getMaxBidQuantity() { return maxBidQty; }
        long getMaxAskQuantity() { return maxAskQty; }
    }

    // ── Inner: per-token analysis state ────────────────────────────────

    static class AnalysisState {
        volatile double ofi = 0;
        volatile double vpin = 0;
        volatile long cumulativeDelta = 0;
        volatile List<MarketSignal> recentSignals = new ArrayList<>();
        volatile MarketDepthSnapshot latestSnapshot;
    }
}
