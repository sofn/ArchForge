package com.lesofn.archforge.infrastructure.frame.filter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import jakarta.servlet.http.HttpServletRequest;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The filter buffers the whole JSON body before anyone is authenticated, so the size has to be bounded. */
class RepeatableFilterTest {

    private static final int LIMIT = 1024;
    private final RepeatableFilter filter = new RepeatableFilter(LIMIT);

    @Test
    void aBodyOverTheLimitIsRefusedWithoutReachingTheApplication() throws Exception {
        assertRefused(json(new byte[LIMIT + 1], false));
    }

    @Test
    void aBodyOfUnknownLengthOverTheLimitIsRefusedToo() throws Exception {
        assertRefused(json(new byte[LIMIT + 1], true));
    }

    @Test
    void aBodyAtTheLimitPassesAndCanBeReadTwice() throws Exception {
        byte[] body = new byte[LIMIT];
        body[0] = '{';
        MockHttpServletResponse response = new MockHttpServletResponse();
        byte[][] seen = new byte[2][];

        filter.doFilter(json(body, false), response, (req, res) -> {
            seen[0] = req.getInputStream().readAllBytes();
            seen[1] = ((HttpServletRequest) req).getInputStream().readAllBytes();
        });

        assertEquals(200, response.getStatus());
        assertArrayEquals(body, seen[0]);
        assertArrayEquals(body, seen[1]);
    }

    private void assertRefused(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean reached = new AtomicBoolean();

        filter.doFilter(request, response, (req, res) -> reached.set(true));

        assertEquals(413, response.getStatus());
        assertFalse(reached.get(), "the oversized request reached the application");
    }

    private static MockHttpServletRequest json(byte[] body, boolean unknownLength) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/web/login") {
            @Override
            public long getContentLengthLong() { return unknownLength ? -1 : super.getContentLengthLong(); }
        };
        request.setContentType("application/json");
        request.setContent(body);
        return request;
    }
}
