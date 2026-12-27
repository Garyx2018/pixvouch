package com.pixvouch.service;

import com.pixvouch.exception.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileStorageServiceTest {

    @TempDir
    Path tempDir;

    private FileStorageService fileStorageService;

    @BeforeEach
    void setUp() {
        fileStorageService = new FileStorageService(tempDir);
    }

    @Test
    void storeUploadedImage_validPngWithTraversalFilename_savesUsingUuidPngName() throws Exception {
        byte[] pngBytes = encodeImage("png", BufferedImage.TYPE_INT_ARGB);
        MockMultipartFile file = new MockMultipartFile("designImage", "../../evil.png", "image/png", pngBytes);

        String storedName = fileStorageService.storeUploadedImage(file, "designImage");

        assertThat(storedName).endsWith(".png").doesNotContain("..").doesNotContain("/");
        assertThat(Files.exists(tempDir.resolve(storedName))).isTrue();

        FileStorageService.LoadedImage loaded = fileStorageService.loadImage(storedName);
        assertThat(loaded.mediaType()).isEqualTo(MediaType.IMAGE_PNG);
        assertThat(loaded.resource().exists()).isTrue();
    }

    @Test
    void storeUploadedImage_validJpeg_savesAsJpgAndLoadsAsImageJpeg() throws Exception {
        byte[] jpgBytes = encodeImage("jpeg", BufferedImage.TYPE_INT_RGB);
        MockMultipartFile file = new MockMultipartFile("buildImage", "screen.jpeg", "image/jpeg", jpgBytes);

        String storedName = fileStorageService.storeUploadedImage(file, "buildImage");

        assertThat(storedName).endsWith(".jpg");
        FileStorageService.LoadedImage loaded = fileStorageService.loadImage(storedName);
        assertThat(loaded.mediaType()).isEqualTo(MediaType.IMAGE_JPEG);
    }

    @Test
    void validateImage_textDisguisedAsPng_throwsBadRequest() {
        MockMultipartFile fake = new MockMultipartFile(
                "designImage",
                "fake.png",
                "image/png",
                "not actually an image".getBytes(StandardCharsets.UTF_8)
        );

        assertThatThrownBy(() -> fileStorageService.validateImage(fake, "designImage"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("PNG or JPEG");
    }

    @Test
    void validateImage_gifImage_throwsBadRequest() throws Exception {
        byte[] gifBytes = encodeImage("gif", BufferedImage.TYPE_INT_RGB);
        MockMultipartFile gif = new MockMultipartFile("designImage", "anim.png", "image/png", gifBytes);

        assertThatThrownBy(() -> fileStorageService.validateImage(gif, "designImage"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("PNG or JPEG");
    }

    @Test
    void validateImage_emptyFile_throwsBadRequest() {
        MockMultipartFile empty = new MockMultipartFile("designImage", "empty.png", "image/png", new byte[0]);

        assertThatThrownBy(() -> fileStorageService.validateImage(empty, "designImage"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void validateImage_oversizedFile_throwsBadRequest() {
        byte[] tooLarge = new byte[(int) FileStorageService.MAX_FILE_SIZE_BYTES + 1];
        MockMultipartFile file = new MockMultipartFile("designImage", "huge.png", "image/png", tooLarge);

        assertThatThrownBy(() -> fileStorageService.validateImage(file, "designImage"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("10 MB");
    }

    @Test
    void loadImage_pathTraversalAttempt_throwsBadRequest() {
        assertThatThrownBy(() -> fileStorageService.loadImage("../outside.png"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid image path");
    }

    private byte[] encodeImage(String format, int imageType) throws Exception {
        BufferedImage img = new BufferedImage(8, 8, imageType);
        img.setRGB(0, 0, Color.RED.getRGB());
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, format, baos);
        return baos.toByteArray();
    }
}
