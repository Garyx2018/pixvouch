package com.pixvouch.service;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.ScreenshotType;
import com.microsoft.playwright.options.WaitUntilState;
import com.pixvouch.exception.BadRequestException;
import com.pixvouch.exception.ServiceUnavailableException;
import com.pixvouch.security.UrlSafetyValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class PlaywrightScreenshotCapturer implements PageScreenshotCapturer {

    private static final Logger log = LoggerFactory.getLogger(PlaywrightScreenshotCapturer.class);
    private static final List<String> CHROMIUM_ARGS = List.of(
            "--no-sandbox",
            "--disable-dev-shm-usage",
            "--disable-gpu"
    );

    private final UrlSafetyValidator urlSafetyValidator;

    public PlaywrightScreenshotCapturer(UrlSafetyValidator urlSafetyValidator) {
        this.urlSafetyValidator = urlSafetyValidator;
    }

    @Override
    public byte[] captureViewportPng(
            String targetUrl,
            int viewportWidth,
            int viewportHeight,
            int timeoutMs,
            long settleMs
    ) {
        AtomicReference<String> blockedNavigationUrl = new AtomicReference<>();

        try (Playwright playwright = Playwright.create()) {
            BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
                    .setHeadless(true)
                    .setArgs(CHROMIUM_ARGS);

            Browser.NewContextOptions contextOptions = new Browser.NewContextOptions()
                    .setViewportSize(viewportWidth, viewportHeight)
                    .setDeviceScaleFactor(1.0);

            try (Browser browser = playwright.chromium().launch(launchOptions);
                 BrowserContext context = browser.newContext(contextOptions)) {

                context.route("**/*", route -> {
                    String reqUrl = route.request().url();
                    if (isAllowedNonNetworkUrl(reqUrl) || urlSafetyValidator.isSafeUrl(reqUrl)) {
                        route.resume();
                    } else {
                        log.warn("Blocked unsafe Playwright request to {}", reqUrl);
                        if (route.request().isNavigationRequest()) {
                            blockedNavigationUrl.compareAndSet(null, reqUrl);
                        }
                        route.abort("blockedbyclient");
                    }
                });

                Page page = context.newPage();
                page.setDefaultNavigationTimeout(timeoutMs);
                page.setDefaultTimeout(timeoutMs);

                page.navigate(targetUrl, new Page.NavigateOptions()
                        .setWaitUntil(WaitUntilState.LOAD)
                        .setTimeout(timeoutMs));

                if (blockedNavigationUrl.get() != null) {
                    throw new BadRequestException("Navigation blocked: redirect target resolved to an unsafe or private address");
                }

                // Re-validate final post-redirect URL as defense-in-depth against 302 bypasses
                urlSafetyValidator.validateAndNormalize(page.url());

                // Best-effort wait for network idle without failing on long-polling/analytics sites
                try {
                    double idleTimeout = Math.min(timeoutMs, 5000);
                    page.waitForLoadState(
                            LoadState.NETWORKIDLE,
                            new Page.WaitForLoadStateOptions().setTimeout(idleTimeout)
                    );
                } catch (TimeoutError ignored) {
                    log.debug("Network idle not reached within best-effort window for {}; proceeding after LOAD", targetUrl);
                }

                if (settleMs > 0) {
                    page.waitForTimeout(settleMs);
                }

                return page.screenshot(new Page.ScreenshotOptions()
                        .setType(ScreenshotType.PNG)
                        .setFullPage(false));
            }
        } catch (BadRequestException ex) {
            throw ex;
        } catch (TimeoutError ex) {
            if (blockedNavigationUrl.get() != null) {
                throw new BadRequestException("Navigation blocked: redirect target resolved to an unsafe or private address");
            }
            throw new ServiceUnavailableException("Timed out loading target URL within " + timeoutMs + " ms", ex);
        } catch (PlaywrightException ex) {
            if (blockedNavigationUrl.get() != null) {
                throw new BadRequestException("Navigation blocked: redirect target resolved to an unsafe or private address");
            }
            log.error("Playwright capture failed for {}: {}", targetUrl, ex.getMessage());
            throw new ServiceUnavailableException("Failed to capture live screenshot from target URL", ex);
        }
    }

    private boolean isAllowedNonNetworkUrl(String url) {
        if (url == null) {
            return false;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.equals("about:blank")
                || lower.startsWith("data:")
                || lower.startsWith("blob:");
    }
}
