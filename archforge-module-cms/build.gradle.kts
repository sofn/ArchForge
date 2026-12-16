plugins {
    id("java-test-fixtures")
}

dependencies {
    // testFixtures 源集不继承 implementation, 需显式引入版本平台
    "testFixturesImplementation"(platform("org.springframework.boot:spring-boot-dependencies:${property("springBootVersion")}"))
    "testFixturesImplementation"(platform(project(":archforge-dependencies")))

    api(project(":archforge-common:archforge-common-jpa"))

    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
    annotationProcessor("org.hibernate.orm:hibernate-processor")

    compileOnly(platform(project(":archforge-dependencies")))
    compileOnly("org.mapstruct:mapstruct")
    annotationProcessor(platform(project(":archforge-dependencies")))
    annotationProcessor("org.mapstruct:mapstruct-processor")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
