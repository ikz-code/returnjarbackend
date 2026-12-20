package com.returnjar.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.concurrent.TimeUnit;

@Service
public class OcrService {
    private static final long MAX_IMAGE_PIXELS = 20_000_000L;
    private static final int MAX_TEXT_LENGTH = 100_000;

    private final String command;
    private final long timeoutSeconds;

    public OcrService(
        @Value("${returnjar.ocr.command:tesseract}") String command,
        @Value("${returnjar.ocr.timeout-seconds:15}") long timeoutSeconds
    ) {
        this.command = command;
        this.timeoutSeconds = timeoutSeconds;
    }

    public String readText(byte[] imageBytes) {
        if (imageBytes.length == 0 || imageBytes.length > 10 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image must be between 1 byte and 10 MB");
        }
        validateImage(imageBytes);
        Path image = null;
        Path output = null;
        Path errors = null;
        try {
            image = Files.createTempFile("returnjar-ocr-", ".image");
            output = Files.createTempFile("returnjar-ocr-", ".txt");
            errors = Files.createTempFile("returnjar-ocr-", ".log");
            Files.write(image, imageBytes);
            Process process = new ProcessBuilder(command, image.toString(), "stdout", "-l", "eng")
                .redirectOutput(output.toFile())
                .redirectError(errors.toFile())
                .start();
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Image processing timed out");
            }
            if (process.exitValue() != 0) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Screenshot text recognition failed");
            }
            byte[] text = Files.readAllBytes(output);
            if (text.length > MAX_TEXT_LENGTH) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Recognized text is too large");
            }
            return new String(text, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Screenshot text recognition is unavailable");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Screenshot processing was interrupted");
        } finally {
            deleteQuietly(image);
            deleteQuietly(output);
            deleteQuietly(errors);
        }
    }

    private static void validateImage(byte[] bytes) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported image");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported image");
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!format.equalsIgnoreCase("png") && !format.equalsIgnoreCase("jpeg")) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only PNG and JPG images are supported");
                }
                reader.setInput(input, true, true);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_IMAGE_PIXELS) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image dimensions are too large");
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported image");
        }
    }

    private static void deleteQuietly(Path path) {
        if (path != null) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
                // Temporary OCR artifacts are best-effort cleanup.
            }
        }
    }
}
