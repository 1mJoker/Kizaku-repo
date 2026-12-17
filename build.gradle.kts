plugins {
    id("org.jetbrains.kotlin.jvm") version "2.4.20" apply false
}

tasks.register<Delete>("cleanAll") {
    delete(layout.buildDirectory)
    delete(file("dist"))
}

// One command builds every provider into dist/*.zaku and then writes plugins.json
tasks.register("buildZakuRepo") {
    group = "kizaku"
    description = "Compiles all Kizaku providers into .zaku packages and generates plugins.json"
    dependsOn(":zaku-packager:generateRepoIndex")
}
