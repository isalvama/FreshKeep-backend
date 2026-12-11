package com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.web.dto.other;

public record FileDto(
        byte[] content,
        String contentType
) {
}
