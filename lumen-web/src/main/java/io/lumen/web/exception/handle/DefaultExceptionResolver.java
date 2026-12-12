package io.lumen.web.exception.handle;

import io.lumen.core.logging.Logger;
import io.lumen.core.logging.LoggerFactory;
import io.lumen.web.annotation.ResponseStatus;
import io.lumen.web.http.ErrorResponse;
import io.lumen.web.http.HttpStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Terminal resolver: maps an exception type annotated with {@link ResponseStatus} (including the
 * framework's own - {@code NotFoundException}, the media-type exceptions, {@code TypeConversionException})
 * to its declared status, and anything else to a logged 500.
 *
 * <p>A {@code @ResponseStatus} exception's message is client-facing by design and is written to the
 * body. An unhandled exception's message is not: it routinely carries SQL fragments, file paths and
 * class names, so the 500 body says only "Internal Server Error" and the exception goes to the server
 * log. {@code lumen.web.error.include-message=always} writes it anyway, for local debugging - the
 * same default and opt-in as Spring Boot's {@code server.error.include-message}.
 */
class DefaultExceptionResolver implements ExceptionResolver {

    private static final Logger logger = LoggerFactory.getLogger(DefaultExceptionResolver.class);

    private final ErrorResponseWriter writer;
    private final boolean includeExceptionMessage;

    DefaultExceptionResolver(ErrorResponseWriter writer, boolean includeExceptionMessage) {
        this.writer = writer;
        this.includeExceptionMessage = includeExceptionMessage;
    }

    @Override
    public boolean resolve(HttpServletRequest req, HttpServletResponse resp, Exception ex) {
        ResponseStatus ann = ex.getClass().getAnnotation(ResponseStatus.class);
        if (ann != null) {
            logger.debug("Resolved {} {} as {}: {}", req.getMethod(), req.getRequestURI(), ann.value().value(), ex, ex);
            String message = ann.reason().isEmpty() ? ex.getMessage() : ann.reason();
            writer.write(ErrorResponse.of(ann.value(), message), req, resp);
            return true;
        }
        logger.error("Unhandled exception for {} {}: {}", req.getMethod(), req.getRequestURI(), ex.getMessage(), ex);
        writer.write(ErrorResponse.of(HttpStatus.INTERNAL_SERVER_ERROR, includeExceptionMessage ? ex.getMessage() : null),
                req, resp);
        return true;
    }
}
