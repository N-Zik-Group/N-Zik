plugins {
    // Multiplatform
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.jetbrains.compose) apply false

    // Android
    alias(libs.plugins.android.application) apply false

    // Others
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.ksp) apply false
    alias(libs.plugins.kotlin.jvm) apply false
}

val phase1Tools = configurations.create("phase1Tools") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    add(phase1Tools.name, variantOf(libs.phase1.detekt) { classifier("all") })
    add(phase1Tools.name, variantOf(libs.phase1.ktlint) { classifier("all") })
}

tasks.register<Sync>("preparePhase1Tools") {
    group = "verification"
    from(phase1Tools)
    into(layout.buildDirectory.dir("phase1/tools"))
}
