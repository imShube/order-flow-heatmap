package com.orderflow.heatmap.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
@ConfigurationProperties(prefix = "kite")
public class KiteProperties {
    private String apiKey;
    private String apiSecret;
    private String accessToken;
    private String tickerUrl = "wss://ws.kite.trade/";
    private String loginUrl = "https://kite.zerodha.com/connect/login";
    private String baseUrl = "https://api.kite.trade";
    private String requestToken;
    private List<Long> subscribedTokens;

    // Getters and setters
    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getApiSecret() {
        return apiSecret;
    }

    public void setApiSecret(String apiSecret) {
        this.apiSecret = apiSecret;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public String getTickerUrl() {
        return tickerUrl;
    }

    public void setTickerUrl(String tickerUrl) {
        this.tickerUrl = tickerUrl;
    }

    public String getLoginUrl() {
        return loginUrl;
    }

    public void setLoginUrl(String loginUrl) {
        this.loginUrl = loginUrl;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getRequestToken() {
        return requestToken;
    }

    public void setRequestToken(String requestToken) {
        this.requestToken = requestToken;
    }

    public List<Long> getSubscribedTokens() {
        return subscribedTokens;
    }

    public void setSubscribedTokens(List<Long> subscribedTokens) {
        this.subscribedTokens = subscribedTokens;
    }
}
