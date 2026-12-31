package com.skouna.reservator.exception;

import org.springframework.http.HttpStatus;

public class BadRequestException extends ApiException {

    public BadRequestException(ErrorCode errorCode, String detail) {
        super(HttpStatus.BAD_REQUEST, errorCode, detail);
    }
}
