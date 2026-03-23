package com.orderflow.heatmap.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orderflow.heatmap.model.HeatmapData;
import com.orderflow.heatmap.model.MarketSignal;
import com.orderflow.heatmap.websocket.HeatmapWebSocketHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class SignalBroadcastService {

    private static final Logger log = LoggerFactory.getLogger(SignalBroadcastService.class);

    private final HeatmapWebSocketHandler webSocketHandler;
    private final ObjectMapper objectMapper;

    public SignalBroadcastService(HeatmapWebSocketHandler webSocketHandler, ObjectMapper objectMapper) {
        this.webSocketHandler = webSocketHandler;
        this.objectMapper = objectMapper;
    }

    @Async("broadcastExecutor")
    public void broadcastSignals(long token, List<MarketSignal> signals) {
        try {
            Map<String, Object> payload = Map.of(
                    "type", HeatmapData.TYPE_SIGNAL,
                    "token", token,
                    "signals", signals,
                    "timestamp", Instant.now().toString()
            );
            String json = objectMapper.writeValueAsString(payload);
            // STRICT: only send to sessions subscribed to this specific token
            webSocketHandler.broadcastToToken(token, json);
        } catch (Exception e) {
            log.error("Error broadcasting signals for token {}: {}", token, e.getMessage());
        }
    }
}
