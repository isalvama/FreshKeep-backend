package com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.persistence.jpa;

import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.ReceiptImageRepositoryPort;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.ShoppingReceiptDraftPersistencePort;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.ShoppingReceiptRepositoryPort;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.ReceiptImage;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.ShoppingReceipt;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JpaShoppingReceiptDraftPersistenceAdapter implements ShoppingReceiptDraftPersistencePort {
    private final ReceiptImageRepositoryPort receiptImageRepositoryPort;
    private final ShoppingReceiptRepositoryPort shoppingReceiptRepositoryPort;

    @Override
    @Transactional
    public void saveDraft(ReceiptImage receiptImage, ShoppingReceipt shoppingReceipt) {
        receiptImageRepositoryPort.save(receiptImage);
        shoppingReceiptRepositoryPort.save(shoppingReceipt);
    }
}
