package io.lumen.core.diagnostics;

import io.lumen.core.context.Environment;
import io.lumen.core.exception.InvalidPropertyValueException;
import org.junit.jupiter.api.Test;

import java.util.ServiceLoader;

import static org.junit.jupiter.api.Assertions.*;

class InvalidPropertyValueFailureAnalyzerTest {

    private final InvalidPropertyValueFailureAnalyzer analyzer = new InvalidPropertyValueFailureAnalyzer();

    @Test
    void recognizesInvalidPropertyValue() {
        Environment env = new Environment();
        env.setProperty("lumen.actuator.enabled", "ture");
        var failure = assertThrows(InvalidPropertyValueException.class,
                () -> env.getProperty("lumen.actuator.enabled", Boolean.class));

        FailureAnalysis analysis = analyzer.analyze(failure);

        assertNotNull(analysis);
        assertTrue(analysis.description().contains("lumen.actuator.enabled"), analysis.description());
        assertTrue(analysis.description().contains("'ture'"), analysis.description());
        // the coercion's own hint (accepted boolean spellings) is part of the diagnosis
        assertTrue(analysis.description().contains("true, false"), analysis.description());
        assertNotNull(analysis.action());
    }

    @Test
    void ignoresUnrelatedExceptions() {
        assertNull(analyzer.analyze(new IllegalArgumentException("unrelated")));
    }

    @Test
    void isRegisteredForServiceLoader() {
        assertTrue(ServiceLoader.load(StartupFailureAnalyzer.class).stream()
                .anyMatch(p -> p.type() == InvalidPropertyValueFailureAnalyzer.class));
    }
}
