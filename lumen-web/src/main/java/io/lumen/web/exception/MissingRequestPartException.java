package io.lumen.web.exception;

import io.lumen.web.annotation.ResponseStatus;
import io.lumen.web.http.HttpStatus;

/**
 * A required multipart part is absent from the request. A client error, unlike its parent
 * {@link MultipartResolveException}, which also covers server-side defects (no {@code MultipartConfig}
 * light registered) and so stays a 500.
 */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class MissingRequestPartException extends MultipartResolveException {
    public MissingRequestPartException(String message) {
        super(message);
    }
}
