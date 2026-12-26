package com.tomato.live.common;

import com.tomato.live.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.util.regex.Pattern;

public final class IdValidator {

    private static final Pattern SAFE_ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    private IdValidator() {}

    public static String requireValidId(String id, String fieldName) {
        if (id == null || id.isBlank() || !SAFE_ID.matcher(id).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid " + fieldName);
        }
        return id;
    }
}
