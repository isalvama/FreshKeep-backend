package com.isalvama.fresh_keep.modules.product.application.service;

import com.isalvama.fresh_keep.modules.product.application.exception.MoveProductDataUnavailableException;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductMovedExpirationDateCalculatorPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductShoppingDateLookUpPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductStorageSpotHistoryRepositoryPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.StorageSpotLookUpPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.dto.ProductChangesDto;
import com.isalvama.fresh_keep.modules.product.application.port.out.dto.ProductMovedDto;
import com.isalvama.fresh_keep.modules.product.application.port.out.dto.StorageSpotInfoDto;
import com.isalvama.fresh_keep.modules.product.application.service.dto.MovedProductExpirationDateResolverDto;
import com.isalvama.fresh_keep.modules.product.application.service.dto.ProductMove;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
@RequiredArgsConstructor
public class MovedProductExpirationDateResolver {
    private final ProductShoppingDateLookUpPort productShoppingDateLookUpPort;
    private final ProductStorageSpotHistoryRepositoryPort productStorageSpotHistoryRepositoryPort;
    private final StorageSpotLookUpPort storageSpotLookUpPort;
    private final ProductMovedExpirationDateCalculatorPort productMovedExpirationDateCalculatorPort;
    private final Clock clock;


    LocalDate recalculate (MovedProductExpirationDateResolverDto dto){
        LocalDate shoppingDate = productShoppingDateLookUpPort.findShoppingDate(dto.product().getShoppingReceiptId().toString())
                .orElseThrow(() -> new MoveProductDataUnavailableException("Unable to find the shopping date of the product to be moved, with id " + dto.product().getId().toString()));

        List<ProductMove> productMoves = productStorageSpotHistoryRepositoryPort.findByProductId(dto.product().getId());
        if (productMoves.isEmpty()){
            throw new MoveProductDataUnavailableException("Unable to retrieve the storage spot history of the product with id " + dto.product().getId().toString());
        }

        Set<String> referencedStorageSpotIds = Stream.concat(Stream.of(dto.oldSpotId(), dto.newSpotId()),
                        productMoves.stream().map(ProductMove::newStorageSpotId))
                .collect(Collectors.toSet());

        Map<String, StorageSpotInfoDto> storageSpotInfoById = storageSpotLookUpPort.findByIds(referencedStorageSpotIds).stream().filter(Objects::nonNull)
                .collect(Collectors.toMap(StorageSpotInfoDto::id, Function.identity(), (existing, duplicate) -> existing));
        List<String> referencedStorageSpotIdsWithoutInfo = referencedStorageSpotIds.stream().filter(rss -> !storageSpotInfoById.containsKey(rss)).toList();
        if (!referencedStorageSpotIdsWithoutInfo.isEmpty()){
            throw new MoveProductDataUnavailableException("Unable to retrieve data of the storage spots with id "+ String.join(", ", referencedStorageSpotIdsWithoutInfo));
        }

        LocalDate newExpirationDate = productMovedExpirationDateCalculatorPort.execute(
                new ProductMovedDto(
                        dto.product().getName().value(),
                        dto.product().getProductType().name(),
                shoppingDate,
                productMoves.stream().map(pm -> ProductChangesDto.from(pm, storageSpotInfoById.get(pm.newStorageSpotId()))).toList(),
                storageSpotInfoById.get(dto.oldSpotId()),
                storageSpotInfoById.get(dto.newSpotId()),
                clock
        ));

        if (newExpirationDate == null){
            throw new MoveProductDataUnavailableException(
                    "No new expiration date could be calculated for the product with id " + dto.product().getId());
        }
        return newExpirationDate;
    }
}
