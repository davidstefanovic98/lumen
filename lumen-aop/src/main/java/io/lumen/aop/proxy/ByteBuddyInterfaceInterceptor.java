package io.lumen.aop.proxy;

import io.lumen.aop.ReflectiveMethodInvocation;
import io.lumen.core.interceptor.MethodInterceptor;
import net.bytebuddy.implementation.bind.annotation.AllArguments;
import net.bytebuddy.implementation.bind.annotation.DefaultCall;
import net.bytebuddy.implementation.bind.annotation.Origin;
import net.bytebuddy.implementation.bind.annotation.RuntimeType;

import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * Interceptor for {@code createInterfaceProxy()}: there is no target object, so the end of the
 * chain is the interface's own {@code default} body when the method has one, and
 * {@link UnsupportedOperationException} when an abstract method reaches it unanswered.
 */
public class ByteBuddyInterfaceInterceptor {
    private final List<MethodInterceptor> interceptors;

    public ByteBuddyInterfaceInterceptor(List<MethodInterceptor> interceptors) {
        this.interceptors = interceptors;
    }

    @RuntimeType
    public Object intercept(@Origin Method method,
                            @AllArguments Object[] args,
                            @DefaultCall(nullIfImpossible = true) Callable<?> defaultBody) throws Throwable {
        return new ReflectiveMethodInvocation(method, args, () -> {
            if (defaultBody != null) return defaultBody.call();
            throw new UnsupportedOperationException("No implementation provided for " + method.getName());
        }, interceptors).proceed();
    }
}
