package io.lumen.data.transaction;

import io.lumen.core.component.LightContainer;
import io.lumen.core.interceptor.MethodInterceptor;
import io.lumen.core.interceptor.MethodInvocation;
import io.lumen.data.annotation.Transactional;

import java.lang.reflect.Method;

/**
 * Runs the rest of the interceptor chain ({@link MethodInvocation#proceed()}) inside a
 * transaction when the method or its class is {@code @Transactional}. Like every other Lumen
 * interceptor it never invokes the target itself: the end of the chain does, and already
 * delivers the target's own exception unwrapped.
 */
public class TransactionalInterceptor implements MethodInterceptor {

    private final LightContainer container;
    private final Class<?> targetType;
    private LumenTransactionManager txManager;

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

        LumenTransactionManager tm = transactionManager();
        TransactionStatus status = tm.getTransaction(tx);

        Object result;
        try {
            result = invocation.proceed();
        } catch (Throwable t) {
            if (shouldRollback(t, tx)) tm.rollback(status);
            else tm.commit(status);
            throw t;
        }

        try {
            if (status.isRollbackOnly()) tm.rollback(status);
            else tm.commit(status);
        } catch (Throwable t) {
            tm.rollback(status);
            throw t;
        }
        return result;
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

    private boolean shouldRollback(Throwable t, Transactional tx) {
        for (Class<? extends Throwable> no : tx.noRollbackFor()) {
            if (no.isInstance(t)) return false;
        }
        for (Class<? extends Throwable> yes : tx.rollbackFor()) {
            if (yes.isInstance(t)) return true;
        }
        return t instanceof RuntimeException || t instanceof Error;
    }

    private LumenTransactionManager transactionManager() {
        if (txManager == null)
            txManager = container.internals().getLightByType(LumenTransactionManager.class);
        return txManager;
    }
}