package io.lumen.web.exception;

/**
 * A handler's return value couldn't be serialized into the response body. A server-side defect, so
 * deliberately not {@code @ResponseStatus}-annotated: it gets the logged 500 of any unhandled exception.
 */
public class HttpMessageNotWritableException extends HttpMessageConvertException {
    public HttpMessageNotWritableException(String message, Throwable cause) {
        super(message, cause);
    }
}
