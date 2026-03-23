package com.orderflow.heatmap.service;

import com.orderflow.heatmap.config.HeatmapProperties;
import com.orderflow.heatmap.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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

     @Autowired
    private HeatmapProperties props;
 
    @Autowired
    private HeatmapBroadcastService broadcastService;
 
    private final Map<Long, HeatmapGrid>   grids          = new ConcurrentHashMap<>();
    private final Map<Long, AnalysisState> analysisStates = new ConcurrentHashMap<>();
    private final Map<Long, Long>          lastPublishedAt = new ConcurrentHashMap<>();
 
    public void update(MarketDepthSnapshot snapshot, double ofi, double vpin,
                       long cumulativeDelta, List<MarketSignal> signals) {
        long token = snapshot.getToken();
 
        HeatmapGrid grid = grids.computeIfAbsent(token, k -> new HeatmapGrid(props, snapshot));
        grid.update(snapshot, signals);
 
        AnalysisState state = analysisStates.computeIfAbsent(token, k -> new AnalysisState());
        state.ofi             = ofi;
        state.vpin            = vpin;
        state.cumulativeDelta = cumulativeDelta;
        state.recentSignals   = new ArrayList<>(signals);
        state.latestSnapshot  = snapshot;
        state.lastUpdatedAt   = System.currentTimeMillis();
    }
 
    /**
     * Publish heatmap frames at up to 10fps.
     * Skips tokens where no new Kite tick arrived since last publish.
     */
    @Scheduled(fixedDelayString = "${heatmap.update-interval-ms:100}")
    public void publishHeatmaps() {
        if (broadcastService == null) return; // safety guard during startup
        long now = System.currentTimeMillis();
 
        for (Map.Entry<Long, HeatmapGrid> entry : grids.entrySet()) {
            long token = entry.getKey();
            AnalysisState state = analysisStates.get(token);
            if (state == null || state.latestSnapshot == null) continue;
 
            long lastPublished = lastPublishedAt.getOrDefault(token, 0L);
            if (state.lastUpdatedAt <= lastPublished) continue;
 
            HeatmapData frame = buildFrame(token, entry.getValue(), state);
            broadcastService.broadcast(frame);
            lastPublishedAt.put(token, now);
        }
    }
 
    private HeatmapData buildFrame(long token, HeatmapGrid grid, AnalysisState state) {
        MarketDepthSnapshot snap = state.latestSnapshot;
        return HeatmapData.builder()
                .type(HeatmapData.TYPE_HEATMAP_UPDATE)
                .token(token)
                .symbol(snap.getSymbol() != null ? snap.getSymbol() : String.valueOf(token))
                .ltp(snap.getLtp())
                .bestBid(snap.getBestBid())
                .bestAsk(snap.getBestAsk())
                .spread(snap.getSpread())
                .imbalance(snap.getImbalance())
                .rows(grid.buildRows())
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
        switch (type) {
            case LARGE_BID_ORDER:
            case LARGE_ASK_ORDER:      return OrderEvent.Type.PLACE;
            case LARGE_CANCEL_BID:
            case LARGE_CANCEL_ASK:     return OrderEvent.Type.CANCEL;
            case SPOOFING_SUSPECTED:   return OrderEvent.Type.CANCEL;
            case ICEBERG_BID:
            case ICEBERG_ASK:          return OrderEvent.Type.ICEBERG_SLICE;
            case ORDER_BREAKDOWN_BID:
            case ORDER_BREAKDOWN_ASK:  return OrderEvent.Type.BREAKDOWN_CHILD;
            default:                   return OrderEvent.Type.PLACE;
        }
    }
 
    public HeatmapData getCurrentFrame(long token) {
        HeatmapGrid grid = grids.get(token);
        AnalysisState state = analysisStates.get(token);
        if (grid == null || state == null) return null;
        return buildFrame(token, grid, state);
    }
 
    // ── Inner: Grid ───────────────────────────────────────────────────
 
    static class HeatmapGrid {
        private HeatmapProperties props;
        private double tickSize;
        private double centerPrice;
        private double priceMin, priceMax;
 
        private final TreeMap<Double, ArrayDeque<HeatmapCell>> grid =
                new TreeMap<>(Comparator.reverseOrder());
 
        private long maxBidQty = 1;
        private long maxAskQty = 1;
 
        private final Set<Double> largeOrderPrices   = Collections.synchronizedSet(new HashSet<>());
        private final Set<Double> icebergPrices      = Collections.synchronizedSet(new HashSet<>());
        private final Set<Double> cancellationPrices = Collections.synchronizedSet(new HashSet<>());
 
        HeatmapGrid(HeatmapProperties props, MarketDepthSnapshot initial) {
            this.props       = props;
            this.tickSize    = props.getDefaultTickSize();
            this.centerPrice = initial.getLtp();
            rebuildPriceLevels();
        }
 
        void update(MarketDepthSnapshot snapshot, List<MarketSignal> signals) {
            double ltp = snapshot.getLtp();
            if (ltp < priceMin + tickSize * 5 || ltp > priceMax - tickSize * 5) {
                centerPrice = ltp;
                rebuildPriceLevels();
            }
            applyDecay();
            addTimeColumn(snapshot, signals);
            updateSignalMarkers(signals);
 
            if (snapshot.getBids() != null)
                snapshot.getBids().forEach(b -> { if (b.getQuantity() > maxBidQty) maxBidQty = b.getQuantity(); });
            if (snapshot.getAsks() != null)
                snapshot.getAsks().forEach(a -> { if (a.getQuantity() > maxAskQty) maxAskQty = a.getQuantity(); });
        }
 
        private void rebuildPriceLevels() {
            int levels = props.getPriceLevels();
            priceMin = snapToTick(centerPrice - levels * tickSize);
            priceMax = snapToTick(centerPrice + levels * tickSize);
            for (double p = priceMin; p <= priceMax + 0.001; p = snapToTick(p + tickSize))
                grid.computeIfAbsent(snapToTick(p), k -> new ArrayDeque<>());
            grid.entrySet().removeIf(e -> e.getKey() < priceMin - tickSize || e.getKey() > priceMax + tickSize);
        }
 
        private void addTimeColumn(MarketDepthSnapshot snapshot, List<MarketSignal> signals) {
            Map<Double, Long> bidMap = new HashMap<>();
            Map<Double, Long> askMap = new HashMap<>();
            if (snapshot.getBids() != null)
                snapshot.getBids().forEach(b -> bidMap.put(snapToTick(b.getPrice()), b.getQuantity()));
            if (snapshot.getAsks() != null)
                snapshot.getAsks().forEach(a -> askMap.put(snapToTick(a.getPrice()), a.getQuantity()));
 
            Set<Double> largePrices = signals.stream()
                    .map(s -> snapToTick(s.getPrice()))
                    .collect(Collectors.toSet());
 
            for (Map.Entry<Double, ArrayDeque<HeatmapCell>> entry : grid.entrySet()) {
                double price = entry.getKey();
                ArrayDeque<HeatmapCell> deque = entry.getValue();
                long bidQty = bidMap.getOrDefault(price, 0L);
                long askQty = askMap.getOrDefault(price, 0L);
                double bi = maxBidQty > 0 ? Math.min(1.0, (double) bidQty / maxBidQty) : 0;
                double ai = maxAskQty > 0 ? Math.min(1.0, (double) askQty / maxAskQty) : 0;
 
                deque.addLast(HeatmapCell.builder()
                        .price(price).timeIndex(deque.size())
                        .bidQuantity(bidQty).askQuantity(askQty)
                        .bidIntensity(bi).askIntensity(ai)
                        .heatScore(Math.max(bi, ai))
                        .largeOrderPresent(largePrices.contains(price))
                        .icebergPresent(icebergPrices.contains(price))
                        .cancellationPresent(cancellationPrices.contains(price))
                        .build());
 
                while (deque.size() > props.getTimeColumns()) deque.pollFirst();
            }
        }
 
        private void applyDecay() {
            double decay = props.getHeatDecayFactor();
            grid.values().forEach(deque -> deque.forEach(cell -> {
                cell.setHeatScore(cell.getHeatScore() * decay);
                cell.setBidIntensity(cell.getBidIntensity() * decay);
                cell.setAskIntensity(cell.getAskIntensity() * decay);
            }));
        }
 
        private void updateSignalMarkers(List<MarketSignal> signals) {
            cancellationPrices.clear();
            for (MarketSignal s : signals) {
                double p = snapToTick(s.getPrice());
                switch (s.getSignalType()) {
                    case LARGE_BID_ORDER: case LARGE_ASK_ORDER:
                        largeOrderPrices.add(p); break;
                    case ICEBERG_BID: case ICEBERG_ASK:
                        icebergPrices.add(p); break;
                    case LARGE_CANCEL_BID: case LARGE_CANCEL_ASK: case SPOOFING_SUSPECTED:
                        cancellationPrices.add(p); break;
                    default: break;
                }
            }
        }
 
        List<HeatmapData.HeatmapRow> buildRows() {
            List<HeatmapData.HeatmapRow> rows = new ArrayList<>();
            for (Map.Entry<Double, ArrayDeque<HeatmapCell>> entry : grid.entrySet()) {
                double price = entry.getKey();
                List<HeatmapCell> cells = new ArrayList<>(entry.getValue());
                for (int i = 0; i < cells.size(); i++) cells.get(i).setTimeIndex(i);
                rows.add(HeatmapData.HeatmapRow.builder()
                        .price(price)
                        .priceLabel(String.format("%.2f", price))
                        .cells(cells)
                        .totalBidQty(cells.stream().mapToLong(HeatmapCell::getBidQuantity).sum())
                        .totalAskQty(cells.stream().mapToLong(HeatmapCell::getAskQuantity).sum())
                        .hasLargeOrder(largeOrderPrices.contains(price) || icebergPrices.contains(price))
                        .build());
            }
            return rows;
        }
 
        double snapToTick(double price) { return Math.round(price / tickSize) * tickSize; }
 
        double getPriceMin()       { return priceMin; }
        double getPriceMax()       { return priceMax; }
        double getTickSize()       { return tickSize; }
        long   getMaxBidQuantity() { return maxBidQty; }
        long   getMaxAskQuantity() { return maxAskQty; }
    }
 
    // ── Inner: per-token analysis state ──────────────────────────────
 
    static class AnalysisState {
        volatile double              ofi             = 0;
        volatile double              vpin            = 0;
        volatile long                cumulativeDelta = 0;
        volatile List<MarketSignal>  recentSignals   = new ArrayList<>();
        volatile MarketDepthSnapshot latestSnapshot;
        volatile long                lastUpdatedAt   = 0;
    }
}
