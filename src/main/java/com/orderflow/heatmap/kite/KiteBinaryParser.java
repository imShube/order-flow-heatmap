package com.orderflow.heatmap.kite;

import com.orderflow.heatmap.model.DepthLevel;
import com.orderflow.heatmap.model.MarketDepthSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Parses the Zerodha Kite Connect binary ticker format.
 *
 * Binary Protocol Reference (from Kite Connect documentation):
 * Each message is a binary packet.
 * First 2 bytes = number of packets in this message.
 * For each packet:
 *   Bytes 0-1: Packet length (big-endian uint16)
 *   Bytes 2-5: Instrument token (big-endian int32)
 *   Bytes 6-9: Last trade price (int32, divide by 100)
 *   [LTP-mode ends here at 8 bytes total]
 *   Bytes 10-13: Last traded qty (int32)
 *   Bytes 14-17: Average traded price (int32, /100)
 *   Bytes 18-21: Volume (int32)
 *   Bytes 22-25: Total buy qty (int32)
 *   Bytes 26-29: Total sell qty (int32)
 *   Bytes 30-33: Open (int32, /100)
 *   Bytes 34-37: High (int32, /100)
 *   Bytes 38-41: Low (int32, /100)
 *   Bytes 42-45: Close (int32, /100)
 *   [Quote-mode ends here at 44 bytes]
 *   Bytes 46-49: Last trade time (Unix timestamp)
 *   Bytes 50-53: OI (int32)
 *   Bytes 54-57: OI day high (int32)
 *   Bytes 58-61: OI day low (int32)
 *   Bytes 62-65: Exchange timestamp (Unix timestamp)
 *   [Full-mode: 64 bytes before depth]
 *   Depth: 20 entries × 12 bytes = 240 bytes
 *     Each depth entry: quantity(int32) + price(int32,/100) + orders(int16) + padding(int16)
 *     First 10 = bids (level 0..4), next 10 = asks (level 0..4) -- wait, actually:
 *     First 5 entries = buy side depth (index 0 = best bid)
 *     Next 5 entries = sell side depth (index 0 = best ask)
 *
 * Total full packet size: 184 bytes (index 0-183)
 */
@Component
public class KiteBinaryParser {

    private static final Logger log = LoggerFactory.getLogger(KiteBinaryParser.class);

    private static final int LTP_PACKET_SIZE = 8;
    private static final int QUOTE_PACKET_SIZE = 44;
    private static final int FULL_PACKET_SIZE = 184;

    private static final double PRICE_DIVISOR = 100.0;

    /**
     * Parse a complete binary message from Kite WebSocket.
     * A single message may contain multiple instrument packets.
     *
     * @param data Raw binary data from WebSocket
     * @return List of parsed market depth snapshots
     */
    public List<MarketDepthSnapshot> parse(byte[] data) {
        List<MarketDepthSnapshot> snapshots = new ArrayList<>();

        if (data == null || data.length < 2) {
            return snapshots;
        }

        try {
            ByteBuffer buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);

            // First 2 bytes: number of packets
            short numPackets = buffer.getShort();

            for (int i = 0; i < numPackets && buffer.hasRemaining(); i++) {
                int packetLength = buffer.getShort() & 0xFFFF;

                if (packetLength < LTP_PACKET_SIZE) {
                    // Skip malformed packet
                    buffer.position(buffer.position() + packetLength);
                    continue;
                }

                byte[] packetData = new byte[packetLength];
                buffer.get(packetData);

                MarketDepthSnapshot snapshot = parsePacket(packetData);
                if (snapshot != null) {
                    snapshots.add(snapshot);
                }
            }
        } catch (Exception e) {
            log.error("Error parsing Kite binary data: {}", e.getMessage(), e);
        }

        return snapshots;
    }

    private MarketDepthSnapshot parsePacket(byte[] data) {
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);

        long token = buf.getInt() & 0xFFFFFFFFL;
        double ltp = (buf.getInt() & 0xFFFFFFFFL) / PRICE_DIVISOR;

        MarketDepthSnapshot.Builder builder = MarketDepthSnapshot.builder()
                .token(token)
                .ltp(ltp)
                .receivedAt(Instant.now());

        if (data.length < QUOTE_PACKET_SIZE) {
            // LTP mode only
            return builder.build();
        }

        // Quote mode fields
        long lastTradedQty = buf.getInt() & 0xFFFFFFFFL;
        double avgPrice = (buf.getInt() & 0xFFFFFFFFL) / PRICE_DIVISOR;
        long volume = buf.getInt() & 0xFFFFFFFFL;
        long totalBuyQty = buf.getInt() & 0xFFFFFFFFL;
        long totalSellQty = buf.getInt() & 0xFFFFFFFFL;
        double open = (buf.getInt() & 0xFFFFFFFFL) / PRICE_DIVISOR;
        double high = (buf.getInt() & 0xFFFFFFFFL) / PRICE_DIVISOR;
        double low = (buf.getInt() & 0xFFFFFFFFL) / PRICE_DIVISOR;
        double close = (buf.getInt() & 0xFFFFFFFFL) / PRICE_DIVISOR;

        builder.lastTradedQuantity(lastTradedQty)
                .averagePrice(avgPrice)
                .volume(volume)
                .totalBuyQuantity(totalBuyQty)
                .totalSellQuantity(totalSellQty)
                .open(open)
                .high(high)
                .low(low)
                .close(close)
                .netChange(ltp - close);

        if (data.length < FULL_PACKET_SIZE) {
            return builder.build();
        }

        // Full mode: timestamps, OI, depth
        long lastTradeTime = buf.getInt() & 0xFFFFFFFFL;
        long oi = buf.getInt() & 0xFFFFFFFFL;
        long oiHigh = buf.getInt() & 0xFFFFFFFFL;
        long oiLow = buf.getInt() & 0xFFFFFFFFL;
        long exchangeTimestamp = buf.getInt() & 0xFFFFFFFFL;

        builder.openInterest(oi)
               .exchangeTimestamp(Instant.ofEpochSecond(exchangeTimestamp));

        // Parse market depth: 10 levels (5 bid + 5 ask), each 12 bytes
        List<DepthLevel> bids = new ArrayList<>();
        List<DepthLevel> asks = new ArrayList<>();

        for (int i = 0; i < 10; i++) {
            long qty = buf.getInt() & 0xFFFFFFFFL;
            double price = (buf.getInt() & 0xFFFFFFFFL) / PRICE_DIVISOR;
            int orders = buf.getShort() & 0xFFFF;
            buf.getShort(); // padding

            DepthLevel level = DepthLevel.builder()
                    .price(price)
                    .quantity(qty)
                    .orders(orders)
                    .level(i % 5)
                    .build();

            if (i < 5) {
                bids.add(level);
            } else {
                asks.add(level);
            }
        }

        return builder
                .bids(bids)
                .asks(asks)
                .build();
    }
}
