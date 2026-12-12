package io.lumen.web.http;

import io.lumen.web.exception.HttpMediaTypeNotAcceptableException;
import io.lumen.web.exception.HttpMediaTypeNotSupportedException;
import io.lumen.web.exception.HttpMessageNotReadableException;
import io.lumen.web.exception.HttpMessageNotWritableException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;

/**
 * Reads request bodies and writes response bodies through the first converter that supports the type
 * and media type. The failures are typed by whose fault they are: a body that can't be parsed is
 * {@link HttpMessageNotReadableException} (400), a Content-Type no converter reads is
 * {@link HttpMediaTypeNotSupportedException} (415), a value that can't be serialized is
 * {@link HttpMessageNotWritableException} (500).
 */
public class HttpMessageConverterRegistry {

    private final List<HttpMessageConverter> converters;

    public HttpMessageConverterRegistry() {
        converters = List.of(
                new ByteArrayHttpMessageConverter(),
                new StringHttpMessageConverter(),
                new JsonHttpMessageConverter()
        );
    }

    public Object read(
            Class<?> targetType,
            Type genericType,
            HttpServletRequest request
    ) {
        String contentType = request.getContentType();

        for (HttpMessageConverter converter : converters) {
            if (converter.canRead(targetType, contentType)) {
                try {
                    return converter.read(targetType, genericType, request);
                } catch (Exception e) {
                    // Parser messages name internal types and positions: they stay in the cause
                    throw new HttpMessageNotReadableException("Failed to read request body", e);
                }
            }
        }

        throw new HttpMediaTypeNotSupportedException(contentType == null
                ? "Request has no Content-Type"
                : "Content-Type '" + contentType + "' is not supported");
    }

    public void write(Object object, Class<?> type, HttpServletResponse response) {
        String contentType = response.getContentType();

        for (HttpMessageConverter converter : converters) {
            if (converter.canWrite(type, contentType)) {
                try {
                    converter.write(object, type, response);
                    return;
                } catch (Exception e) {
                    throw new HttpMessageNotWritableException("Failed to write " + type.getName() + " as " + contentType, e);
                }
            }
        }
        throw new HttpMediaTypeNotAcceptableException("Cannot write a response as " + contentType);
    }

    public HttpMessageConverter findBestConverter(Class<?> clazz, String acceptHeader) {
        List<MediaType> requestedTypes = parseAcceptHeader(acceptHeader);

        for (MediaType requested : requestedTypes) {
            if (requested.getQuality() <= 0)
                continue;

            for (HttpMessageConverter converter : converters) {
                if (converter.canWrite(clazz, requested)) {
                    return converter;
                }
            }
        }
        return null;
    }

    private List<MediaType> parseAcceptHeader(String header) {
        if (header == null || header.isBlank()) {
            return List.of(MediaType.ALL);
        }
        return Arrays.stream(header.split(","))
                .map(MediaType::parse)
                .toList();
    }
}
