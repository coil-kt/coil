import coil3.composeDesktopCurrentOsDependency
plugins {
    id("kotlin-multiplatform")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}
kotlin {
    jvm()
    sourceSets.jvmMain.dependencies {
        implementation(projects.coilCompose)
        implementation(composeDesktopCurrentOsDependency())
    }
}
val runtime = configurations.getByName("jvmRuntimeClasspath")
val filesToRun = files(tasks.named("jvmJar"), runtime)
tasks.register("gather") {
    dependsOn(filesToRun)
    doLast {
        file("build/paths.txt").writeText(filesToRun.asPath)
    }
}
