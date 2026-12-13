package io.lumen.data.diagnostics;

import io.lumen.data.exception.InvalidRepositoryMethodException;
import io.lumen.data.exception.PropertyResolveException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InvalidRepositoryMethodFailureAnalyzerTest {

    interface UserRepository {
        List<Object> findByUsrname(String name);
        List<Object> fetchEverything();
    }

    private final InvalidRepositoryMethodFailureAnalyzer analyzer = new InvalidRepositoryMethodFailureAnalyzer();

    @Test
    void propertyTypo_namesTheRepositoryMethod_andSuggestsATypo() throws Exception {
        var failure = new InvalidRepositoryMethodException(UserRepository.class,
                UserRepository.class.getMethod("findByUsrname", String.class),
                new PropertyResolveException("Entity User has no property path 'usrname'"));

        var analysis = analyzer.analyze(failure);

        assertNotNull(analysis);
        assertEquals("Invalid repository method UserRepository.findByUsrname(String): " +
                "Entity User has no property path 'usrname'", analysis.description());
        assertTrue(analysis.action().contains("typo"));
    }

    @Test
    void otherInvalidMethod_suggestsTheWaysToImplementIt() throws Exception {
        var failure = new InvalidRepositoryMethodException(UserRepository.class,
                UserRepository.class.getMethod("fetchEverything"),
                new IllegalArgumentException("Derived method 'fetchEverything' must contain 'By'"));

        var analysis = analyzer.analyze(failure);

        assertNotNull(analysis);
        assertTrue(analysis.action().contains("@Query"));
    }

    @Test
    void ignoresUnrelatedExceptions() {
        assertNull(analyzer.analyze(new IllegalStateException("unrelated")));
        // a bare PropertyResolveException never escapes repository creation unwrapped any more
        assertNull(analyzer.analyze(new PropertyResolveException("Entity User has no property path 'x'")));
    }
}
