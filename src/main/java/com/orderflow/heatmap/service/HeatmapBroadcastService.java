package com.orderflow.heatmap.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orderflow.heatmap.model.HeatmapData;
import com.orderflow.heatmap.websocket.HeatmapWebSocketHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class HeatmapBroadcastService {

 private static final Logger log = LoggerFactory.getLogger(HeatmapBroadcastService.class);

    private final HeatmapWebSocketHandler webSocketHandler;
    private final ObjectMapper objectMapper;

    public HeatmapBroadcastService(HeatmapWebSocketHandler webSocketHandler, ObjectMapper objectMapper) {
        this.webSocketHandler = webSocketHandler;
        this.objectMapper = objectMapper;
    }

   @Async("broadcastExecutor")
    public void broadcast(HeatmapData data) {
        try {
            String json = objectMapper.writeValueAsString(data);
            // STRICT: only send to sessions that explicitly subscribed to this token.
            // NO fallback to broadcastToAll — that was causing all token data
            // to leak to all clients.
            webSocketHandler.broadcastToToken(data.getToken(), json);
        } catch (Exception e) {
            log.error("Error broadcasting heatmap for token {}: {}", data.getToken(), e.getMessage());
        }
    }
}
