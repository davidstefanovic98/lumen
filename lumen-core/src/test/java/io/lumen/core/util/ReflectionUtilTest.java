package io.lumen.core.util;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ReflectionUtilTest {

    static class Base {
        public void baseMethod() {}
        public void overridden() {}
    }

    static class Child extends Base {
        public void childMethod() {}

        @Override
        public void overridden() {}
    }

    @Test
    void getAllMethods_includesInheritedMethods() {
        List<Method> methods = ReflectionUtil.getAllMethods(Child.class);
        Set<String> names = methods.stream().map(Method::getName).collect(java.util.stream.Collectors.toSet());

        assertTrue(names.contains("baseMethod"), "inherited method should be included");
        assertTrue(names.contains("childMethod"), "declared method should be included");
    }

    @Test
    void getAllMethods_overriddenMethod_appearsOnce_asSubclassVersion() {
        List<Method> methods = ReflectionUtil.getAllMethods(Child.class);
        List<Method> overridden = methods.stream().filter(m -> m.getName().equals("overridden")).toList();

        assertEquals(1, overridden.size(), "an overridden method must not appear twice");
        assertEquals(Child.class, overridden.get(0).getDeclaringClass(),
                "the most-derived declaration should win");
    }

    @Test
    void getAllMethods_excludesObjectMethods() {
        List<Method> methods = ReflectionUtil.getAllMethods(Child.class);

        assertTrue(methods.stream().noneMatch(m -> m.getDeclaringClass() == Object.class));
    }

    static class RealController {}

    // Named to reproduce ByteBuddy's actual generated-subclass naming ("$ByteBuddy$<random>"),
    // without needing a real ByteBuddy dependency in lumen-core's tests.
    static class RealController$ByteBuddy$fakeproxy extends RealController {}

    @Test
    void getUserClass_byteBuddyProxy_returnsRealDeclaredClass() {
        assertEquals(RealController.class,
                ReflectionUtil.getUserClass(RealController$ByteBuddy$fakeproxy.class));
    }

    @Test
    void getUserClass_nonProxyClass_returnsItself() {
        assertEquals(RealController.class, ReflectionUtil.getUserClass(RealController.class));
    }
    
    static class CheckedFailure extends Exception {
        CheckedFailure(String message) { super(message); }
    }

    static class Target {
        public String echo(String s) { return "echo:" + s; }
        public void throwChecked() throws CheckedFailure { throw new CheckedFailure("checked"); }
        public void throwUnchecked() { throw new IllegalStateException("unchecked"); }
        public void throwError() { throw new AssertionError("error"); }
        private String hidden() { return "hidden"; }
    }

    @Test
    void invokeUnwrapped_returnsTheMethodsResult() throws Throwable {
        Method echo = Target.class.getMethod("echo", String.class);

        assertEquals("echo:x", ReflectionUtil.invokeUnwrapped(echo, new Target(), "x"));
    }

    @Test
    void invokeUnwrapped_checkedExceptionFromTarget_propagatesAsItself() throws Exception {
        Method m = Target.class.getMethod("throwChecked");

        CheckedFailure ex = assertThrows(CheckedFailure.class,
                () -> ReflectionUtil.invokeUnwrapped(m, new Target()));
        assertEquals("checked", ex.getMessage());
    }

    @Test
    void invokeUnwrapped_uncheckedExceptionFromTarget_propagatesAsItself() throws Exception {
        Method m = Target.class.getMethod("throwUnchecked");

        assertThrows(IllegalStateException.class, () -> ReflectionUtil.invokeUnwrapped(m, new Target()));
    }

    @Test
    void invokeUnwrapped_errorFromTarget_propagatesAsItself() throws Exception {
        Method m = Target.class.getMethod("throwError");

        assertThrows(AssertionError.class, () -> ReflectionUtil.invokeUnwrapped(m, new Target()));
    }

    @Test
    void invokeUnwrapped_makesNonPublicMethodsAccessible() throws Throwable {
        Method hidden = Target.class.getDeclaredMethod("hidden");

        assertEquals("hidden", ReflectionUtil.invokeUnwrapped(hidden, new Target()));
    }

    static class Constructed {
        final String value;
        Constructed(String value) {
            if (value.isEmpty()) throw new IllegalArgumentException("ctor-boom");
            this.value = value;
        }
    }

    @Test
    void newInstanceUnwrapped_returnsTheNewInstance() throws Throwable {
        var ctor = Constructed.class.getDeclaredConstructor(String.class);

        assertEquals("x", ReflectionUtil.newInstanceUnwrapped(ctor, "x").value);
    }

    @Test
    void newInstanceUnwrapped_exceptionFromConstructor_propagatesAsItself() throws Exception {
        var ctor = Constructed.class.getDeclaredConstructor(String.class);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ReflectionUtil.newInstanceUnwrapped(ctor, ""));
        assertEquals("ctor-boom", ex.getMessage());
    }
}
