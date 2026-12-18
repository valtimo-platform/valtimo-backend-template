@file:Suppress("UNCHECKED_CAST")

import org.gradle.nativeplatform.platform.internal.DefaultNativePlatform
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.springframework.boot.gradle.tasks.run.BootRun
import java.util.Properties

plugins {
    war
    // Idea
    idea
    id("org.jetbrains.gradle.plugin.idea-ext")

    // Spring
    id("org.springframework.boot")
    id("io.spring.dependency-management")

    // Kotlin
    kotlin("jvm")
    kotlin("plugin.spring")
    kotlin("plugin.noarg")
    kotlin("plugin.allopen")

    // Checkstyle
    id("org.jlleitschuh.gradle.ktlint")
    id("com.diffplug.spotless")

    // Other
    id("com.avast.gradle.docker-compose")
}

java.sourceCompatibility = JavaVersion.VERSION_21
java.targetCompatibility = JavaVersion.VERSION_21

repositories {
    mavenCentral()
    maven { url = uri("https://s01.oss.sonatype.org/content/repositories/releases/") }
    maven { url = uri("https://s01.oss.sonatype.org/content/repositories/snapshots/") }
    maven { url = uri("https://valtimo-releases.s3.eu-west-par.io.cloud.ovh.net/") }
    maven { url = uri("https://valtimo-snapshots.s3.eu-west-par.io.cloud.ovh.net/") }
    maven { url = uri("https://valtimo-releases.s3.eu-central-1.amazonaws.com/") }
    maven { url = uri("https://valtimo-snapshots.s3.eu-central-1.amazonaws.com/") }
}

val kotlinVersion: String by project
val valtimoVersion: String by project
val mockitoKotlinVersion: String by project

// Spring Boot 4.1's BOM manages Kotlin 2.3.21; keep the stdlib on the compiler version (CVE-2026-53914 is fixed from 2.4.20)
extra["kotlin.version"] = kotlinVersion

// Kotlin entities stay final: kotlin-noarg only, not kotlin-jpa (since Kotlin 2.3 it also opens entities,
// which turns their lazy relations into real proxies)
noArg {
    annotation("jakarta.persistence.Entity")
    annotation("jakarta.persistence.Embeddable")
    annotation("jakarta.persistence.MappedSuperclass")
}

dependencies {
    implementation(platform("com.ritense.valtimo:valtimo-dependency-versions:$valtimoVersion"))

    implementation("com.ritense.valtimo:valtimo-dependencies")

    implementation("com.ritense.valtimo:local-document-generation")
    implementation("com.ritense.valtimo:s3-resource")
    implementation("com.ritense.valtimo:local-mail")
    implementation("com.ritense.valtimo:milestones")
    implementation("com.ritense.valtimo:object-management")
    implementation("com.ritense.valtimo:objecten-api-authentication")
    implementation("com.ritense.valtimo:objecten-api")
    implementation("com.ritense.valtimo:objecttypen-api")
    implementation("com.ritense.valtimo:zaken-api")

    implementation("org.postgresql:postgresql")

    // Kotlin logger
    implementation("io.github.oshai:kotlin-logging")

    // Testing
    testImplementation("com.ritense.valtimo:test-utils-common")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.mockito:mockito-core")
    testImplementation("org.mockito.kotlin:mockito-kotlin:$mockitoKotlinVersion")
}

tasks.withType<KotlinCompile> {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xemit-jvm-type-annotations")
        jvmTarget = JvmTarget.JVM_21
    }
}

apply(plugin = "docker-compose")
apply(from = "gradle/dockerComposeValtimo.gradle.kts")

dockerCompose {
    setProjectName("valtimo-docker-compose")
    useDockerComposeV2 = true
    useComposeFiles.add("${buildDir.absolutePath}/docker/extract/valtimo-docker-compose-v-13/docker-compose.yaml")
    composeAdditionalArgs.addAll("--profile", "zgw")
    stopContainers = false
    removeContainers = false
    removeVolumes = false
    if (DefaultNativePlatform.getCurrentOperatingSystem().isMacOsX) {
        executable = "/usr/local/bin/docker-compose"
        dockerExecutable = "/usr/local/bin/docker"
    }
}

ktlint {
    version.set("2.0.0")
}

apply(from = "gradle/environment.gradle.kts")
val configureEnvironment = extra["configureEnvironment"] as (task: ProcessForkOptions) -> Unit

tasks.bootRun {
    val t = this
    doFirst {
        configureEnvironment(t)
    }
}

tasks.register("bootRunWithDocker", BootRun::class.java) {
    group = "application"
    description = "Starts docker containers and then runs this project as a Spring Boot application"
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "com.ritense.valtimo.ApplicationKt"

    dependsOn("composeUpValtimo")
    doFirst {
        val f = file(".env.properties")
        if (f.isFile()) {
            val props = Properties()
            f.inputStream().use { props.load(it) }
            props.forEach { key, value ->
                environment[key.toString()] = value.toString()
            }
        }
    }
}