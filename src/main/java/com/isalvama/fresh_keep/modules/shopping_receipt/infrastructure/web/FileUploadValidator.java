package com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.web;

import com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception.InvalidReceiptImageException;
import com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.web.dto.other.FileDto;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

@Component
public class FileUploadValidator {

    private static final Set<String> HEIF_BRANDS = Set.of("heic", "heix", "hevc", "hevx", "mif1", "msf1", "heif");
    private static final Set<String> HEVC_BRANDS = Set.of("heic", "heix", "hevc", "hevx");

    public FileDto validate(MultipartFile file) {
        if (file.isEmpty()) {
            throw new InvalidReceiptImageException("Uploaded file cannot be empty.");
        }

        final byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new InvalidReceiptImageException("Uploaded file could not be read.");
        }

        String contentType = sniffContentType(content);
        if (contentType == null) {
            throw new InvalidReceiptImageException("Uploaded file is not a valid image.");
        }
        return new FileDto(content, contentType);
    }

    private String sniffContentType(byte[] content) {
        String brand = heifBrand(content);
        if (brand != null) {
            return HEVC_BRANDS.contains(brand) ? "image/heic" : "image/heif";
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            if (input == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                return "image/" + reader.getFormatName().toLowerCase(Locale.ROOT);
            } finally {
                reader.dispose();
            }
        } catch (IOException e) {
            return null;
        }
    }

    private String heifBrand(byte[] b) {
        if (b.length < 12) {
            return null;
        }
        if (b[4] != 'f' || b[5] != 't' || b[6] != 'y' || b[7] != 'p') {
            return null;
        }
        String brand = new String(b, 8, 4, StandardCharsets.US_ASCII);
        return HEIF_BRANDS.contains(brand) ? brand : null;
    }
}
