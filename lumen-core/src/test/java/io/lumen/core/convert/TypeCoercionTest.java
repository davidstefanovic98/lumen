package io.lumen.core.convert;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TypeCoercionTest {

    enum Color { RED, DARK_BLUE }

    @Nested
    class Scalars {

        @Test
        void allPrimitivesAndWrappers() {
            assertEquals(42, TypeCoercion.coerce("42", int.class));
            assertEquals(42, TypeCoercion.coerce("42", Integer.class));
            assertEquals(42L, TypeCoercion.coerce("42", long.class));
            assertEquals((short) 7, TypeCoercion.coerce("7", short.class));
            assertEquals((byte) 7, TypeCoercion.coerce("7", Byte.class));
            assertEquals(1.5, TypeCoercion.coerce("1.5", double.class));
            assertEquals(1.5f, TypeCoercion.coerce("1.5", Float.class));
            assertEquals('x', TypeCoercion.coerce("x", char.class));
            assertEquals(true, TypeCoercion.coerce("true", boolean.class));
        }

        @Test
        void bigNumbersAndUuid() {
            assertEquals(new BigDecimal("12.50"), TypeCoercion.coerce("12.50", BigDecimal.class));
            assertEquals(new BigInteger("123456789012345678901234567890"),
                    TypeCoercion.coerce("123456789012345678901234567890", BigInteger.class));
            UUID id = UUID.randomUUID();
            assertEquals(id, TypeCoercion.coerce(id.toString(), UUID.class));
        }

        @Test
        void stringIsReturnedUntrimmed() {
            assertEquals("  padded ", TypeCoercion.coerce("  padded ", String.class));
        }

        @Test
        void nonStringTargetsAreTrimmed() {
            assertEquals(8080, TypeCoercion.coerce(" 8080 ", int.class));
        }

        @Test
        void valueAlreadyOfTargetTypeIsReturnedAsIs() {
            Object value = List.of("a");
            assertSame(value, TypeCoercion.coerce(value, Object.class));
            assertEquals(5, TypeCoercion.coerce(5, int.class));
        }

        @Test
        void numberSourceConvertsBetweenNumericTypes() {
            assertEquals(5L, TypeCoercion.coerce(5, Long.class));
            assertEquals(5, TypeCoercion.coerce(5L, int.class));
        }

        @Test
        void nullStaysNull() {
            assertNull(TypeCoercion.coerce(null, Integer.class));
            assertNull(TypeCoercion.coerce(null, int.class));
        }

        @Test
        void blankIsNullForWrapperTargets() {
            assertNull(TypeCoercion.coerce("  ", Integer.class));
            assertNull(TypeCoercion.coerce("", UUID.class));
        }

        @Test
        void blankIsRejectedForPrimitiveTargets() {
            var ex = assertThrows(TypeCoercionException.class, () -> TypeCoercion.coerce("", int.class));
            assertEquals(int.class, ex.getTargetType());
        }

        @Test
        void malformedNumber_throwsWithValueTypeAndCause() {
            var ex = assertThrows(TypeCoercionException.class,
                    () -> TypeCoercion.coerce("abc", long.class));
            assertEquals("abc", ex.getValue());
            assertEquals(long.class, ex.getTargetType());
            assertInstanceOf(NumberFormatException.class, ex.getCause());
            assertTrue(ex.getMessage().contains("'abc'") && ex.getMessage().contains("long"), ex.getMessage());
        }

        @Test
        void multiCharacterString_isNotAChar() {
            assertThrows(TypeCoercionException.class, () -> TypeCoercion.coerce("xy", char.class));
        }

        @Test
        void coercionFailureIsAnIllegalArgumentException() {
            // existing callers catching IllegalArgumentException (incl. NumberFormatException's
            // parent) keep working
            assertInstanceOf(IllegalArgumentException.class,
                    assertThrows(TypeCoercionException.class, () -> TypeCoercion.coerce("x", int.class)));
        }

        @Test
        void unsupportedTarget_isNotATypeCoercionException() {
            // An unsupported target type is a programming error, not a bad value: callers such as
            // lumen-web must be able to tell the two apart (400 vs 500)
            var ex = assertThrows(IllegalArgumentException.class,
                    () -> TypeCoercion.coerce("x", Thread.class));
            assertFalse(ex instanceof TypeCoercionException);
        }

        @Test
        void supports() {
            assertTrue(TypeCoercion.supports(int.class));
            assertTrue(TypeCoercion.supports(Color.class));
            assertTrue(TypeCoercion.supports(Duration.class));
            assertFalse(TypeCoercion.supports(Thread.class));
            assertFalse(TypeCoercion.supports(List.class));
        }
    }

    @Nested
    class Booleans {

        @ParameterizedTest
        @ValueSource(strings = {"true", "TRUE", "on", "yes", "Yes", "1", " true "})
        void trueValues(String raw) {
            assertEquals(true, TypeCoercion.coerce(raw, Boolean.class));
        }

        @ParameterizedTest
        @ValueSource(strings = {"false", "False", "off", "no", "NO", "0"})
        void falseValues(String raw) {
            assertEquals(false, TypeCoercion.coerce(raw, boolean.class));
        }

        @ParameterizedTest
        @ValueSource(strings = {"ture", "y", "2", "enabled"})
        void anythingElseIsRejected_notSilentlyFalse(String raw) {
            var ex = assertThrows(TypeCoercionException.class, () -> TypeCoercion.coerce(raw, boolean.class));
            assertTrue(ex.getMessage().contains("true, false"), ex.getMessage());
        }
    }

    @Nested
    class Enums {

        @Test
        void exactName() {
            assertEquals(Color.DARK_BLUE, TypeCoercion.coerce("DARK_BLUE", Color.class));
        }

        @Test
        void caseInsensitiveFallback() {
            assertEquals(Color.DARK_BLUE, TypeCoercion.coerce("dark_blue", Color.class));
        }

        @Test
        void unknownConstant_listsTheValidOnes() {
            var ex = assertThrows(TypeCoercionException.class, () -> TypeCoercion.coerce("GREEN", Color.class));
            assertTrue(ex.getMessage().contains("[RED, DARK_BLUE]"), ex.getMessage());
        }
    }

    @Nested
    class Durations {

        @Test
        void plainNumberIsMilliseconds() {
            assertEquals(Duration.ofMillis(1500), TypeCoercion.coerce("1500", Duration.class));
        }

        @Test
        void simpleUnits() {
            assertEquals(Duration.ofNanos(10), TypeCoercion.coerce("10ns", Duration.class));
            assertEquals(Duration.ofNanos(10_000), TypeCoercion.coerce("10us", Duration.class));
            assertEquals(Duration.ofMillis(500), TypeCoercion.coerce("500ms", Duration.class));
            assertEquals(Duration.ofSeconds(30), TypeCoercion.coerce("30s", Duration.class));
            assertEquals(Duration.ofMinutes(5), TypeCoercion.coerce("5M", Duration.class));
            assertEquals(Duration.ofHours(2), TypeCoercion.coerce("2h", Duration.class));
            assertEquals(Duration.ofDays(1), TypeCoercion.coerce("1d", Duration.class));
            assertEquals(Duration.ofSeconds(-3), TypeCoercion.coerce("-3s", Duration.class));
        }

        @Test
        void iso8601() {
            assertEquals(Duration.ofSeconds(90), TypeCoercion.coerce("PT1M30S", Duration.class));
        }

        @Test
        void unknownUnit_isRejected() {
            assertThrows(TypeCoercionException.class, () -> TypeCoercion.coerce("5w", Duration.class));
            assertThrows(TypeCoercionException.class, () -> TypeCoercion.coerce("PTxS", Duration.class));
        }
    }

    @Nested
    class Collections {

        @SuppressWarnings("unused")
        private List<Integer> intList;
        @SuppressWarnings({"unused", "rawtypes"})
        private List rawList;
        @SuppressWarnings("unused")
        private Set<Color> colorSet;

        private Type typeOf(String field) throws NoSuchFieldException {
            return Collections.class.getDeclaredField(field).getGenericType();
        }

        @Test
        void commaSeparatedList_coercesEachElement() throws Exception {
            assertEquals(List.of(1, 2, 3), TypeCoercion.coerce("1, 2,3", typeOf("intList")));
        }

        @Test
        void rawListHoldsStrings() throws Exception {
            assertEquals(List.of("a", "b"), TypeCoercion.coerce("a , b", typeOf("rawList")));
        }

        @Test
        void setKeepsDeclarationOrder() throws Exception {
            Object result = TypeCoercion.coerce("dark_blue,RED", typeOf("colorSet"));
            assertEquals(List.of(Color.DARK_BLUE, Color.RED), List.copyOf((Set<?>) result));
        }

        @Test
        void array() {
            assertArrayEquals(new long[]{4, 5}, (long[]) TypeCoercion.coerce("4,5", long[].class));
            assertArrayEquals(new String[]{"a", "b"}, (String[]) TypeCoercion.coerce("a,b", String[].class));
        }

        @Test
        void blankElementsAreDropped() throws Exception {
            assertEquals(List.of(1, 2), TypeCoercion.coerce("1,,2, ", typeOf("intList")));
            assertEquals(List.of(), TypeCoercion.coerce("", typeOf("intList")));
        }

        @Test
        void badElement_reportsTheElement() throws Exception {
            var ex = assertThrows(TypeCoercionException.class,
                    () -> TypeCoercion.coerce("1,two", typeOf("intList")));
            assertEquals("two", ex.getValue());
        }
    }
}
