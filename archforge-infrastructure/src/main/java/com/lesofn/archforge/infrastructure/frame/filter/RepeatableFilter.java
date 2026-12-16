package com.lesofn.archforge.infrastructure.frame.filter;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;

public class RepeatableFilter implements Filter {

    private final long maxBodyBytes;

    public RepeatableFilter(long maxBodyBytes) {
        this.maxBodyBytes = maxBodyBytes;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        ServletRequest requestWrapper = null;
        if (request instanceof HttpServletRequest httpRequest && StringUtils.startsWithIgnoreCase(httpRequest.getContentType(),
                MediaType.APPLICATION_JSON_VALUE)) {
            // the body is kept in memory, and this runs before authentication: refuse an oversized one, never read it
            byte[] body = httpRequest.getContentLengthLong() > maxBodyBytes ? null
                    : httpRequest.getInputStream().readNBytes((int) Math.min(maxBodyBytes + 1, Integer.MAX_VALUE));
            if (body == null || body.length > maxBodyBytes) {
                ((HttpServletResponse) response).sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                return;
            }
            requestWrapper = new RepeatableRequestWrapper(httpRequest, body);
        }
        if (requestWrapper == null) {
            chain.doFilter(request, response);
        } else {
            chain.doFilter(requestWrapper, response);
        }
    }
}
