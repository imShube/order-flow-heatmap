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
                .setAllowedOriginPatterns("*");  // Restrict in production
    }

    @Bean
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(65536);
        container.setMaxBinaryMessageBufferSize(65536);
        container.setMaxSessionIdleTimeout(300_000L); // 5 minutes
        container.setAsyncSendTimeout(10_000L);
        return container;
    }
}
