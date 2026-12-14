package io.lumen.cache;

import java.util.Arrays;

/**
 * Default cache key for a call with no arguments or several: equal when the argument arrays
 * are {@link Arrays#deepEquals deep-equal}. A single non-null, non-array argument is used as
 * the key by itself (see {@link SimpleKeyGenerator}), so {@code get(1L)} and {@code delete(1L)}
 * address the same entry.
 *
 * <p>Equality is by {@code equals}/{@code hashCode}, never {@code toString()}: a string key
 * built from {@code toString()} made {@code 1L} and {@code "1"} collide, and made two equal
 * objects without a {@code toString()} override miss.
 */
public final class SimpleKey {

    public static final SimpleKey EMPTY = new SimpleKey();

    private final Object[] params;
    private final int hashCode;

    public SimpleKey(Object... params) {
        this.params = params.clone();
        this.hashCode = Arrays.deepHashCode(this.params);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof SimpleKey key && Arrays.deepEquals(params, key.params));
    }

    @Override
    public int hashCode() {
        return hashCode;
    }

    @Override
    public String toString() {
        return "SimpleKey " + Arrays.deepToString(params);
    }
}
