package com.orderflow.heatmap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Order Flow Heatmap - Real-time market depth visualization like Bookmap
 *
 * Architecture:
 *  Kite WebSocket → Binary Parser → Order Book Processor
 *      → [OFI Calculator, Large Order Detector, Iceberg Detector, Cancellation Detector]
 *      → Heatmap Service → WebSocket Broadcaster → Browser Canvas
 *
 * Key Algorithms (from research papers):
 *  - OFI: "The Price Impact of Order Book Events" - Cont, Kukanov & Stoikov (2014)
 *  - VPIN: "Flow Toxicity and Liquidity in a High-Frequency World" - Easley et al. (2012)
 *  - Iceberg: "Detecting Hidden Orders" - Hautsch & Huang (2011)
 *  - Large Order: Rolling Z-Score - Madhavan (2002)
 *  - Lee-Ready Algorithm for trade classification (Lee & Ready, 1991)
 */
@SpringBootApplication
@EnableCaching
@EnableAsync
@EnableScheduling
public class OrderFlowHeatmapApplication {

    public static void main(String[] args) {
        SpringApplication.run(OrderFlowHeatmapApplication.class, args);
    }
}
