package com.isalvama.fresh_keep.modules.shopping_receipt.application.port.in.command;

public record ProcessNewShoppingReceiptCommand(
        String creatorId,
        String spaceId,
        byte[] fileContent,
        String fileMimeType,
        String language
) {
}
