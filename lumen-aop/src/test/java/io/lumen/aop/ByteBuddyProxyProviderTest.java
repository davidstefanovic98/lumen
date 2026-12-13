package io.lumen.aop;

import io.lumen.aop.proxy.ByteBuddyProxyProvider;
import io.lumen.context.AnnotationApplicationContext;
import io.lumen.context.annotation.ComponentScan;
import io.lumen.context.annotation.Configuration;
import io.lumen.core.annotation.Light;
import io.lumen.core.component.LightContainer;
import io.lumen.core.component.LightInstance;
import io.lumen.core.context.DefaultApplicationContext;
import io.lumen.core.interceptor.MethodInterceptor;
import io.lumen.core.interceptor.MethodInvocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ByteBuddyProxyProviderTest {

    ByteBuddyProxyProvider provider;

    @BeforeEach
    void setUp() {
        provider = new ByteBuddyProxyProvider();
    }

    // -----------------------------------------------------------------------
    // createDelegatingProxy
    // -----------------------------------------------------------------------

    static class Counter {
        int count = 0;
        public int increment() { return ++count; }
        public void boom() { throw new IllegalStateException("real-boom"); }
        public void checkedBoom() throws CheckedBoom { throw new CheckedBoom("checked-boom"); }
        public void errorBoom() { throw new AssertionError("error-boom"); }
    }

    static class CheckedBoom extends Exception {
        CheckedBoom(String message) { super(message); }
    }

    static class RecordingInterceptor implements MethodInterceptor {
        final List<String> calls = new ArrayList<>();
        @Override
        public Object invoke(MethodInvocation inv) throws Throwable {
            calls.add(inv.getMethod().getName());
            return inv.proceed();
        }
    }

    @Test
    void delegatingProxy_interceptsMethodCalls() {
        Counter delegate = new Counter();
        RecordingInterceptor interceptor = new RecordingInterceptor();

        Counter proxy = provider.createDelegatingProxy(Counter.class, delegate, List.of(interceptor));

        proxy.increment();
        proxy.increment();

        assertEquals(List.of("increment", "increment"), interceptor.calls);
        assertEquals(2, delegate.count, "Real object should be mutated");
    }

    @Test
    void delegatingProxy_proxyIsSubclassOfOriginal() {
        Counter delegate = new Counter();
        Counter proxy = provider.createDelegatingProxy(Counter.class, delegate, List.of());

        assertNotSame(Counter.class, proxy.getClass());
        assertInstanceOf(Counter.class, proxy);
    }

    @Test
    void delegatingProxy_exceptionFromDelegate_propagatesUnwrapped() {
        Counter delegate = new Counter();
        Counter proxy = provider.createDelegatingProxy(Counter.class, delegate, List.of());

        IllegalStateException ex = assertThrows(IllegalStateException.class, proxy::boom);
        assertEquals("real-boom", ex.getMessage());
    }

    @Test
    void delegatingProxy_checkedExceptionAndErrorFromDelegate_propagateUnwrappedThroughInterceptors() {
        Counter proxy = provider.createDelegatingProxy(Counter.class, new Counter(),
                List.of(new RecordingInterceptor(), new RecordingInterceptor()));

        CheckedBoom checked = assertThrows(CheckedBoom.class, proxy::checkedBoom);
        assertEquals("checked-boom", checked.getMessage());
        assertThrows(AssertionError.class, proxy::errorBoom);
    }

    @Test
    void delegatingProxy_interceptorsRunInOrder_aroundTheTarget() {
        List<String> trace = new ArrayList<>();
        MethodInterceptor outer = inv -> { trace.add("outer"); return inv.proceed(); };
        MethodInterceptor inner = inv -> { trace.add("inner"); return inv.proceed(); };
        Counter delegate = new Counter();

        Counter proxy = provider.createDelegatingProxy(Counter.class, delegate, List.of(outer, inner));

        assertEquals(1, proxy.increment());
        assertEquals(List.of("outer", "inner"), trace);
        assertEquals(1, delegate.count);
    }

    // -----------------------------------------------------------------------
    // createConfigurationProxy — @Light method caching
    // -----------------------------------------------------------------------

    @Configuration
    @ComponentScan(basePackages = "io.lumen.aop.noscan") // don't pick up FailingFactoryConfig
    static class AppConfig {
        @Light
        public Counter counter() {
            return new Counter();
        }
    }

    @Test
    void configurationProxy_cachesLightMethodResult() {
        // Use a full AnnotationApplicationContext so ConfigProcessor creates the proxy and
        // populates the container. After initialize(), counter is READY in the container,
        // so repeated calls to config.counter() must return the same instance.
        AnnotationApplicationContext ctx = new AnnotationApplicationContext();
        ctx.scan(AppConfig.class);
        ctx.initialize();

        AppConfig config = ctx.getLight(AppConfig.class);
        Counter first  = config.counter();
        Counter second = config.counter();

        assertSame(first, second, "@Light method must return the same instance on repeated calls");
    }

    static class FactoryFailure extends RuntimeException {
        FactoryFailure(String message) { super(message); }
    }

    @Configuration
    @ComponentScan(basePackages = "io.lumen.aop.noscan")
    static class FailingFactoryConfig {
        @Light
        public Counter counter() {
            throw new FactoryFailure("factory-boom");
        }
    }

    @Test
    void lightFactoryMethodThrows_userExceptionIsInTheCauseChain_withoutReflectionWrapper() {
        AnnotationApplicationContext ctx = new AnnotationApplicationContext();
        ctx.scan(FailingFactoryConfig.class);

        RuntimeException ex = assertThrows(RuntimeException.class, ctx::initialize);

        Throwable failure = ex;
        while (failure != null && !(failure instanceof FactoryFailure)) {
            assertFalse(failure instanceof InvocationTargetException,
                    "InvocationTargetException must not appear in the cause chain");
            failure = failure.getCause();
        }
        assertNotNull(failure, "the exception the @Light method threw must be in the cause chain");
        assertEquals("factory-boom", failure.getMessage());
    }

    @Configuration
    @ComponentScan(basePackages = "io.lumen.aop.noscan")
    static class FailingConstructorConfig {
        FailingConstructorConfig() { throw new FactoryFailure("config-ctor-boom"); }
    }

    @Test
    void configurationClassConstructorThrows_userExceptionPropagatesUnwrapped() {
        FactoryFailure ex = assertThrows(FactoryFailure.class,
                () -> provider.createConfigurationProxy(FailingConstructorConfig.class, null));
        assertEquals("config-ctor-boom", ex.getMessage());
    }

    // -----------------------------------------------------------------------
    // createInterfaceProxy — interceptor chain
    // -----------------------------------------------------------------------

    interface Greeter {
        String greet(String name);
    }

    @Test
    void interfaceProxy_interceptorCanModifyReturnValue() {
        MethodInterceptor shout = inv -> inv.proceed() + "!";

        Greeter proxy = provider.createInterfaceProxy(Greeter.class, List.of(
                inv -> "Hello " + inv.getArguments()[0],
                shout
        ));

        // Only the first interceptor runs per-invocation (shout isn't chained unless proceed() is called)
        assertEquals("Hello world", proxy.greet("world"));
    }

    @Test
    void interfaceProxy_multipleInterceptors_formChain() {
        List<String> trace = new ArrayList<>();
        MethodInterceptor first  = inv -> { trace.add("before-1"); Object r = inv.proceed(); trace.add("after-1"); return r; };
        MethodInterceptor second = inv -> { trace.add("before-2"); Object r = inv.proceed(); trace.add("after-2"); return r; };
        MethodInterceptor target = inv -> { trace.add("target"); return "done"; };

        Greeter proxy = provider.createInterfaceProxy(Greeter.class, List.of(first, second, target));
        proxy.greet("x");

        assertEquals(List.of("before-1", "before-2", "target", "after-2", "after-1"), trace);
    }

    interface PoliteGreeter extends Greeter {
        default String greetPolitely(String name) { return "Dear " + greet(name); }
    }

    @Test
    void interfaceProxy_defaultMethod_runsItsBodyAtTheEndOfTheChain() {
        List<String> seen = new ArrayList<>();
        MethodInterceptor recordAndAnswer = inv -> {
            seen.add(inv.getMethod().getName());
            return inv.getMethod().isDefault() ? inv.proceed() : "Hi " + inv.getArguments()[0];
        };

        PoliteGreeter proxy = provider.createInterfaceProxy(PoliteGreeter.class, List.of(recordAndAnswer));

        assertEquals("Dear Hi Ann", proxy.greetPolitely("Ann"));
        // the default body calls greet() on the proxy itself, so that goes through the chain too
        assertEquals(List.of("greetPolitely", "greet"), seen);
    }

    interface VeryPoliteGreeter extends PoliteGreeter {}

    @Test
    void interfaceProxy_defaultMethodInheritedFromASuperInterface_runsItsBody() {
        MethodInterceptor answer = inv -> inv.getMethod().isDefault() ? inv.proceed() : "Hi " + inv.getArguments()[0];

        VeryPoliteGreeter proxy = provider.createInterfaceProxy(VeryPoliteGreeter.class, List.of(answer));

        assertEquals("Dear Hi Ann", proxy.greetPolitely("Ann"));
    }

    @Test
    void interfaceProxy_abstractMethodWithNoInterceptorAnswer_isUnsupported() {
        Greeter proxy = provider.createInterfaceProxy(Greeter.class, List.of(MethodInvocation::proceed));
        assertThrows(UnsupportedOperationException.class, () -> proxy.greet("x"));
    }

    @Test
    void interfaceProxy_objectMethods_areNotRoutedToInterceptors() {
        MethodInterceptor failing = inv -> { throw new AssertionError("intercepted " + inv.getMethod().getName()); };
        Greeter proxy = provider.createInterfaceProxy(Greeter.class, List.of(failing));
        Greeter other = provider.createInterfaceProxy(Greeter.class, List.of(failing));

        assertEquals(proxy, proxy);
        assertNotEquals(proxy, other);
        assertEquals(System.identityHashCode(proxy), proxy.hashCode());
        assertTrue(proxy.toString().contains("Greeter"));
    }

    // -----------------------------------------------------------------------
    // createLazyProxy — deferred initialisation
    // -----------------------------------------------------------------------

    @Test
    void lazyProxy_resolvesDelegateOnFirstCall_andPropagatesItsExceptionsUnwrapped() throws Exception {
        DefaultApplicationContext ctx = new DefaultApplicationContext();
        ctx.register(Counter.class);
        ctx.initialize();
        LightContainer container = ctx.getLightContainer();
        LightInstance light = container.getLights().values().stream()
                .filter(l -> l.getType() == Counter.class)
                .findFirst().orElseThrow();

        Counter lazy = provider.createLazyProxy(container, light, Counter.class);

        assertEquals(1, lazy.increment());
        assertEquals(1, ctx.getLight(Counter.class).count, "calls must reach the container's instance");
        assertThrows(IllegalStateException.class, lazy::boom);
        CheckedBoom checked = assertThrows(CheckedBoom.class, lazy::checkedBoom);
        assertEquals("checked-boom", checked.getMessage());
    }
}