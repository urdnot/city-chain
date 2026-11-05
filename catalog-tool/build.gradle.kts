import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}
kotlin {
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
    mainClass.set("com.example.citygame.catalog.MainKt")
    applicationDefaultJvmArgs = listOf("-Xmx512m")
}
distributions {
    main {
        contents {
            into("bin") { from("cultural-centers.tsv", "model.properties", "name-overrides.tsv") }
        }
    }
}
tasks.test { workingDir = rootProject.projectDir }
