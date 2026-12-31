dependencies {
    api(project(":archforge-builtin:archforge-meta-runtime"))

    implementation("org.freemarker:freemarker")
    implementation("tools.jackson.dataformat:jackson-dataformat-yaml")

    compileOnly("org.projectlombok:lombok")
    compileOnly("de.thetaphi:forbiddenapis:3.11")
    annotationProcessor("org.projectlombok:lombok")

    compileOnly(platform(project(":archforge-dependencies")))

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation(testFixtures(project(":archforge-builtin:archforge-meta-runtime")))
}

// GoldenModuleFreshnessTest compares against a directory outside this module: declare it, or the build cache serves
// a stale green result (see .agents/memory/pitfalls/build.md).
tasks.named<Test>("test") {
    inputs.files(fileTree("${rootDir}/archforge-codegen-golden") { exclude("build/**", ".gradle/**") })
        .withPropertyName("goldenModule").withPathSensitivity(PathSensitivity.RELATIVE)
    val update = (findProperty("golden.update") as String?) == "true"
    systemProperty("golden.update", update)
    // an update run writes into the repository: never take it from the cache
    outputs.upToDateWhen { !update }
    outputs.cacheIf { !update }
}

// Offline code generation (ADR-0017): definition YAML → module. No database, no Spring context.
//   ./gradlew -q :archforge-builtin:archforge-meta-designer:codegen --args="--table order_note --dry-run"
tasks.register<JavaExec>("codegen") {
    group = "codegen"
    description = "Generate a business module from a meta-table definition YAML."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.lesofn.archforge.meta.table.internal.codegen.CodeGenCli")
    jvmArgs("--enable-preview")
    // CodeGenCli takes the working directory as the project root unless --project-root is given
    workingDir = rootDir
}

// Offline Flyway DDL print (ADR-0007): definition YAML → reviewed CREATE TABLE + index SQL. No database, no Spring context.
//   ./gradlew -q :archforge-builtin:archforge-meta-designer:metaDdl --args="--table customer"
tasks.register<JavaExec>("metaDdl") {
    group = "codegen"
    description = "Print CREATE TABLE and index DDL for a meta-table definition YAML."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.lesofn.archforge.meta.table.internal.ddl.DdlCli")
    jvmArgs("--enable-preview")
    workingDir = rootDir
}
