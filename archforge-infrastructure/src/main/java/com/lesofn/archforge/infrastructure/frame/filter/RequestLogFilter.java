package com.lesofn.archforge.infrastructure.frame.filter;

import com.lesofn.archforge.common.error.exception.IErrorCodeException;
import com.lesofn.archforge.common.utils.GlobalConstants;
import com.lesofn.archforge.common.utils.ip.IpUtil;
import com.lesofn.archforge.infrastructure.frame.context.RequestContext;
import com.lesofn.archforge.infrastructure.frame.context.RequestIDGenerator;
import com.lesofn.archforge.infrastructure.frame.context.ScopedValueContext;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;

@Slf4j
public class RequestLogFilter implements Filter {

    static final String REQUEST_ID_ATTRIBUTE = RequestLogFilter.class.getName() + ".REQUEST_ID";
    private static final Set<String> STANDARD_HTTP_METHODS = Set.of(
            "GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS", "TRACE", "CONNECT");

    public RequestLogFilter(ObservationRegistry observationRegistry, @Nullable Tracer tracer) {
        this(observationRegistry, tracer, List.of());
    }

    public RequestLogFilter(ObservationRegistry observationRegistry, @Nullable Tracer tracer,
            List<String> trustedProxies) {
        this.observationRegistry = observationRegistry;
        this.tracer = tracer;
        this.trustedProxies = List.copyOf(trustedProxies);
    }

    private static final RequestIDGenerator REQUEST_ID_GENERATOR = RequestIDGenerator.getInstance();
    private final ObservationRegistry observationRegistry;
    private final @Nullable Tracer tracer;
    /** {@code arch-forge.security.trusted-proxies}: only these peers may set the client IP via X-Forwarded-For. */
    private final List<String> trustedProxies;

    @Override
    public void doFilter(
            ServletRequest servletRequest, ServletResponse servletResponse, FilterChain filterChain)
            throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) servletRequest;
        HttpServletResponse response = (HttpServletResponse) servletResponse;
        String path = request.getRequestURI();

        // Reuse existing requestId across /error dispatches instead of minting a second ID.
        String requestId = resolveRequestId(request);
        RequestContext context = new RequestContext(requestId);
        context.setOriginRequest(request);
        // the one place the client IP is resolved — audit logs, login info and the request log all read it
        context.setIp(IpUtil.getClientIp(request, trustedProxies));
        MDC.put("requestId", context.getRequestId());

        // ScopedValue: entire filter chain runs within context scope, auto-cleanup on exit
        try {
            ScopedValueContext.runInScope(
                    context, () -> doFilterInScope(request, response, filterChain, path));
        } catch (IOException | ServletException e) {
            throw e;
        } catch (Exception e) {
            throw new ServletException(e);
        } finally {
            MDC.remove("requestId");
            MDC.remove("traceId");
            MDC.remove("spanId");
        }
    }

    private static String resolveRequestId(HttpServletRequest request) {
        if (request.getDispatcherType() == DispatcherType.ERROR) {
            Object existing = request.getAttribute(REQUEST_ID_ATTRIBUTE);
            if (existing instanceof String id && !id.isBlank()) {
                return id;
            }
        }
        String fresh = REQUEST_ID_GENERATOR.nextId();
        request.setAttribute(REQUEST_ID_ATTRIBUTE, fresh);
        return fresh;
    }

    private void doFilterInScope(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain,
            String path)
            throws IOException, ServletException {
        if (isStaticOrSwagger(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        // 不能叫 http.server.requests：那是 Spring Boot 自己的 HTTP 指标名，重名会让每个请求在 sum()/告警比值里算两遍。
        // 原始路径（含 id）只作 trace 属性（高基数），绝不能成为指标标签；http.method 同样限定标准集合防基数爆炸。
        Observation observation = Observation.start("archforge.request", observationRegistry);
        // scope 打开后本请求的 span 才是 current：下游日志/子 span 才能关联到它
        try (Observation.Scope ignored = observation.openScope()) {
            observation.lowCardinalityKeyValue("http.method", normalizeHttpMethod(request.getMethod()));
            observation.highCardinalityKeyValue("http.path", path);
            bindTraceIds();
            filterChain.doFilter(request, response);
        } catch (Exception e) {
            observation.error(e);
            // 此处拦截也必须抛出，否则不执行ErrorHandlerResource
            if (e instanceof IErrorCodeException errorCodeEx) {
                log.error(
                        "EngineException error: {} {}",
                        e.getMessage(), errorCodeEx.getErrorInfo().getMsg());
            } else if (e.getCause() instanceof IErrorCodeException causeErrorCodeEx) {
                log.error(
                        "EngineException error: {} {}",
                        e.getCause().getMessage(), causeErrorCodeEx.getErrorInfo().getMsg());
            } else {
                log.error("filterChain.doFilter error", e);
            }
            throw e;
        } finally {
            observation.lowCardinalityKeyValue(
                    "http.status", String.valueOf(response.getStatus()));
            observation.stop();
        }
    }

    /** 把当前 span 的 traceId/spanId 放进 MDC，log4j2 pattern 里的 %X{traceId} 才有值。 */
    private void bindTraceIds() {
        Span span = tracer == null ? null : tracer.currentSpan();
        if (span != null) {
            MDC.put("traceId", span.context().traceId());
            MDC.put("spanId", span.context().spanId());
        }
    }

    static String normalizeHttpMethod(@Nullable String method) {
        if (method == null) {
            return "UNKNOWN";
        }
        String upper = method.toUpperCase(Locale.ROOT);
        return STANDARD_HTTP_METHODS.contains(upper) ? upper : "UNKNOWN";
    }

    static boolean isStaticOrSwagger(String path) {
        if (Strings.CS.startsWithAny(path, "/webjars", "/static", "/js", "/css", "/libs", "/WEB-INF") || Strings.CS
                .startsWithAny(path, "/swagger-", "/v3/api-docs")) {
            return true;
        }
        String lower = path.toLowerCase(Locale.ROOT);
        for (String ext : GlobalConstants.STATIC_RESOURCE_EXTENSIONS) {
            if (lower.endsWith("." + ext)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
    }

    @Override
    public void destroy() {
    }
}
