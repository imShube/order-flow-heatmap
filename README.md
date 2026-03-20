# Order Flow Heatmap — Zerodha Kite Connect

Real-time market depth heatmap visualization for the Indian stock market,
built on Spring Boot 3.x + Zerodha Kite Connect API. Similar to Bookmap / Sierra Chart depth-of-market tools.

---

## 📐 Architecture

```
Kite WebSocket (ws.kite.trade)
        │  Binary frames (184 bytes per instrument)
        ▼
KiteTickerClient (OkHttp WebSocket)
        │
        ▼
KiteBinaryParser  ──▶  MarketDepthSnapshot (5-level bid/ask)
        │
        ▼
OrderBookService (async, dedicated thread pool)
   ├── OFICalculator          — Multi-level Order Flow Imbalance
   ├── VPINCalculator         — Volume-Sync Probability of Informed Trading
   ├── CumulativeDeltaCalculator
   ├── LargeOrderDetector     — Z-Score + Iceberg + Breakdown
   └── CancellationDetector   — Cancel/Spoof/Layering
        │
        ▼
HeatmapService  ──▶  2D price×time grid (decay, normalization)
        │  (100ms publish interval)
        ▼
HeatmapWebSocketHandler  ──▶  Browser clients
        │
        ▼
Canvas Heatmap UI (index.html)
```

---

## 🔬 Algorithms (Research-Backed)

### 1. Multi-Level Order Flow Imbalance (OFI)
**Source:** Cont, Kukanov & Stoikov (2014) — *"The Price Impact of Order Book Events"*,
extended by Xu et al. (2019) — *"Multi-Level Order Flow Imbalance"*

- Measures net order flow pressure across all 5 levels of the book
- Level weights decay as λ^i (default λ=0.5) — best bid/ask has most weight
- Explains ~65% of short-term price impact in empirical studies
- Positive OFI = buy pressure (price likely to rise), negative = sell pressure

### 2. VPIN (Volume-Synchronized PIN)
**Source:** Easley, López de Prado & O'Hara (2012) — *Review of Financial Studies*

- High-frequency version of Glosten-Milgrom PIN model
- Partitions volume into equal-sized "buckets", classifies buy/sell using BVC
- BVC: V_buy = V × Φ(ΔP / σ_ΔP) — standard normal CDF of normalized price change
- VPIN > 0.7 = high toxic order flow (informed trading / potential crash)
- Historically predicted the May 2010 Flash Crash 1 hour in advance

### 3. Large Order Detection (Z-Score)
**Source:** Madhavan (2002) — *"Market Microstructure: A Survey"*

- Rolling Z-score over visible order quantities (window=100 ticks)
- Z > 3.0 (configurable) = statistically "large" order (top 0.13%)
- Adaptive: threshold adjusts to instrument's natural order size distribution

### 4. Iceberg Order Detection
**Source:** Hautsch & Huang (2011) — *"Detecting Hidden Orders"*, J. Financial Markets

- Detects price levels where quantity repeatedly replenishes after being consumed
- Requires ≥3 replenishments with consistent slice size (CV < 15%)
- Estimates total hidden volume from accumulated consumption

### 5. Order Breakdown (TWAP/VWAP Slicing)
**Source:** Almgren & Chriss (2001) — *"Optimal Trading Algorithms"*

- Clusters order appearances in time×price window (30-second window, ±2 ticks)
- Low coefficient of variation across slice sizes → algorithmic execution
- Reconstructs estimated parent order size from child slices

### 6. Cancellation / Spoofing Detection
**Source:** Comerton-Forde & Putniņš (2015) — *"Spoofing in Equilibrium"*

- Lee-Ready tick rule distinguishes trades from cancellations
- Fast cancellation (< 5 seconds default) = potential spoofing
- Layering detection: 3+ cancellations at different price levels within 500ms

### 7. Cumulative Delta
**Source:** Huang & Stoll (1997) — *"Order Flow and Dealer Spreads"*

- Classifies each volume tick as buyer/seller initiated
- Divergence between price and cumulative delta = trend weakness signal

---

## 🚀 Setup & Running

### Prerequisites
- Java 21+
- Maven 3.8+
- Zerodha Kite Connect API subscription (https://kite.trade/)

### 1. Clone and configure
```bash
git clone <repo>
cd order-flow-heatmap
```

Edit `src/main/resources/application.yml`:
```yaml
kite:
  api-key: YOUR_KITE_API_KEY
  api-secret: YOUR_KITE_API_SECRET
  subscribed-tokens:
    - 256265    # NIFTY 50
    - 738561    # RELIANCE
```

### 2. Get Access Token

**Option A: Full OAuth Flow**
1. Start the app: `mvn spring-boot:run`
2. Call `GET /api/auth/login-url` to get the Kite login URL
3. Open the URL, log in — Kite redirects you to your `redirect_url?request_token=XXX`
4. Call `POST /api/auth/callback` with `{"requestToken": "XXX"}`

**Option B: Direct Token (quickest for development)**
1. Log in at https://kite.zerodha.com
2. Open browser DevTools → Network → find `access_token` in any request header
3. In the UI, paste it in the "Access Token" field and click "Connect"

### 3. Build and run
```bash
mvn clean package -DskipTests
java -jar target/order-flow-heatmap-1.0.0.jar
```

Open http://localhost:8080 in your browser.

---

## 📊 Instrument Token Reference (NSE)

| Symbol        | Token   |
|---------------|---------|
| NIFTY 50      | 256265  |
| BANK NIFTY    | 260105  |
| RELIANCE      | 738561  |
| INFY          | 408065  |
| TCS           | 2953217 |
| HDFC BANK     | 341249  |
| ICICI BANK    | 1270529 |

Find any instrument token at: https://api.kite.trade/instruments

---

## ⚙️ Configuration Reference

```yaml
algorithm:
  large-order:
    rolling-window-size: 100        # Ticks for Z-score window
    z-score-threshold: 3.0          # Sigma threshold for "large"
    min-quantity-threshold: 500     # Absolute min qty to track
    breakdown-detection-window-ms: 30000  # Time window for TWAP clustering
  cancellation:
    spoof-detection-threshold-ms: 5000    # Cancel within 5s = spoof suspect
  vpin:
    alert-threshold: 0.7            # VPIN > 70% = toxic flow alert

heatmap:
  price-levels: 50                  # Price rows above/below LTP
  time-columns: 200                 # Historical depth columns
  update-interval-ms: 100           # Broadcast frequency (10 fps)
  heat-decay-factor: 0.95           # Per-tick color fading (1.0 = no fade)
```

---

## 🎨 Heatmap Legend

| Color | Meaning |
|-------|---------|
| 🔵 Blue (dark→bright) | Bid quantity — darker = less, brighter = more |
| 🔴 Red (dark→bright)  | Ask quantity |
| 🟡 Yellow dot | Large order detected (Z-score > 3σ) |
| 🩵 Cyan triangle | Iceberg order detected |
| 🟣 Purple stripe | Cancellation / potential spoofing |

The horizontal orange dashed line = current LTP.

---

## 📡 WebSocket API

**Endpoint:** `ws://localhost:8080/ws/heatmap`

**Subscribe:** `{"action":"subscribe","token":256265}`

**Frame structure (server → client):**
```json
{
  "type": "HEATMAP_UPDATE",
  "token": 256265,
  "symbol": "NIFTY50",
  "ltp": 22345.65,
  "bestBid": 22345.60,
  "bestAsk": 22345.65,
  "ofi": 125.4,
  "vpin": 0.32,
  "cumulativeDelta": 45000,
  "rows": [
    {
      "price": 22350.0,
      "cells": [
        {"bidQuantity": 500, "askQuantity": 0, "bidIntensity": 0.6, ...}
      ]
    }
  ],
  "recentEvents": [...]
}
```

---

## 🧪 Testing

```bash
mvn test
```

Tests cover: OFI direction correctness, VPIN bounds, binary parser edge cases.

---

## 📁 Project Structure

```
src/main/java/com/orderflow/heatmap/
├── algorithm/
│   ├── OFICalculator.java          # Multi-level OFI (Cont et al. 2014)
│   ├── VPINCalculator.java         # VPIN (Easley et al. 2012)
│   ├── LargeOrderDetector.java     # Z-score + Iceberg + Breakdown
│   ├── CancellationDetector.java   # Cancel/Spoof/Layering
│   └── CumulativeDeltaCalculator.java
├── config/
│   ├── AlgorithmProperties.java
│   ├── HeatmapProperties.java
│   ├── KiteProperties.java
│   └── WebSocketConfig.java
├── controller/HeatmapController.java
├── kite/
│   ├── KiteBinaryParser.java       # Kite binary protocol decoder
│   ├── KiteTickerClient.java       # OkHttp WebSocket + reconnect
│   └── KiteAuthService.java        # OAuth session management
├── model/
│   ├── MarketDepthSnapshot.java    # 5-level order book
│   ├── HeatmapData.java            # Broadcast frame
│   ├── MarketSignal.java           # Detected signals
│   └── OrderEvent.java
├── service/
│   ├── OrderBookService.java       # Main processing pipeline
│   ├── HeatmapService.java         # Grid management + decay
│   └── HeatmapBroadcastService.java
└── websocket/HeatmapWebSocketHandler.java
```

---

## ⚠️ Disclaimer

This software is for educational and research purposes only.
Order flow signals are probabilistic inferences, not guaranteed trading signals.
Spoofing detection does not constitute legal evidence.
Always comply with SEBI regulations regarding automated trading.
