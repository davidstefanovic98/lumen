package io.lumen.web.util;

import io.lumen.web.exception.TypeConversionException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TypeConverterTest {

    @Test
    void convert_nullValue_returnsNull() {
        assertNull(TypeConverter.convert(null, Integer.class));
    }

    @Test
    void convert_validInt_succeeds() {
        assertEquals(42, TypeConverter.convert("42", int.class));
    }

    @Test
    void convert_validLong_succeeds() {
        assertEquals(42L, TypeConverter.convert("42", Long.class));
    }

    @Test
    void convert_validDouble_succeeds() {
        assertEquals(3.14, TypeConverter.convert("3.14", double.class));
    }

    @Test
    void convert_malformedInt_throwsTypeConversionExceptionWithCause() {
        var thrown = assertThrows(TypeConversionException.class,
                () -> TypeConverter.convert("not-a-number", int.class));

        // the shared lumen-core failure is kept as the cause, with the parser's own below it
        assertInstanceOf(io.lumen.core.convert.TypeCoercionException.class, thrown.getCause());
        assertInstanceOf(NumberFormatException.class, thrown.getCause().getCause());
        assertTrue(thrown.getMessage().contains("not-a-number"));
    }

    @Test
    void convert_malformedLong_throwsTypeConversionException() {
        assertThrows(TypeConversionException.class, () -> TypeConverter.convert("abc", long.class));
    }

    @Test
    void convert_malformedDouble_throwsTypeConversionException() {
        assertThrows(TypeConversionException.class, () -> TypeConverter.convert("abc", double.class));
    }

    @Test
    void convert_unsupportedType_isAServerSideIllegalArgumentException_notA400() {
        var ex = assertThrows(IllegalArgumentException.class, () -> TypeConverter.convert("x", Thread.class));
        assertFalse(TypeConversionException.class.isInstance(ex));
    }

    enum Status { OPEN, CLOSED }

    @Test
    void convert_enum() {
        // used to be "Unsupported parameter type" - a 500 for @RequestParam Status status
        assertEquals(Status.CLOSED, TypeConverter.convert("closed", Status.class));
    }

    @Test
    void convert_unknownEnumConstant_is400WithTheValidValues() {
        var ex = assertThrows(TypeConversionException.class, () -> TypeConverter.convert("PENDING", Status.class));
        assertTrue(ex.getMessage().contains("[OPEN, CLOSED]"), ex.getMessage());
    }

    @Test
    void convert_misspelledBoolean_is400_notSilentlyFalse() {
        assertThrows(TypeConversionException.class, () -> TypeConverter.convert("ture", boolean.class));
    }

    @Test
    void convert_uuid() {
        var id = java.util.UUID.randomUUID();
        assertEquals(id, TypeConverter.convert(id.toString(), java.util.UUID.class));
    }
}