package com.orderflow.heatmap.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orderflow.heatmap.model.HeatmapData;
import com.orderflow.heatmap.model.MarketSignal;
import com.orderflow.heatmap.websocket.HeatmapWebSocketHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;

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
            webSocketHandler.broadcastToAll(json);
        } catch (Exception e) {
            log.error("Error broadcasting heatmap: {}", e.getMessage());
        }
    }
}
