package io.lumen.data.query;

import java.lang.reflect.Method;

public interface QueryParser {

    /**
     * Parse the query for a repository method.
     * @param method - the method to parse
     * @param entity - the managed entity; generated JPQL must use its {@link EntityMetadata#entityName()}
     * @return the query, or {@code null} if this parser doesn't handle the method
     */
    QueryDescriptor parse(Method method, EntityMetadata entity);
}
