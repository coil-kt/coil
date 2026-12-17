package coil3

import org.gradle.api.Project
import org.gradle.api.tasks.Exec
import org.gradle.kotlin.dsl.register
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink
import org.jetbrains.kotlin.konan.target.KonanTarget

// Kotlin/Native's bundled Linux sysroot lacks Fontconfig and the newer runtimes Skiko needs.
fun Project.registerLinuxSysroots() {
    val script = file("buildSrc/linux/sysroot.sh")
    val offline = gradle.startParameter.isOffline
    for (arch in listOf("amd64", "arm64")) {
        val packages = file("buildSrc/linux/$arch.sha256")
        val sysroot = layout.buildDirectory.dir("linux-sysroot/$arch")
        tasks.register<Exec>(sysrootTaskName(arch)) {
            inputs.files(script, packages)
            outputs.dir(sysroot)
            commandLine("bash", script, packages, sysroot.get().asFile, offline)
        }
    }
}

private fun sysrootTaskName(arch: String) =
    "prepareLinuxSysroot${arch.replaceFirstChar(Char::uppercase)}"

internal fun KotlinNativeLink.configureLinuxTestLink() {
    val target = binary.target.konanTarget
    val (arch, triple) = when (target) {
        KonanTarget.LINUX_X64 -> "amd64" to "x86_64-linux-gnu"
        KonanTarget.LINUX_ARM64 -> "arm64" to "aarch64-linux-gnu"
        else -> return
    }

    val sysroot = project.rootProject.tasks.named(sysrootTaskName(arch))
    inputs.files(sysroot)
    val name = target.name
    val options = sysroot.map {
        "-Xoverride-konan-properties=targetSysRoot.$name=${it.outputs.files.singleFile};" +
            "crtFilesLocation.$name=usr/lib/$triple;" +
            "libGcc.$name=usr/lib/gcc/$triple/12;" +
            "abiSpecificLibraries.$name=usr/lib/$triple lib/$triple"
    }
    toolOptions.freeCompilerArgs.add(options)
    toolOptions.freeCompilerArgs.addAll("-linker-option", "-lGL")
}
