package io.lumen.web.util;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ObjectBinderTest {

    public static class BaseDto {
        public String id;
    }

    public static class ChildDto extends BaseDto {
        public String name;
    }

    private HttpServletRequest requestWithParams(java.util.Map<String, String> params) {
        HttpServletRequest req = mock(HttpServletRequest.class);
        params.forEach((k, v) -> when(req.getParameter(k)).thenReturn(v));
        return req;
    }

    @Test
    void bind_populatesFieldsInheritedFromSuperclass() {
        var request = requestWithParams(java.util.Map.of("id", "123", "name", "bob"));

        ChildDto result = (ChildDto) ObjectBinder.bind(ChildDto.class, request);

        assertEquals("123", result.id, "field declared on the DTO superclass should be bound");
        assertEquals("bob", result.name, "field declared on the DTO itself should be bound");
    }

    public record RangeDto(Integer min, Integer max) {
        public RangeDto {
            if (min > max) throw new IllegalArgumentException("min must not exceed max");
        }
    }

    @Test
    void bind_constructorRejectsValues_causeIsTheConstructorsOwnException() {
        var request = requestWithParams(java.util.Map.of("min", "5", "max", "1"));
        when(request.getParameterMap()).thenReturn(java.util.Map.of());

        var ex = assertThrows(io.lumen.web.exception.BindRequestParamException.class,
                () -> ObjectBinder.bind(RangeDto.class, request));

        assertInstanceOf(IllegalArgumentException.class, ex.getCause(),
                "the cause must be what the DTO constructor threw, not InvocationTargetException");
        assertEquals("min must not exceed max", ex.getCause().getMessage());
    }

    public record AgeDto(Integer age) {}

    public static class MutableAgeDto {
        public Integer age;
    }

    @Test
    void bind_unconvertibleConstructorValue_propagatesTypeConversionException() {
        var request = requestWithParams(java.util.Map.of("age", "abc"));

        // TypeConversionException carries @ResponseStatus(400); wrapping it in
        // BindRequestParamException (no status) turned a client error into a 500
        assertThrows(io.lumen.web.exception.TypeConversionException.class,
                () -> ObjectBinder.bind(AgeDto.class, request));
    }

    @Test
    void bind_unconvertibleFieldValue_propagatesTypeConversionException() {
        var request = requestWithParams(java.util.Map.of("age", "abc"));

        assertThrows(io.lumen.web.exception.TypeConversionException.class,
                () -> ObjectBinder.bind(MutableAgeDto.class, request));
    }
}
