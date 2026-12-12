package io.lumen.context.event;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.lumen.core.event.ApplicationEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ApplicationEventMulticasterTest {

    static class OrderPlaced extends ApplicationEvent {
        OrderPlaced() { super("test"); }
    }

    static class Listeners {
        final List<String> received = new ArrayList<>();

        void onOrder(OrderPlaced event) { received.add("onOrder"); }

        void failing(OrderPlaced event) { throw new IllegalStateException("listener-boom"); }
    }

    private Logger logbackLogger;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void attachAppender() {
        logbackLogger = (Logger) LoggerFactory.getLogger(ApplicationEventMulticaster.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        logbackLogger.addAppender(logAppender);
    }

    @AfterEach
    void detachAppender() {
        logbackLogger.detachAppender(logAppender);
    }

    @Test
    void failingListener_logsTheListenersOwnException_andOtherListenersStillRun() throws Exception {
        ApplicationEventMulticaster multicaster = new ApplicationEventMulticaster();
        Listeners listeners = new Listeners();
        multicaster.registerListener(listeners, Listeners.class.getDeclaredMethod("failing", OrderPlaced.class));
        multicaster.registerListener(listeners, Listeners.class.getDeclaredMethod("onOrder", OrderPlaced.class));

        multicaster.publishEvent(new OrderPlaced());

        assertEquals(List.of("onOrder"), listeners.received);
        ILoggingEvent error = logAppender.list.stream()
                .filter(e -> e.getLevel() == Level.ERROR)
                .findFirst().orElseThrow(() -> new AssertionError("listener failure was not logged"));
        assertTrue(error.getFormattedMessage().contains("listener-boom"),
                "log line must carry the listener's message, not the reflection wrapper's null: "
                        + error.getFormattedMessage());
        assertEquals(IllegalStateException.class.getName(), error.getThrowableProxy().getClassName());
    }
}
