package io.lumen.web.http;

import io.lumen.web.exception.HttpMediaTypeNotSupportedException;
import io.lumen.web.exception.HttpMessageNotReadableException;
import io.lumen.web.exception.HttpMessageNotWritableException;
import io.lumen.web.support.CapturingOutputStream;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HttpMessageConverterRegistryTest {

    private record Payload(String name) {}

    public static class Unserializable {
        public String getValue() { throw new IllegalStateException("getter-boom"); }
    }

    private final HttpMessageConverterRegistry registry = new HttpMessageConverterRegistry();

    @Test
    void findBestConverter_acceptApplicationJson_forPojo_resolvesToJsonConverter() {
        HttpMessageConverter best = registry.findBestConverter(Payload.class, "application/json");

        assertNotNull(best, "an explicit Accept: application/json request for a POJO should resolve to a converter");
        assertEquals(JsonHttpMessageConverter.class, best.getClass());
    }

    @Test
    void findBestConverter_acceptAll_forPojo_resolvesToJsonConverter() {
        HttpMessageConverter best = registry.findBestConverter(Payload.class, "*/*");

        assertNotNull(best);
        assertEquals(JsonHttpMessageConverter.class, best.getClass());
    }

    @Test
    void findBestConverter_acceptTextPlain_forString_resolvesToStringConverter() {
        HttpMessageConverter best = registry.findBestConverter(String.class, "text/plain");

        assertNotNull(best);
        assertEquals(StringHttpMessageConverter.class, best.getClass());
    }

    private static HttpServletRequest requestWithBody(String contentType, String body) throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getContentType()).thenReturn(contentType);
        ByteArrayInputStream in = new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
        when(request.getInputStream()).thenReturn(new ServletInputStream() {
            @Override public int read() { return in.read(); }
            @Override public boolean isFinished() { return in.available() == 0; }
            @Override public boolean isReady() { return true; }
            @Override public void setReadListener(ReadListener listener) {}
        });
        return request;
    }

    @Test
    void read_malformedBody_isAClientError_notAnAcceptFailure() throws Exception {
        HttpServletRequest request = requestWithBody("application/json", "{not json");

        HttpMessageNotReadableException ex = assertThrows(HttpMessageNotReadableException.class,
                () -> registry.read(Payload.class, Payload.class, request));
        assertNotNull(ex.getCause(), "the parser's own exception stays the cause, for the server log");
    }

    @Test
    void read_contentTypeNoConverterReads_isUnsupportedMediaType() throws Exception {
        HttpServletRequest request = requestWithBody("text/xml", "<payload/>");

        HttpMediaTypeNotSupportedException ex = assertThrows(HttpMediaTypeNotSupportedException.class,
                () -> registry.read(Payload.class, Payload.class, request));
        assertEquals("Content-Type 'text/xml' is not supported", ex.getMessage());
    }

    @Test
    void write_serializationFailure_isAServerError() throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getOutputStream()).thenReturn(new CapturingOutputStream());

        assertThrows(HttpMessageNotWritableException.class,
                () -> registry.write(new Unserializable(), Unserializable.class, response));
    }
}
