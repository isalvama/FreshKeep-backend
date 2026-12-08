package com.isalvama.fresh_keep.shared.domain.exception;

public class ConflictException extends DomainException {
    public ConflictException(String message, Throwable cause) {
        super(message, cause);
    }
    public ConflictException(String message) {
        super(message);
    }
}
