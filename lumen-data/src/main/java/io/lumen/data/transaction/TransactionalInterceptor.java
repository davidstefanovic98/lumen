package io.lumen.data.transaction;

import io.lumen.core.component.LightContainer;
import io.lumen.core.interceptor.MethodInterceptor;
import io.lumen.core.interceptor.MethodInvocation;
import io.lumen.data.annotation.Transactional;

import java.lang.reflect.Method;

/**
 * Runs the rest of the interceptor chain ({@link MethodInvocation#proceed()}) inside a
 * transaction when the method or its class is {@code @Transactional}, via the shared
 * {@link TransactionTemplate} (the same begin/commit/rollback sequence repositories use). Like every other Lumen
 * interceptor it never invokes the target itself: the end of the chain does, and already
 * delivers the target's own exception unwrapped.
 */
public class TransactionalInterceptor implements MethodInterceptor {

    private final LightContainer container;
    private final Class<?> targetType;
    private TransactionTemplate template;

    public TransactionalInterceptor(LightContainer container, Class<?> targetType) {
        this.container = container;
        this.targetType = targetType;
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Transactional tx = resolveTransactional(invocation.getMethod());
        if (tx == null) {
            return invocation.proceed();
        }
        return template().execute(TransactionDefinition.from(tx), invocation::proceed);
    }

    private Transactional resolveTransactional(Method interfaceMethod) {
        Transactional tx = interfaceMethod.getAnnotation(Transactional.class);
        if (tx != null) return tx;
        try {
            Method impl = targetType.getMethod(interfaceMethod.getName(), interfaceMethod.getParameterTypes());
            tx = impl.getAnnotation(Transactional.class);
            if (tx != null) return tx;
        } catch (NoSuchMethodException ignored) {}
        return targetType.getAnnotation(Transactional.class);
    }

    /** Resolved on first use: the manager is registered after this interceptor is built. */
    private TransactionTemplate template() {
        if (template == null)
            template = new TransactionTemplate(container.internals().getLightByType(LumenTransactionManager.class));
        return template;
    }
}