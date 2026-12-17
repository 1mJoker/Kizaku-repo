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
    implementation("com.google.code.gson:gson:2.11.0")
}

tasks.register<JavaExec>("generateRepoIndex") {
    group = "kizaku"
    description = "Validates repo.json icon media paths and builds plugins.json from dist/*.zaku"

    // plugins.json must be generated AFTER every provider has been packaged into dist/
    dependsOn(
        ":providers:FourKHDHubProvider:packageZaku",
        ":providers:GogoAnimeProvider:packageZaku"
    )

    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.kizaku.packager.ZakuRepoIndexerKt")
    args(rootProject.projectDir.absolutePath)
}
