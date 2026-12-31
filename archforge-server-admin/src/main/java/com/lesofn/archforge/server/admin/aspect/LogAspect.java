package com.lesofn.archforge.server.admin.aspect;

import com.lesofn.archforge.common.utils.UserAgentUtil;
import com.lesofn.archforge.common.utils.ip.IpRegionUtil;
import com.lesofn.archforge.infrastructure.annotation.Log;
import com.lesofn.archforge.infrastructure.auth.LoginContext;
import com.lesofn.archforge.infrastructure.frame.context.ScopedValueContext;
import com.lesofn.archforge.server.admin.event.LogEvent;
import com.lesofn.archforge.server.admin.dto.request.MetaTableCreateRequest;
import com.lesofn.archforge.server.admin.dto.request.MetaTableImportRequest;
import com.lesofn.archforge.user.api.domain.SysOperLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 操作日志切面。
 *
 * <p>
 * 拦截 {@link Log} 注解的方法，方法执行完成后写入 sys_oper_log。
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class LogAspect {

    private final ApplicationEventPublisher eventPublisher;

    @Around("@annotation(logAnnotation)")
    public Object around(ProceedingJoinPoint point, Log logAnnotation) throws Throwable {
        MethodSignature signature = (MethodSignature) point.getSignature();

        HttpServletRequest request = ScopedValueContext.getServletRequest();
        String userAgentHeader = request == null ? "" : request.getHeader("User-Agent");
        UserAgentUtil.AgentInfo userAgent = UserAgentUtil.parse(userAgentHeader);
        String ip = ScopedValueContext.getClientIp();

        SysOperLog operLog = new SysOperLog();
        operLog.setUsername(getCurrentUsername());
        operLog.setModule(resolveModule(logAnnotation, signature));
        operLog.setSummary(resolveSummary(logAnnotation, signature, point.getArgs()));
        operLog.setIp(ip);
        operLog.setAddress(IpRegionUtil.getBriefLocationByIp(ip));
        operLog.setSystemName(userAgent.operatingSystem());
        operLog.setBrowser(userAgent.browser());
        operLog.setOperatingTime(LocalDateTime.now(ZoneId.systemDefault()));

        Integer status = 1;
        try {
            return point.proceed();
        } catch (Throwable e) {
            status = 0;
            throw e;
        } finally {
            operLog.setStatus(status);
            try {
                eventPublisher.publishEvent(new LogEvent(operLog));
            } catch (Exception ex) {
                log.warn("Failed to publish operation log event", ex);
            }
        }
    }

    private String getCurrentUsername() { return LoginContext.findAdminUser().map(user -> user.getUsername()).orElse(""); }

    private String resolveModule(Log annotation, MethodSignature signature) {
        if (annotation != null && !annotation.module().isBlank()) {
            return annotation.module();
        }
        Class<?> declaringType = signature.getDeclaringType();
        Tag tag = declaringType.getAnnotation(Tag.class);
        if (tag != null) {
            return tag.name();
        }
        return "";
    }

    static String resolveSummary(Log annotation, MethodSignature signature, Object[] args) {
        String summary;
        if (annotation != null && !annotation.summary().isBlank()) {
            summary = annotation.summary();
        } else {
            Operation operation = signature.getMethod().getAnnotation(Operation.class);
            summary = operation != null ? operation.summary() : "";
        }
        if (annotation != null && annotation.includeTarget() && args != null) {
            java.util.List<String> targets = new java.util.ArrayList<>();
            for (Object arg : args) {
                String target = switch (arg) {
                    case String text -> text;
                    case Long number -> number.toString();
                    case Integer number -> number.toString();
                    case MetaTableCreateRequest request -> request.getTableCode();
                    case MetaTableImportRequest request -> request.getTableName();
                    case null, default -> null;
                };
                if (target != null && !target.isBlank()) {
                    targets.add(target);
                    if (targets.size() >= 4) {
                        break;
                    }
                }
            }
            if (!targets.isEmpty()) {
                summary = summary + " [" + String.join(", ", targets) + "]";
            }
        }
        // sys_oper_log.summary is VARCHAR(256)
        return summary.length() > 250 ? summary.substring(0, 250) : summary;
    }
}
