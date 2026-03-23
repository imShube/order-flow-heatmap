package com.orderflow.heatmap.config;

import com.orderflow.heatmap.websocket.HeatmapWebSocketHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final HeatmapWebSocketHandler heatmapWebSocketHandler;
 
    public WebSocketConfig(HeatmapWebSocketHandler heatmapWebSocketHandler) {
        this.heatmapWebSocketHandler = heatmapWebSocketHandler;
    }
 
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(heatmapWebSocketHandler, "/ws/heatmap")
                .setAllowedOriginPatterns("*");
    }
 
    @Bean
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        // FIX: Increased from 64KB to 512KB to handle large heatmap frames
        container.setMaxTextMessageBufferSize(524288);   // 512 KB
        container.setMaxBinaryMessageBufferSize(524288); // 512 KB
        container.setMaxSessionIdleTimeout(300_000L);
        container.setAsyncSendTimeout(10_000L);
        return container;
    }
}
