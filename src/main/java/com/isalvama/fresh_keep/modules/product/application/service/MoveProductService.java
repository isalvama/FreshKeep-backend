package com.isalvama.fresh_keep.modules.product.application.service;

import com.isalvama.fresh_keep.modules.product.application.port.in.MoveProductUseCase;
import com.isalvama.fresh_keep.modules.product.application.port.in.command.MoveProductCommand;
import com.isalvama.fresh_keep.modules.product.application.port.in.result.MoveProductResult;
import com.isalvama.fresh_keep.modules.product.application.port.out.*;
import com.isalvama.fresh_keep.modules.product.application.service.dto.MovedProductExpirationDateResolverDto;
import com.isalvama.fresh_keep.modules.product.domain.exception.InvalidProductMoveException;
import com.isalvama.fresh_keep.modules.product.domain.exception.NonExistentProductException;
import com.isalvama.fresh_keep.modules.product.domain.model.Product;
import com.isalvama.fresh_keep.modules.product.domain.model.value_object.ProductId;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception.SpaceNotAccessibleException;
import com.isalvama.fresh_keep.modules.space.domain.model.value_object.StorageSpotId;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MoveProductService implements MoveProductUseCase {
    private final ProductRepositoryPort productRepositoryPort;
    private final SpaceParticipancyLookUpPort spaceParticipancyLookUpPort;
    private final ProductStorageSpotHistoryRepositoryPort productStorageSpotHistoryRepositoryPort;
    private final Clock clock;
    private final MovedProductExpirationDateResolver movedProductExpirationDateResolver;

    @Transactional
    @Override
    public MoveProductResult execute(MoveProductCommand command) {

        Product product = productRepositoryPort.findById(ProductId.from(command.productId().toString()))
                .orElseThrow(() -> new NonExistentProductException("Product with id " + command.productId() + " does not exist."));

        if (!product.getActualStorageSpotId().value()
                .equals(command.oldStorageSpotId())) {
            throw new InvalidProductMoveException("The storage spot of the persisted product with id " + command.productId() + " does not match the value of MoveProductCommand.oldStorageSpotId instance.");
        }

        if (product.getActualStorageSpotId().value()
                .equals(command.newStorageSpotId())) {
            throw new InvalidProductMoveException("The product with id " + command.productId() + " cannot be moved to the same storage spot it is already stored in.");
        }

        Set<String> storageSpotIds = Set.of(command.oldStorageSpotId().toString(), command.newStorageSpotId().toString());
        Set<String> accessibleSpotsIds = spaceParticipancyLookUpPort.filterAccessible(command.userId().toString(), storageSpotIds);
        List<String> inaccessibleStorageSpots = storageSpotIds.stream().filter(ssId-> !accessibleSpotsIds.contains(ssId)).toList();
        if (!inaccessibleStorageSpots.isEmpty()){
            throw new SpaceNotAccessibleException("User with id " + command.userId() + " is not a participant of the space/s of the storage spot/s with id " + String.join(", ", inaccessibleStorageSpots));
        }

        StorageSpotId newStorageSpotId = StorageSpotId.from(command.newStorageSpotId().toString());

        if (!product.isExpired(clock)) {
            LocalDate newExpirationDate = movedProductExpirationDateResolver.recalculate(new MovedProductExpirationDateResolverDto(product, command.oldStorageSpotId().toString(), command.newStorageSpotId().toString()));
            product.updateStorageSpot(newStorageSpotId, newExpirationDate, clock);
        }

        if (product.isExpired(clock)){
            product.updateStorageSpotWhenExpired(newStorageSpotId);
        }

        productRepositoryPort.save(product);
        productStorageSpotHistoryRepositoryPort.saveProductMove(product, command.userId());

        return new MoveProductResult(
                product.getId().toString(),
                product.getActualStorageSpotId().toString(),
                product.getExpirationDate()
        );
    }
}
