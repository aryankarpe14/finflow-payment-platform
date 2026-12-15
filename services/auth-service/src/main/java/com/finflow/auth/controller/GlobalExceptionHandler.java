package com.finflow.auth.controller;

import com.finflow.common.error.ApiErrorResponse;
import com.finflow.common.error.ErrorCode;
import com.finflow.common.error.FinFlowException;
import com.finflow.common.tracing.TracingConstants;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(FinFlowException.class)
    public ResponseEntity<ApiErrorResponse> handleFinFlow(FinFlowException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(ex.getHttpStatus());
        HttpStatus resolved = status != null ? status : HttpStatus.BAD_REQUEST;
        return ResponseEntity.status(resolved).body(ApiErrorResponse.of(
                resolved.value(),
                resolved.name(),
                ex.getErrorCode(),
                ex.getMessage(),
                request.getRequestURI(),
                MDC.get(TracingConstants.MDC_CORRELATION_ID),
                List.of()
        ));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(
            MethodArgumentNotValidException ex,
            HttpServletRequest request
    ) {
        List<ApiErrorResponse.FieldValidationError> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ApiErrorResponse.FieldValidationError(fe.getField(), fe.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest().body(ApiErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.name(),
                ErrorCode.VALIDATION_ERROR,
                "Request validation failed",
                request.getRequestURI(),
                MDC.get(TracingConstants.MDC_CORRELATION_ID),
                fields
        ));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleMalformedJson(
            HttpMessageNotReadableException ex,
            HttpServletRequest request
    ) {
        return ResponseEntity.badRequest().body(ApiErrorResponse.of(
                HttpStatus.BAD_REQUEST.value(),
                HttpStatus.BAD_REQUEST.name(),
                ErrorCode.MALFORMED_JSON,
                "Malformed JSON request body",
                request.getRequestURI(),
                MDC.get(TracingConstants.MDC_CORRELATION_ID),
                List.of()
        ));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(
            AccessDeniedException ex,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiErrorResponse.of(
                HttpStatus.FORBIDDEN.value(),
                HttpStatus.FORBIDDEN.name(),
                ErrorCode.ACCESS_DENIED,
                "Access denied",
                request.getRequestURI(),
                MDC.get(TracingConstants.MDC_CORRELATION_ID),
                List.of()
        ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled exception on path {}", request.getRequestURI(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiErrorResponse.of(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                HttpStatus.INTERNAL_SERVER_ERROR.name(),
                ErrorCode.INTERNAL_ERROR,
                "An unexpected error occurred",
                request.getRequestURI(),
                MDC.get(TracingConstants.MDC_CORRELATION_ID),
                List.of()
        ));
    }
}
