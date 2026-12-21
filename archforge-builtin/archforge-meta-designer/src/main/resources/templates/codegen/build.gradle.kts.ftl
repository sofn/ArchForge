dependencies {
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation(project(":archforge-infrastructure"))
    // export / import delegate to the meta-table runtime (MetaTableCrudService)
    implementation(project(":archforge-builtin:archforge-meta-runtime"))

    compileOnly("org.projectlombok:lombok")

    testImplementation("com.tngtech.archunit:archunit")
    testImplementation("org.testcontainers:testcontainers")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
}
