package io.lumen.web;

import io.lumen.core.util.ReflectionUtil;
import io.lumen.web.argument.CompositeMethodArgumentResolver;
import io.lumen.web.handler.ResponseBodyWriter;
import io.lumen.web.handler.RestResultHandler;
import io.lumen.web.handler.RouteResultHandler;
import io.lumen.web.http.HttpStatus;
import io.lumen.web.exception.AsyncRequestTimeoutException;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Invokes a route method with resolved parameters.
 *
 * <p>A {@link CompletableFuture} return value doesn't get its own response/exception pipeline.
 * When the future completes, its outcome is stored on the request and the request is re-dispatched
 * ({@link AsyncContext#dispatch()}); on that ASYNC dispatch {@link DispatcherServlet} calls
 * {@link #resumeAsync} inside its normal try/catch, so a value goes through the same result
 * handlers and an exception through the same exception path - including the filter chain, which
 * runs again for the ASYNC dispatch - as a synchronous return would.
 */
public class RouteInvoker {

    private static final String ASYNC_RESULT_ATTRIBUTE = RouteInvoker.class.getName() + ".ASYNC_RESULT";

    /** The outcome of a completed {@code CompletableFuture} handler, carried across the async re-dispatch. */
    private record AsyncResult(Route route, Object[] args, Object value, Throwable failure) {}

    private final CompositeMethodArgumentResolver argumentResolver;
    private final List<RouteResultHandler> resultHandlers = new ArrayList<>();
    private final long asyncTimeoutMillis;

    /**
     * @param asyncTimeoutMillis how long a {@code CompletableFuture} handler may take before the request
     *        fails with {@link AsyncRequestTimeoutException} ({@code lumen.web.async.timeout-ms});
     *        zero or less means no timeout, as for {@link AsyncContext#setTimeout}
     */
    public RouteInvoker(ResponseBodyWriter bodyWriter, CompositeMethodArgumentResolver argResolver, long asyncTimeoutMillis) {
        this.argumentResolver = argResolver;
        this.asyncTimeoutMillis = asyncTimeoutMillis;
        resultHandlers.add(new RestResultHandler(bodyWriter));
    }

    public void addResultHandler(RouteResultHandler handler) {
        resultHandlers.add(handler);
    }

    void invokeAndWrite(RouteMatch match, HttpServletRequest request, HttpServletResponse response) throws Exception {
        Route route = match.route();
        Object[] args = argumentResolver.resolveArguments(
                route.getMethod().getParameters(), request, response, match.pathVariables()
        );

        Object returnValue;
        try {
            returnValue = ReflectionUtil.invokeUnwrapped(route.getMethod(), route.getController(), args);
        } catch (Exception e) {
            throw e;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }

        if (returnValue instanceof CompletableFuture<?> future) {
            startAsync(future, route, args, request);
            return;
        }

        writeResult(returnValue, route, args, request, response);
    }

    /**
     * Whichever happens first finishes the request, exactly once: the future completing, the async
     * timeout, or a container error (e.g. the client went away). The others become no-ops, because
     * calling {@code dispatch()} on an {@code AsyncContext} that was already dispatched or completed
     * throws {@code IllegalStateException}. A timeout is re-dispatched as an
     * {@link AsyncRequestTimeoutException} outcome, so it's resolved like any handler exception.
     * The future itself isn't cancelled, the same as Spring MVC.
     */
    private void startAsync(CompletableFuture<?> future, Route route, Object[] args, HttpServletRequest request) {
        AsyncContext asyncContext = request.startAsync();
        asyncContext.setTimeout(asyncTimeoutMillis);
        AtomicBoolean finished = new AtomicBoolean();

        // Registered before whenComplete(), which runs synchronously for an already-completed future
        asyncContext.addListener(new AsyncListener() {
            @Override
            public void onTimeout(AsyncEvent event) {
                if (finished.compareAndSet(false, true)) {
                    redispatch(asyncContext, new AsyncResult(route, args, null, new AsyncRequestTimeoutException(
                            "Async request did not complete within " + asyncTimeoutMillis + " ms")));
                }
            }

            @Override
            public void onError(AsyncEvent event) {
                if (finished.compareAndSet(false, true)) {
                    asyncContext.complete();
                }
            }

            @Override public void onComplete(AsyncEvent event) {}
            @Override public void onStartAsync(AsyncEvent event) {}
        });

        future.whenComplete((value, throwable) -> {
            if (finished.compareAndSet(false, true)) {
                redispatch(asyncContext, new AsyncResult(route, args, value, throwable == null ? null : unwrap(throwable)));
            }
        });
    }

    private static void redispatch(AsyncContext asyncContext, AsyncResult result) {
        asyncContext.getRequest().setAttribute(ASYNC_RESULT_ATTRIBUTE, result);
        asyncContext.dispatch();
    }

    /**
     * Completes a request whose handler returned a {@code CompletableFuture}, on the ASYNC dispatch
     * that {@link #startAsync} triggered. Writes the value, or rethrows the failure exactly as the
     * handler would have thrown it synchronously.
     *
     * @return {@code false} if this request carries no async outcome (it isn't a resumption)
     */
    boolean resumeAsync(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (!(request.getAttribute(ASYNC_RESULT_ATTRIBUTE) instanceof AsyncResult result)) {
            return false;
        }
        request.removeAttribute(ASYNC_RESULT_ATTRIBUTE);

        switch (result.failure()) {
            case null -> writeResult(result.value(), result.route(), result.args(), request, response);
            case Exception e -> throw e;
            // Same treatment invokeAndWrite() gives a non-Exception thrown synchronously
            default -> throw new RuntimeException(result.failure());
        }
        return true;
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable t = throwable;
        while (t instanceof CompletionException && t.getCause() != null) {
            t = t.getCause();
        }
        return t;
    }

    private void writeResult(Object returnValue, Route route, Object[] args,
                              HttpServletRequest request, HttpServletResponse response) throws Exception {
        for (RouteResultHandler handler : resultHandlers) {
            if (handler.supports(returnValue, route)) {
                handler.handle(returnValue, args, route, request, response);
                return;
            }
        }

        if (returnValue == null) {
            response.setStatus(HttpStatus.NO_CONTENT.value());
        }
    }
}