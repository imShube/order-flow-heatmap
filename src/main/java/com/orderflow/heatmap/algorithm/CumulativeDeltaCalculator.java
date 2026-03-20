package com.orderflow.heatmap.algorithm;

import com.orderflow.heatmap.model.MarketDepthSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Cumulative Delta Volume Calculator.
 *
 * Cumulative Delta = Σ(Buy Volume - Sell Volume) over a session or bar.
 *
 * Volume classification uses a simplified Lee-Ready tick rule:
 *  - If LTP >= BestAsk → buyer-initiated (aggressor is buyer)
 *  - If LTP <= BestBid → seller-initiated (aggressor is seller)
 *  - Otherwise → neutral (split equally)
 *
 * Divergence between price and cumulative delta is a leading indicator:
 *  - Price rising + delta falling → bearish divergence (sellers absorbing)
 *  - Price falling + delta rising → bullish divergence (buyers absorbing)
 *
 * Reference: "Order Flow and the Formation of Dealer Bid-Ask Spreads"
 *              - Huang & Stoll (1997)
 */
@Component
public class CumulativeDeltaCalculator {

    private static final Logger log = LoggerFactory.getLogger(CumulativeDeltaCalculator.class);

    private final Map<Long, Long> cumulativeDelta = new ConcurrentHashMap<>();
    private final Map<Long, Long> sessionBuyVolume = new ConcurrentHashMap<>();
    private final Map<Long, Long> sessionSellVolume = new ConcurrentHashMap<>();
    private final Map<Long, MarketDepthSnapshot> prevSnapshots = new ConcurrentHashMap<>();

    /**
     * Update and return cumulative delta for this token.
     *
     * @return Cumulative delta (positive = net buying, negative = net selling)
     */
    public long update(MarketDepthSnapshot snapshot) {
        MarketDepthSnapshot prev = prevSnapshots.get(snapshot.getToken());
        prevSnapshots.put(snapshot.getToken(), snapshot);

        if (prev == null) {
            return 0;
        }

        long volumeDelta = snapshot.getVolume() - prev.getVolume();
        if (volumeDelta <= 0) {
            return cumulativeDelta.getOrDefault(snapshot.getToken(), 0L);
        }

        // Lee-Ready classification
        long buyVol, sellVol;
        if (snapshot.getLtp() >= snapshot.getBestAsk() - 0.001) {
            // Buyer aggressor
            buyVol = volumeDelta;
            sellVol = 0;
        } else if (snapshot.getLtp() <= snapshot.getBestBid() + 0.001) {
            // Seller aggressor
            buyVol = 0;
            sellVol = volumeDelta;
        } else {
            // Inside spread - split by OBI (order book imbalance)
            double imbalance = snapshot.getImbalance();
            double buyFraction = 0.5 + 0.5 * imbalance;
            buyVol = Math.round(volumeDelta * buyFraction);
            sellVol = volumeDelta - buyVol;
        }

        sessionBuyVolume.merge(snapshot.getToken(), buyVol, Long::sum);
        sessionSellVolume.merge(snapshot.getToken(), sellVol, Long::sum);

        long delta = cumulativeDelta.merge(snapshot.getToken(), buyVol - sellVol, Long::sum);
        return delta;
    }

    public long getCumulativeDelta(long token) {
        return cumulativeDelta.getOrDefault(token, 0L);
    }

    public long getSessionBuyVolume(long token) {
        return sessionBuyVolume.getOrDefault(token, 0L);
    }

    public long getSessionSellVolume(long token) {
        return sessionSellVolume.getOrDefault(token, 0L);
    }

    public long getDeltaVolume(long token) {
        return getSessionBuyVolume(token) - getSessionSellVolume(token);
    }

    public void resetSession(long token) {
        cumulativeDelta.put(token, 0L);
        sessionBuyVolume.put(token, 0L);
        sessionSellVolume.put(token, 0L);
    }
}
