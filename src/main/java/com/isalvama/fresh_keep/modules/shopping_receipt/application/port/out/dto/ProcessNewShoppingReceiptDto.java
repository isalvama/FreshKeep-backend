package com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.dto;

import java.time.Clock;
import java.util.List;

public record ProcessNewShoppingReceiptDto(
        byte[] fileContent,
        String fileMimeType,
        List<StorageSpotDto> storageSpots,
        Clock clock,
        List<String> productTypes,
        List<String> moneyCurrencies,
        String language
) {
}
