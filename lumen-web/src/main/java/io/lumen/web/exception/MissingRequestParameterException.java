package io.lumen.web.exception;

import io.lumen.web.annotation.ResponseStatus;
import io.lumen.web.http.HttpStatus;

/** A required {@code @RequestParam} is absent from the request. A client error, as in Spring MVC. */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class MissingRequestParameterException extends RuntimeException {
    public MissingRequestParameterException(String message) {
        super(message);
    }
}
