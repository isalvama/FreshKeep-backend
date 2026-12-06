package com.isalvama.fresh_keep.modules.product.application.service.dto;

import com.isalvama.fresh_keep.modules.product.domain.model.Product;

public record MovedProductExpirationDateResolverDto(
        Product product,
        String oldSpotId,
        String newSpotId) {
}
