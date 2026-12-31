import org.flywaydb.gradle.task.FlywayMigrateTask

plugins {
    id("org.springframework.boot")
    id("org.graalvm.buildtools.native")
    // Flyway Gradle 插件：提供 flywayMigrate 任务供 `archforge db init/update` 使用
    //（运行时迁移仍由应用内 FlywayConfig 负责，插件只面向开发期命令行）
    id("org.flywaydb.flyway") version "12.11.0"
}

// Flyway 10+ 把各数据库支持拆成独立 artifact —— Gradle 插件需要在自己的
// classpath 上看到 flyway-database-postgresql，否则 flywayMigrate 报
// "No Flyway database plugin found to handle jdbc:postgresql://...".
buildscript {
    dependencies {
        classpath("org.flywaydb:flyway-database-postgresql:12.11.0")
    }
}

// 构建可执行jar/war包
configurations {
    create("providedRuntime")
    
    // 强制排除log4j-to-slf4j和logback依赖
    all {
        exclude(group = "org.apache.logging.log4j", module = "log4j-to-slf4j")
        exclude(group = "ch.qos.logback", module = "logback-classic")
        exclude(group = "ch.qos.logback", module = "logback-core")
    }
}

tasks.bootJar {
    enabled = true
    // Deployable jars keep a stable unversioned name — Dockerfiles, docker/allinone
    // and cli BuildCommand reference build/libs/archforge-server-admin.jar.
    archiveVersion.set("")
}

tasks.jar {
    enabled = true
    archiveClassifier.set("plain")
    archiveVersion.set("")
}

// Packaged mirror of the meta definition files: the classpath fallback of
// arch-forge.meta.source=shadow|file when no definition dir exists on disk.
tasks.processResources {
    from(rootDir.resolve("project-definition/meta")) {
        into("archforge/meta")
    }
}

// JDK 25: enable preview features (StructuredTaskScope) + suppress Netty native-access warning
tasks.bootRun {
    // Gradle 9 up-to-date checks can skip bootRun; an app must always run.
    outputs.upToDateWhen { false }
    jvmArgs(
        "--enable-preview",
        "--enable-native-access=ALL-UNNAMED",
        "-Dfile.encoding=UTF-8",
        "-Dconsole.encoding=UTF-8",
        "-Dsun.jnu.encoding=UTF-8",
        "-Ddefault.client.encoding=UTF-8"
    )
    systemProperty("file.encoding", "UTF-8")
    systemProperty("sun.jnu.encoding", "UTF-8")
}

// Spring AOT processing also needs --enable-preview
// Use 'prod' profile during AOT to skip Testcontainers (no Docker in CI/native builds)
// AOT is disabled for standard build/test lifecycle; enable explicitly when running nativeCompile.
tasks.named<JavaExec>("processAot") {
    enabled = false
    jvmArgs("--enable-preview", "--enable-native-access=ALL-UNNAMED")
    systemProperty("spring.profiles.active", "prod")
}
tasks.named<JavaExec>("processTestAot") {
    enabled = false
    jvmArgs("--enable-preview", "--enable-native-access=ALL-UNNAMED")
    systemProperty("spring.profiles.active", "test")
}
tasks.named("compileAotJava") { enabled = false }
tasks.named("processAotResources") { enabled = false }
tasks.named("aotClasses") { enabled = false }
tasks.named("compileAotTestJava") { enabled = false }
tasks.named("processAotTestResources") { enabled = false }
tasks.named("aotTestClasses") { enabled = false }
tasks.named("collectReachabilityMetadata") { enabled = false }

// Unit / integration tests default to the test profile (Testcontainers + Flyway)
tasks.withType<Test> {
    useJUnitPlatform()
    systemProperty("spring.profiles.active", "test")
    environment("SPRING_PROFILES_ACTIVE", "test")
}

// DeploymentArtifactsConsistencyTest reads deployment files outside this module. Declare them, otherwise a change
// there is served a cached (green) test result instead of re-running the check.
tasks.named<Test>("test") {
    inputs.files(
        fileTree("${rootDir}/docker") { include("*.yml", "**/Dockerfile") },
        fileTree("${rootDir}/scripts") { include("**/*.sh") },
        fileTree("${rootDir}/archforge-server-web/src/main/resources") { include("application*.yaml") },
        file("${rootDir}/repos.yaml"),
        // AgentAssetsConsistencyTest
        fileTree("${rootDir}/.agents"),
        fileTree("${rootDir}/docs") { include("**/*.md") },
        file("${rootDir}/.github/CODEOWNERS"),
        rootProject.files("AGENTS.md", "CLAUDE.md", "CONTRIBUTING.md", "README.md", "README.zh-CN.md",
            "archforge-cli/README.md"),
        // SpringBootVersionSingleSourceTest
        file("${rootDir}/gradle.properties"),
        fileTree(rootDir) {
            include("*.gradle.kts", "archforge-*/**/*.gradle.kts")
            exclude("**/build/**")
        },
    ).withPropertyName("deploymentArtifacts").withPathSensitivity(PathSensitivity.RELATIVE)
}

// Exports the live springdoc OpenAPI document to build/openapi/live-openapi.json.
val exportOpenApi = tasks.register<Test>("exportOpenApi") {
    description = "Exports server-admin's live OpenAPI document to build/openapi/live-openapi.json."
    group = "contract"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    filter { includeTestsMatching("com.lesofn.archforge.server.admin.contract.OpenApiSnapshotTest") }
    // Declared so a FROM-CACHE hit restores the JSON — without it generateOpenApi
    // reads a file that cache-skipped execution never wrote.
    outputs.file(layout.buildDirectory.file("openapi/live-openapi.json"))
}

// Merges the server-admin + server-web live exports into the committed snapshot spec/openapi.yaml.
// spec/openapi.yaml is GENERATED — do not hand-edit; change backend annotations and re-run this task.
tasks.register<JavaExec>("generateOpenApi") {
    description = "Regenerates spec/openapi.yaml from both servers' live springdoc exports."
    group = "contract"
    dependsOn(exportOpenApi, ":archforge-server-web:exportOpenApi")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.lesofn.archforge.server.admin.contract.OpenApiSpecWriter")
    args(
        layout.buildDirectory.file("openapi/live-openapi.json").get().asFile,
        File(rootDir, "archforge-server-web/build/openapi/live-openapi.json"),
        File(rootDir, "spec/openapi.yaml")
    )
}

// GraalVM Native Image 配置
graalvmNative {
    binaries {
        named("main") {
            mainClass.set("com.lesofn.archforge.server.admin.Application")
            javaLauncher.set(javaToolchains.launcherFor {
                languageVersion.set(JavaLanguageVersion.of(25))
            })
            // JDK 25 preview features (StructuredTaskScope, ScopedValue, etc.)
            buildArgs.add("--enable-preview")
            sharedLibrary.set(false)
            // Cap native-image heap to avoid OOM on constrained hosts (default is 75% of RAM)
            buildArgs.add("-J-Xmx8g")
        }
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-validation")
    // 引入 Spring Boot dependencies BOM
    implementation(platform("org.springframework.boot:spring-boot-dependencies:${property("springBootVersion")}"))
    // 引入项目统一版本管理平台
    implementation(platform(project(":archforge-dependencies")))
    
    api(project(":archforge-common:archforge-common-base"))
    api(project(":archforge-common:archforge-common-jpa"))
    api(project(":archforge-infrastructure"))
    api(project(":archforge-builtin:archforge-admin-user"))
    api(project(":archforge-builtin:archforge-meta-runtime"))
    api(project(":archforge-builtin:archforge-meta-designer"))
    api(project(":archforge-module-cms"))
    // L1 (Caffeine) + L2 (Redis) cache with cross-instance eviction; the cms example reads through it
    implementation(project(":archforge-starters:archforge-cache-starter"))
    api(project(":archforge-module-task"))

    // 排除logback，使用log4j2
    api("org.springframework.boot:spring-boot-starter-web") {
        exclude(group = "org.springframework.boot", module = "spring-boot-starter-logging")
    }
    api("org.springframework.security:spring-security-crypto")
    implementation("com.eatthepath:java-otp")
    
    // 添加log4j2依赖
    api("org.springframework.boot:spring-boot-starter-log4j2") {
        exclude(group = "org.apache.logging.log4j", module = "log4j-to-slf4j")
    }
    
    // Redis
    api("org.springframework.boot:spring-boot-starter-data-redis")
    
    // Flyway 依赖经 common-jpa api() 传递（FlywayConfig 与 db/migration 均已下沉）
    // Oshi (系统监控)
    api("com.github.oshi:oshi-core")

    // Testcontainers 经 common-jpa testFixtures（testsupport.AbstractIntegrationTest）传入，
    // testFixtures 变体不进入生产包，无需在本模块重复声明。

    // AWS S3 SDK
    api("software.amazon.awssdk:s3")

    // db-scheduler (JDBC store, clustered, single 'scheduled_tasks' table)
    api("com.github.kagkarlsson:db-scheduler")
    // db-scheduler's JacksonSerializer needs Jackson 2 (optional there); Redisson 3 used to bring it in
    implementation("com.fasterxml.jackson.core:jackson-databind")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310")
    
    // Spring Boot DevTools - 开发环境自动重启和热部署
    developmentOnly("org.springframework.boot:spring-boot-devtools:${property("springBootVersion")}")
    
    // Lombok注解处理器
    annotationProcessor("org.projectlombok:lombok")
    compileOnly("org.projectlombok:lombok")

    // MapStruct注解处理器
    annotationProcessor("org.mapstruct:mapstruct-processor")
    compileOnly("org.mapstruct:mapstruct:1.6.3")

    // Spring Modulith verification and documentation
    testImplementation("org.springframework.modulith:spring-modulith-test")
    testImplementation("org.springframework.modulith:spring-modulith-docs")

    // ArchUnit architecture tests
    testImplementation("com.tngtech.archunit:archunit")

    // The contract writer emits YAML with Jackson 2; Redisson 3 used to bring it in
    testImplementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml")

    // Cross-module test data builders (G2) + shared integration-test container base
    testImplementation(testFixtures(project(":archforge-common:archforge-common-jpa")))
    testImplementation(testFixtures(project(":archforge-builtin:archforge-admin-user")))
    testImplementation(testFixtures(project(":archforge-module-cms")))
    testImplementation(testFixtures(project(":archforge-builtin:archforge-meta-runtime")))

    // Lombok 注解在测试源码中同样可用（testAnnotationProcessor 已由根工程统一配置）
    testCompileOnly("org.projectlombok:lombok")
}

// jlink: 生成最小化 JRE (Spring Boot Web + Actuator + JPA 所需模块)
val buildMinimalJre = tasks.register<Exec>("buildMinimalJre") {
    group = "build"
    description = "Builds a minimal JRE using jlink for this Spring Boot application"

    val requiredModules = listOf(
        "java.base",
        "java.compiler",
        "java.desktop",
        "java.instrument",
        "java.management",
        "java.prefs",
        "java.rmi",
        "java.scripting",
        "java.security.jgss",
        "java.sql",
        "jdk.jfr",
        "jdk.unsupported",
        "jdk.crypto.ec",
        "jdk.management",
        "jdk.management.agent"
    ).joinToString(",")

    val javaHome = System.getProperty("java.home")
    val jreOutputDir = layout.buildDirectory.dir("minimal-jre").get().asFile

    inputs.property("modules", requiredModules)
    outputs.dir(jreOutputDir)

    doFirst {
        jreOutputDir.deleteRecursively()
    }

    commandLine(
        "$javaHome/bin/jlink",
        "--add-modules", requiredModules,
        "--strip-debug",
        "--no-man-pages",
        "--no-header-files",
        "--compress", "zip-6",
        "--output", jreOutputDir.absolutePath
    )
}


// Flyway Gradle 插件配置（archforge db init/update → :archforge-server-admin:flywayMigrateAll）
//
// 与运行时 FlywayConfig.FlywayModuleOrchestrator 保持同一套命名空间：
//   * flyway{} / flywayMigrate 只管共享存量序列 db/migration/__root（默认历史表 flyway_schema_history）；
//   * 每个 archforge-module-*/…/db/migration/<module>/ 单独一个任务 flywayMigrate<Module>，
//     独立历史表 flyway_schema_history_<module>（模块内版本号自增，cms/V1 与 task/V1 并存）；
//   * flywayMigrateAll 按 __root → 各模块（按名排序）依次执行。
// 以前把三个目录拍平进一个 locations，__root/V1 与 cms/V1 撞版本号，`archforge db migrate` 从未成功过。
flyway {
    driver = "org.postgresql.Driver"
    url = providers.environmentVariable("DB_MASTER_URL")
        .getOrElse("jdbc:postgresql://localhost:5432/archforge")
    user = providers.environmentVariable("DB_USERNAME").getOrElse("archforge")
    password = providers.environmentVariable("DB_PASSWORD").getOrElse("archforge")
    schemas = arrayOf("public")
    defaultSchema = "public"
    locations = arrayOf(
        "filesystem:${rootDir}/archforge-common/archforge-common-jpa/src/main/resources/db/migration/__root"
    )
    baselineOnMigrate = true
    baselineVersion = "0"
    ignoreMigrationPatterns = arrayOf("*:missing")
    outOfOrder = false
    validateOnMigrate = true
}

val moduleMigrationDirs: Map<String, File> = (rootDir.listFiles { f -> f.isDirectory && f.name.startsWith("archforge-module-") }
    ?.sortedBy { it.name } ?: emptyList())
    .flatMap { moduleDir ->
        File(moduleDir, "src/main/resources/db/migration").listFiles { f -> f.isDirectory }?.toList() ?: emptyList()
    }
    .associateBy { it.name }
    .toSortedMap()

val moduleMigrateTasks = moduleMigrationDirs.map { (module, dir) ->
    tasks.register<FlywayMigrateTask>("flywayMigrate" + module.split('-', '_').joinToString("") { it.replaceFirstChar(Char::uppercase) }) {
        // FlywayMigrateTask.group is Flyway's own boolean ("group pending migrations in one transaction") — go through Task
        (this as Task).group = "flyway"
        description = "Apply db/migration/$module with its own history table (mirrors FlywayModuleOrchestrator)"
        locations = arrayOf("filesystem:${dir.absolutePath}")
        table = "flyway_schema_history_" + module.replace('-', '_')
        mustRunAfter(tasks.named("flywayMigrate"))
    }
}

tasks.register("flywayMigrateAll") {
    group = "flyway"
    description = "Apply __root, then every module's migrations (what `archforge db migrate` runs)"
    dependsOn(tasks.named("flywayMigrate"), moduleMigrateTasks)
}
// module tasks run in name order, after __root
moduleMigrateTasks.zipWithNext().forEach { (a, b) -> b.configure { mustRunAfter(a) } }
