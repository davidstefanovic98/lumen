package io.lumen.web.exception;

import io.lumen.web.annotation.ResponseStatus;
import io.lumen.web.http.HttpStatus;

/**
 * The request body couldn't be parsed into the {@code @RequestBody} parameter's type (malformed JSON,
 * a value of the wrong shape, an empty body). The parser's exception is kept as the cause for the
 * server log; the message written to the client doesn't repeat it.
 */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class HttpMessageNotReadableException extends HttpMessageConvertException {
    public HttpMessageNotReadableException(String message, Throwable cause) {
        super(message, cause);
    }
}
