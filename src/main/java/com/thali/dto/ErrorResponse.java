package com.thali.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * The one JSON shape every API error uses. {@code details} lists field problems for validation errors.
 * {@code code} is an optional machine-readable reason (e.g. CART_RESTAURANT_CONFLICT) the frontend can react to.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(Instant timestamp, int status, String error, String message, String path,
                            List<String> details, String code) {

    public static ErrorResponse of(int status, String error, String message, String path, List<String> details) {
        return new ErrorResponse(Instant.now(), status, error, message, path, details, null);
    }

    public static ErrorResponse withCode(int status, String error, String message, String path, String code) {
        return new ErrorResponse(Instant.now(), status, error, message, path, List.of(), code);
    }
}
