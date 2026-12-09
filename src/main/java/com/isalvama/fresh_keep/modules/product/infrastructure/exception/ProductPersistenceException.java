package com.isalvama.fresh_keep.modules.product.infrastructure.exception;

import com.isalvama.fresh_keep.shared.infrastructure.exception.InfrastructureException;

public class ProductPersistenceException extends InfrastructureException {
    public ProductPersistenceException(String message) {
        super("Error Persisting/Retrieving Product Data: " + message);
    }

    public ProductPersistenceException(String message, Throwable cause) {
        super("Error Persisting/Retrieving Product Data: " + message, cause);
    }
}
