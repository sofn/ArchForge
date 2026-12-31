plugins {
    // GraalVM native 插件提升到根 scope（apply false）：server-admin 与 server-web 共用同一
    // 插件 classloader，否则两侧插件 classpath 不同时 GraalVMReachabilityMetadataService 报
    // "loaded with different classloader"（Gradle 官方建议的修法）。
    id("org.graalvm.buildtools.native") apply false
    id("org.sonarqube") version "7.6.0.18749"
    id("com.diffplug.spotless") version "8.12.0" apply false
    id("net.ltgt.errorprone") version "5.2.0" apply false
    id("com.github.spotbugs") version "6.5.15" apply false
    id("org.owasp.dependencycheck") version "13.0.0" apply false
    id("de.thetaphi.forbiddenapis") version "3.11" apply false
    jacoco
    idea
}

// ---- Static analysis toolchain ----
// Error Prone: bug detection inside javac — runs on EVERY compile automatically.
val errorproneToolVersion = "2.53.0"

// Checkstyle: semantic style gate — runs before `test` and as part of `check`/`build`
// (division of labor: formatting stays with Spotless, see config/checkstyle/checkstyle.xml)
val checkstyleToolVersion = "14.5.0"
// SpotBugs: bytecode-level bug patterns; engine 4.10.x (Java 25 classes)
val spotbugsToolVersion = "4.10.5"

// JaCoCo 0.8.15+: 官方支持 Java 25/26 class 文件
val jacocoToolVersion = "0.8.16"

group = "com.lesofn.archforge"
version = property("archforgeVersion") as String

allprojects {
    repositories {
        // 阿里云镜像（首选）
        maven { url = uri("https://maven.aliyun.com/repository/public/") }
        maven { url = uri("https://maven.aliyun.com/repository/spring/") } // Spring 生态专用
        maven { url = uri("https://maven.aliyun.com/repository/google/") } // Google 依赖专用

        // 腾讯云镜像（备选）
        maven { url = uri("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/") }
 
        // 华为云镜像（备选）
        maven { url = uri("https://repo.huaweicloud.com/repository/maven/") }
 
        // 原始仓库（如果镜像源找不到依赖，回退到中央仓库）
        mavenCentral()
        google()
    }
}

sonarqube {
    properties {
        property("sonar.projectKey", "ArchForge")
        // SonarCloud requires the org key; harmless for self-hosted SonarQube.
        property("sonar.organization", "lesofn")
        property(
            "sonar.coverage.jacoco.xmlReportPaths",
            layout.buildDirectory.file("reports/jacoco/jacocoAggregateReport.xml").get().asFile.absolutePath
        )
    }
}

// P1-C release set (T6): modules published as Maven artifacts.
// archforge-dependencies (BOM) carries its own javaPlatform publication.
// designer / cli / server-* / module-* stay repo-local and are never published.
val releaseModules =
        setOf(
                "archforge-common-base",
                "archforge-common-jpa",
                "archforge-common-error",
                "archforge-infrastructure",
                "archforge-admin-user",
                "archforge-meta-runtime",
                "archforge-redisson-starter",
                "archforge-cache-starter",
                "archforge-lock-starter",
                "archforge-trace-starter",
                "archforge-request-log-starter",
        )

subprojects {
    // Subprojects do not inherit root group/version — set them explicitly so
    // Maven publications resolve as com.lesofn.archforge:<module>:<archforgeVersion>.
    group = "com.lesofn.archforge"
    version = property("archforgeVersion") as String

    // 为除了 archforge-dependencies 之外的所有子项目应用插件
    if (name != "archforge-dependencies") {
        apply(plugin = "java-library")
        apply(plugin = "groovy")
        apply(plugin = "com.diffplug.spotless")
        apply(plugin = "jacoco")
        apply(plugin = "idea")
        apply(plugin = "checkstyle")
        apply(plugin = "net.ltgt.errorprone")
        apply(plugin = "com.github.spotbugs")
        apply(plugin = "de.thetaphi.forbiddenapis")
        apply(plugin = "org.owasp.dependencycheck")

        if (name in releaseModules) {
            apply(from = rootProject.file("gradle/publish-conventions.gradle.kts"))
        }

        configure<JacocoPluginExtension> {
            toolVersion = jacocoToolVersion
        }

        tasks.withType<JacocoReport> {
            dependsOn(tasks.named("test"))
            reports {
                xml.required.set(true)
                html.required.set(true)
                csv.required.set(false)
            }
        }

        // ---- JaCoCo coverage floor (ratchet) ----
        // Floors measured from the 2026-09-13 baseline run (aggregate 61.8%),
        // each set ~2-3pp below the measured value. A floor may only move UP —
        // lowering one is a gate-weakening change (see AGENTS.md anti-bypass).
        // New modules: add an entry here; unmapped modules have no floor yet.
        val coverageFloors = mapOf(
            "archforge-cli" to "0.14",
            "archforge-common-base" to "0.45",
            "archforge-common-error" to "0.42",
            "archforge-common-jpa" to "0.49",
            "archforge-admin-user" to "0.28", // 2026-10-08: 30.7% measured
            "archforge-module-cms" to "0.28",
            "archforge-meta-runtime" to "0.5",
            "archforge-meta-designer" to "0.5",
            "archforge-infrastructure" to "0.20",
            "archforge-server-admin" to "0.51",
            "archforge-server-web" to "0.61",
            "archforge-cache-starter" to "0.49",
            "archforge-lock-starter" to "0.32",
            "archforge-redisson-starter" to "0.85",
            "archforge-request-log-starter" to "0.54",
            "archforge-trace-starter" to "0.92",
            "archforge-module-task" to "0.75", // 2026-10-08: 78.7% measured
        )
        coverageFloors[name]?.let { floor ->
            tasks.named<org.gradle.testing.jacoco.tasks.JacocoCoverageVerification>(
                "jacocoTestCoverageVerification",
            ) {
                dependsOn(tasks.named("test"))
                // Floors were measured with the full suite; a filtered run cannot be held to them (ADR-0014).
                val filteredRun = listOf("excludeTags", "tags").any {
                    !(rootProject.findProperty(it) as String?).isNullOrBlank()
                }
                onlyIf("coverage floors need the full test suite") { !filteredRun }
                violationRules {
                    rule {
                        limit {
                            counter = "LINE"
                            minimum = floor.toBigDecimal()
                        }
                    }
                }
            }
            tasks.named("check") { dependsOn("jacocoTestCoverageVerification") }
        }

        // 让 IDEA 自动识别 annotation processor 生成的源码目录 (Hibernate Metamodel 等)
        configure<org.gradle.plugins.ide.idea.model.IdeaModel> {
            module {
                generatedSourceDirs.add(file("build/generated/sources/annotationProcessor/java/main"))
            }
        }

        // Spotless 代码格式化 - Eclipse JDT Formatter
        configure<com.diffplug.gradle.spotless.SpotlessExtension> {
            lineEndings = com.diffplug.spotless.LineEnding.UNIX
            java {
                target("src/*/java/**/*.java")
                eclipse().configFile(rootProject.file("config/spotless/eclipse-format.xml"))
                trimTrailingWhitespace()
                endWithNewline()
            }
        }

        // ---- Checkstyle（语义风格门禁）----
        // 规则与 Spotless 分工：格式归 Spotless，Checkstyle 管 import/命名/控制流等语义规则。
        // 违规阻断 test/check/build（见下方 tasks.test 的 dependsOn 挂接）。
        configure<CheckstyleExtension> {
            toolVersion = checkstyleToolVersion
            // configDirectory sets config_loc (Gradle 9 rejects a manual configProperties entry)
            configDirectory = rootProject.file("config/checkstyle")
            configFile = rootProject.file("config/checkstyle/checkstyle.xml")
            isShowViolations = true
        }

        // ---- Error Prone（编译期 bug 检测，随 javac 自动执行）----
        dependencies {
            "errorprone"("com.google.errorprone:error_prone_core:$errorproneToolVersion")
            // NullAway: null-safety analysis on top of Error Prone (jspecify @NullMarked base)
            "errorprone"("com.uber.nullaway:nullaway:0.14.4")
        }
        // 5.x DSL: the options extension lives on CompileOptions (options.errorprone { … })
        tasks.withType<JavaCompile>().configureEach {
            // 警告零基线已达成（2026-09）：-Werror 把所有 javac 诊断 + Error Prone
            // WARN 级检查（MissingSummary、EmptyBlockTag、UnrecognisedJavadocTag 等
            // 上游默认 WARN 的检查）一并提升为编译错误 —— 任何警告回归直接 fail。
            options.compilerArgs.add("-Werror")
            (options as org.gradle.api.plugins.ExtensionAware).extensions
                .configure<net.ltgt.gradle.errorprone.ErrorProneOptions>("errorprone") {
                    // Baseline severity strategy: default (ERROR) blocks compile for genuine bug
                    // patterns. Project-specific downgrades live here and must carry a reason.

                    // NullAway: 分析 jspecify @NullMarked 的包（项目全量 @NullMarked）。
                    // 全仓库 main+test 已清零 —— 全局 ERROR，任何回归直接 fail compile。
                    check("NullAway", net.ltgt.gradle.errorprone.CheckSeverity.ERROR)
                    option("NullAway:AnnotatedPackages", "com.lesofn.archforge")
                    // Framework-injected fields are initialized outside javac's view:
                    // Spring DI, JPA, picocli command-line binding. NullAway reads this
                    // flag as a single comma-separated value (repeated options don't
                    // accumulate).
                    option(
                            "NullAway:ExcludedFieldAnnotations",
                            listOf(
                                    "org.springframework.beans.factory.annotation.Autowired",
                                    "org.springframework.beans.factory.annotation.Value",
                                    "jakarta.annotation.Resource",
                                    "jakarta.inject.Inject",
                                    "jakarta.persistence.PersistenceContext",
                                    "picocli.CommandLine.Option",
                                    "picocli.CommandLine.Parameters",
                                    "picocli.CommandLine.ParentCommand",
                                    "picocli.CommandLine.Mixin",
                                    "picocli.CommandLine.Spec")
                                .joinToString(","))
                    // Generated code (MapStruct impls etc.) is not hand-written — exclude from all checks.
                    excludedPaths.set(".*/build/generated/sources/.*")
                }
        }

        // ---- Forbidden APIs（禁用 API 门禁，语义级防退化）----
        // 禁：System.out/err、Runtime.exec、Thread.sleep、java.util.Date/Calendar/SimpleDateFormat、
        // 内部 JDK API、sun.misc.Unsafe（bundled）+ 项目自定义签名（见 config/forbiddenapis）。
        // archforge-cli 豁免 system-out/untime（CLI/MCP stdio 协议需要直写 stdout、起进程）。
        configure<de.thetaphi.forbiddenapis.gradle.CheckForbiddenApisExtension> {
            bundledSignatures.addAll(
                listOf("jdk-system-out", "jdk-deprecated", "jdk-internal")
            )
            signaturesFiles = rootProject.files("config/forbiddenapis/forbidden-signatures.txt")
            // 豁免须用 de.thetaphi.forbiddenapis.SuppressForbidden（勿把任意 @SuppressWarnings 当跳过）
            ignoreFailures = false
        }
        // 豁免：archforge-cli（MCP stdio 协议直写 stdout）与全部测试源集
        //（测试的调试打印是普遍惯例——main 源集保持严格禁止）
        val projectName = name
        tasks.matching { it.name == "forbiddenApisMain" || it.name == "forbiddenApisTest" }.configureEach {
            if (this !is de.thetaphi.forbiddenapis.gradle.CheckForbiddenApis) {
                return@configureEach // groovy 聚合 task 等非标准实现
            }
            if (projectName == "archforge-cli" || name == "forbiddenApisTest") {
                // CLI 直写 stdout（MCP stdio 协议）；测试的调试打印是惯例——main 源集保持严格
                bundledSignatures.remove("jdk-system-out")
            }
            if (name == "forbiddenApisTest") {
                // 测试正当使用 sleep（等待调度触发）/stdout/Date fixture：
                // 换用宽松签名集，仅保留 bundled 的 deprecated/internal 禁令
                signaturesFiles = rootProject.files("config/forbiddenapis/forbidden-signatures-test.txt")
            }
        }
        // ForbiddenApis 在编译后即可运行，挂到 test 前与 check 链
        tasks.named("test") {
            dependsOn(tasks.named("forbiddenApisMain"), tasks.named("forbiddenApisTest"))
        }

        // ---- SpotBugs（字节码级 bug 检测）----
        configure<com.github.spotbugs.snom.SpotBugsExtension> {
            toolVersion.set(spotbugsToolVersion)
            excludeFilter.set(rootProject.file("config/spotbugs/spotbugs-exclude.xml"))
        }
        // SpotBugs 属于 check 链（check 汇总 spotbugsMain/spotbugsTest）；不挂 test 前置（字节码分析较重，
        // 与编译产物解耦，保留 test 的快速反馈环）。
        // 测试源集使用更宽的排除（mock/spock/测试 fixture 的模式噪音），见 spotbugs-exclude-test.xml
        tasks.matching { it.name == "spotbugsTest" }.configureEach {
            if (this is com.github.spotbugs.snom.SpotBugsTask) {
                excludeFilter.set(rootProject.file("config/spotbugs/spotbugs-exclude-test.xml"))
            }
        }

        // ---- OWASP Dependency Check（CVE/transitive 依赖漏洞扫描）----
        // 独立 task：./gradlew dependencyCheckAnalyze（不挂 check/build 链——NVD 数据
        // 首次下载量大，会拖慢日常构建；CI 走独立 job）。
        // 注：dependencyCheckAggregate 在 Gradle 9 的跨项目 configuration 解析锁下
        // 不可用（upstream 兼容问题），故用逐模块 analyze。
        configure<org.owasp.dependencycheck.gradle.extension.DependencyCheckExtension> {
            // CVSS 7.0+（高危及以上）才阻断；中低危进报告人工评估
            setFailBuildOnCVSS(7.0f)
            suppressionFile = "config/dependency-check/suppressions.xml"
            nvd {
                // NVD API 需要 key（13.x 强制）；CI 注入 OWASP_NVD_API_KEY。
                // 注意：无 key 环境下引擎的 NVD update 异常无法通过 DSL 关闭
                // （上游 13.0.0 限制），本地跑需联网+key，见 ci.yml 的专用 job。
                val nvdKey = providers.environmentVariable("OWASP_NVD_API_KEY").getOrElse("")
                if (nvdKey.isNotBlank()) {
                    apiKey = nvdKey
                }
            }
            analyzers {
                // OSS Index（Sonatype，聚合 OSV/CVE 数据，匿名可用）作为无 NVD key 环境的
                // 主数据源；远端故障降级为告警而非失败
                ossIndex {
                    enabled = true
                    warnOnlyOnRemoteErrors = true
                }
            }
            // 数据源远端不可达（离线沙箱/无 key）时不阻断构建——报告会标注数据陈旧
            failOnError = false
            formats = listOf("HTML", "JSON")
            // 只扫运行时 classpath，不扫测试工具链
            scanConfigurations = listOf("runtimeClasspath")
        }

        // ---- 静态分析执行时机 ----
        // 编译：Error Prone 内嵌于 javac，任何 compileJava/compileTestJava 即执行。
        // 测试：跑 test 前必须先过 Checkstyle（风格失败不进入测试阶段）。
        tasks.named("test") {
            dependsOn(tasks.named("checkstyleMain"), tasks.named("checkstyleTest"))
        }

        // 配置 Java 25
        configure<JavaPluginExtension> {
            toolchain {
                languageVersion.set(JavaLanguageVersion.of(25))
            }
        }

        tasks.withType<JavaCompile> {
            options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-parameters", "--enable-preview"))
        }
        
        // 配置测试任务使用JUnit Platform
        tasks.withType<Test> {
            jvmArgs("--enable-preview", "--enable-native-access=ALL-UNNAMED")
            // 全套件下大量 ApplicationContext 缓存（EMF + Hikari 池）常驻——默认 512m 会 OOM
            maxHeapSize = "2g"
            // JUnit @Tag 体系 (P0/P1/contract/slow):
            //   ./gradlew test -Ptags=P0,contract          只跑指定 tag
            //   ./gradlew build -PexcludeTags=slow         跳过慢速集成测试
            useJUnitPlatform {
                (rootProject.findProperty("tags") as String?)?.let { value ->
                    includeTags(*value.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        .toTypedArray())
                }
                (rootProject.findProperty("excludeTags") as String?)?.let { value ->
                    excludeTags(*value.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        .toTypedArray())
                }
            }
        }

        // 全局排除冲突的日志依赖
        configurations.all {
            exclude(group = "org.springframework.boot", module = "spring-boot-starter-logging")
            exclude(group = "ch.qos.logback", module = "logback-classic")
            exclude(group = "ch.qos.logback", module = "logback-core")
            exclude(group = "org.apache.logging.log4j", module = "log4j-to-slf4j")

            // 项目标准: 禁止 EasyExcel - 必须使用 org.dhatim:fastexcel
            // 任何模块（包括传递依赖）引入 com.alibaba:easyexcel* 都会导致构建失败
            exclude(group = "com.alibaba", module = "easyexcel")
            exclude(group = "com.alibaba", module = "easyexcel-core")
            resolutionStrategy.eachDependency {
                if (requested.group == "com.alibaba" && requested.name.startsWith("easyexcel")) {
                    throw GradleException(
                        "EasyExcel is forbidden in ArchForge. Use org.dhatim:fastexcel instead. " +
                            "Pulled in: ${requested.group}:${requested.name}:${requested.version}"
                    )
                }
                if (requested.group == "cn.hutool") {
                    throw GradleException(
                        "hutool is forbidden in ArchForge (AGENTS.md → Code Style). Use the JDK, Apache Commons, " +
                            "Guava or Spring. Pulled in: ${requested.group}:${requested.name}:${requested.version}"
                    )
                }
            }
        }
        
        dependencies {
            // 引入 Spring Boot dependencies
            add("implementation", platform("org.springframework.boot:spring-boot-dependencies:${property("springBootVersion")}"))
            // 引入自定义 dependencies
            add("implementation", platform(project(":archforge-dependencies")))
            // annotationProcessor 不继承 implementation——平台需单独挂，版本单源在 BOM
            add("annotationProcessor", platform(project(":archforge-dependencies")))
            add("testAnnotationProcessor", platform(project(":archforge-dependencies")))

            // compile - Lombok配置（版本由 BOM 管理）
            add("annotationProcessor", "org.projectlombok:lombok")
            add("testAnnotationProcessor", "org.projectlombok:lombok")

            // 全局测试依赖 - Spock 2.4 (Groovy 5.x)
            add("testImplementation", "org.junit.jupiter:junit-jupiter-api")
            add("testRuntimeOnly", "org.junit.jupiter:junit-jupiter-engine")
            add("testImplementation", "org.spockframework:spock-core")
            add("testImplementation", "org.spockframework:spock-spring")
            add("testImplementation", "org.springframework.boot:spring-boot-starter-test") {
                exclude(group = "org.springframework.boot", module = "spring-boot-starter-logging")
                exclude(group = "ch.qos.logback", module = "logback-classic")
                exclude(group = "org.apache.logging.log4j", module = "log4j-to-slf4j")
            }
            add("testImplementation", "org.apache.groovy:groovy")
            add("testImplementation", "org.junit.platform:junit-platform-launcher")
        }
    }
}

// 聚合覆盖率报告: ./gradlew jacocoAggregateReport (先报告不门禁, 门禁在 CI diff coverage 阶段)
val coverageModules = subprojects.filter { it.name != "archforge-dependencies" }

tasks.register<JacocoReport>("jacocoAggregateReport") {
    group = "verification"
    description = "Aggregated JaCoCo coverage report across all modules"
    dependsOn(coverageModules.map { it.tasks.named("test") })
    // 源码目录同时被 spotless 任务写入, 需显式声明依赖避免隐式依赖告警
    coverageModules.forEach { module ->
        dependsOn(module.tasks.matching { it.name.startsWith("spotless") })
    }
    executionData.setFrom(
        rootProject.fileTree(rootDir) {
            include("**/build/jacoco/*.exec")
            exclude("build/**", ".worktrees/**")
        }
    )
    val mainSourceSets = coverageModules.mapNotNull { module ->
        module.extensions.findByType(JavaPluginExtension::class.java)?.sourceSets?.findByName("main")
    }
    additionalSourceDirs.setFrom(mainSourceSets.flatMap { it.allJava.srcDirs })
    sourceDirectories.setFrom(mainSourceSets.flatMap { it.allSource.srcDirs })
    classDirectories.setFrom(mainSourceSets.flatMap { it.output.classesDirs })
    reports {
        xml.required.set(true)
        xml.outputLocation.set(layout.buildDirectory.file("reports/jacoco/jacocoAggregateReport.xml"))
        html.required.set(true)
        html.outputLocation.set(layout.buildDirectory.dir("reports/jacoco/html"))
        csv.required.set(false)
    }
}

// Docker-less runs (-PexcludeTags=slow) rely on every container-backed test being tagged "slow". The shared base
// AbstractIntegrationTest carries the tag (inherited); a test that starts containers itself must say so directly.
val checkSlowTags = tasks.register("checkSlowTags") {
    group = "verification"
    description = "Tests that use Testcontainers directly must carry @Tag(\"slow\")."
    val sources = fileTree(rootDir) {
        include("**/src/test/**/*.java", "**/src/test/**/*.groovy", "**/src/testFixtures/**/*.java")
        exclude("**/build/**", "**/node_modules/**")
    }
    inputs.files(sources).withPathSensitivity(PathSensitivity.RELATIVE)
    doLast {
        val untagged = sources.files.filter { file ->
            val text = file.readText()
            val runsTests = text.contains("@Test") || Regex("""def\s+"""").containsMatchIn(text)
            // A Spock Specification cannot inherit AbstractIntegrationTest's JUnit tag, and one that only delegates to
            // it never mentions org.testcontainers — so also catch the delegation and every untagged @SpringBootTest.
            val containerBacked = text.contains("org.testcontainers") ||
                text.contains("AbstractIntegrationTest.registerInfrastructureProperties") ||
                (text.contains("@SpringBootTest") && !Regex("""extends\s+Abstract\w*IntegrationTest""").containsMatchIn(text))
            runsTests && containerBacked && !text.contains("@Tag(\"slow\")")
        }.map { it.relativeTo(rootDir).path }.sorted()
        if (untagged.isNotEmpty()) {
            throw GradleException("Container-backed tests without @Tag(\"slow\"):\n  " + untagged.joinToString("\n  "))
        }
    }
}
subprojects {
    tasks.matching { it.name == "check" }.configureEach { dependsOn(checkSlowTags) }
}

// Single agent-facing entry point: runs every gate (compile, all static
// analysis, all tests, archunit, coverage floors) across all modules.
// Docker-less environments: ./gradlew verify -PexcludeTags=slow
// (skips Testcontainers ITs; pure contract tests like ArchUnit still run).
tasks.register("verify") {
    group = "verification"
    description = "Run the full ArchForge gate chain. Agent-facing: this is the only command needed."
    dependsOn(subprojects.mapNotNull { it.tasks.findByName("build")?.path })
    doLast {
        val skipped = (findProperty("excludeTags") as String?)?.takeIf { it.isNotBlank() }
        val coverage = if (skipped != null) {
            "[SKIP] coverage floors (need the full suite — enforced by CI)"
        } else {
            "[PASS] coverage floors"
        }
        println(
            """
            |
            |============================================================
            | ARCHFORGE VERIFY
            | [PASS] compile + spotless
            | [PASS] checkstyle + errorprone/nullaway + spotbugs
            | [PASS] forbiddenapis (incl. test-skip annotation ban)
            | [PASS] unit + integration tests${if (skipped != null) " (excluded tags: $skipped)" else ""}
            | [PASS] archunit contract
            | $coverage
            | Result: PASS
            |============================================================
            """.trimMargin(),
        )
    }
}

// Stage exactly the public platform set; application and designer jars stay source components.
tasks.register("stageRelease") {
    group = "publishing"
    description = "Publish the 12 platform coordinates to a local Maven staging repository"
    dependsOn(subprojects.filter { it.name in releaseModules || it.name == "archforge-dependencies" }
        .map { "${it.path}:publishAllPublicationsToStagingRepository" })
}
