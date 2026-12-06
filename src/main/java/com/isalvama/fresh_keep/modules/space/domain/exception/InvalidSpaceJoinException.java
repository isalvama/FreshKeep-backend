package com.isalvama.fresh_keep.modules.space.domain.exception;

import com.isalvama.fresh_keep.shared.domain.exception.ConflictException;

public class InvalidSpaceJoinException extends ConflictException {
    public InvalidSpaceJoinException(String message) {
        super("Invalid Space Join: " + message);
    }
}
