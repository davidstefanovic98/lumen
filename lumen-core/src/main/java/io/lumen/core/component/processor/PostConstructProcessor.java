package io.lumen.core.component.processor;

import io.lumen.core.annotation.PostConstruct;
import io.lumen.core.component.LightInstance;
import io.lumen.core.exception.LightInstantiationException;
import io.lumen.core.util.ReflectionUtil;

import java.lang.reflect.Method;

public class PostConstructProcessor implements LightProcessor {

    @Override
    public Object afterInstantiation(LightInstance light, Object instance) {
        Class<?> clazz = ReflectionUtil.getUserClass(instance.getClass());

        for (Method method : clazz.getDeclaredMethods()) {
            if (method.isAnnotationPresent(PostConstruct.class)) {
                try {
                    ReflectionUtil.invokeUnwrapped(method, instance);
                } catch (Error e) {
                    throw e;
                } catch (Throwable t) {
                    throw new LightInstantiationException("@PostConstruct method "
                            + clazz.getSimpleName() + "." + method.getName() + "() failed", t);
                }
            }
        }
        return instance;
    }
}
