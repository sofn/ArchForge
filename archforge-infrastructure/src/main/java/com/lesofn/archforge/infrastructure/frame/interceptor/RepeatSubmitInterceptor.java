package com.lesofn.archforge.infrastructure.frame.interceptor;

import com.google.common.hash.Hashing;
import com.lesofn.archforge.common.error.SystemErrorCode;
import com.lesofn.archforge.common.utils.i18n.MessageUtils;
import com.lesofn.archforge.common.utils.jackson.JsonUtil;
import com.lesofn.archforge.infrastructure.annotation.RepeatSubmit;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.infrastructure.db.redis.RedisUtil;
import com.lesofn.archforge.infrastructure.frame.context.ScopedValueContext;
import com.lesofn.archforge.infrastructure.frame.filter.RepeatableRequestWrapper;
import com.lesofn.archforge.infrastructure.frame.response.model.ResponseResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.WebUtils;

@Slf4j
@Component
@RequiredArgsConstructor
public class RepeatSubmitInterceptor implements HandlerInterceptor {

    private static final String REPEAT_SUBMIT_KEY = "repeat:submit:";

    private final RedisUtil redisUtil;
    private final ArchForgeProperties archForgeConfig;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (handler instanceof HandlerMethod handlerMethod) {
            RepeatSubmit annotation = handlerMethod.getMethodAnnotation(RepeatSubmit.class);
            if (annotation != null && isRepeatSubmit(request, annotation)) {
                String message = MessageUtils.messageOrDefault(annotation.message(), annotation.message());
                renderJson(response, ResponseResult.error(SystemErrorCode.E_DUPLICATE_REQUEST.getCode(), Objects
                        .requireNonNullElse(message, annotation.message())));
                return false;
            }
        }
        return true;
    }

    private boolean isRepeatSubmit(HttpServletRequest request, RepeatSubmit annotation) throws IOException {
        // 缓存 body 的那层不一定在最外面（请求日志过滤器又包了一层）：顺着包装链找，与签名校验同一做法
        RepeatableRequestWrapper repeatable = WebUtils.getNativeRequest(request, RepeatableRequestWrapper.class);
        String nowParams = repeatable != null
                ? new String(repeatable.getInputStream().readAllBytes(), StandardCharsets.UTF_8)
                : JsonUtil.to(request.getParameterMap());

        String url = request.getRequestURI();
        String identity = resolveCallerIdentity(request);
        String paramsHash = Hashing.sha256().hashString(nowParams, StandardCharsets.UTF_8).toString();
        String cacheRepeatKey = REPEAT_SUBMIT_KEY + url + ":" + identity + ":" + paramsHash;

        // 单条原子 SET NX PX：并发到达的相同请求只有一个能占位成功，消除 get-then-set 竞态
        boolean acquired = redisUtil.setIfAbsent(cacheRepeatKey, "1", annotation.interval(), TimeUnit.MILLISECONDS);
        return !acquired;
    }

    private String resolveCallerIdentity(HttpServletRequest request) {
        String tokenHeader = StringUtils.trimToEmpty(request.getHeader(archForgeConfig.getToken().getHeader()));
        if (!tokenHeader.isEmpty()) {
            return "token:" + Hashing.sha256().hashString(tokenHeader, StandardCharsets.UTF_8);
        }
        String clientIp = ScopedValueContext.getClientIp();
        if (clientIp.isEmpty()) {
            clientIp = StringUtils.trimToEmpty(request.getRemoteAddr());
        }
        return "ip:" + (clientIp.isEmpty() ? "anonymous" : clientIp);
    }

    private void renderJson(HttpServletResponse response, ResponseResult<?> result) throws IOException {
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(JsonUtil.to(result));
    }
}
