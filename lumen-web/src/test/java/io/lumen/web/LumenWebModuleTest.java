package io.lumen.web;

import io.lumen.core.component.LightContainer;
import io.lumen.core.context.DefaultApplicationContext;
import io.lumen.core.context.Environment;
import io.lumen.web.exception.handle.CompositeExceptionResolver;
import io.lumen.web.support.CapturingOutputStream;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LumenWebModuleTest {

    public static class PendingController {
        public CompletableFuture<String> pending() {
            return new CompletableFuture<>();
        }
    }

    private static LightContainer initWith(Map<String, String> properties) {
        LightContainer container = new DefaultApplicationContext().getLightContainer();
        Environment env = new Environment();
        properties.forEach(env::setProperty);
        container.registerExternalInstance(Environment.class, env);
        new LumenWebModule().init(container);
        return container;
    }

    private static String resolve500Body(LightContainer container) throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        CapturingOutputStream body = new CapturingOutputStream();
        when(response.getOutputStream()).thenReturn(body);

        container.getLight(CompositeExceptionResolver.class)
                .resolve(request, response, new IllegalStateException("boom"));
        return body.body();
    }

    @Test
    void errorMessage_isHiddenByDefault() throws Exception {
        assertEquals("{\"status\":500,\"error\":\"Internal Server Error\",\"message\":\"Internal Server Error\"}",
                resolve500Body(initWith(Map.of())));
    }

    @Test
    void errorMessage_includeMessageAlways_showsIt() throws Exception {
        assertEquals("{\"status\":500,\"error\":\"Internal Server Error\",\"message\":\"boom\"}",
                resolve500Body(initWith(Map.of("lumen.web.error.include-message", "always"))));
    }

    @Test
    void errorMessage_unknownValue_failsStartupNamingTheValidOptions() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> initWith(Map.of("lumen.web.error.include-message", "sometimes")));
        assertTrue(ex.getMessage().contains("never") && ex.getMessage().contains("always"), ex.getMessage());
    }

    @Test
    void asyncTimeout_isReadFromProperties() throws Exception {
        LightContainer container = initWith(Map.of("lumen.web.async.timeout-ms", "1234"));
        HttpServletRequest request = mock(HttpServletRequest.class);
        AsyncContext asyncContext = mock(AsyncContext.class);
        when(request.startAsync()).thenReturn(asyncContext);
        Route route = new Route(new PendingController(), PendingController.class.getMethod("pending"), "GET", "/p");

        container.getLight(RouteInvoker.class)
                .invokeAndWrite(new RouteMatch(route, Map.of()), request, mock(HttpServletResponse.class));

        verify(asyncContext).setTimeout(1234L);
    }
}
