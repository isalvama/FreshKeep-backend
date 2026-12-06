package com.isalvama.fresh_keep.modules.shopping_receipt.domain.exception;

import com.isalvama.fresh_keep.shared.domain.exception.ConflictException;

public class InvalidShoppingReceiptConfirmationException extends ConflictException {
    public InvalidShoppingReceiptConfirmationException(String message) {
        super(message);
    }
}
