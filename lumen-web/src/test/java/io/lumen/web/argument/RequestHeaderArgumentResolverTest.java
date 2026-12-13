package io.lumen.web.argument;

import io.lumen.web.annotation.RequestHeader;
import io.lumen.web.exception.MissingRequestHeaderException;
import io.lumen.web.exception.TypeConversionException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Parameter;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RequestHeaderArgumentResolverTest {

    private final RequestHeaderArgumentResolver resolver = new RequestHeaderArgumentResolver();

    enum Channel { WEB, MOBILE }

    @SuppressWarnings("unused")
    static void withChannel(@RequestHeader("X-Channel") Channel channel) {}

    @SuppressWarnings("unused")
    static void withVersion(@RequestHeader("X-Version") Integer version) {}

    private Parameter param(String name, Class<?> type) throws Exception {
        return RequestHeaderArgumentResolverTest.class.getDeclaredMethod(name, type).getParameters()[0];
    }

    private HttpServletRequest requestWithHeader(String name, String value) {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getHeader(name)).thenReturn(value);
        return req;
    }

    private Object resolve(Parameter p, HttpServletRequest req) {
        return resolver.resolve(p, req, mock(HttpServletResponse.class), Map.of());
    }

    @Test
    void enumHeader_isConverted() throws Exception {
        assertEquals(Channel.MOBILE, resolve(param("withChannel", Channel.class), requestWithHeader("X-Channel", "mobile")));
    }

    @Test
    void unknownEnumConstant_is400() throws Exception {
        assertThrows(TypeConversionException.class,
                () -> resolve(param("withChannel", Channel.class), requestWithHeader("X-Channel", "tv")));
    }

    @Test
    void requiredHeaderPresentButEmpty_isMissing() throws Exception {
        assertThrows(MissingRequestHeaderException.class,
                () -> resolve(param("withVersion", Integer.class), requestWithHeader("X-Version", " ")));
    }
}
