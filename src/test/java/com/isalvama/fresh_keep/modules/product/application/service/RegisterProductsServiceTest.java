package com.isalvama.fresh_keep.modules.product.application.service;

import com.isalvama.fresh_keep.modules.product.application.port.in.command.ProductsCommand;
import com.isalvama.fresh_keep.modules.product.application.port.in.command.RegisterProductsCommand;
import com.isalvama.fresh_keep.modules.product.application.port.in.result.RegisteredProductResult;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductRepositoryPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductStorageSpotHistoryRepositoryPort;
import com.isalvama.fresh_keep.modules.product.domain.model.Product;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.value_object.ShoppingReceiptId;
import com.isalvama.fresh_keep.modules.space.domain.model.value_object.StorageSpotId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RegisterProductsServiceTest {
    @Mock private ProductRepositoryPort productRepositoryPort;
    @Mock private ProductStorageSpotHistoryRepositoryPort productStorageSpotHistoryRepositoryPort;

    private final UUID creatorId = UUID.randomUUID();
    private final StorageSpotId storageSpotId = StorageSpotId.create();
    private RegisterProductsService service;

    @BeforeEach
    void setUp() {
        service = new RegisterProductsService(productRepositoryPort, productStorageSpotHistoryRepositoryPort);
    }

    @Test
    void execute_registersAProductWithoutPrice() {
        RegisterProductsCommand command = new RegisterProductsCommand(
                creatorId,
                List.of(productCommand("Milk", null, null))
        );

        List<RegisteredProductResult> results = service.execute(command);

        assertEquals(1, results.size());
        RegisteredProductResult result = results.getFirst();
        assertEquals("Milk", result.productName());
        assertEquals(storageSpotId.toString(), result.suggestedStorageSpotId());
        assertEquals("DAIRY", result.productType());
        assertNull(result.priceAmount());
        assertNull(result.currency());

        ArgumentCaptor<List<Product>> savedProducts = ArgumentCaptor.forClass(List.class);
        verify(productRepositoryPort).saveAll(savedProducts.capture());
        assertEquals(1, savedProducts.getValue().size());
        assertNull(savedProducts.getValue().getFirst().getPrice());
        verify(productStorageSpotHistoryRepositoryPort).saveAll(anyList(), eq(creatorId));
    }

    @Test
    void execute_registersAProductWithPrice() {
        RegisterProductsCommand command = new RegisterProductsCommand(
                creatorId,
                List.of(productCommand("Cheese", BigDecimal.valueOf(4.50), "EUR"))
        );

        List<RegisteredProductResult> results = service.execute(command);

        assertEquals(1, results.size());
        RegisteredProductResult result = results.getFirst();
        assertEquals(BigDecimal.valueOf(4.50).setScale(2), result.priceAmount());
        assertEquals("EUR", result.currency());
    }

    private ProductsCommand productCommand(String name, BigDecimal amount, String currency) {
        return new ProductsCommand(
                name,
                LocalDate.of(2027, 1, 15),
                storageSpotId.toString(),
                "dairy",
                ShoppingReceiptId.create().toString(),
                amount,
                currency
        );
    }
}
