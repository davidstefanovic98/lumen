package io.lumen.web.exception;

import io.lumen.web.annotation.ResponseStatus;
import io.lumen.web.http.HttpStatus;

/**
 * A {@code CompletableFuture} handler didn't complete within {@code lumen.web.async.timeout-ms}. It
 * reaches the exception resolvers like any handler exception, so an {@code @ExceptionHandler} can
 * answer it; otherwise it's a 503, as in Spring MVC.
 */
@ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
public class AsyncRequestTimeoutException extends RuntimeException {
    public AsyncRequestTimeoutException(String message) {
        super(message);
    }
}
