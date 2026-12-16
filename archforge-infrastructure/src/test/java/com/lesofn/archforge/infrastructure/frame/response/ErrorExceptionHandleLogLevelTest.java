package com.lesofn.archforge.infrastructure.frame.response;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.lesofn.archforge.common.error.SystemErrorCode;
import com.lesofn.archforge.common.error.system.SystemException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

/**
 * ERROR with a stack is for faults somebody has to look at. A wrong password or a duplicate name is an answer the
 * caller asked for; logged as ERROR it buries the real faults and lets any client flood the error log.
 */
class ErrorExceptionHandleLogLevelTest {

    private final ErrorExceptionHandle handler = new ErrorExceptionHandle(false, new SimpleMeterRegistry());
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/web/login");
    private final List<LogEvent> events = new CopyOnWriteArrayList<>();
    private final Logger logger = (Logger) LogManager.getLogger(ErrorExceptionHandle.class);
    private final AbstractAppender capture = new AbstractAppender("capture", null, null, true, Property.EMPTY_ARRAY) {
        @Override
        public void append(LogEvent event) {
            events.add(event.toImmutable());
        }
    };

    @BeforeEach
    void attach() {
        capture.start();
        logger.addAppender(capture);
        // after addAppender (it resets the level): without a log4j2 configuration the root level is ERROR
        logger.setLevel(Level.ALL);
    }

    @AfterEach
    void detach() {
        logger.removeAppender(capture);
        logger.setLevel(null);
    }

    @Test
    void anExpectedBusinessErrorIsAWarningWithoutAStack() {
        handler.processException(request, new SystemException(SystemErrorCode.E_RATE_LIMIT_EXCEEDED));

        assertEquals(1, events.size());
        assertEquals(Level.WARN, events.get(0).getLevel());
        assertNull(events.get(0).getThrown());
    }

    @Test
    void aValidationFailureIsAWarningWithoutAStack() throws NoSuchMethodException {
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "request");
        binding.addError(new FieldError("request", "email", "must not be blank"));

        handler.badRequestException(request, new MethodArgumentNotValidException(new MethodParameter(Object.class
                .getMethod("equals", Object.class), 0), binding));

        assertEquals(Level.WARN, events.get(0).getLevel());
        assertNull(events.get(0).getThrown());
    }

    @Test
    void aBusinessErrorThatWrapsAFailureKeepsItsErrorAndStack() {
        handler.processException(request,
                new SystemException("could not store the file", new IllegalStateException("disk full")));

        assertEquals(Level.ERROR, events.get(0).getLevel());
        assertNotNull(events.get(0).getThrown());
    }

    @Test
    void anUnexpectedExceptionStaysAnErrorWithItsStack() {
        handler.processException(request, new IllegalStateException("boom"));

        assertEquals(Level.ERROR, events.get(0).getLevel());
        assertNotNull(events.get(0).getThrown());
    }
}
