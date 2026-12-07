import java.util.zip.ZipFile
import org.gradle.api.artifacts.VersionCatalogsExtension

val appName = extensions.getByType<VersionCatalogsExtension>()
    .named("libs").findVersion("nzikAppName").orElseThrow().requiredVersion

// Verification (spec-ffmpeg-extension-module): no FFmpeg native library may
// ever ship in an APK. The packaging excludes above strip them; each
// package task re-checks its own produced APK right after packaging, so a
// regression fails the build for any build type, locally and in CI. Stale
// APKs left in the outputs dir by older builds are not re-flagged.
tasks.matching { it.name.startsWith("package") }.configureEach {
    val buildType = name.removePrefix("package").lowercase()
    // Captured at configuration time: Task.project is unavailable at
    // execution time under the configuration cache
    val apkFile = project.layout.buildDirectory
        .file("outputs/apk/$buildType/$appName-$buildType.apk")
    doLast {
        val apk = apkFile.get().asFile
        if (!apk.exists()) return@doLast
        val offenders = mutableListOf<String>()
        val zip = ZipFile(apk)
        try {
            for (entry in zip.entries()) {
                val slash = entry.name.lastIndexOf('/')
                val base = if (slash >= 0) entry.name.substring(slash + 1) else entry.name
                if (entry.name.startsWith("lib/") &&
                    (base.startsWith("libav") || base.startsWith("libsw") ||
                        base.startsWith("libffmpegkit") || base == "libc++_shared.so")
                ) {
                    offenders.add(entry.name)
                }
            }
        } finally {
            zip.close()
        }
        check(offenders.isEmpty()) {
            "FFmpeg native libraries leaked into $apk.name: ${offenders.joinToString(", ")}"
        }
        println("FFmpeg native library check: OK, no FFmpeg .so in $apk.name")
    }
}
