package com.lesofn.archforge.infrastructure.config;

import java.util.List;
import org.jspecify.annotations.Nullable;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 项目配置
 *
 * @author sofn
 */
@Setter
@Getter
@Component
@ConfigurationProperties(prefix = "arch-forge")
@SuppressWarnings("NullAway.Init")
public class ArchForgeProperties {

    /** 项目名称 */
    private String name;

    /** 版本 */
    private String version;

    /** 版权年份 */
    private String copyrightYear;

    /** 验证码类型 */
    private CaptchaType captchaType;

    /** RSA私钥，用户前后端交互加解密隐私信息 */
    private @Nullable String rsaPrivateKey;

    /** 上传路径 */
    private String fileBaseDir;

    /** Token配置 */
    private Token token = new Token();

    /** 验证码配置 */
    private Captcha captcha = new Captcha();

    /** 邮箱验证码配置 */
    private VerificationCode verificationCode = new VerificationCode();

    /** 邮件发送配置 */
    private Mail mail = new Mail();

    /** 注册功能配置 */
    private Register register = new Register();

    /** 嵌入式配置 */
    private Embedded embedded = new Embedded();

    /** 数据脱敏配置 */
    private Sensitive sensitive = new Sensitive();

    /** 文件存储配置 */
    private FileStorage fileStorage = new FileStorage();

    /** Flyway数据库迁移配置 */
    private Flyway flyway = new Flyway();

    /** 服务器监控配置 */
    private Monitor monitor = new Monitor();

    /** 登录安全配置 */
    private Login login = new Login();

    private Totp totp = new Totp();

    /** CORS 跨域配置 */
    private Cors cors = new Cors();

    /** 安全配置 */
    private Security security = new Security();

    private Scheduler scheduler = new Scheduler();

    /** Admin ChatAI LLM (OpenAI / Anthropic compatible) */
    private Llm llm = new Llm();

    /** 代码生成工作区配置 */
    private CodeGen codeGen = new CodeGen();

    /** 元表格模块配置 */
    private MetaTable metaTable = new MetaTable();

    @Setter
    @Getter
    public static class Token {
        /** 令牌自定义标识 */
        private String header = "Authorization";

        /** 令牌有效期（默认30分钟） */
        private int expireTime = 30;

        /** 自动刷新时间（分钟） */
        private int autoRefreshTime = 20;

        /** Lifetime of a C-end refresh token in seconds; it has to outlive the access token to be of any use. */
        private long refreshTimeout = 30L * 24 * 60 * 60;
    }

    @Setter
    @Getter
    public static class Captcha {
        /** 是否开启验证码 */
        private boolean enabled = true;
    }

    @Setter
    @Getter
    public static class VerificationCode {
        /** 验证码有效期（秒，默认 5 分钟） */
        private int expireSeconds = 300;

        /** 同一邮箱两次发送间隔（秒，默认 60 秒） */
        private int resendSeconds = 60;

        /** 同一邮箱每天最多发送次数，0 表示不限制 */
        private int dailyMaxPerEmail = 20;
    }

    @Setter
    @Getter
    public static class Mail {
        /** 是否启用真实邮件发送（false 时使用日志/console 输出，便于开发调试） */
        private boolean enabled = false;

        /** 发件人地址 */
        private String from = "no-reply@archforge.com";

        /** 验证码邮件主题 */
        private String verificationSubject = "您的验证码";
    }

    @Setter
    @Getter
    public static class Scheduler {
        /** Number of days to retain both successful and failed execution logs. Must be positive. */
        private int logRetentionDays = 30;
    }

    @Setter
    @Getter
    public static class Register {
        /** 是否开启注册功能 */
        private boolean enabled = false;
    }

    @Setter
    @Getter
    public static class Embedded {
        /** 是否启用嵌入式 Redis */
        private boolean redis = false;

        /** 是否启用嵌入式 PostgreSQL */
        private boolean postgresql = false;

        /** 是否启用数据库初始化 */
        private boolean dbInit = false;

        /** 是否启用嵌入式 S3 (RustFS) */
        private boolean s3 = false;
    }

    @Setter
    @Getter
    public static class Sensitive {
        /** 是否启用数据脱敏 */
        private boolean enabled = true;
    }

    @Setter
    @Getter
    public static class FileStorage {
        /** 存储类型: local 或 s3 */
        private String type = "local";

        /** 本地存储基础目录 */
        private String localDir = "uploads";

        /** 最大文件大小 (字节，默认 10MB) */
        private long maxFileSize = 10L * 1024 * 1024;

        /** 允许的文件扩展名白名单（不带点号） */
        private List<String> allowedExtensions = List.of(
                "jpg", "jpeg", "png", "gif", "webp", "bmp", "pdf", "doc", "docx",
                "xls", "xlsx", "ppt", "pptx", "txt", "csv", "zip", "rar", "7z", "mp3",
                "mp4", "avi", "mov", "json", "xml");

        /** 禁用的 MIME 类型黑名单 */
        private List<String> blockedMimeTypes = List.of(
                "application/x-msdownload",
                "application/x-sh",
                "application/x-executable",
                "application/x-ms-installer",
                "application/x-bat",
                "application/javascript");

        /** S3 配置 */
        private S3Config s3 = new S3Config();
    }

    @Setter
    @Getter
    public static class S3Config {
        /** S3 endpoint */
        private String endpoint = "http://localhost:9000";

        /** S3 access key */
        private String accessKey = "minioadmin";

        /** S3 secret key */
        private String secretKey = "minioadmin";

        /** S3 bucket name */
        private String bucket = "archforge";

        /** S3 region */
        private String region = "us-east-1";
    }

    @Setter
    @Getter
    public static class Flyway {
        /** 是否启用Flyway数据库迁移 */
        private boolean enabled = false;
    }

    @Setter
    @Getter
    public static class Monitor {
        /** 是否启用服务器监控 */
        private boolean enabled = true;
    }

    @Setter
    @Getter
    public static class Login {
        /** Zero disables expiry. Timestamps are stored and evaluated in UTC. */
        private int passwordExpiryDays = 0;
        /** 登录失败最大尝试次数（达到后锁定账户） */
        private int maxAttempts = 5;

        /** 账户锁定时长（秒，默认 10 分钟） */
        private int lockoutSeconds = 600;
    }

    @Setter
    @Getter
    public static class Totp {
        private boolean enabled = false;
        private @Nullable String masterKey;
        private String issuer = "ArchForge";
    }

    @Setter
    @Getter
    public static class Cors {
        /** 允许的来源列表（生产环境必须配置具体域名，未配置时 dev 允许所有来源） */
        private List<String> allowedOrigins = List.of();

        /** 允许的 HTTP 方法 */
        private List<String> allowedMethods = List.of("GET", "POST", "PUT", "DELETE", "OPTIONS");

        /** 允许的请求头 */
        private List<String> allowedHeaders = List.of("*");

        /** 暴露给浏览器的响应头 */
        private List<String> exposedHeaders = List.of("Authorization");

        /** 是否允许携带凭证（生产环境必须配合 allowedOrigins 具体域名） */
        private boolean allowCredentials = true;

        /** 预检请求缓存时长（秒） */
        private long maxAge = 3600L;
    }

    @Setter
    @Getter
    public static class Security {
        /** 可信反向代理 IP 列表，用于安全地解析 X-Forwarded-For 获取客户端真实 IP */
        private List<String> trustedProxies = List.of();

        /** Largest JSON request body that is buffered (it is read whole, before authentication); larger → 413. */
        private long maxJsonBodyBytes = 2L * 1024 * 1024;
    }

    @Setter
    @Getter
    public static class Llm {
        /** openai | anthropic */
        private String provider = "openai";

        /** API base, e.g. https://api.openai.com/v1 or https://api.anthropic.com */
        private String baseUrl = "https://api.openai.com/v1";

        /** User-supplied key; never ship a default secret */
        private String apiKey = "";

        private String model = "gpt-4o-mini";

        /** Optional Anthropic version header */
        private String anthropicVersion = "2023-06-01";
    }

    @Setter
    @Getter
    public static class CodeGen {
        /** 代码生成工作区根目录，所有生成输出必须位于该目录内 */
        private String workspaceRoot = System.getProperty("user.home") + "/.archforge/codegen";

        /** 生成模块目录名前缀（如 archforge → archforge-module-订单code；用户仓可换成自有前缀） */
        private String modulePrefix = "archforge";
    }

    @Setter
    @Getter
    public static class MetaTable {
        /** 数据列表单页大小硬上限（超过将被截断） */
        private int maxPageSize = 200;
    }
}
