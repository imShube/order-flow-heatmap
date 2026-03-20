package com.orderflow.heatmap;

import com.orderflow.heatmap.algorithm.OFICalculator;
import com.orderflow.heatmap.algorithm.VPINCalculator;
import com.orderflow.heatmap.config.AlgorithmProperties;
import com.orderflow.heatmap.kite.KiteBinaryParser;
import com.orderflow.heatmap.model.DepthLevel;
import com.orderflow.heatmap.model.MarketDepthSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Unit tests for core algorithms.
 * These run without Spring context for speed.
 */
class AlgorithmTest {

    private AlgorithmProperties props;
    private OFICalculator ofiCalculator;
    private VPINCalculator vpinCalculator;
    private KiteBinaryParser parser;

    @BeforeEach
    void setup() {
        props = new AlgorithmProperties();
        ofiCalculator = new OFICalculator(props);
        vpinCalculator = new VPINCalculator(props);
        parser = new KiteBinaryParser();
    }

    @Test
    @DisplayName("OFI should return 0 for first snapshot (no previous)")
    void ofiFirstSnapshot() {
        MarketDepthSnapshot snap = buildSnapshot(100.0, List.of(500L, 300L), List.of(400L, 200L));
        double ofi = ofiCalculator.calculate(snap);
        assertThat(ofi).isEqualTo(0.0);
    }

    @Test
    @DisplayName("OFI should be positive when bid quantity increases")
    void ofiPositiveWhenBidsIncrease() {
        MarketDepthSnapshot snap1 = buildSnapshot(100.0, List.of(500L, 300L), List.of(400L, 200L));
        MarketDepthSnapshot snap2 = buildSnapshot(100.0, List.of(800L, 400L), List.of(400L, 200L));
        ofiCalculator.calculate(snap1); // Prime
        double ofi = ofiCalculator.calculate(snap2);
        assertThat(ofi).isGreaterThan(0);
    }

    @Test
    @DisplayName("OFI should be negative when ask quantity increases")
    void ofiNegativeWhenAsksIncrease() {
        MarketDepthSnapshot snap1 = buildSnapshot(100.0, List.of(500L, 300L), List.of(400L, 200L));
        MarketDepthSnapshot snap2 = buildSnapshot(100.0, List.of(500L, 300L), List.of(800L, 500L));
        ofiCalculator.calculate(snap1);
        double ofi = ofiCalculator.calculate(snap2);
        assertThat(ofi).isLessThan(0);
    }

    @Test
    @DisplayName("VPIN should start at 0")
    void vpinStartsAtZero() {
        MarketDepthSnapshot snap = buildSnapshot(100.0, List.of(500L), List.of(400L));
        snap.setVolume(0L);
        double vpin = vpinCalculator.update(snap);
        assertThat(vpin).isEqualTo(0.0);
    }

    @Test
    @DisplayName("VPIN should be between 0 and 1")
    void vpinBounded() {
        MarketDepthSnapshot prev = buildSnapshot(100.0, List.of(500L), List.of(400L));
        prev.setVolume(100_000L);
        vpinCalculator.update(prev);

        for (int i = 0; i < 200; i++) {
            MarketDepthSnapshot snap = buildSnapshot(100.0 + i * 0.5, List.of(500L), List.of(400L));
            snap.setVolume(100_000L + i * 10_000L);
            double vpin = vpinCalculator.update(snap);
            assertThat(vpin).isBetween(0.0, 1.0);
        }
    }

    @Test
    @DisplayName("Binary parser should handle empty data gracefully")
    void parserEmptyData() {
        assertThat(parser.parse(new byte[0])).isEmpty();
        assertThat(parser.parse(null)).isEmpty();
    }

    // ── Helpers ───────────────────────────────────────────────────────

    private MarketDepthSnapshot buildSnapshot(double ltp, List<Long> bidQtys, List<Long> askQtys) {
        List<DepthLevel> bids = new ArrayList<>();
        List<DepthLevel> asks = new ArrayList<>();

        double bidBase = ltp - 0.05;
        for (int i = 0; i < bidQtys.size(); i++) {
            bids.add(DepthLevel.builder()
                    .price(bidBase - i * 0.05)
                    .quantity(bidQtys.get(i))
                    .orders(5)
                    .level(i)
                    .build());
        }

        double askBase = ltp + 0.05;
        for (int i = 0; i < askQtys.size(); i++) {
            asks.add(DepthLevel.builder()
                    .price(askBase + i * 0.05)
                    .quantity(askQtys.get(i))
                    .orders(5)
                    .level(i)
                    .build());
        }

        return MarketDepthSnapshot.builder()
                .token(12345L)
                .ltp(ltp)
                .bids(bids)
                .asks(asks)
                .totalBuyQuantity(bidQtys.stream().mapToLong(Long::longValue).sum())
                .totalSellQuantity(askQtys.stream().mapToLong(Long::longValue).sum())
                .volume(0L)
                .receivedAt(Instant.now())
                .build();
    }
}
