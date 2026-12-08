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
    mainClass.set("com.cosmicpickle.citychain.catalog.MainKt")
    applicationDefaultJvmArgs = listOf("-Xmx512m")
}
distributions {
    main {
        contents {
            into("bin") { from("city-exclusions.tsv", "cultural-centers.tsv", "model.properties", "name-overrides.tsv",
                "cultural-centers-en.tsv", "model-en.properties", "cultural-centers-uk.tsv", "model-uk.properties",
                "name-overrides-uk.tsv", "language-profiles.properties") }
        }
    }
}
val sanityTestClass = "**/CitiesDbHumanSanityCheckTest.class"
tasks.test {
    workingDir = rootProject.projectDir
    inputs.file(rootProject.file("app/src/main/assets/catalog/cities-ru.sqlite"))
    inputs.file("city-exclusions.tsv")
    exclude(sanityTestClass)
}

tasks.register<Test>("catalogSanityTest") {
    description = "Prints the top/bottom 50 cities of difficulties 1, 2 and 3 from an existing catalog."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    include(sanityTestClass)
    useJUnit()
    workingDir = rootProject.projectDir
    systemProperty("catalogDb", rootProject.file(providers.gradleProperty("catalogDb")
        .getOrElse("app/src/main/assets/catalog/cities-ru.sqlite")).absolutePath)
    systemProperty("file.encoding", "UTF-8")
    maxParallelForks = 1
    testLogging {
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
    outputs.upToDateWhen { false }
    outputs.doNotCacheIf("Human review requires fresh console output") { true }
}
