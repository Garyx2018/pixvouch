package com.pixvouch.service;

import com.pixvouch.config.CaptureProperties;
import com.pixvouch.exception.BadRequestException;
import com.pixvouch.exception.ServiceUnavailableException;
import com.pixvouch.security.UrlSafetyValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.InetAddress;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebCaptureServiceTest {

    @Mock
    private PageScreenshotCapturer capturer;

    private final UrlSafetyValidator publicValidator = new UrlSafetyValidator(
            host -> new InetAddress[]{InetAddress.getByName("93.184.216.34")}
    );

    @Test
    void captureViewportScreenshot_validUrl_delegatesToCapturerAndReturnsBytes() {
        CaptureProperties props = new CaptureProperties(true, 20000, 500, 1);
        WebCaptureService service = new WebCaptureService(props, publicValidator, capturer, 200L);
        byte[] fakePng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47};

        when(capturer.captureViewportPng("https://example.com", 1280, 720, 20000, 500)).thenReturn(fakePng);

        byte[] result = service.captureViewportScreenshot("https://example.com", 1280, 720);

        assertThat(result).isEqualTo(fakePng);
        verify(capturer).captureViewportPng("https://example.com", 1280, 720, 20000, 500);
    }

    @Test
    void captureViewportScreenshot_whenDisabled_throwsServiceUnavailable() {
        CaptureProperties props = new CaptureProperties(false, 20000, 500, 1);
        WebCaptureService service = new WebCaptureService(props, publicValidator, capturer, 200L);

        assertThatThrownBy(() -> service.captureViewportScreenshot("https://example.com", 1280, 720))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("disabled");

        verify(capturer, never()).captureViewportPng(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void captureViewportScreenshot_unsafeUrlOrInvalidViewport_throwsBadRequest() {
        CaptureProperties props = new CaptureProperties(true, 20000, 500, 1);
        UrlSafetyValidator realValidator = new UrlSafetyValidator();
        WebCaptureService service = new WebCaptureService(props, realValidator, capturer, 200L);

        assertThatThrownBy(() -> service.captureViewportScreenshot("http://127.0.0.1:8080", 1280, 720))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.captureViewportScreenshot("https://93.184.216.34", 100, 720))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("viewportWidth");
        assertThatThrownBy(() -> service.captureViewportScreenshot("https://93.184.216.34", 1280, 5000))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("viewportHeight");
    }

    @Test
    void captureViewportScreenshot_whenConcurrencySlotBusy_throwsServiceUnavailable() throws Exception {
        CaptureProperties props = new CaptureProperties(true, 20000, 0, 1);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        PageScreenshotCapturer blockingCapturer = (url, w, h, timeout, settle) -> {
            entered.countDown();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return new byte[]{1, 2, 3};
        };

        WebCaptureService service = new WebCaptureService(props, publicValidator, blockingCapturer, 50L);

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<byte[]> firstCall = executor.submit(
                    () -> service.captureViewportScreenshot("https://example.com", 1280, 720)
            );
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> service.captureViewportScreenshot("https://example.com", 1280, 720))
                    .isInstanceOf(ServiceUnavailableException.class)
                    .hasMessageContaining("already in progress");

            release.countDown();
            assertThat(firstCall.get(3, TimeUnit.SECONDS)).containsExactly(1, 2, 3);
        }
    }
}
