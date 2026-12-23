dependencies {
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation(project(":archforge-infrastructure"))

    // Lombok
    compileOnly("org.projectlombok:lombok")
    // Task_ : attribute names the compiler checks (docs/guide/orm-query)
    annotationProcessor("org.hibernate.orm:hibernate-processor")
}
