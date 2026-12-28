package com.pixvouch.service;

import com.pixvouch.exception.BadRequestException;
import com.pixvouch.exception.ResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

@Service
public class FileStorageService {

    public static final long MAX_FILE_SIZE_BYTES = 10L * 1024L * 1024L;

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);
    private static final String REPORTS_SUBDIR = "reports";

    private final Path rootLocation;
    private final Path reportsLocation;

    public record ValidatedImage(byte[] bytes, BufferedImage image, String extension) {
    }

    public record LoadedImage(Resource resource, MediaType mediaType) {
    }

    public record LoadedPdf(Resource resource, MediaType mediaType) {
    }

    @Autowired
    public FileStorageService(@Value("${app.upload-dir:./uploads}") String uploadDir) {
        this(Paths.get(uploadDir));
    }

    public FileStorageService(Path rootLocation) {
        this.rootLocation = rootLocation.toAbsolutePath().normalize();
        this.reportsLocation = this.rootLocation.resolve(REPORTS_SUBDIR).normalize();
        ensureStorageDirectoryExists();
    }

    public ValidatedImage validateImage(MultipartFile file, String fieldName) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException(fieldName + " must not be empty");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException(fieldName + " exceeds maximum allowed size of 10 MB");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BadRequestException("Failed to read uploaded file for " + fieldName);
        }

        if (bytes.length == 0) {
            throw new BadRequestException(fieldName + " must not be empty");
        }
        return validateImageBytes(bytes, fieldName);
    }

    public ValidatedImage validateImageBytes(byte[] bytes, String fieldName) {
        if (bytes == null || bytes.length == 0) {
            throw new BadRequestException(fieldName + " must not be empty");
        }
        if (bytes.length > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException(fieldName + " exceeds maximum allowed size of 10 MB");
        }

        String extension = detectAllowedExtension(bytes, fieldName);
        BufferedImage decoded;
        try {
            decoded = ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException ex) {
            throw new BadRequestException(fieldName + " could not be decoded as a valid PNG or JPEG image");
        }

        if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
            throw new BadRequestException(fieldName + " must be a valid PNG or JPEG image");
        }

        return new ValidatedImage(bytes, decoded, extension);
    }

    public String storeUploadedImage(MultipartFile file, String fieldName) {
        ValidatedImage validated = validateImage(file, fieldName);
        return storeBytes(validated.bytes(), validated.extension());
    }

    public String storeValidatedImage(ValidatedImage validated) {
        return storeBytes(validated.bytes(), validated.extension());
    }

    public String storeDiffPng(byte[] pngBytes) {
        if (pngBytes == null || pngBytes.length == 0) {
            throw new IllegalArgumentException("Diff PNG bytes must not be empty");
        }
        return storeBytes(pngBytes, ".png");
    }

    public String storeReportPdf(byte[] pdfBytes) {
        if (pdfBytes == null || pdfBytes.length == 0) {
            throw new IllegalArgumentException("Report PDF bytes must not be empty");
        }
        ensureStorageDirectoryExists();

        String relativePath = REPORTS_SUBDIR + "/" + UUID.randomUUID() + ".pdf";
        Path target = resolveSafeReportPath(relativePath);
        try {
            Files.write(target, pdfBytes);
            return relativePath;
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to store report PDF file", ex);
        }
    }

    public LoadedPdf loadReportPdf(String storedPdfPath) {
        if (storedPdfPath == null || storedPdfPath.isBlank()) {
            throw new ResourceNotFoundException("Report PDF not found");
        }
        Path resolved = resolveSafeReportPath(storedPdfPath);
        if (!Files.exists(resolved) || !Files.isRegularFile(resolved)) {
            throw new ResourceNotFoundException("Report PDF file not found");
        }
        return new LoadedPdf(new FileSystemResource(resolved), MediaType.APPLICATION_PDF);
    }

    public LoadedImage loadImage(String storedFilename) {
        if (storedFilename == null || storedFilename.isBlank()) {
            throw new ResourceNotFoundException("Image not found");
        }

        Path resolved = resolveSafePath(storedFilename);
        if (!Files.exists(resolved) || !Files.isRegularFile(resolved)) {
            throw new ResourceNotFoundException("Image file not found");
        }

        MediaType mediaType = resolveMediaType(resolved);
        return new LoadedImage(new FileSystemResource(resolved), mediaType);
    }

    public void deleteQuietly(String storedFilename) {
        if (storedFilename == null || storedFilename.isBlank()) {
            return;
        }
        try {
            Path resolved = resolveSafePath(storedFilename);
            Files.deleteIfExists(resolved);
        } catch (RuntimeException | IOException ex) {
            log.warn("Failed to clean up stored file {}: {}", storedFilename, ex.getMessage());
        }
    }

    public Path getRootLocation() {
        return rootLocation;
    }

    private String storeBytes(byte[] bytes, String extension) {
        if (!".png".equals(extension) && !".jpg".equals(extension)) {
            throw new IllegalArgumentException("Unsupported storage extension: " + extension);
        }
        ensureStorageDirectoryExists();

        String filename = UUID.randomUUID() + extension;
        Path target = resolveSafePath(filename);
        try {
            Files.write(target, bytes);
            return filename;
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to store image file", ex);
        }
    }

    private String detectAllowedExtension(byte[] bytes, String fieldName) {
        try (ImageInputStream inputStream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (inputStream == null) {
                throw new BadRequestException(fieldName + " must be a valid PNG or JPEG image");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(inputStream);
            if (!readers.hasNext()) {
                throw new BadRequestException(fieldName + " must be a valid PNG or JPEG image");
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                return switch (format) {
                    case "png" -> ".png";
                    case "jpeg", "jpg" -> ".jpg";
                    default -> throw new BadRequestException(fieldName + " must be a PNG or JPEG image (detected: " + format + ")");
                };
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw new BadRequestException(fieldName + " must be a valid PNG or JPEG image");
        }
    }

    private Path resolveSafePath(String storedFilename) {
        Path resolved = rootLocation.resolve(storedFilename).normalize();
        if (!resolved.startsWith(rootLocation) || resolved.equals(rootLocation)) {
            throw new BadRequestException("Invalid image path");
        }
        return resolved;
    }

    private Path resolveSafeReportPath(String storedPdfPath) {
        Path resolved = rootLocation.resolve(storedPdfPath).normalize();
        if (!resolved.startsWith(reportsLocation) || resolved.equals(reportsLocation)) {
            throw new BadRequestException("Invalid report PDF path");
        }
        return resolved;
    }

    private MediaType resolveMediaType(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
            return MediaType.IMAGE_JPEG;
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }

    private void ensureStorageDirectoryExists() {
        try {
            Files.createDirectories(rootLocation);
            Files.createDirectories(reportsLocation);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not initialize upload directory: " + rootLocation, ex);
        }
    }
}
