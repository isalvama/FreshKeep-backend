package com.isalvama.fresh_keep.modules.product.application.service;

import com.isalvama.fresh_keep.modules.product.application.exception.MoveProductDataUnavailableException;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductMovedExpirationDateCalculatorPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductShoppingDateLookUpPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductStorageSpotHistoryRepositoryPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.StorageSpotLookUpPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.dto.ProductMovedDto;
import com.isalvama.fresh_keep.modules.product.application.port.out.dto.StorageSpotInfoDto;
import com.isalvama.fresh_keep.modules.product.application.service.dto.MovedProductExpirationDateResolverDto;
import com.isalvama.fresh_keep.modules.product.application.service.dto.ProductMove;
import com.isalvama.fresh_keep.modules.product.domain.model.Product;
import com.isalvama.fresh_keep.modules.product.domain.model.ProductType;
import com.isalvama.fresh_keep.modules.product.domain.model.value_object.Money;
import com.isalvama.fresh_keep.modules.product.domain.model.value_object.ProductName;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.value_object.ShoppingReceiptId;
import com.isalvama.fresh_keep.modules.space.domain.model.value_object.StorageSpotId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.*;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MovedProductExpirationDateResolverTest {
    @Mock
    private ProductShoppingDateLookUpPort productShoppingDateLookUpPort;
    @Mock
    private ProductStorageSpotHistoryRepositoryPort productStorageSpotHistoryRepositoryPort;
    @Mock
    private StorageSpotLookUpPort storageSpotLookUpPort;
    @Mock
    private ProductMovedExpirationDateCalculatorPort productMovedExpirationDateCalculatorPort;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T10:00:00Z"), ZoneOffset.UTC);

    private final LocalDate shoppingDate = LocalDate.of(2026, 11, 30);

    private final UUID userId = UUID.randomUUID();
    private final String oldSpotId          = "11111111-1111-1111-1111-111111111111";
    private final String intermediateSpotId = "22222222-2222-2222-2222-222222222222";
    private final String newSpotId          = "33333333-3333-3333-3333-333333333333";

    private final List<StorageSpotInfoDto> storageSpotInfos = List.of(
            StorageSpotInfoDto.create("11111111-1111-1111-1111-111111111111", "Fridge", "FRIDGE"),
            StorageSpotInfoDto.create("22222222-2222-2222-2222-222222222222", "Pantry", "PANTRY"),
            StorageSpotInfoDto.create("33333333-3333-3333-3333-333333333333", "Freezer", "FREEZER")
    );

    private final List<ProductMove> productMoves = List.of(
            new ProductMove(userId.toString(), oldSpotId,
                    LocalDateTime.of(2026, 11, 30, 9, 0),  LocalDate.of(2026, 12, 5)),
            new ProductMove(userId.toString(), intermediateSpotId,
                    LocalDateTime.of(2026, 12, 3, 18, 30), LocalDate.of(2026, 12, 12))
    );

    private final Product product = Product.create(
            ProductName.from("Milk"),
            LocalDate.of(2026, 12, 5),
            StorageSpotId.of(UUID.fromString(oldSpotId)),
            ProductType.DAIRY,
            ShoppingReceiptId.create(),
            Money.from(BigDecimal.valueOf(1.5), "USD"));

    private final MovedProductExpirationDateResolverDto dto = new MovedProductExpirationDateResolverDto(
            product, oldSpotId, newSpotId);

    private MovedProductExpirationDateResolver resolver;

    @BeforeEach
        void setUp(){
        resolver = new MovedProductExpirationDateResolver(
                productShoppingDateLookUpPort, productStorageSpotHistoryRepositoryPort, storageSpotLookUpPort, productMovedExpirationDateCalculatorPort, clock
        );
    }

    @Test
    void recalculate_returnsNewExpirationDateSuccessfully() {

        LocalDate newExpDate = LocalDate.of(2026, 12, 7);
        when(productShoppingDateLookUpPort.findShoppingDate(any())).thenReturn(Optional.of(shoppingDate));
        when(productStorageSpotHistoryRepositoryPort.findByProductId(any())).thenReturn(productMoves);
        when(storageSpotLookUpPort.findByIds(any())).thenReturn(storageSpotInfos);
        when(productMovedExpirationDateCalculatorPort.execute(any())).thenReturn(newExpDate);

        LocalDate result = resolver.recalculate(dto);

        assertEquals(newExpDate, result);
        verify(productShoppingDateLookUpPort).findShoppingDate(product.getShoppingReceiptId().toString());
        verify(productStorageSpotHistoryRepositoryPort).findByProductId(product.getId());
        verify(storageSpotLookUpPort).findByIds(any());
        verify(productMovedExpirationDateCalculatorPort).execute(any());
    }

    @Test
    void recalculate_throwsWhenProductShoppingDateLookUpPortReturnsEmptyOptional() {
        when(productShoppingDateLookUpPort.findShoppingDate(any())).thenReturn(Optional.empty());

        assertThrows(MoveProductDataUnavailableException.class, () -> resolver.recalculate(dto));
        verify(productShoppingDateLookUpPort).findShoppingDate(product.getShoppingReceiptId().toString());
        verify(productStorageSpotHistoryRepositoryPort, never()).findByProductId(any());
        verify(storageSpotLookUpPort, never()).findByIds(any());
        verify(productMovedExpirationDateCalculatorPort, never()).execute(any());
    }

    @Test
    void recalculate_throwsWhenProductStorageSpotHistoryRepositoryPortReturnsEmptyList() {
        when(productShoppingDateLookUpPort.findShoppingDate(any())).thenReturn(Optional.of(shoppingDate));
        when(productStorageSpotHistoryRepositoryPort.findByProductId(any())).thenReturn(List.of());

        assertThrows(MoveProductDataUnavailableException.class, () -> resolver.recalculate(dto));
        verify(productShoppingDateLookUpPort).findShoppingDate(product.getShoppingReceiptId().toString());
        verify(productStorageSpotHistoryRepositoryPort).findByProductId(product.getId());
        verify(storageSpotLookUpPort, never()).findByIds(any());
        verify(productMovedExpirationDateCalculatorPort, never()).execute(any());
    }

    @Test
    void recalculate_throwsWhenProductMovedExpirationDateCalculatorPortReturnsNullExpDate() {
        LocalDate newExpDate = LocalDate.of(2026, 12, 7);
        when(productShoppingDateLookUpPort.findShoppingDate(any())).thenReturn(Optional.of(shoppingDate));
        when(productStorageSpotHistoryRepositoryPort.findByProductId(any())).thenReturn(productMoves);
        when(storageSpotLookUpPort.findByIds(any())).thenReturn(storageSpotInfos);
        when(productMovedExpirationDateCalculatorPort.execute(any())).thenReturn(null);

        assertThrows(MoveProductDataUnavailableException.class, () -> resolver.recalculate(dto));
        verify(productShoppingDateLookUpPort).findShoppingDate(product.getShoppingReceiptId().toString());
        verify(productStorageSpotHistoryRepositoryPort).findByProductId(product.getId());
        verify(storageSpotLookUpPort).findByIds(any());
        verify(productMovedExpirationDateCalculatorPort).execute(any());
    }

    @Test
    void recalculate_throwsWhenStorageSpotInfoMissingForReferencedSpot() {
        List<StorageSpotInfoDto> incompleteStorageSpotInfos = List.of(
                StorageSpotInfoDto.create(oldSpotId, "Fridge", "FRIDGE"),
                StorageSpotInfoDto.create(intermediateSpotId, "Pantry", "PANTRY")
        );
        when(productShoppingDateLookUpPort.findShoppingDate(any())).thenReturn(Optional.of(shoppingDate));
        when(productStorageSpotHistoryRepositoryPort.findByProductId(any())).thenReturn(productMoves);
        when(storageSpotLookUpPort.findByIds(any())).thenReturn(incompleteStorageSpotInfos);

        assertThrows(MoveProductDataUnavailableException.class, () -> resolver.recalculate(dto));
        verify(productShoppingDateLookUpPort).findShoppingDate(product.getShoppingReceiptId().toString());
        verify(productStorageSpotHistoryRepositoryPort).findByProductId(product.getId());
        verify(storageSpotLookUpPort).findByIds(any());
        verify(productMovedExpirationDateCalculatorPort, never()).execute(any());
    }

    @Test
    void recalculate_ignoresNullAndDuplicateStorageSpotInfos() {
        LocalDate newExpDate = LocalDate.of(2026, 12, 7);
        List<StorageSpotInfoDto> storageSpotInfosWithNullsAndDuplicates = Arrays.asList(
                null,
                StorageSpotInfoDto.create(oldSpotId, "Fridge", "FRIDGE"),
                StorageSpotInfoDto.create(oldSpotId, "Fridge", "FRIDGE"),
                StorageSpotInfoDto.create(intermediateSpotId, "Pantry", "PANTRY"),
                StorageSpotInfoDto.create(newSpotId, "Freezer", "FREEZER")
        );
        when(productShoppingDateLookUpPort.findShoppingDate(any())).thenReturn(Optional.of(shoppingDate));
        when(productStorageSpotHistoryRepositoryPort.findByProductId(any())).thenReturn(productMoves);
        when(storageSpotLookUpPort.findByIds(any())).thenReturn(storageSpotInfosWithNullsAndDuplicates);
        when(productMovedExpirationDateCalculatorPort.execute(any())).thenReturn(newExpDate);

        LocalDate result = resolver.recalculate(dto);

        assertEquals(newExpDate, result);
        verify(productMovedExpirationDateCalculatorPort).execute(any());
    }

    @Test
    void recalculate_passesCorrectDataToCalculator() {
        LocalDate newExpDate = LocalDate.of(2026, 12, 7);
        when(productShoppingDateLookUpPort.findShoppingDate(any())).thenReturn(Optional.of(shoppingDate));
        when(productStorageSpotHistoryRepositoryPort.findByProductId(any())).thenReturn(productMoves);
        when(storageSpotLookUpPort.findByIds(any())).thenReturn(storageSpotInfos);
        when(productMovedExpirationDateCalculatorPort.execute(any())).thenReturn(newExpDate);

        resolver.recalculate(dto);

        ArgumentCaptor<ProductMovedDto> captor = ArgumentCaptor.forClass(ProductMovedDto.class);
        verify(productMovedExpirationDateCalculatorPort).execute(captor.capture());
        ProductMovedDto captured = captor.getValue();

        assertEquals(product.getName().value(), captured.productName());
        assertEquals(product.getProductType().name(), captured.productType());
        assertEquals(shoppingDate, captured.shoppingDate());
        assertEquals(clock, captured.clock());
        assertEquals(StorageSpotInfoDto.create(oldSpotId, "Fridge", "FRIDGE"), captured.oldStorageSpotInfo());
        assertEquals(StorageSpotInfoDto.create(newSpotId, "Freezer", "FREEZER"), captured.newStorageSpotInfo());
        assertEquals(2, captured.productChanges().size());
        assertTrue(captured.productChanges().stream().anyMatch(pc ->
                pc.newStorageSpotId().equals(oldSpotId)
                        && pc.newStorageSpotName().equals("Fridge")
                        && pc.newStorageSpotType().equals("FRIDGE")));
        assertTrue(captured.productChanges().stream().anyMatch(pc ->
                pc.newStorageSpotId().equals(intermediateSpotId)
                        && pc.newStorageSpotName().equals("Pantry")
                        && pc.newStorageSpotType().equals("PANTRY")));
    }
}