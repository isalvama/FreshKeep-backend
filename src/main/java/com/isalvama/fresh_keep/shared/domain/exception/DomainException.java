package com.isalvama.fresh_keep.shared.domain.exception;

public class DomainException extends FreshKeepException
{
    public DomainException(String message) {
        super(message);
    }

    public DomainException(String message, Throwable cause) {
        super(message, cause);
    }
}
