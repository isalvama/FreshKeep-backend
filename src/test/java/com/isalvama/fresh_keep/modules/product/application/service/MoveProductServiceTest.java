package com.isalvama.fresh_keep.modules.product.application.service;

import com.isalvama.fresh_keep.modules.product.application.exception.MoveProductDataUnavailableException;
import com.isalvama.fresh_keep.modules.product.application.port.in.command.MoveProductCommand;
import com.isalvama.fresh_keep.modules.product.application.port.in.result.MoveProductResult;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductRepositoryPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductStorageSpotHistoryRepositoryPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.SpaceParticipancyLookUpPort;
import com.isalvama.fresh_keep.modules.product.application.service.dto.MovedProductExpirationDateResolverDto;
import com.isalvama.fresh_keep.modules.product.domain.exception.InvalidProductMoveException;
import com.isalvama.fresh_keep.modules.product.domain.exception.NonExistentProductException;
import com.isalvama.fresh_keep.modules.product.domain.model.Product;
import com.isalvama.fresh_keep.modules.product.domain.model.ProductType;
import com.isalvama.fresh_keep.modules.product.domain.model.value_object.Money;
import com.isalvama.fresh_keep.modules.product.domain.model.value_object.ProductName;
import com.isalvama.fresh_keep.modules.product.infrastructure.exception.ProductStorageSpotHistoryPersistenceException;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception.SpaceNotAccessibleException;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.value_object.ShoppingReceiptId;
import com.isalvama.fresh_keep.modules.space.domain.model.value_object.StorageSpotId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MoveProductServiceTest {

    @Mock private ProductRepositoryPort productRepositoryPort;
    @Mock private SpaceParticipancyLookUpPort spaceParticipancyLookUpPort;
    @Mock private ProductStorageSpotHistoryRepositoryPort historyRepositoryPort;
    @Mock private MovedProductExpirationDateResolver movedProductExpirationDateResolver;

    private final Clock clock = Clock.fixed(Instant.parse("2026-09-16T10:00:00Z"), ZoneOffset.UTC);
    private final UUID userId = UUID.randomUUID();
    private final StorageSpotId oldStorageSpotId = StorageSpotId.create();
    private final StorageSpotId newStorageSpotId = StorageSpotId.create();
    private final Product product = Product.create(
            ProductName.from("Milk"), LocalDate.of(2026, 9, 20), oldStorageSpotId,
            ProductType.DAIRY, ShoppingReceiptId.create(), Money.from(BigDecimal.valueOf(1.5), "USD"));
    private MoveProductService service;

    @BeforeEach
    void setUp() {
        service = new MoveProductService(productRepositoryPort, spaceParticipancyLookUpPort,
                historyRepositoryPort, clock, movedProductExpirationDateResolver);
    }

    @Test
    void execute_movesTheProductAndReturnsTheUpdatedValues() {
        MoveProductCommand command = command();
        LocalDate newExpirationDate = LocalDate.of(2026, 9, 25);
        givenProductIsAccessible(command);
        when(movedProductExpirationDateResolver.recalculate(any())).thenReturn(newExpirationDate);

        MoveProductResult result = service.execute(command);

        assertEquals(product.getId().toString(), result.productId());
        assertEquals(newStorageSpotId.toString(), result.newStorageSpotId());
        assertEquals(newExpirationDate, result.newExpirationDate());
        assertEquals(newStorageSpotId, product.getActualStorageSpotId());
        assertEquals(newExpirationDate, product.getExpirationDate());
        InOrder inOrder = inOrder(productRepositoryPort, historyRepositoryPort);
        inOrder.verify(productRepositoryPort).save(product);
        inOrder.verify(historyRepositoryPort).saveProductMove(product, userId);
    }

    @Test
    void execute_passesCorrectDataToTheResolver() {
        MoveProductCommand command = command();
        givenProductIsAccessible(command);
        when(movedProductExpirationDateResolver.recalculate(any())).thenReturn(LocalDate.of(2026, 9, 25));

        service.execute(command);

        ArgumentCaptor<MovedProductExpirationDateResolverDto> captor =
                ArgumentCaptor.forClass(MovedProductExpirationDateResolverDto.class);
        verify(movedProductExpirationDateResolver).recalculate(captor.capture());
        MovedProductExpirationDateResolverDto recalculated = captor.getValue();
        assertSame(product, recalculated.product());
        assertEquals(oldStorageSpotId.toString(), recalculated.oldSpotId());
        assertEquals(newStorageSpotId.toString(), recalculated.newSpotId());
        verify(productRepositoryPort).save(product);
        verify(historyRepositoryPort).saveProductMove(product, userId);
    }

    @Test
    void execute_doesNotRecalculateExpirationDateWhenTheProductIsAlreadyExpired() {
        Product expiredProduct = Product.create(
                ProductName.from("Milk"), LocalDate.of(2026, 9, 10), oldStorageSpotId,
                ProductType.DAIRY, ShoppingReceiptId.create(), Money.from(BigDecimal.valueOf(1.5), "USD"));
        MoveProductCommand command = new MoveProductCommand(userId, expiredProduct.getId().value(),
                oldStorageSpotId.value(), newStorageSpotId.value());
        when(productRepositoryPort.findById(any())).thenReturn(Optional.of(expiredProduct));
        when(spaceParticipancyLookUpPort.filterAccessible(any(), any()))
                .thenReturn(Set.of(oldStorageSpotId.toString(), newStorageSpotId.toString()));

        MoveProductResult result = service.execute(command);

        assertEquals(newStorageSpotId.toString(), result.newStorageSpotId());
        assertEquals(LocalDate.of(2026, 9, 10), result.newExpirationDate());
        assertEquals(newStorageSpotId, expiredProduct.getActualStorageSpotId());
        assertEquals(LocalDate.of(2026, 9, 10), expiredProduct.getExpirationDate());
        verifyNoInteractions(movedProductExpirationDateResolver);
        verify(productRepositoryPort).save(expiredProduct);
        verify(historyRepositoryPort).saveProductMove(expiredProduct, userId);
    }

    @Test
    void execute_clampsToTodayWhenTheResolverReturnsAPastDateForANotYetExpiredProduct() {
        MoveProductCommand command = command();
        givenProductIsAccessible(command);
        when(movedProductExpirationDateResolver.recalculate(any())).thenReturn(LocalDate.of(2026, 9, 1));

        MoveProductResult result = service.execute(command);

        assertEquals(LocalDate.of(2026, 9, 16), result.newExpirationDate());
        assertEquals(LocalDate.of(2026, 9, 16), product.getExpirationDate());
    }

    @Test
    void execute_throwsWhenProductDoesNotExist() {
        MoveProductCommand command = command();
        when(productRepositoryPort.findById(any())).thenReturn(Optional.empty());

        assertThrows(NonExistentProductException.class, () -> service.execute(command));

        verifyNoInteractions(spaceParticipancyLookUpPort, movedProductExpirationDateResolver);
        verify(productRepositoryPort, never()).save(any());
        verify(historyRepositoryPort, never()).saveProductMove(any(), any());
    }

    @Test
    void execute_throwsWhenEitherStorageSpotIsNotAccessible() {
        MoveProductCommand command = command();
        when(productRepositoryPort.findById(any())).thenReturn(Optional.of(product));
        when(spaceParticipancyLookUpPort.filterAccessible(any(), any()))
                .thenReturn(Set.of(oldStorageSpotId.toString()));

        assertThrows(SpaceNotAccessibleException.class, () -> service.execute(command));

        verifyNoInteractions(movedProductExpirationDateResolver);
        verify(productRepositoryPort, never()).save(any());
        verify(historyRepositoryPort, never()).saveProductMove(any(), any());
    }

    @Test
    void execute_throwsWhenOldStorageSpotDoesNotMatchTheProductLocation() {
        MoveProductCommand command = new MoveProductCommand(userId, product.getId().value(),
                StorageSpotId.create().value(), newStorageSpotId.value());
        when(productRepositoryPort.findById(any())).thenReturn(Optional.of(product));

        assertThrows(InvalidProductMoveException.class, () -> service.execute(command));

        verifyNoInteractions(spaceParticipancyLookUpPort, movedProductExpirationDateResolver);
        verify(productRepositoryPort, never()).save(any());
        verify(historyRepositoryPort, never()).saveProductMove(any(), any());
    }

    @Test
    void execute_throwsWhenPersistedProductSpotIdMatchesNewSpotId() {
        MoveProductCommand command = new MoveProductCommand(userId, product.getId().value(),
                oldStorageSpotId.value(), oldStorageSpotId.value());
        when(productRepositoryPort.findById(any())).thenReturn(Optional.of(product));

        assertThrows(InvalidProductMoveException.class, () -> service.execute(command));

        verifyNoInteractions(spaceParticipancyLookUpPort, movedProductExpirationDateResolver);
        verify(productRepositoryPort, never()).save(any());
        verify(historyRepositoryPort, never()).saveProductMove(any(), any());
    }

    @Test
    void execute_propagatesTheExceptionThrownByTheResolver() {
        MoveProductCommand command = command();
        givenProductIsAccessible(command);
        when(movedProductExpirationDateResolver.recalculate(any()))
                .thenThrow(new MoveProductDataUnavailableException("Unable to recalculate"));

        assertThrows(MoveProductDataUnavailableException.class, () -> service.execute(command));

        verify(productRepositoryPort, never()).save(any());
        verify(historyRepositoryPort, never()).saveProductMove(any(), any());
    }

    @Test
    void execute_propagatesTheHistoryPersistenceExceptionWhenTheMoveCannotBeRecorded() {
        MoveProductCommand command = command();
        givenProductIsAccessible(command);
        when(movedProductExpirationDateResolver.recalculate(any())).thenReturn(LocalDate.of(2026, 9, 25));
        doThrow(new ProductStorageSpotHistoryPersistenceException("Error occurred"))
                .when(historyRepositoryPort).saveProductMove(any(), any());

        assertThrows(ProductStorageSpotHistoryPersistenceException.class, () -> service.execute(command));

        verify(productRepositoryPort).save(product);
        verify(historyRepositoryPort).saveProductMove(product, userId);
    }

    private MoveProductCommand command() {
        return new MoveProductCommand(userId, product.getId().value(),
                oldStorageSpotId.value(), newStorageSpotId.value());
    }

    private void givenProductIsAccessible(MoveProductCommand command) {
        when(productRepositoryPort.findById(any())).thenReturn(Optional.of(product));
        when(spaceParticipancyLookUpPort.filterAccessible(command.userId().toString(), Set.of(
                command.oldStorageSpotId().toString(), command.newStorageSpotId().toString())))
                .thenReturn(Set.of(command.oldStorageSpotId().toString(), command.newStorageSpotId().toString()));
    }
}
