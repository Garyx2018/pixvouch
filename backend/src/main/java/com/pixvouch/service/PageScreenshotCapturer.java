package com.pixvouch.service;

/**
 * Abstraction over headless browser screenshot capture so unit tests can mock
 * live URL rendering without launching Chromium during mvn test.
 */
public interface PageScreenshotCapturer {

    byte[] captureViewportPng(
            String targetUrl,
            int viewportWidth,
            int viewportHeight,
            int timeoutMs,
            long settleMs
    );
}
