package com.isalvama.fresh_keep.modules.shopping_receipt.application.service;

import com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception.InvalidReceiptImageException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
public class FileUploadValidator {
    public void validate(MultipartFile file){
        if (file.isEmpty()){
            throw new InvalidReceiptImageException("Uploaded file cannot be empty.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
            if (ImageIO.read(new ByteArrayInputStream(bytes)) != null) {
                return;
            }
        } catch (IOException e) {
            throw new InvalidReceiptImageException("Uploaded file is not valid.");
        }
        if (isHeic(bytes)){
            return;
        }
        throw new InvalidReceiptImageException("Uploaded file is not a valid image.");
    }

    private boolean isHeic(byte[] b) {
        if (b.length < 12) return false;
        if (b[4] != 'f' || b[5] != 't' || b[6] != 'y' || b[7] != 'p') return false;
        String brand = new String(b, 8, 4, StandardCharsets.US_ASCII);
        return brand.equals("heic") || brand.equals("heix")
                || brand.equals("hevc") || brand.equals("hevx")
                || brand.equals("mif1") || brand.equals("msf1")
                || brand.equals("heif");
    }

}
