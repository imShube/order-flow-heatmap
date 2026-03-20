package com.orderflow.heatmap.controller;

import com.orderflow.heatmap.kite.KiteAuthService;
import com.orderflow.heatmap.kite.KiteTickerClient;
import com.orderflow.heatmap.model.HeatmapData;
import com.orderflow.heatmap.service.HeatmapService;
import com.orderflow.heatmap.service.OrderBookService;
import com.orderflow.heatmap.websocket.HeatmapWebSocketHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.Map;

/**
 * REST API Controller.
 *
 * Endpoints:
 *  GET  /api/auth/login-url         - Get Kite login URL
 *  POST /api/auth/callback          - Handle request_token, get access_token
 *  POST /api/auth/token             - Set access token directly
 *  GET  /api/status                 - System status
 *  GET  /api/heatmap/{token}        - Current heatmap snapshot (for initial load)
 *  POST /api/subscribe/{token}      - Add instrument to subscription
 */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class HeatmapController {

    private static final Logger log = LoggerFactory.getLogger(HeatmapController.class);

    private final KiteAuthService authService;
    private final KiteTickerClient tickerClient;
    private final OrderBookService orderBookService;
    private final HeatmapService heatmapService;
    private final HeatmapWebSocketHandler webSocketHandler;

    public HeatmapController(KiteAuthService authService, KiteTickerClient tickerClient,
                             OrderBookService orderBookService, HeatmapService heatmapService,
                             HeatmapWebSocketHandler webSocketHandler) {
        this.authService = authService;
        this.tickerClient = tickerClient;
        this.orderBookService = orderBookService;
        this.heatmapService = heatmapService;
        this.webSocketHandler = webSocketHandler;
    }

    // ── Auth Endpoints ─────────────────────────────────────────────────

    @GetMapping("/auth/login-url")
    public ResponseEntity<Map<String, String>> getLoginUrl() {
        return ResponseEntity.ok(Map.of(
                "loginUrl", authService.getLoginUrl(),
                "instructions", "Redirect user to loginUrl. After login, Kite redirects to your redirect_url with ?request_token=XXX. POST that token to /api/auth/callback"
        ));
    }

    @PostMapping("/auth/callback")
    public ResponseEntity<?> handleCallback(@RequestBody Map<String, String> body) {
        String requestToken = body.get("requestToken");
        if (requestToken == null || requestToken.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "requestToken is required"));
        }
        try {
            String accessToken = authService.generateSession(requestToken);
            tickerClient.connect();
            return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "Session generated and WebSocket connected",
                    "accessToken", accessToken
            ));
        } catch (IOException e) {
            log.error("Auth callback failed: {}", e.getMessage());
            return ResponseEntity.internalServerError().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/auth/token")
    public ResponseEntity<?> setToken(@RequestBody Map<String, String> body) {
        String token = body.get("accessToken");
        if (token == null || token.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "accessToken is required"));
        }
        authService.setAccessToken(token);
        if (!tickerClient.isConnected()) {
            tickerClient.connect();
        }
        return ResponseEntity.ok(Map.of(
                "success", true,
                "message", "Access token set and connection initiated"
        ));
    }

    // ── Status Endpoint ────────────────────────────────────────────────

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getStatus() {
        return ResponseEntity.ok(Map.of(
                "authenticated", authService.isAuthenticated(),
                "kiteConnected", tickerClient.isConnected(),
                "wsClients", webSocketHandler.getConnectedClientCount(),
                "messagesReceived", tickerClient.getMessagesReceived(),
                "trackedTokens", orderBookService.getAllLatestSnapshots().size()
        ));
    }

    // ── Heatmap Data Endpoints ──────────────────────────────────────────

    @GetMapping("/heatmap/{token}")
    public ResponseEntity<?> getHeatmap(@PathVariable long token) {
        HeatmapData frame = heatmapService.getCurrentFrame(token);
        if (frame == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(frame);
    }

    @PostMapping("/subscribe/{token}")
    public ResponseEntity<Map<String, Object>> subscribe(@PathVariable long token) {
        tickerClient.subscribe(java.util.List.of(token));
        return ResponseEntity.ok(Map.of(
                "success", true,
                "token", token,
                "message", "Subscribed to token " + token
        ));
    }

    @GetMapping("/snapshots")
    public ResponseEntity<?> getAllSnapshots() {
        return ResponseEntity.ok(orderBookService.getAllLatestSnapshots());
    }
}
