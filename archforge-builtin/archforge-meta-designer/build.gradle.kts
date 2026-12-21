dependencies {
    api(project(":archforge-builtin:archforge-meta-runtime"))

    implementation("org.freemarker:freemarker")
    implementation("tools.jackson.dataformat:jackson-dataformat-yaml")

    compileOnly("org.projectlombok:lombok")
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
}
