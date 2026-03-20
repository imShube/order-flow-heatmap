package com.orderflow.heatmap.kite;

import com.orderflow.heatmap.model.DepthLevel;
import com.orderflow.heatmap.model.MarketDepthSnapshot;
import com.orderflow.heatmap.service.OrderBookService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Market Simulator — generates realistic fake order book ticks.
 *
 * ONLY active when: simulator.enabled=true in application.yml
 * Automatically disabled when real Kite data is flowing.
 *
 * Simulates:
 *  - Realistic price walk (mean-reverting random walk)
 *  - 5-level bid/ask depth with varying quantities
 *  - Occasional large order spikes (to test detection)
 *  - Occasional bid/ask wipe (to test cancellation detection)
 *  - Iceberg replenishment pattern
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "simulator.enabled", havingValue = "true")
public class MarketSimulator {

    private final OrderBookService orderBookService;
    private final KiteTickerClient tickerClient;

    private final Random rng = new Random(42);

    // Simulated market state
    private double price        = 22500.0;   // Starting price (NIFTY-like)
    private long   tickCount    = 0;
    private long   totalVolume  = 0;
    private double trend        = 0.0;       // Short-term trend bias

    // Iceberg simulation state
    private int    icebergCountdown = 0;
    private double icebergPrice     = 0;
    private long   icebergQty       = 0;

    @PostConstruct
    public void init() {
        log.warn("=================================================");
        log.warn("  MARKET SIMULATOR IS ACTIVE (simulator.enabled=true)");
        log.warn("  Generating fake NIFTY-like ticks at 5 ticks/sec");
        log.warn("  Set simulator.enabled=false for live Kite data");
        log.warn("=================================================");
    }

    /**
     * Fire a simulated tick every 200ms (5 ticks/second).
     * Real NSE during market hours: ~10-50 ticks/second for liquid instruments.
     */
    @Scheduled(fixedDelay = 200)
    public void tick() {
        // Don't simulate if Kite is actually connected and sending real data
        if (tickerClient.isConnected() && tickerClient.getMessagesReceived() > 10) {
            return;
        }

        tickCount++;
        totalVolume += rng.nextInt(500) + 50;

        // ── Price walk ───────────────────────────────────────────────
        // Mean-reverting with occasional momentum bursts
        trend = trend * 0.95 + (rng.nextGaussian() * 0.3);
        double move = trend + rng.nextGaussian() * 0.5;
        price = Math.round((price + move) * 20.0) / 20.0; // snap to 0.05 tick

        // Keep price in realistic range
        if (price < 22000) price = 22000 + rng.nextDouble() * 10;
        if (price > 23000) price = 23000 - rng.nextDouble() * 10;

        // ── Base spread ──────────────────────────────────────────────
        double tickSize = 0.05;
        double spread   = tickSize * (1 + rng.nextInt(3)); // 1-3 tick spread

        // ── Build 5-level depth ──────────────────────────────────────
        List<DepthLevel> bids = new ArrayList<>();
        List<DepthLevel> asks = new ArrayList<>();

        boolean largeBid   = tickCount % 47 == 0;  // large bid every ~47 ticks
        boolean largeAsk   = tickCount % 61 == 0;  // large ask every ~61 ticks
        boolean cancelWipe = tickCount % 83 == 0;  // cancellation every ~83 ticks

        // Iceberg: replenish every ~8 ticks at same price/qty
        if (icebergCountdown > 0) {
            icebergCountdown--;
        } else if (tickCount % 120 == 0) {
            icebergCountdown = 15; // will replenish 15 times
            icebergPrice = Math.round((price - tickSize * 2) * 20.0) / 20.0;
            icebergQty   = 200 + rng.nextInt(50); // consistent ~200-250 qty
        }

        for (int i = 0; i < 5; i++) {
            double bidPx = Math.round((price - spread - i * tickSize) * 20.0) / 20.0;
            double askPx = Math.round((price + spread + i * tickSize) * 20.0) / 20.0;

            // Base quantity: more at best bid/ask, less deeper
            long baseQty = 100L + rng.nextInt(400) - (i * 50L);
            if (baseQty < 20) baseQty = 20;

            long bidQty = baseQty;
            long askQty = baseQty + rng.nextInt(100) - 50;
            if (askQty < 20) askQty = 20;

            // Large order spike at level 0
            if (i == 0 && largeBid)  bidQty = 3000 + rng.nextInt(2000);
            if (i == 0 && largeAsk)  askQty = 3000 + rng.nextInt(2000);

            // Cancellation wipe: level 0 suddenly empty
            if (i == 0 && cancelWipe) bidQty = 5;

            // Iceberg at level 1
            if (i == 1 && icebergCountdown > 0
                    && Math.abs(bidPx - icebergPrice) < tickSize * 0.5) {
                bidQty = icebergQty;
            }

            bids.add(DepthLevel.builder()
                    .price(bidPx).quantity(bidQty).orders(3 + rng.nextInt(8)).level(i).build());
            asks.add(DepthLevel.builder()
                    .price(askPx).quantity(askQty).orders(3 + rng.nextInt(8)).level(i).build());
        }

        long totalBid = bids.stream().mapToLong(DepthLevel::getQuantity).sum();
        long totalAsk = asks.stream().mapToLong(DepthLevel::getQuantity).sum();

        MarketDepthSnapshot snap = MarketDepthSnapshot.builder()
                .token(256265L)          // NIFTY token
                .symbol("NIFTY50-SIM")
                .ltp(price)
                .lastTradedQuantity((long)(rng.nextInt(100) + 10))
                .averagePrice(price)
                .volume(totalVolume)
                .totalBuyQuantity(totalBid)
                .totalSellQuantity(totalAsk)
                .open(22500.0)
                .high(Math.max(22500.0, price))
                .low(Math.min(22500.0, price))
                .close(22500.0)
                .netChange(price - 22500.0)
                .openInterest(0L)
                .bids(bids)
                .asks(asks)
                .receivedAt(Instant.now())
                .exchangeTimestamp(Instant.now())
                .build();

        orderBookService.processSnapshot(snap);
    }
}