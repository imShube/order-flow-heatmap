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

    // Session → currently subscribed token (ONE token per session, not a set)
    private final Map<String, Long> sessionToken = new ConcurrentHashMap<>();
 
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.add(session);
        log.info("WS client connected: {} | Total: {}", session.getId(), sessions.size());
        try {
            Map<String, Object> welcome = Map.of(
                    "type", "CONNECTED",
                    "sessionId", session.getId(),
                    "message", "Connected. Send {action:subscribe, token:XXXXXX} to start streaming."
            );
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(welcome)));
        } catch (IOException e) {
            log.error("Error sending welcome: {}", e.getMessage());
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
                    long newToken = tokenNum.longValue();
                    Long oldToken = sessionToken.get(session.getId());
 
                    // REPLACE: clear old subscription, set new one
                    sessionToken.put(session.getId(), newToken);
 
                    if (oldToken != null && !oldToken.equals(newToken)) {
                        log.info("Session {} switched from token {} → {}", session.getId(), oldToken, newToken);
                    } else {
                        log.info("Session {} subscribed to token {}", session.getId(), newToken);
                    }
 
                    // Confirm to client
                    session.sendMessage(new TextMessage(
                        "{\"type\":\"SUBSCRIBED\",\"token\":" + newToken + "}"
                    ));
                }
 
            } else if ("unsubscribe".equals(action)) {
                sessionToken.remove(session.getId());
                log.info("Session {} unsubscribed", session.getId());
 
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
        sessionToken.remove(session.getId());
        log.info("WS client disconnected: {} | Remaining: {}", session.getId(), sessions.size());
    }
 
    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.error("Transport error for session {}: {}", session.getId(), exception.getMessage());
        sessions.remove(session);
        sessionToken.remove(session.getId());
    }
 
    /**
     * Send to all sessions subscribed to this specific token.
     * Sessions subscribed to a DIFFERENT token do NOT receive this message.
     */
    public int broadcastToToken(long token, String jsonMessage) {
        TextMessage msg = new TextMessage(jsonMessage);
        int[] count = {0};
        sessions.removeIf(session -> {
            if (!session.isOpen()) return true;
            Long subscribedToken = sessionToken.get(session.getId());
            if (subscribedToken != null && subscribedToken == token) {
                try {
                    synchronized (session) {
                        session.sendMessage(msg);
                        count[0]++;
                    }
                } catch (IOException e) {
                    log.warn("Failed to send to session {} - removing", session.getId());
                    sessionToken.remove(session.getId());
                    return true;
                }
            }
            return false;
        });
        return count[0];
    }
 
    /**
     * Broadcast system-level messages to ALL sessions (not used for market data).
     */
    public void broadcastToAll(String jsonMessage) {
        TextMessage msg = new TextMessage(jsonMessage);
        sessions.removeIf(session -> {
            if (!session.isOpen()) return true;
            try {
                synchronized (session) { session.sendMessage(msg); }
                return false;
            } catch (IOException e) {
                log.warn("Failed to send to session {}: {} - removing", session.getId(), e.getMessage());
                return true;
            }
        });
    }
 
    public int getConnectedClientCount() { return sessions.size(); }
 
    public Long getSessionToken(String sessionId) { return sessionToken.get(sessionId); }
}
