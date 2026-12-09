package com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.exception;

public class ReceiptImagePersistenceException extends ShoppingReceiptPersistenceException {
    public ReceiptImagePersistenceException(String message) {
        super(message);
    }

    public ReceiptImagePersistenceException(String message, Throwable cause) {
        super(message, cause);
    }
}
