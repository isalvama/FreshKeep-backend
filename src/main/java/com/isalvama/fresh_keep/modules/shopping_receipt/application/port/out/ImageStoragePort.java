package com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out;


public interface ImageStoragePort {

    String upload(byte[] fileContent, String mimeType, String folder);

    String retrieveUrl(String assetId);

    byte[] fetchImageBytes(String url);

    void delete(String assetId);
}
