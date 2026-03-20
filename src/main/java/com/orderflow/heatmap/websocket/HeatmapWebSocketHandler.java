package com.orderflow.heatmap.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket handler for heatmap data streaming to browser clients.
 *
 * Protocol:
 *  Client → Server: {"action":"subscribe","token":256265}
 *  Client → Server: {"action":"unsubscribe","token":256265}
 *  Server → Client: HeatmapData JSON (see HeatmapData model)
 *  Server → Client: MarketSignal JSON for high-priority alerts
 */
@Component
public class HeatmapWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(HeatmapWebSocketHandler.class);

    private final ObjectMapper objectMapper;

    public HeatmapWebSocketHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    // All connected sessions
    private final Set<WebSocketSession> sessions = ConcurrentHashMap.newKeySet();

    // Session → set of subscribed token IDs
    private final Map<String, Set<Long>> sessionSubscriptions = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.add(session);
        sessionSubscriptions.put(session.getId(), ConcurrentHashMap.newKeySet());
        log.info("WebSocket client connected: {} | Total sessions: {}", session.getId(), sessions.size());

        // Send welcome / init message
        try {
            Map<String, Object> welcome = Map.of(
                    "type", "CONNECTED",
                    "sessionId", session.getId(),
                    "message", "Connected to Order Flow Heatmap. Send {action:subscribe, token:XXXXXX} to start."
            );
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(welcome)));
        } catch (IOException e) {
            log.error("Error sending welcome message: {}", e.getMessage());
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> msg = objectMapper.readValue(message.getPayload(), Map.class);
            String action = (String) msg.get("action");

            if ("subscribe".equals(action)) {
                Number tokenNum = (Number) msg.get("token");
                if (tokenNum != null) {
                    long token = tokenNum.longValue();
                    sessionSubscriptions.get(session.getId()).add(token);
                    log.info("Session {} subscribed to token {}", session.getId(), token);
                }
            } else if ("unsubscribe".equals(action)) {
                Number tokenNum = (Number) msg.get("token");
                if (tokenNum != null) {
                    sessionSubscriptions.get(session.getId()).remove(tokenNum.longValue());
                }
            } else if ("ping".equals(action)) {
                session.sendMessage(new TextMessage("{\"type\":\"pong\"}"));
            }
        } catch (Exception e) {
            log.error("Error handling client message: {}", e.getMessage());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
        sessionSubscriptions.remove(session.getId());
        log.info("WebSocket client disconnected: {} | Remaining: {}", session.getId(), sessions.size());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.error("Transport error for session {}: {}", session.getId(), exception.getMessage());
        sessions.remove(session);
        sessionSubscriptions.remove(session.getId());
    }

    /**
     * Broadcast a JSON message to all connected clients.
     * Called by HeatmapBroadcastService at regular intervals.
     */
    public void broadcastToAll(String jsonMessage) {
        TextMessage msg = new TextMessage(jsonMessage);
        sessions.removeIf(session -> {
            if (!session.isOpen()) return true;
            try {
                synchronized (session) {
                    session.sendMessage(msg);
                }
                return false;
            } catch (IOException e) {
                log.warn("Failed to send to session {}: {} - removing", session.getId(), e.getMessage());
                return true;
            }
        });
    }

    /**
     * Broadcast to only sessions subscribed to a specific token.
     */
    public void broadcastToToken(long token, String jsonMessage) {
        TextMessage msg = new TextMessage(jsonMessage);
        sessions.forEach(session -> {
            Set<Long> subs = sessionSubscriptions.get(session.getId());
            if (subs != null && subs.contains(token) && session.isOpen()) {
                try {
                    synchronized (session) {
                        session.sendMessage(msg);
                    }
                } catch (IOException e) {
                    log.warn("Failed to send to session {}", session.getId());
                }
            }
        });
    }

    public int getConnectedClientCount() {
        return sessions.size();
    }
}
