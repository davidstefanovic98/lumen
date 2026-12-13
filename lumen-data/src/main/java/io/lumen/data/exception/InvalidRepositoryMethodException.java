package io.lumen.data.exception;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * A repository interface method that Lumen can't implement: not a built-in repository method, no
 * {@code @Query}, no {@code default} body, and its name isn't a valid derived query (for example
 * a property typo). Thrown when the repository is created, i.e. at startup.
 */
public class InvalidRepositoryMethodException extends RuntimeException {

    public InvalidRepositoryMethodException(Class<?> repositoryInterface, Method method, Throwable cause) {
        super(describe(repositoryInterface, method) + ": " + cause.getMessage(), cause);
    }

    public InvalidRepositoryMethodException(Class<?> repositoryInterface, Method method, String reason) {
        super(describe(repositoryInterface, method) + ": " + reason);
    }

    private static String describe(Class<?> repositoryInterface, Method method) {
        String parameters = Arrays.stream(method.getParameterTypes())
                .map(Class::getSimpleName)
                .collect(Collectors.joining(", "));
        return "Invalid repository method " + repositoryInterface.getSimpleName() + "."
                + method.getName() + "(" + parameters + ")";
    }
}
