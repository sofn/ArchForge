plugins {
    `java-library`
}

description = "%NAME% business module"

dependencies {
    api(%JPA_DEP%)
    api(%ERROR_DEP%)

    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
}
