package io.lumen.aop;

import io.lumen.core.interceptor.MethodInterceptor;
import io.lumen.core.interceptor.MethodInvocation;

import java.lang.reflect.Method;
import java.util.List;

/**
 * The one {@link MethodInvocation} chain implementation shared by every Lumen proxy type:
 * runs {@code interceptors} in order, then the {@link TargetCall} at the end of the chain.
 */
public class ReflectiveMethodInvocation implements MethodInvocation {

    /**
     * The call at the end of the interceptor chain. Declared to throw {@link Throwable} so a
     * target invoked reflectively (via {@code ReflectionUtil.invokeUnwrapped}) can surface
     * whatever the real method threw, checked or not, without being re-wrapped.
     */
    @FunctionalInterface
    public interface TargetCall {
        Object call() throws Throwable;
    }

    private final Method method;
    private final Object[] args;
    private final TargetCall targetCall;
    private final List<MethodInterceptor> interceptors;
    private int currentIndex = -1;

    public ReflectiveMethodInvocation(Method method, Object[] args, TargetCall targetCall, List<MethodInterceptor> interceptors) {
        this.method = method;
        this.args = args;
        this.targetCall = targetCall;
        this.interceptors = interceptors;
    }

    @Override
    public Method getMethod() {
        return method;
    }

    @Override
    public Object[] getArguments() {
        return args;
    }

    @Override
    public Object proceed() throws Throwable {
        if (currentIndex == interceptors.size() - 1) {
            return targetCall.call();
        }
        MethodInterceptor interceptor = interceptors.get(++currentIndex);
        return interceptor.invoke(this);
    }
}
