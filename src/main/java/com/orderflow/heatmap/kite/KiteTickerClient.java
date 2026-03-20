package com.orderflow.heatmap.kite;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orderflow.heatmap.config.KiteProperties;
import com.orderflow.heatmap.model.MarketDepthSnapshot;
import com.orderflow.heatmap.service.OrderBookService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import okhttp3.*;
import okio.ByteString;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Zerodha Kite Connect WebSocket Ticker Client.
 *
 * Connects to wss://ws.kite.trade/ and streams full market depth for
 * subscribed instruments. Implements:
 *  - Automatic reconnection with exponential backoff
 *  - Heartbeat / ping monitoring
 *  - Full/quote/ltp subscription modes
 *
 * Kite WebSocket Protocol:
 *  - Send text message to subscribe: {"a":"subscribe","v":[256265,738561]}
 *  - Send text message to set mode: {"a":"mode","v":["full",[256265,738561]]}
 *  - Receive binary: multi-packet format (see KiteBinaryParser)
 *  - Receive text: {"type":"order"} for order updates (not used here)
 */
@Service
public class KiteTickerClient {

    private static final Logger log = LoggerFactory.getLogger(KiteTickerClient.class);

    private static final String MODE_FULL = "full";
    private static final String MODE_QUOTE = "quote";
    private static final String MODE_LTP = "ltp";

    private static final int MAX_RECONNECT_ATTEMPTS = 10;
    private static final long INITIAL_RECONNECT_DELAY_MS = 1000;
    private static final long MAX_RECONNECT_DELAY_MS = 30000;

    private final KiteProperties kiteProperties;
    private final KiteBinaryParser binaryParser;
    private final OrderBookService orderBookService;
    private final ObjectMapper objectMapper;

    private OkHttpClient wsClient;
    private WebSocket webSocket;

    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean intentionalClose = new AtomicBoolean(false);
    private final AtomicInteger reconnectAttempts = new AtomicInteger(0);
    private final AtomicLong lastMessageTime = new AtomicLong(0);
    private final AtomicLong messagesReceived = new AtomicLong(0);

    public KiteTickerClient(KiteProperties kiteProperties, KiteBinaryParser binaryParser, OrderBookService orderBookService, ObjectMapper objectMapper) {
        this.kiteProperties = kiteProperties;
        this.binaryParser = binaryParser;
        this.orderBookService = orderBookService;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        wsClient = new OkHttpClient.Builder()
                .readTimeout(0, TimeUnit.MILLISECONDS)  // No read timeout for WebSocket
                .connectTimeout(10, TimeUnit.SECONDS)
                .pingInterval(30, TimeUnit.SECONDS)
                .build();

        if (kiteProperties.getAccessToken() != null
                && !kiteProperties.getAccessToken().isEmpty()) {
            connect();
        } else {
            log.warn("No access token configured. Connect to /api/auth/login first.");
        }
    }

    /**
     * Connect to Kite WebSocket ticker.
     * Called automatically on startup if access token is available,
     * or manually after authentication.
     */
    public synchronized void connect() {
        if (connected.get()) {
            log.info("Already connected to Kite ticker.");
            return;
        }

        String url = kiteProperties.getTickerUrl()
                + "?api_key=" + kiteProperties.getApiKey()
                + "&access_token=" + kiteProperties.getAccessToken();

        Request request = new Request.Builder()
                .url(url)
                .addHeader("X-Kite-Version", "3")
                .build();

        intentionalClose.set(false);
        webSocket = wsClient.newWebSocket(request, new KiteWebSocketListener());

        log.info("Initiating connection to Kite WebSocket ticker...");
    }

    /**
     * Subscribe to instruments in full mode (5-level depth).
     */
    private void subscribeInstruments() {
        List<Long> tokens = kiteProperties.getSubscribedTokens();
        if (tokens == null || tokens.isEmpty()) {
            log.warn("No instruments configured for subscription.");
            return;
        }

        try {
            // Step 1: Subscribe to tokens
            Map<String, Object> subscribeMsg = new LinkedHashMap<>();
            subscribeMsg.put("a", "subscribe");
            subscribeMsg.put("v", tokens);
            sendText(objectMapper.writeValueAsString(subscribeMsg));

            // Step 2: Set mode to "full" for 5-level depth
            Map<String, Object> modeMsg = new LinkedHashMap<>();
            modeMsg.put("a", "mode");
            modeMsg.put("v", List.of(MODE_FULL, tokens));
            sendText(objectMapper.writeValueAsString(modeMsg));

            log.info("Subscribed to {} instruments in '{}' mode: {}", tokens.size(), MODE_FULL, tokens);

        } catch (Exception e) {
            log.error("Failed to subscribe instruments: {}", e.getMessage(), e);
        }
    }

    /**
     * Add new instruments to subscription at runtime.
     */
    public void subscribe(List<Long> tokens) {
        kiteProperties.getSubscribedTokens().addAll(tokens);
        if (connected.get()) {
            try {
                Map<String, Object> subscribeMsg = new LinkedHashMap<>();
                subscribeMsg.put("a", "subscribe");
                subscribeMsg.put("v", tokens);
                sendText(objectMapper.writeValueAsString(subscribeMsg));

                Map<String, Object> modeMsg = new LinkedHashMap<>();
                modeMsg.put("a", "mode");
                modeMsg.put("v", List.of(MODE_FULL, tokens));
                sendText(objectMapper.writeValueAsString(modeMsg));
            } catch (Exception e) {
                log.error("Failed to subscribe: {}", e.getMessage());
            }
        }
    }

    /**
     * Check WebSocket health and reconnect if dead.
     * Runs every 30 seconds.
     */
    @Scheduled(fixedDelay = 30000)
    public void healthCheck() {
        if (!connected.get() && !intentionalClose.get()) {
            log.warn("WebSocket not connected. Attempting reconnect...");
            reconnectWithBackoff();
        }

        long timeSinceLastMessage = System.currentTimeMillis() - lastMessageTime.get();
        if (connected.get() && lastMessageTime.get() > 0 && timeSinceLastMessage > 60000) {
            log.warn("No messages for {}ms - connection may be stale. Reconnecting.", timeSinceLastMessage);
            disconnect();
            reconnectWithBackoff();
        }
    }

    private void reconnectWithBackoff() {
        int attempt = reconnectAttempts.incrementAndGet();
        if (attempt > MAX_RECONNECT_ATTEMPTS) {
            log.error("Max reconnection attempts reached. Manual intervention required.");
            return;
        }

        long delay = Math.min(
                INITIAL_RECONNECT_DELAY_MS * (long) Math.pow(2, attempt - 1),
                MAX_RECONNECT_DELAY_MS
        );

        log.info("Reconnect attempt {} in {}ms", attempt, delay);

        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }

        if (kiteProperties.getAccessToken() != null && !kiteProperties.getAccessToken().isEmpty()) {
            connect();
        }
    }

    private synchronized void sendText(String message) {
        if (webSocket != null && connected.get()) {
            webSocket.send(message);
        }
    }

    public synchronized void disconnect() {
        intentionalClose.set(true);
        if (webSocket != null) {
            webSocket.close(1000, "Client disconnecting");
        }
        connected.set(false);
    }

    @PreDestroy
    public void shutdown() {
        disconnect();
        if (wsClient != null) {
            wsClient.dispatcher().executorService().shutdown();
        }
    }

    public boolean isConnected() {
        return connected.get();
    }

    public long getMessagesReceived() {
        return messagesReceived.get();
    }

    // ── WebSocket Listener ─────────────────────────────────────────────

    private class KiteWebSocketListener extends WebSocketListener {

        @Override
        public void onOpen(WebSocket webSocket, Response response) {
            connected.set(true);
            reconnectAttempts.set(0);
            lastMessageTime.set(System.currentTimeMillis());
            log.info("✅ Connected to Kite WebSocket ticker. HTTP {}", response.code());
            subscribeInstruments();
        }

        @Override
        public void onMessage(WebSocket webSocket, ByteString bytes) {
            lastMessageTime.set(System.currentTimeMillis());
            messagesReceived.incrementAndGet();

            List<MarketDepthSnapshot> snapshots = binaryParser.parse(bytes.toByteArray());
            snapshots.forEach(orderBookService::processSnapshot);
        }

        @Override
        public void onMessage(WebSocket webSocket, String text) {
            lastMessageTime.set(System.currentTimeMillis());
            // Kite sends text for order updates and connection events
            log.debug("Text message from Kite: {}", text);
        }

        @Override
        public void onClosing(WebSocket webSocket, int code, String reason) {
            log.info("Kite WebSocket closing: {} - {}", code, reason);
            connected.set(false);
        }

        @Override
        public void onClosed(WebSocket webSocket, int code, String reason) {
            connected.set(false);
            log.info("Kite WebSocket closed: {} - {}", code, reason);

            if (!intentionalClose.get()) {
                reconnectWithBackoff();
            }
        }

        @Override
        public void onFailure(WebSocket webSocket, Throwable t, Response response) {
            connected.set(false);
            log.error("Kite WebSocket failure: {} | Response: {}",
                    t.getMessage(), response != null ? response.code() : "null");

            if (!intentionalClose.get()) {
                reconnectWithBackoff();
            }
        }
    }
}
