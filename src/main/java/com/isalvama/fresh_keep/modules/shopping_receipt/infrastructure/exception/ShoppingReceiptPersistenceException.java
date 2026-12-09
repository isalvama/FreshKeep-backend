package com.isalvama.fresh_keep.modules.shopping_receipt.infrastructure.exception;

import com.isalvama.fresh_keep.shared.infrastructure.exception.InfrastructureException;

public class ShoppingReceiptPersistenceException extends InfrastructureException {
    public ShoppingReceiptPersistenceException(String message) {
        super(message);
    }

    public ShoppingReceiptPersistenceException(String message, Throwable cause) {
        super(message, cause);
    }
}
