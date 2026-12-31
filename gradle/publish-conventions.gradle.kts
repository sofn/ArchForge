// Maven Central metadata and local staging for the existing platform release set.
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.publish.PublishingExtension
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.plugins.signing.SigningExtension

apply(plugin = "maven-publish")
apply(plugin = "signing")

plugins.withId("java") {
    configure<JavaPluginExtension> {
        withSourcesJar()
        withJavadocJar()
    }
    configure<PublishingExtension> {
        publications {
            create<MavenPublication>("maven") {
                from(components["java"])
            }
        }
    }
}

configure<PublishingExtension> {
    repositories {
        maven {
            name = "Staging"
            url = uri(providers.gradleProperty("archforgeReleaseRepository").orElse(
                rootProject.layout.buildDirectory.dir("release-repository").get().asFile.toURI().toString()
            ).get())
        }
    }
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set(project.name)
            description.set("ArchForge ${project.name} platform component")
            url.set("https://github.com/sofn/ArchForge")
            licenses {
                license {
                    name.set("Apache License, Version 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                }
            }
            developers {
                developer {
                    id.set("sofn")
                    name.set("ArchForge Maintainers")
                    url.set("https://github.com/sofn")
                }
            }
            scm {
                url.set("https://github.com/sofn/ArchForge")
                connection.set("scm:git:https://github.com/sofn/ArchForge.git")
                developerConnection.set("scm:git:ssh://git@github.com/sofn/ArchForge.git")
            }
        }
    }
}

val signingKey = providers.environmentVariable("SIGNING_KEY").orNull
if (!signingKey.isNullOrBlank()) {
    configure<SigningExtension> {
        useInMemoryPgpKeys(signingKey, providers.environmentVariable("SIGNING_PASSWORD").orNull)
        configure<PublishingExtension> {
            publications.withType<MavenPublication>().all {
                sign(this)
            }
        }
    }
}
