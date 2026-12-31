package com.skouna.reservator.exception;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.net.URI;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingRequestHeaderException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    ProblemDetail handleMalformedRequest(
            Exception ex,
            HttpServletRequest request) {
        var problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "The request could not be read.");
        enrich(problem, ErrorCode.MALFORMED_REQUEST, request);
        return problem;
    }

    @ExceptionHandler(UnprocessableEntityException.class)
    ProblemDetail handleUnprocessableEntity(
            UnprocessableEntityException ex,
            HttpServletRequest request) {
        var problem = handleApiException(ex, request);
        problem.setProperty("errors", ex.getErrors());
        return problem;
    }

    @ExceptionHandler(ApiException.class)
    ProblemDetail handleApiException(ApiException ex, HttpServletRequest request) {
        var problem = ProblemDetail.forStatusAndDetail(ex.getStatus(), ex.getMessage());
        enrich(problem, ex.getErrorCode(), request);
        if (ex instanceof ConflictException conflict && !conflict.conflictingReservationIds().isEmpty()) {
            problem.setProperty("conflictingReservationIds", conflict.conflictingReservationIds());
        }
        return problem;
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception", ex);
        var problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected error occurred.");
        enrich(problem, ErrorCode.INTERNAL_ERROR, request);
        return problem;
    }

    private void enrich(
            ProblemDetail problem,
            ErrorCode errorCode,
            HttpServletRequest request) {
        var slug = errorCode.name().toLowerCase(Locale.ROOT).replace('_', '-');
        problem.setType(URI.create("https://reservator.example/problems/" + slug));
        problem.setTitle(toTitle(errorCode));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", errorCode.name());
        problem.setProperty("traceId", traceId(request));
    }

    private String toTitle(ErrorCode errorCode) {
        var words = errorCode.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private String traceId(HttpServletRequest request) {
        var correlationId = request.getHeader("X-Correlation-ID");
        return correlationId == null || correlationId.isBlank()
                ? UUID.randomUUID().toString()
                : correlationId;
    }
}
