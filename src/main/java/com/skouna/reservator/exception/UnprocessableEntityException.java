package com.skouna.reservator.exception;

import org.springframework.http.HttpStatus;

import java.util.List;

public class UnprocessableEntityException extends ApiException {

    private final List<FieldProblem> errors;

    public UnprocessableEntityException(
            ErrorCode errorCode,
            String detail,
            List<FieldProblem> errors) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, errorCode, detail);
        this.errors = List.copyOf(errors);
    }

    public List<FieldProblem> getErrors() {
        return errors;
    }

    public record FieldProblem(String pointer, String code, String detail) {
    }
}
