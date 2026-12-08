import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}
kotlin {
    sourceSets.test { kotlin.srcDir(rootProject.file("../../test-fixtures/kotlin")) }
    jvmToolchain(21)
    compilerOptions { jvmTarget.set(JvmTarget.JVM_11) }
}
java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}
dependencies {
    implementation(project(":game-core"))
    implementation("org.xerial:sqlite-jdbc:3.54.1.0")
    testImplementation(libs.junit)
}
application {
    mainClass.set("com.cosmicpickle.citychain.benchmark.MainKt")
    applicationDefaultJvmArgs = listOf("-Xmx512m", "-Dfile.encoding=UTF-8")
}
tasks.named<JavaExec>("run") {
    workingDir = rootProject.file("../..")
    systemProperty("cityGameRoot", rootProject.file("../..").canonicalPath)
}
tasks.test {
    inputs.file(rootProject.file("../../app/src/main/assets/catalog/cities-ru.sqlite"))
    systemProperty("file.encoding", "UTF-8")
    systemProperty("cityGameRoot", rootProject.file("../..").canonicalPath)
}
