package com.pixvouch.service;

import com.pixvouch.config.CaptureProperties;
import com.pixvouch.exception.BadRequestException;
import com.pixvouch.exception.ServiceUnavailableException;
import com.pixvouch.security.UrlSafetyValidator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
public class WebCaptureService {

    public static final int MIN_VIEWPORT_SIZE = 320;
    public static final int MAX_VIEWPORT_SIZE = 3840;
    private static final long DEFAULT_ACQUIRE_TIMEOUT_MS = 2000L;

    private final CaptureProperties captureProperties;
    private final UrlSafetyValidator urlSafetyValidator;
    private final PageScreenshotCapturer screenshotCapturer;
    private final Semaphore concurrencySemaphore;
    private final long acquireTimeoutMs;

    @Autowired
    public WebCaptureService(
            CaptureProperties captureProperties,
            UrlSafetyValidator urlSafetyValidator,
            PageScreenshotCapturer screenshotCapturer
    ) {
        this(captureProperties, urlSafetyValidator, screenshotCapturer, DEFAULT_ACQUIRE_TIMEOUT_MS);
    }

    WebCaptureService(
            CaptureProperties captureProperties,
            UrlSafetyValidator urlSafetyValidator,
            PageScreenshotCapturer screenshotCapturer,
            long acquireTimeoutMs
    ) {
        this.captureProperties = captureProperties;
        this.urlSafetyValidator = urlSafetyValidator;
        this.screenshotCapturer = screenshotCapturer;
        this.concurrencySemaphore = new Semaphore(Math.max(1, captureProperties.maxConcurrent()), true);
        this.acquireTimeoutMs = acquireTimeoutMs;
    }

    public byte[] captureViewportScreenshot(String targetUrl, int viewportWidth, int viewportHeight) {
        if (!captureProperties.enabled()) {
            throw new ServiceUnavailableException("Live website URL capture is currently disabled");
        }

        validateViewport("viewportWidth", viewportWidth);
        validateViewport("viewportHeight", viewportHeight);

        String safeUrl = urlSafetyValidator.validateAndNormalize(targetUrl);

        boolean acquired;
        try {
            acquired = concurrencySemaphore.tryAcquire(acquireTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("Live capture request was interrupted", ex);
        }

        if (!acquired) {
            throw new ServiceUnavailableException(
                    "Another live website capture is already in progress. Please try again in a few seconds."
            );
        }

        try {
            byte[] pngBytes = screenshotCapturer.captureViewportPng(
                    safeUrl,
                    viewportWidth,
                    viewportHeight,
                    captureProperties.timeoutMs(),
                    captureProperties.settleMs()
            );
            if (pngBytes == null || pngBytes.length == 0) {
                throw new ServiceUnavailableException("Headless browser returned an empty screenshot");
            }
            return pngBytes;
        } finally {
            concurrencySemaphore.release();
        }
    }

    private void validateViewport(String fieldName, int value) {
        if (value < MIN_VIEWPORT_SIZE || value > MAX_VIEWPORT_SIZE) {
            throw new BadRequestException(
                    fieldName + " must be between " + MIN_VIEWPORT_SIZE + " and " + MAX_VIEWPORT_SIZE + " pixels"
            );
        }
    }
}
