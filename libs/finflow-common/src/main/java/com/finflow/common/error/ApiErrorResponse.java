package com.finflow.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(
        Instant timestampUtc,
        int status,
        String error,
        ErrorCode code,
        String message,
        String path,
        String correlationId,
        List<FieldValidationError> fieldErrors
) {
    public record FieldValidationError(String field, String message) {
    }

    public static ApiErrorResponse of(
            int status,
            String error,
            ErrorCode code,
            String message,
            String path,
            String correlationId,
            List<FieldValidationError> fieldErrors
    ) {
        return new ApiErrorResponse(
                Instant.now(),
                status,
                error,
                code,
                message,
                path,
                correlationId,
                fieldErrors == null ? List.of() : List.copyOf(fieldErrors)
        );
    }
}
