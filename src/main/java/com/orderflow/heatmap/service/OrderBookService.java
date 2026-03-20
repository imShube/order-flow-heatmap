package com.orderflow.heatmap.service;

import com.orderflow.heatmap.algorithm.*;
import com.orderflow.heatmap.model.MarketDepthSnapshot;
import com.orderflow.heatmap.model.MarketSignal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central order book processing service.
 *
 * Pipeline:
 *   Kite WebSocket → Binary Parse → [OrderBookService]
 *       → OFI Calculator
 *       → VPIN Calculator
 *       → CumulativeDelta Calculator
 *       → LargeOrder Detector
 *       → Cancellation Detector
 *       → HeatmapService (aggregation)
 *       → WebSocket Broadcaster
 */
@Service
public class OrderBookService {

    private static final Logger log = LoggerFactory.getLogger(OrderBookService.class);

    private final OFICalculator ofiCalculator;
    private final VPINCalculator vpinCalculator;
    private final LargeOrderDetector largeOrderDetector;
    private final CancellationDetector cancellationDetector;
    private final CumulativeDeltaCalculator cumulativeDeltaCalculator;
    private final HeatmapService heatmapService;
    private final SignalBroadcastService signalBroadcastService;

    public OrderBookService(OFICalculator ofiCalculator, VPINCalculator vpinCalculator, LargeOrderDetector largeOrderDetector, CancellationDetector cancellationDetector, CumulativeDeltaCalculator cumulativeDeltaCalculator, HeatmapService heatmapService, SignalBroadcastService signalBroadcastService) {
        this.ofiCalculator = ofiCalculator;
        this.vpinCalculator = vpinCalculator;
        this.largeOrderDetector = largeOrderDetector;
        this.cancellationDetector = cancellationDetector;
        this.cumulativeDeltaCalculator = cumulativeDeltaCalculator;
        this.heatmapService = heatmapService;
        this.signalBroadcastService = signalBroadcastService;
    }

    // Latest processed snapshots per token
    private final Map<Long, MarketDepthSnapshot> latestSnapshots = new ConcurrentHashMap<>();

    // Per-token tick counter for stats
    private final Map<Long, Long> tickCounts = new ConcurrentHashMap<>();

    /**
     * Entry point: process a new market depth snapshot from Kite.
     * Annotated @Async to process off the WebSocket receiver thread.
     */
    @Async("marketDataExecutor")
    public void processSnapshot(MarketDepthSnapshot snapshot) {
        long start = System.nanoTime();

        try {
            latestSnapshots.put(snapshot.getToken(), snapshot);
            tickCounts.merge(snapshot.getToken(), 1L, Long::sum);

            // 1. Calculate OFI (Order Flow Imbalance)
            double ofi = ofiCalculator.calculate(snapshot);

            // 2. Update VPIN
            double vpin = vpinCalculator.update(snapshot);

            // 3. Update cumulative delta
            long cumulativeDelta = cumulativeDeltaCalculator.update(snapshot);

            // 4. Detect large orders and iceberg patterns
            List<MarketSignal> largeOrderSignals = largeOrderDetector.detect(snapshot);

            // 5. Detect cancellations and spoofing
            List<MarketSignal> cancellationSignals = cancellationDetector.detect(snapshot);

            // 6. Collect all signals
            List<MarketSignal> allSignals = new ArrayList<>();
            allSignals.addAll(largeOrderSignals);
            allSignals.addAll(cancellationSignals);

            // 7. Update heatmap with this snapshot
            heatmapService.update(snapshot, ofi, vpin, cumulativeDelta, allSignals);

            // 8. Broadcast high-priority signals immediately (don't wait for heatmap interval)
            List<MarketSignal> highPrioritySignals = allSignals.stream()
                    .filter(s -> s.getConfidence() >= 0.75)
                    .toList();
            if (!highPrioritySignals.isEmpty()) {
                signalBroadcastService.broadcastSignals(snapshot.getToken(), highPrioritySignals);
            }

            long elapsed = (System.nanoTime() - start) / 1_000;
            if (elapsed > 5000) { // Warn if processing > 5ms
                log.warn("Slow snapshot processing for token {}: {}µs", snapshot.getToken(), elapsed);
            }

        } catch (Exception e) {
            log.error("Error processing snapshot for token {}: {}", snapshot.getToken(), e.getMessage(), e);
        }
    }

    public MarketDepthSnapshot getLatestSnapshot(long token) {
        return latestSnapshots.get(token);
    }

    public Map<Long, MarketDepthSnapshot> getAllLatestSnapshots() {
        return Map.copyOf(latestSnapshots);
    }

    public long getTickCount(long token) {
        return tickCounts.getOrDefault(token, 0L);
    }
}
