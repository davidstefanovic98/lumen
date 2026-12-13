package io.lumen.aop.proxy;

import io.lumen.core.annotation.Light;
import io.lumen.core.component.LightContainer;
import io.lumen.core.component.LightInstance;
import io.lumen.core.exception.LightInstantiationException;
import io.lumen.core.interceptor.MethodInterceptor;
import io.lumen.core.proxy.ProxyProvider;
import io.lumen.core.util.ReflectionUtil;
import io.lumen.aop.ReflectiveMethodInvocation;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.dynamic.loading.ClassLoadingStrategy;

import java.lang.invoke.MethodHandles;
import net.bytebuddy.implementation.InvocationHandlerAdapter;
import net.bytebuddy.implementation.MethodDelegation;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.matcher.ElementMatcher;
import net.bytebuddy.matcher.ElementMatchers;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import sun.misc.Unsafe;

public class ByteBuddyProxyProvider implements ProxyProvider {

    private static final Unsafe UNSAFE;

    static {
        System.setProperty("net.bytebuddy.experimental", "true");
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            UNSAFE = (Unsafe) f.get(null);
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public ByteBuddyProxyProvider() {}

    @Override
    public <T> T createLazyProxy(LightContainer container, LightInstance light, Class<T> type) {
        return createProxy(type, new ByteBuddyLazyInterceptor(container, light));
    }

    @Override
    public <T> T createAopProxy(Class<T> type, List<MethodInterceptor> interceptors) {
        return createProxy(type, new ByteBuddyAopInterceptor(interceptors));
    }

    @Override
    public <T> T createConfigurationProxy(Class<T> configClass, LightContainer container) {
        Class<? extends T> proxyClass;
        try {
            proxyClass = new ByteBuddy()
                    .subclass(configClass)
                    .method(ElementMatchers.isAnnotatedWith(Light.class))
                    .intercept(MethodDelegation.to(new ByteBuddyConfigInterceptor(container)))
                    .make()
                    .load(configClass.getClassLoader(), ClassLoadingStrategy.UsingLookup.of(MethodHandles.privateLookupIn(configClass, MethodHandles.lookup())))
                    .getLoaded();
        } catch (Exception e) {
            throw new RuntimeException("Configuration proxy creation failed", e);
        }
        // The generated subclass's constructor runs the user's @Configuration constructor.
        try {
            return ReflectionUtil.newInstanceUnwrapped(proxyClass.getDeclaredConstructor());
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new LightInstantiationException("Failed to instantiate @Configuration class " + configClass.getName(), t);
        }
    }

    @Override
    public <T> T createInterfaceProxy(Class<T> type, List<MethodInterceptor> interceptors) {
        // Object's equals/hashCode/toString are not part of the interface: keep the inherited
        // identity semantics instead of handing them to interceptors that implement the interface
        return createProxy(type, new ByteBuddyInterfaceInterceptor(interceptors),
                ElementMatchers.not(ElementMatchers.isDeclaredBy(Object.class)));
    }

    @Override
    public <T> T createDelegatingProxy(Class<T> type, T target, List<MethodInterceptor> interceptors) {
        try {
            Class<? extends T> proxyClass = new ByteBuddy()
                    .subclass(type)
                    .method(ElementMatchers.isPublic().and(ElementMatchers.not(ElementMatchers.isStatic())))
                    .intercept(InvocationHandlerAdapter.of((proxy, method, args) -> {
                        // Resolve the method on the ORIGINAL target class so that
                        // interceptors (e.g. MethodSecurityInterceptor) can find annotations
                        // like @PreAuthorize that exist on the target but not on the proxy.
                        Method targetMethod;
                        try {
                            targetMethod = target.getClass().getMethod(method.getName(), method.getParameterTypes());
                        } catch (NoSuchMethodException e) {
                            targetMethod = method;
                        }
                        final Method resolvedMethod = targetMethod;
                        return new ReflectiveMethodInvocation(
                                resolvedMethod,
                                args != null ? args : new Object[0],
                                () -> ReflectionUtil.invokeUnwrapped(resolvedMethod, target, args),
                                interceptors
                        ).proceed();
                    }))
                    .make()
                    .load(type.getClassLoader(), ClassLoadingStrategy.UsingLookup.of(MethodHandles.privateLookupIn(type, MethodHandles.lookup())))
                    .getLoaded();
            return allocate(proxyClass);
        } catch (Exception e) {
            throw new RuntimeException("Delegating proxy creation failed for: " + type, e);
        }
    }

    private <T> T createProxy(Class<T> type, Object interceptor) {
        return createProxy(type, interceptor, ElementMatchers.any());
    }

    private <T> T createProxy(Class<T> type, Object interceptor, ElementMatcher<? super MethodDescription> methods) {
        try {
            Class<? extends T> proxyClass = new ByteBuddy()
                    .subclass(type)
                    .method(methods)
                    .intercept(MethodDelegation.to(interceptor))
                    .make()
                    .load(type.getClassLoader(), ClassLoadingStrategy.UsingLookup.of(MethodHandles.privateLookupIn(type, MethodHandles.lookup())))
                    .getLoaded();
            return allocate(proxyClass);
        } catch (Exception e) {
            throw new RuntimeException("Proxy creation failed", e);
        }
    }

    /**
     * Instantiates a proxy class without requiring a no-arg constructor.
     * Tries the no-arg constructor first (fast path); falls back to
     * Unsafe.allocateInstance for classes that only have injected constructors.
     * Safe because proxy subclasses delegate all method calls to the real target
     * and never read their own inherited fields.
     */
    @SuppressWarnings("unchecked")
    private <T> T allocate(Class<? extends T> proxyClass) throws Exception {
        try {
            return proxyClass.getDeclaredConstructor().newInstance();
        } catch (NoSuchMethodException e) {
            return (T) UNSAFE.allocateInstance(proxyClass);
        }
    }
}
