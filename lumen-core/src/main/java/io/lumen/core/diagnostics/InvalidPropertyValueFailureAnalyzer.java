package io.lumen.core.diagnostics;

import io.lumen.core.exception.InvalidPropertyValueException;

/**
 * Recognizes a configuration property with a value of the wrong shape - a misspelled boolean, a
 * non-numeric port, an unknown enum constant. Since booleans are parsed strictly, a typo like
 * {@code lumen.actuator.enabled=ture} fails startup instead of silently meaning {@code false},
 * so this is a common, easily fixed misconfiguration that deserves a clean report.
 */
public class InvalidPropertyValueFailureAnalyzer implements StartupFailureAnalyzer {

    @Override
    public FailureAnalysis analyze(Throwable failure) {
        if (!(failure instanceof InvalidPropertyValueException invalid)) {
            return null;
        }
        return new FailureAnalysis(
                "Property '" + invalid.getKey() + "' is set to '" + invalid.getValue()
                        + "', which is not valid: " + invalid.getCause().getMessage(),
                "Correct the value of '" + invalid.getKey() + "' in application.properties "
                        + "(or the active profile's application-{profile}.properties)."
        );
    }
}
