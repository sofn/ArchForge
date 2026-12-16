plugins {
    id("java-test-fixtures")
}

dependencies {
    // testFixtures 源集不继承 implementation, 需显式引入版本平台
    "testFixturesImplementation"(platform("org.springframework.boot:spring-boot-dependencies:${property("springBootVersion")}"))
    "testFixturesImplementation"(platform(project(":archforge-dependencies")))

    api(project(":archforge-common:archforge-common-base"))
    api(project(":archforge-common:archforge-common-jpa"))

    implementation("org.apache.commons:commons-csv")
    implementation("com.fasterxml.jackson.core:jackson-databind")

    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
    annotationProcessor("org.hibernate.orm:hibernate-processor")

    compileOnly(platform(project(":archforge-dependencies")))

    testImplementation("org.springframework.boot:spring-boot-starter-test")
}
