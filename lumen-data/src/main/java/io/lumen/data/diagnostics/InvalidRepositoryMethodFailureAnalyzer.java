package io.lumen.data.diagnostics;

import io.lumen.core.diagnostics.FailureAnalysis;
import io.lumen.core.diagnostics.StartupFailureAnalyzer;
import io.lumen.data.exception.InvalidRepositoryMethodException;
import io.lumen.data.exception.PropertyResolveException;

/**
 * Recognizes a repository method Lumen can't implement, caught when the repository proxy is
 * built at startup. The most common case, a derived query naming a property the entity doesn't
 * have (almost always a typo, e.g. {@code findByUsrname}), gets its own advice.
 */
public class InvalidRepositoryMethodFailureAnalyzer implements StartupFailureAnalyzer {

    @Override
    public FailureAnalysis analyze(Throwable failure) {
        if (!(failure instanceof InvalidRepositoryMethodException)) {
            return null;
        }
        String action = failure.getCause() instanceof PropertyResolveException
                ? "Check the derived query method name for a typo, or make sure the referenced " +
                  "property is an actual field on the entity (or on a nested property, for a " +
                  "dotted path)."
                : "Name the method as a derived query (e.g. findByName, countByStatus), declare " +
                  "its query with @Query, or give it a default implementation.";
        return new FailureAnalysis(failure.getMessage(), action);
    }
}
