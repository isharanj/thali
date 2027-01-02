package com.thali.pattern.strategy.assistant;

import com.thali.exception.BadRequestException;
import java.math.BigDecimal;
import java.util.Map;

/** Reads the arguments a model sent. They can be missing or of the wrong type, so each one is checked before it is used. */
public record ToolArguments(Map<String, Object> values) {

    private static final int MAX_TEXT_LENGTH = 100;

    /** Null if missing or blank. */
    public String text(String name) {
        Object value = values.get(name);
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        String text = value.toString().trim();
        if (text.length() > MAX_TEXT_LENGTH) {
            throw new BadRequestException(name + " must have at most " + MAX_TEXT_LENGTH + " characters");
        }
        return text;
    }

    /** False if missing. */
    public boolean flag(String name) {
        return Boolean.parseBoolean(String.valueOf(values.get(name)));
    }

    /** Null if missing. */
    public BigDecimal number(String name) {
        String text = text(name);
        if (text == null) {
            return null;
        }
        try {
            BigDecimal number = new BigDecimal(text);
            if (number.signum() < 0) {
                throw new BadRequestException(name + " must not be negative");
            }
            return number;
        } catch (NumberFormatException ex) {
            throw new BadRequestException(name + " must be a number");
        }
    }

    public Long requiredId(String name) {
        BigDecimal number = number(name);
        if (number == null) {
            throw new BadRequestException(name + " is required");
        }
        try {
            return number.longValueExact();
        } catch (ArithmeticException ex) {
            throw new BadRequestException(name + " must be a whole number");
        }
    }
}
