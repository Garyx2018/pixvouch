package com.pixvouch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.capture")
public record CaptureProperties(
        boolean enabled,
        int timeoutMs,
        long settleMs,
        int maxConcurrent
) {
    public CaptureProperties {
        if (timeoutMs <= 0) {
            timeoutMs = 20000;
        }
        if (settleMs < 0) {
            settleMs = 0;
        }
        if (maxConcurrent <= 0) {
            maxConcurrent = 1;
        }
    }
}
