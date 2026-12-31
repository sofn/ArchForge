package com.lesofn.archforge.starter.requestlog;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.Ordered;

/**
 * 请求日志配置：打印所有请求参数与返回结果。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "arch-forge.request-log")
public class RequestLogProperties {

    /** 是否启用请求日志过滤器。 */
    private boolean enabled = true;

    /** 是否记录请求体（默认安全关闭；dev 环境可显式开启，仅 JSON/text 等可文本化内容）。 */
    private boolean includeRequestPayload = false;

    /** 是否记录响应体（默认安全关闭；dev 环境可显式开启，仅 content-type 含 application/json 时写入日志）。 */
    private boolean includeResponsePayload = false;

    /** Sensitive APIs retain request metadata but never log parameters or bodies, even with payload capture enabled. */
    private List<String> omitPayloadPaths = List.of();

    /** 单条日志最大长度；超过则降级为摘要行（不打印参数与响应体）。 */
    private int maxPayloadLength = 2048;

    /** 请求/响应体内存镜像捕获上限（字节），防止大请求或大文件下载耗尽堆内存。 */
    private int maxCaptureBytes = 64 * 1024;

    /**
     * 需要脱敏的字段名片段：字段名（忽略大小写、下划线与连字符）包含任一片段即命中，值替换为 ***。
     * 片段匹配（而非整词）是刻意的：例如登录响应里的 accessToken、refreshToken 靠片段 token 覆盖。
     */
    private List<String> maskFields = new ArrayList<>(List.of(
            "password", "passwd", "pwd", "secret", "token", "authorization", "apikey", "privatekey", "credential",
            "captcha", "verification", "smscode", "idcard", "bankcard", "mobile", "phone",
            "cookie", "session", "jwt", "bearer", "otp", "totp", "cvv", "salt"));

    /** 不参与日志记录的路径前缀/后缀匹配（静态资源、文档、二进制下载）。 */
    private List<String> excludePatterns = new ArrayList<>(List.of(
            "/webjars", "/static", "/js", "/css", "/libs", "/WEB-INF",
            "/swagger-", "/v3/api-docs", "/file/download/", "/user/export",
            ".html", ".js", ".css", ".png", ".jpg", ".jpeg", ".gif", ".ico", ".svg", ".woff", ".woff2"));

    /** 过滤器顺序，默认排在上下文/请求体缓存过滤器之后。 */
    private int order = Ordered.HIGHEST_PRECEDENCE + 10;
}
