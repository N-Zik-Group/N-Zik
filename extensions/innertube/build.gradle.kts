
plugins {
    kotlin("jvm")
    @Suppress("DSL_SCOPE_VIOLATION")
    alias(libs.plugins.kotlin.serialization)
}

sourceSets.all {
    java.srcDir("src/$name/kotlin")
}

dependencies {
    implementation(libs.ktor.core)
    implementation(libs.ktor.okhttp)
    implementation(libs.ktor.content.negotiation)
    implementation(libs.ktor.encoding)
    implementation(libs.ktor.serialization)
    implementation(libs.okhttp3.okhttp)
    implementation(libs.ktor.serialization.json)
    implementation(libs.extractor)
    constraints {
        implementation(libs.wire.runtime)
        implementation(libs.wire.jvm)
        implementation(libs.jsoup)
        implementation(libs.android.json)
        implementation(libs.rhino)
        implementation(libs.java.websocket)
        implementation(libs.commons.lang3)
        implementation(libs.protobuf.java)
        implementation(libs.brotli) {
            because("Keep the resolved decoder version used by MetrolistExtractor")
        }
    }
    api(libs.innertubex)

    testImplementation(libs.bundles.junit5)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testRuntimeOnly(libs.junit.platform)
}

tasks.withType<Test> {
    useJUnitPlatform()
}
