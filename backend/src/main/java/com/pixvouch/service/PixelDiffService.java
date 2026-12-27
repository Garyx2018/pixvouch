package com.pixvouch.service;

import com.pixvouch.exception.BadRequestException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Service
public class PixelDiffService {

    public static final int DEFAULT_COLOR_THRESHOLD = 10;
    public static final int MISMATCH_HIGHLIGHT_ARGB = 0xFFFF0066;

    private final int defaultColorThreshold;

    public record PixelDiffResult(
            BigDecimal matchScore,
            long totalPixels,
            long mismatchedPixels,
            byte[] diffPngBytes
    ) {
    }

    public PixelDiffService() {
        this(DEFAULT_COLOR_THRESHOLD);
    }

    @Autowired
    public PixelDiffService(@Value("${app.pixel-diff.default-threshold:10}") int defaultColorThreshold) {
        validateThreshold(defaultColorThreshold);
        this.defaultColorThreshold = defaultColorThreshold;
    }

    public PixelDiffResult compare(byte[] designBytes, byte[] buildBytes, Integer colorThreshold) {
        BufferedImage design = readImage(designBytes, "designImage");
        BufferedImage build = readImage(buildBytes, "buildImage");
        return compare(design, build, colorThreshold);
    }

    public PixelDiffResult compare(BufferedImage designImage, BufferedImage buildImage) {
        return compare(designImage, buildImage, defaultColorThreshold);
    }

    public PixelDiffResult compare(BufferedImage designImage, BufferedImage buildImage, Integer colorThreshold) {
        if (designImage == null || buildImage == null) {
            throw new BadRequestException("Both design and build images are required");
        }

        int threshold = colorThreshold != null ? colorThreshold : defaultColorThreshold;
        validateThreshold(threshold);

        int width = designImage.getWidth();
        int height = designImage.getHeight();
        if (width != buildImage.getWidth() || height != buildImage.getHeight()) {
            throw new BadRequestException(String.format(
                    "Image dimensions do not match: Design is %dx%d but build is %dx%d",
                    width, height, buildImage.getWidth(), buildImage.getHeight()
            ));
        }

        BufferedImage designArgb = toArgb(designImage);
        BufferedImage buildArgb = toArgb(buildImage);
        BufferedImage diffImage = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);

        long totalPixels = (long) width * height;
        long matchingPixels = 0L;
        long mismatchedPixels = 0L;

        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int p1 = designArgb.getRGB(x, y);
                int p2 = buildArgb.getRGB(x, y);

                int a1 = (p1 >>> 24) & 0xFF;
                int r1 = (p1 >>> 16) & 0xFF;
                int g1 = (p1 >>> 8) & 0xFF;
                int b1 = p1 & 0xFF;

                int a2 = (p2 >>> 24) & 0xFF;
                int r2 = (p2 >>> 16) & 0xFF;
                int g2 = (p2 >>> 8) & 0xFF;
                int b2 = p2 & 0xFF;

                boolean withinThreshold = Math.abs(r1 - r2) <= threshold
                        && Math.abs(g1 - g2) <= threshold
                        && Math.abs(b1 - b2) <= threshold
                        && Math.abs(a1 - a2) <= threshold;

                if (withinThreshold) {
                    matchingPixels++;
                    int luminance = (int) Math.round(0.299 * r1 + 0.587 * g1 + 0.114 * b1);
                    int dimmed = (int) Math.round(luminance * 0.35);
                    int dimmedArgb = (0xFF << 24) | (dimmed << 16) | (dimmed << 8) | dimmed;
                    diffImage.setRGB(x, y, dimmedArgb);
                } else {
                    mismatchedPixels++;
                    diffImage.setRGB(x, y, MISMATCH_HIGHLIGHT_ARGB);
                }
            }
        }

        BigDecimal matchScore = BigDecimal.valueOf(matchingPixels)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(totalPixels), 2, RoundingMode.HALF_UP);

        byte[] diffPngBytes = encodePng(diffImage);
        return new PixelDiffResult(matchScore, totalPixels, mismatchedPixels, diffPngBytes);
    }

    private BufferedImage readImage(byte[] bytes, String label) {
        if (bytes == null || bytes.length == 0) {
            throw new BadRequestException(label + " must not be empty");
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw new BadRequestException(label + " is not a valid image");
            }
            return image;
        } catch (IOException ex) {
            throw new BadRequestException("Failed to decode " + label);
        }
    }

    private BufferedImage toArgb(BufferedImage source) {
        if (source.getType() == BufferedImage.TYPE_INT_ARGB) {
            return source;
        }
        BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = copy.createGraphics();
        try {
            g2d.setComposite(AlphaComposite.Src);
            g2d.drawImage(source, 0, 0, null);
        } finally {
            g2d.dispose();
        }
        return copy;
    }

    private byte[] encodePng(BufferedImage image) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            boolean written = ImageIO.write(image, "png", baos);
            if (!written) {
                throw new IllegalStateException("PNG ImageWriter is not available");
            }
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to encode diff heatmap PNG", ex);
        }
    }

    private void validateThreshold(int threshold) {
        if (threshold < 0 || threshold > 255) {
            throw new BadRequestException("colorThreshold must be between 0 and 255");
        }
    }
}
