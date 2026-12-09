package com.isalvama.fresh_keep.modules.shopping_receipt.application.service;

import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.ReceiptImageRepositoryPort;
import com.isalvama.fresh_keep.modules.shopping_receipt.application.port.out.ShoppingReceiptRepositoryPort;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.ReceiptImage;
import com.isalvama.fresh_keep.modules.shopping_receipt.domain.model.ShoppingReceipt;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ShoppingReceiptDraftSaver {
    private final ReceiptImageRepositoryPort receiptImageRepositoryPort;
    private final ShoppingReceiptRepositoryPort shoppingReceiptRepositoryPort;

    @Transactional
    public void saveDraft(ReceiptImage receiptImage, ShoppingReceipt shoppingReceipt) {
        receiptImageRepositoryPort.save(receiptImage);
        shoppingReceiptRepositoryPort.save(shoppingReceipt);
    }
}
