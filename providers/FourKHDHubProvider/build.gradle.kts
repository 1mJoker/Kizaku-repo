import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // The SDK classes already live inside the Kestrel app, so the provider only compiles against them.
    compileOnly(project(":zaku-sdk"))
}

// Adds the packageZaku task (jar -> classes.dex -> .zaku archive in dist/)
apply(from = rootProject.file("gradle/zaku-provider.gradle.kts"))
