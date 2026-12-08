import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}
kotlin {
    sourceSets.test { kotlin.srcDir(rootProject.file("test-fixtures/kotlin")) }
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
    mainClass.set("com.cosmicpickle.citychain.console.MainKt")
    applicationDefaultJvmArgs = listOf("-Xmx512m", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
}
tasks.named<JavaExec>("run") {
    standardInput = System.`in`
    workingDir = rootProject.projectDir
}
tasks.test {
    workingDir = rootProject.projectDir
    systemProperty("file.encoding", "UTF-8")
}

// Package the same balance settings used by Android.
tasks.processResources { from(rootProject.file("app/src/main/res/values/game_rules.xml")) }
