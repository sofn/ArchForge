plugins {
    `java-platform`
    `maven-publish`
}

apply(from = rootProject.file("gradle/publish-conventions.gradle.kts"))

group = "com.lesofn.archforge"
version = property("archforgeVersion") as String

// 配置平台，允许定义依赖约束
javaPlatform {
    allowDependencies()
}

dependencies {
    // 定义依赖约束，这些依赖不会被直接引入，但会为使用它们的项目提供版本管理
    constraints {
        // 发布集自身模块（P1-C/T6）：消费方引入 BOM 后无需再写版本号。
        // 版本与发布物同由 archforgeVersion 单源驱动（gradle.properties）。
        val v = property("archforgeVersion") as String
        val g = "com.lesofn.archforge"
        api("$g:archforge-common-base:$v")
        api("$g:archforge-common-jpa:$v")
        api("$g:archforge-common-error:$v")
        api("$g:archforge-infrastructure:$v")
        api("$g:archforge-admin-user:$v")
        api("$g:archforge-meta-runtime:$v")
        api("$g:archforge-redisson-starter:$v")
        api("$g:archforge-cache-starter:$v")
        api("$g:archforge-lock-starter:$v")
        api("$g:archforge-trace-starter:$v")
        api("$g:archforge-request-log-starter:$v")

        // 数据库相关
        api("com.baomidou:dynamic-datasource-spring-boot4-starter:4.6.0")
        api("org.postgresql:postgresql:42.7.14")
        
        // 常用工具类
        api("com.google.guava:guava:33.8.0-jre")
        api("commons-io:commons-io:2.22.0")
        api("org.apache.commons:commons-lang3:3.21.0")
        api("commons-codec:commons-codec:1.22.1")
        api("org.apache.commons:commons-collections4:4.6.0")
        
        // Web相关
        api("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.2.0")


        // Sa-Token
        api("cn.dev33:sa-token-spring-boot3-starter:1.46.0")
        api("cn.dev33:sa-token-redis-jackson:1.46.0")
        // RFC 6238 implementation; no runtime transitive dependencies.
        api("com.eatthepath:java-otp:0.4.0")
        
        // 其他
        api("com.google.code.findbugs:annotations:3.0.1")
        // ip2region: the Maven Central library (org.lionsoul) 3.3.x already
// carries the v4/v6 dual-version API; xdb DATA files track the upstream GitHub tags
// (see archforge-common-base: ip2region-xdb-version injected as a resource).
api("org.lionsoul:ip2region:3.3.8")
        // User-Agent 解析：yauaa（维护中），替代已停更的 eu.bitwalker UserAgentUtils
        api("nl.basjes.parse.useragent:yauaa:8.3.0")
        api("org.jspecify:jspecify:1.0.1")
        
        // Lombok and SLF4J (versions managed by Spring Boot BOM)
        api("org.projectlombok:lombok:1.18.48")
        api("org.slf4j:slf4j-api:2.0.20")
        api("org.slf4j:slf4j-simple:2.0.20")
        
        // 测试相关 (JUnit 6.x for Spring Boot 4)
        api("org.junit.jupiter:junit-jupiter-api:6.1.3")
        api("org.junit.jupiter:junit-jupiter-engine:6.1.3")
        // Testcontainers
        api("org.testcontainers:testcontainers:2.0.5")
        api("org.testcontainers:testcontainers-junit-jupiter:2.0.5")
        api("org.testcontainers:testcontainers-postgresql:2.0.5")
        // Spock 2.5 with Groovy 5
        api("org.spockframework:spock-core:2.5-groovy-5.0")
        api("org.spockframework:spock-spring:2.5-groovy-5.0")
        api("org.apache.groovy:groovy:5.1.3")

        // Kaptcha 验证码
        api("com.github.penggle:kaptcha:2.3.2")

        // MapStruct
        api("org.mapstruct:mapstruct:1.6.3")
        api("org.mapstruct:mapstruct-processor:1.6.3")
        // Hibernate Static Metamodel Generator——与 Spring Boot 4.2 BOM 的 Hibernate 7.4.x 对齐
        api("org.hibernate.orm:hibernate-processor:7.4.15.Final")
        api("org.apache.commons:commons-csv:1.14.1")

        // Micrometer + OpenTelemetry (versions aligned with Spring Boot BOM)
        api("io.micrometer:micrometer-tracing:1.8.0")
        api("io.micrometer:micrometer-tracing-bridge-otel:1.8.0")
        api("io.micrometer:micrometer-registry-prometheus:1.18.0")
        api("io.opentelemetry:opentelemetry-exporter-otlp:1.68.0")

        // Flyway (versions aligned with Spring Boot BOM)
        api("org.flywaydb:flyway-core:12.11.0")
        api("org.flywaydb:flyway-database-postgresql:12.11.0")

        // Oshi (系统监控)
        api("com.github.oshi:oshi-core:7.8.2")

        // AWS S3 SDK (文件存储)
        api("software.amazon.awssdk:s3:2.60.3")

        // FastExcel (Excel I/O — 替代 EasyExcel/POI 的高性能 Excel 读写库)
        api("org.dhatim:fastexcel:0.20.4")
        api("org.dhatim:fastexcel-reader:0.20.4")

        // db-scheduler (调度 — 单表 JDBC 存储，集群安全，支持动态持久化 schedule)
        api("com.github.kagkarlsson:db-scheduler:17.3.0")

        // Spring Modulith
        api("org.springframework.modulith:spring-modulith-api:2.2.0")
        api("org.springframework.modulith:spring-modulith-core:2.2.0")
        api("org.springframework.modulith:spring-modulith-test:2.2.0")
        api("org.springframework.modulith:spring-modulith-docs:2.2.0")

        // Redisson (distributed lock + cache sync)
        api("org.redisson:redisson:4.8.0")

        // ArchUnit (architecture testing)
        api("com.tngtech.archunit:archunit:1.5.1")

        // FreeMarker (template engine for code generation)
        api("org.freemarker:freemarker:2.3.35")

        // CLI
        api("info.picocli:picocli:4.7.7")
        api("info.picocli:picocli-codegen:4.7.7")
    }
}

publishing {
    publications {
        create<MavenPublication>("bom") {
            from(components["javaPlatform"])
            artifactId = "archforge-dependencies"
        }
    }
}
