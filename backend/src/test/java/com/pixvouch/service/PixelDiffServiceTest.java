package com.pixvouch.service;

import com.pixvouch.exception.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PixelDiffServiceTest {

    private PixelDiffService pixelDiffService;

    @BeforeEach
    void setUp() {
        pixelDiffService = new PixelDiffService();
    }

    @Test
    void compare_identicalImages_returns100PercentAndDimmedDiffPng() throws Exception {
        BufferedImage design = solidImage(20, 20, new Color(100, 150, 200));
        BufferedImage build = solidImage(20, 20, new Color(100, 150, 200));

        PixelDiffService.PixelDiffResult result = pixelDiffService.compare(design, build);

        assertThat(result.matchScore()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(result.matchScore().scale()).isEqualTo(2);
        assertThat(result.totalPixels()).isEqualTo(400L);
        assertThat(result.mismatchedPixels()).isZero();
        assertThat(result.diffPngBytes()).isNotEmpty();

        BufferedImage decodedDiff = ImageIO.read(new ByteArrayInputStream(result.diffPngBytes()));
        assertThat(decodedDiff).isNotNull();
        assertThat(decodedDiff.getWidth()).isEqualTo(20);
        assertThat(decodedDiff.getHeight()).isEqualTo(20);
        assertThat(decodedDiff.getRGB(0, 0)).isNotEqualTo(PixelDiffService.MISMATCH_HIGHLIGHT_ARGB);
    }

    @Test
    void compare_partiallyAlteredImage_returnsExactMatchPercentageAndHighlightsMismatches() throws Exception {
        BufferedImage design = solidImage(10, 10, new Color(255, 255, 255));
        BufferedImage build = solidImage(10, 10, new Color(255, 255, 255));

        // Alter top-left 5x5 block (25 of 100 pixels -> exact 75.00% match)
        for (int y = 0; y < 5; y++) {
            for (int x = 0; x < 5; x++) {
                build.setRGB(x, y, new Color(0, 0, 0).getRGB());
            }
        }

        PixelDiffService.PixelDiffResult result = pixelDiffService.compare(design, build);

        assertThat(result.matchScore()).isEqualByComparingTo(new BigDecimal("75.00"));
        assertThat(result.totalPixels()).isEqualTo(100L);
        assertThat(result.mismatchedPixels()).isEqualTo(25L);
        assertThat(result.diffPngBytes()).isNotEmpty();

        BufferedImage decodedDiff = ImageIO.read(new ByteArrayInputStream(result.diffPngBytes()));
        assertThat(decodedDiff).isNotNull();
        assertThat(decodedDiff.getRGB(2, 2)).isEqualTo(PixelDiffService.MISMATCH_HIGHLIGHT_ARGB);
        assertThat(decodedDiff.getRGB(8, 8)).isNotEqualTo(PixelDiffService.MISMATCH_HIGHLIGHT_ARGB);
    }

    @Test
    void compare_withinAndBeyondColorThreshold_respectsConfiguredTolerance() {
        BufferedImage design = solidImage(10, 10, new Color(100, 100, 100));
        BufferedImage build = solidImage(10, 10, new Color(108, 92, 110)); // max per-channel delta = 10

        PixelDiffService.PixelDiffResult defaultThresholdResult = pixelDiffService.compare(design, build, 10);
        assertThat(defaultThresholdResult.matchScore()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(defaultThresholdResult.mismatchedPixels()).isZero();

        PixelDiffService.PixelDiffResult strictThresholdResult = pixelDiffService.compare(design, build, 5);
        assertThat(strictThresholdResult.matchScore()).isEqualByComparingTo(new BigDecimal("0.00"));
        assertThat(strictThresholdResult.mismatchedPixels()).isEqualTo(100L);
    }

    @Test
    void compare_dimensionMismatch_throwsBadRequestWithBothDimensions() {
        BufferedImage design = new BufferedImage(1440, 900, BufferedImage.TYPE_INT_ARGB);
        BufferedImage build = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_ARGB);

        assertThatThrownBy(() -> pixelDiffService.compare(design, build))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("1440x900")
                .hasMessageContaining("1920x1080");
    }

    @Test
    void compare_invalidThreshold_throwsBadRequest() {
        BufferedImage img = solidImage(4, 4, Color.BLUE);

        assertThatThrownBy(() -> pixelDiffService.compare(img, img, -1))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> pixelDiffService.compare(img, img, 256))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void compare_isDeterministicAcrossRepeatedRuns() {
        BufferedImage design = solidImage(8, 8, new Color(40, 80, 120));
        BufferedImage build = solidImage(8, 8, new Color(40, 80, 120));
        build.setRGB(3, 4, new Color(220, 30, 30).getRGB());

        PixelDiffService.PixelDiffResult first = pixelDiffService.compare(design, build, 10);
        PixelDiffService.PixelDiffResult second = pixelDiffService.compare(design, build, 10);

        assertThat(first.matchScore()).isEqualByComparingTo(second.matchScore());
        assertThat(first.diffPngBytes()).isEqualTo(second.diffPngBytes());
    }

    private BufferedImage solidImage(int width, int height, Color color) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(color);
            g.fillRect(0, 0, width, height);
        } finally {
            g.dispose();
        }
        return img;
    }
}
