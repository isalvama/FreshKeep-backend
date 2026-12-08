package com.isalvama.fresh_keep.modules.user.infrastructure.exception;

import com.isalvama.fresh_keep.shared.infrastructure.exception.InfrastructureException;

public class UserPersistenceException extends InfrastructureException {
    public UserPersistenceException(String message) {
        super("User Persistence Error: " + message);
    }

    public UserPersistenceException(String message, Throwable cause) {
        super("User Persistence Error: " + message, cause);
    }
}
