package com.orderflow.heatmap.kite;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orderflow.heatmap.config.KiteProperties;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Handles Zerodha Kite Connect authentication.
 *
 * Flow:
 *  1. Redirect user to: https://kite.zerodha.com/connect/login?api_key=XXX&v=3
 *  2. User logs in, redirected to your redirect_url with ?request_token=YYY
 *  3. Call generateSession(requestToken) to get access_token
 *  4. Use access_token for all subsequent API calls and WebSocket
 *
 * Access tokens are valid for the trading day (expire at midnight IST).
 */
@Service
public class KiteAuthService {

    private static final Logger log = LoggerFactory.getLogger(KiteAuthService.class);

    private final KiteProperties kiteProperties;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;

    public KiteAuthService(KiteProperties kiteProperties, OkHttpClient httpClient, ObjectMapper objectMapper) {
        this.kiteProperties = kiteProperties;
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    /**
     * Generates the login URL to redirect the user for authentication.
     */
    public String getLoginUrl() {
        return kiteProperties.getLoginUrl()
                + "?api_key=" + kiteProperties.getApiKey()
                + "&v=3";
    }

    /**
     * Exchanges a request token for an access token.
     * Called after the user logs in and is redirected back.
     *
     * @param requestToken The token from the redirect URL query param
     * @return Access token to use for WebSocket and API calls
     */
    public String generateSession(String requestToken) throws IOException {
        String checksum = sha256(
                kiteProperties.getApiKey() + requestToken + kiteProperties.getApiSecret()
        );

        RequestBody body = new FormBody.Builder()
                .add("api_key", kiteProperties.getApiKey())
                .add("request_token", requestToken)
                .add("checksum", checksum)
                .build();

        Request request = new Request.Builder()
                .url(kiteProperties.getBaseUrl() + "/session/token")
                .post(body)
                .addHeader("X-Kite-Version", "3")
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("Session generation failed: " + response.code()
                        + " " + response.body().string());
            }

            JsonNode json = objectMapper.readTree(response.body().string());
            String accessToken = json.path("data").path("access_token").asText();

            if (accessToken.isEmpty()) {
                throw new IOException("No access_token in response: " + json);
            }

            kiteProperties.setAccessToken(accessToken);
            log.info("Session generated successfully. Access token obtained.");
            return accessToken;
        }
    }

    /**
     * Invalidates the current session (logout).
     */
    public void invalidateSession() throws IOException {
        if (kiteProperties.getAccessToken() == null || kiteProperties.getAccessToken().isEmpty()) {
            return;
        }

        Request request = new Request.Builder()
                .url(kiteProperties.getBaseUrl() + "/session/token")
                .delete()
                .addHeader("X-Kite-Version", "3")
                .addHeader("Authorization", "token " + kiteProperties.getApiKey()
                        + ":" + kiteProperties.getAccessToken())
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (response.isSuccessful()) {
                log.info("Session invalidated successfully.");
                kiteProperties.setAccessToken("");
            }
        }
    }

    public boolean isAuthenticated() {
        return kiteProperties.getAccessToken() != null
                && !kiteProperties.getAccessToken().isEmpty();
    }

    public String getAccessToken() {
        return kiteProperties.getAccessToken();
    }

    public void setAccessToken(String token) {
        kiteProperties.setAccessToken(token);
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes());
            BigInteger number = new BigInteger(1, hash);
            StringBuilder hex = new StringBuilder(number.toString(16));
            while (hex.length() < 64) hex.insert(0, '0');
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }
}
