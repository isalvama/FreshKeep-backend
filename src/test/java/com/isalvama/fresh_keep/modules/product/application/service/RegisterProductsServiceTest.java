package com.isalvama.fresh_keep.modules.product.application.service;

import com.isalvama.fresh_keep.modules.product.application.port.in.command.ProductsCommand;
import com.isalvama.fresh_keep.modules.product.application.port.in.command.RegisterProductsCommand;
import com.isalvama.fresh_keep.modules.product.application.port.in.result.RegisteredProductResult;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductRepositoryPort;
import com.isalvama.fresh_keep.modules.product.application.port.out.ProductStorageSpotHistoryRepositoryPort;
import com.isalvama.fresh_keep.modules.product.domain.model.Product;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.annotation.Bean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class RegisterProductsServiceTest {

    @Mock
    private ProductRepositoryPort productRepositoryPort;
    @Mock
    private ProductStorageSpotHistoryRepositoryPort historyRepositoryPort;

    private RegisterProductsService service;

    @BeforeEach
    void setUp(){
        service = new RegisterProductsService(
                productRepositoryPort,
                historyRepositoryPort
        );
    }

    @Test
    void doesNotThrowNPEWhenRegisterProductsCommandHasNullPriceAmount() {
        UUID creatorId = UUID.randomUUID();
        String receiptId = UUID.randomUUID().toString();
        String spotId = UUID.randomUUID().toString();

        RegisterProductsCommand command = new RegisterProductsCommand(
                creatorId,
                List.of(
                        // 1. null price amount, valid currency
                        new ProductsCommand("Milk", LocalDate.of(2026, 2, 13), spotId, "DAIRY",
                                receiptId, null, "USD"),
                        // 2. valid price amount, null currency
                        new ProductsCommand("Bread", LocalDate.of(2026, 2, 13), spotId, "BAKERY",
                                receiptId, new BigDecimal("1.99"), null),
                        // 3. null amount and null currency
                        new ProductsCommand("Apples", LocalDate.of(2026, 2, 13), spotId, "FRUITS",
                                receiptId, null, null)
                )
        );
        List<RegisteredProductResult> productResult = service.execute(command);

        assertNull(productResult.getFirst().priceAmount());
        assertNull(productResult.getFirst().currency());
        assertNull(productResult.get(1).priceAmount());
        assertNull(productResult.get(1).currency());
        assertNull(productResult.get(2).priceAmount());
        assertNull(productResult.get(2).currency());

    }
}