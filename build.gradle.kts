buildscript {
    dependencies {
        constraints {
            add("classpath", libs.tooling.bcprov)
            add("classpath", libs.tooling.bcpkix)
            add("classpath", libs.tooling.bcutil)
            add("classpath", libs.tooling.guava)
            add("classpath", libs.tooling.httpclient)
            add("classpath", libs.tooling.jose4j)
            add("classpath", libs.tooling.jdom)
            add("classpath", libs.commons.lang3)
        }
    }
}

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

val maintenanceTools = configurations.create("maintenanceTools") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    add(maintenanceTools.name, variantOf(libs.maintenance.detekt) { classifier("all") })
    add(maintenanceTools.name, variantOf(libs.maintenance.ktlint) { classifier("all") })
}

tasks.register<Sync>("prepareMaintenanceTools") {
    group = "verification"
    from(maintenanceTools)
    into(layout.buildDirectory.dir("maintenance/tools"))
}
