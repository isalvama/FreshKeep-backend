package com.isalvama.fresh_keep.modules.shopping_receipt.application.service;

import com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception.InvalidReceiptImageException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FileUploadValidatorTest {

    private final FileUploadValidator validator = new FileUploadValidator();

    @Test
    void validate_acceptsJpegImage() throws IOException {
        MockMultipartFile file = new MockMultipartFile(
                "file", "receipt.jpg", "image/jpeg", imageBytes("jpg"));

        assertDoesNotThrow(() -> validator.validate(file));
    }

    @Test
    void validate_acceptsPngImage() throws IOException {
        MockMultipartFile file = new MockMultipartFile(
                "file", "receipt.png", "image/png", imageBytes("png"));

        assertDoesNotThrow(() -> validator.validate(file));
    }

    @Test
    void validate_acceptsGifImage() throws IOException {
        MockMultipartFile file = new MockMultipartFile(
                "file", "receipt.gif", "image/gif", imageBytes("gif"));

        assertDoesNotThrow(() -> validator.validate(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"heic", "heix", "hevc", "hevx", "mif1", "msf1", "heif"})
    void validate_acceptsEveryHeifBrand(String brand) {
        MockMultipartFile file = new MockMultipartFile(
                "file", "receipt.heic", "image/heic", heicBytes(brand));

        assertDoesNotThrow(() -> validator.validate(file));
    }

    @ParameterizedTest
    @ValueSource(strings = {"isom", "mp42", "avif", "qt  "})
    void validate_rejectsNonHeifFtypBrand(String brand) {
        MockMultipartFile file = new MockMultipartFile(
                "file", "video.mp4", "video/mp4", heicBytes(brand));

        assertThrows(InvalidReceiptImageException.class, () -> validator.validate(file));
    }

    @Test
    void validate_rejectsTruncatedFtypHeader() {
        byte[] bytes = new byte[8];
        bytes[4] = 'f';
        bytes[5] = 't';
        bytes[6] = 'y';
        bytes[7] = 'p';
        MockMultipartFile file = new MockMultipartFile(
                "file", "truncated.heic", "image/heic", bytes);

        assertThrows(InvalidReceiptImageException.class, () -> validator.validate(file));
    }

    @Test
    void validate_ignoresDeclaredContentType() throws IOException {
        MockMultipartFile file = new MockMultipartFile(
                "file", "receipt.txt", "text/plain", imageBytes("jpg"));

        assertDoesNotThrow(() -> validator.validate(file));
    }

    @Test
    void validate_rejectsNonImageBytes() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "not-an-image.jpg", "image/jpeg", new byte[]{1, 2, 3, 4, 5});

        assertThrows(InvalidReceiptImageException.class, () -> validator.validate(file));
    }

    @Test
    void validate_rejectsEmptyFile() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "empty.jpg", "image/jpeg", new byte[0]);

        assertThrows(InvalidReceiptImageException.class, () -> validator.validate(file));
    }

    private byte[] imageBytes(String format) throws IOException {
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    private byte[] heicBytes(String brand) {
        byte[] bytes = new byte[16];
        bytes[4] = 'f';
        bytes[5] = 't';
        bytes[6] = 'y';
        bytes[7] = 'p';
        byte[] brandBytes = brand.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(brandBytes, 0, bytes, 8, 4);
        return bytes;
    }
}
