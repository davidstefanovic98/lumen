package io.lumen.async;

import io.lumen.async.annotation.Scheduled;
import io.lumen.core.logging.Logger;
import io.lumen.core.logging.LoggerFactory;
import io.lumen.core.util.ReflectionUtil;

import java.lang.reflect.Method;

record ScheduledTask(Object bean, Method method, Scheduled annotation) {

    private static final Logger logger = LoggerFactory.getLogger(ScheduledTask.class);

    void run() {
        try {
            ReflectionUtil.invokeUnwrapped(method, bean);
        } catch (Throwable t) {
            // Deliberately Throwable, Errors included: anything escaping run() makes the
            // ScheduledExecutorService silently cancel every future execution of this task
            // (Spring's scheduler suppresses-and-logs for the same reason).
            logger.error("@Scheduled method {}.{} threw: {}",
                    ReflectionUtil.getUserClass(bean.getClass()).getSimpleName(), method.getName(),
                    t.getMessage(), t);
        }
    }

    String cron()       { return annotation.cron(); }
    long fixedRate()    { return annotation.fixedRate(); }
    long fixedDelay()   { return annotation.fixedDelay(); }
    long initialDelay() { return annotation.initialDelay(); }
}