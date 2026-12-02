package com.isalvama.fresh_keep.shared.domain.exception;

public class DomainInvariantViolationException extends FreshKeepException {
    public DomainInvariantViolationException(String message) {
        super("Domain Invariant Exception: " + message);
    }
}
