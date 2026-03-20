package com.orderflow.heatmap.algorithm;

import com.orderflow.heatmap.config.AlgorithmProperties;
import com.orderflow.heatmap.model.DepthLevel;
import com.orderflow.heatmap.model.MarketDepthSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Multi-Level Order Flow Imbalance (OFI) Calculator.
 *
 * Based on: "The Price Impact of Order Book Events" - Cont, Kukanov & Stoikov (2014)
 * Extended by: "Multi-Level Order Flow Imbalance in a Limit Order Book" - Xu et al. (2019)
 *
 * OFI measures the net order flow pressure on price. Positive OFI = buying
 * pressure (price likely to rise), Negative = selling pressure.
 *
 * Formula for level i:
 *   e_n^bid(i) = ΔP_bid(i) × Q_bid(i) + P_bid(i) × ΔQ_bid(i) [if no price change]
 *   OFI(i) = Σ e_n^bid(i) - e_n^ask(i)
 *
 * Multi-level extension: OFI = Σ_i w_i × OFI(i)
 *   where w_i = λ^(i-1), λ ∈ [0,1] is the level decay factor
 *
 * Empirically validated: OFI explains ~65% of price impact in high-frequency data
 */
@Component
public class OFICalculator {

    private static final Logger log = LoggerFactory.getLogger(OFICalculator.class);

    private final AlgorithmProperties algorithmProperties;

    public OFICalculator(AlgorithmProperties algorithmProperties) {
        this.algorithmProperties = algorithmProperties;
    }

    // Previous snapshots per token for differential calculation
    private final Map<Long, MarketDepthSnapshot> previousSnapshots = new ConcurrentHashMap<>();

    // EMA-smoothed OFI per token
    private final Map<Long, Double> smoothedOfi = new ConcurrentHashMap<>();

    /**
     * Calculate multi-level OFI from consecutive order book snapshots.
     *
     * @param current  Latest snapshot
     * @return OFI value: positive = buy pressure, negative = sell pressure
     */
    public double calculate(MarketDepthSnapshot current) {
        MarketDepthSnapshot previous = previousSnapshots.get(current.getToken());
        previousSnapshots.put(current.getToken(), current);

        if (previous == null || current.getBids() == null || current.getAsks() == null) {
            return 0.0;
        }

        AlgorithmProperties.OfiConfig cfg = algorithmProperties.getOfi();
        int levels = Math.min(cfg.getDepthLevels(), Math.min(current.getBids().size(), current.getAsks().size()));
        double lambda = cfg.getLevelWeightDecay();

        double totalOfi = 0.0;
        double totalWeight = 0.0;

        for (int i = 0; i < levels; i++) {
            // Weight for level i: λ^i (level 0 has weight 1.0)
            double weight = Math.pow(lambda, i);
            double levelOfi = calculateLevelOFI(
                    safeGet(previous.getBids(), i),
                    safeGet(current.getBids(), i),
                    safeGet(previous.getAsks(), i),
                    safeGet(current.getAsks(), i)
            );

            totalOfi += weight * levelOfi;
            totalWeight += weight;
        }

        // Normalize by total weight
        double rawOfi = totalWeight > 0 ? totalOfi / totalWeight : 0.0;

        // Apply EMA smoothing
        double alpha = cfg.getEmaAlpha();
        double prev = smoothedOfi.getOrDefault(current.getToken(), 0.0);
        double smoothed = alpha * rawOfi + (1.0 - alpha) * prev;
        smoothedOfi.put(current.getToken(), smoothed);

        return smoothed;
    }

    /**
     * Calculate OFI for a single depth level.
     *
     * The OFI for one level is:
     *   bid_contribution - ask_contribution
     *
     * Bid contribution:
     *   +Q_bid if bid price increased (new best bid above old)
     *   +ΔQ_bid if bid price unchanged and qty increased
     *   -Q_bid if bid price decreased (old best bid removed)
     *
     * Ask contribution (symmetric, signs flipped):
     *   -Q_ask if ask price decreased
     *   -ΔQ_ask if ask price unchanged and qty increased
     *   +Q_ask if ask price increased
     */
    private double calculateLevelOFI(DepthLevel prevBid, DepthLevel currBid,
                                      DepthLevel prevAsk, DepthLevel currAsk) {
        double bidContrib = 0.0;
        double askContrib = 0.0;

        if (prevBid != null && currBid != null) {
            if (currBid.getPrice() > prevBid.getPrice()) {
                // New best bid: full quantity is positive flow
                bidContrib = currBid.getQuantity();
            } else if (currBid.getPrice() == prevBid.getPrice()) {
                // Same price: delta quantity
                bidContrib = currBid.getQuantity() - prevBid.getQuantity();
            } else {
                // Price dropped: negative flow
                bidContrib = -prevBid.getQuantity();
            }
        } else if (currBid != null) {
            bidContrib = currBid.getQuantity();
        }

        if (prevAsk != null && currAsk != null) {
            if (currAsk.getPrice() < prevAsk.getPrice()) {
                // Ask came down: negative flow (selling pressure)
                askContrib = currAsk.getQuantity();
            } else if (currAsk.getPrice() == prevAsk.getPrice()) {
                askContrib = currAsk.getQuantity() - prevAsk.getQuantity();
            } else {
                // Ask went up (offers pulled): positive for buyers
                askContrib = -prevAsk.getQuantity();
            }
        } else if (currAsk != null) {
            askContrib = currAsk.getQuantity();
        }

        return bidContrib - askContrib;
    }

    /**
     * Get per-level OFI contributions for heatmap cell coloring.
     */
    public Map<Double, Double> getLevelContributions(MarketDepthSnapshot current) {
        Map<Double, Double> contributions = new HashMap<>();
        if (current.getBids() == null) return contributions;

        for (DepthLevel bid : current.getBids()) {
            contributions.put(bid.getPrice(), (double) bid.getQuantity());
        }
        for (DepthLevel ask : current.getAsks()) {
            contributions.put(ask.getPrice(), -(double) ask.getQuantity());
        }
        return contributions;
    }

    public void reset(long token) {
        previousSnapshots.remove(token);
        smoothedOfi.remove(token);
    }

    private DepthLevel safeGet(List<DepthLevel> list, int index) {
        if (list == null || index >= list.size()) return null;
        return list.get(index);
    }
}
