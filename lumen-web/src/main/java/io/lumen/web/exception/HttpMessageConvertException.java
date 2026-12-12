package io.lumen.web.exception;

/**
 * Base type for a failure converting between an HTTP body and a Java object. It carries no status of
 * its own because the two directions mean opposite things: an unreadable request body is the client's
 * error ({@link HttpMessageNotReadableException}, 400), an unwritable response body is the server's
 * ({@link HttpMessageNotWritableException}, 500). Mirrors Spring's {@code HttpMessageConversionException}.
 */
public abstract class HttpMessageConvertException extends RuntimeException {
    protected HttpMessageConvertException(String message, Throwable cause) {
        super(message, cause);
    }
}
