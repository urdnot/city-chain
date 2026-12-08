import java.security.MessageDigest

plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val aboutFiles = listOf("about-ru.md", "about-en.md", "about-uk.md")
abstract class AboutAssetsTask : Sync() {
    @get:org.gradle.api.tasks.OutputDirectory
    abstract val outputDirectory: org.gradle.api.file.DirectoryProperty
}
val verifyAboutDocuments by tasks.registering {
    val source = rootProject.layout.projectDirectory.dir("assets/about")
    inputs.files(aboutFiles.map { source.file(it) })
    doLast { aboutFiles.forEach { check(source.file(it).asFile.isFile) { "Missing About document: $it" } } }
}
val generateAboutAssets by tasks.registering(AboutAssetsTask::class) {
    dependsOn(verifyAboutDocuments)
    val source = rootProject.layout.projectDirectory.dir("assets/about")
    inputs.files(aboutFiles.map { source.file(it) })
    from(source) { include(aboutFiles) }
    outputDirectory.set(layout.buildDirectory.dir("generated/aboutAssets"))
    into(outputDirectory.dir("about"))
}

android {
    sourceSets.getByName("test").resources.directories.add(rootProject.file("assets/about").absolutePath)
    sourceSets.getByName("test").resources.directories.add(rootProject.file("assets/private-policy").absolutePath)
    sourceSets.getByName("androidTest") {
        kotlin.srcDir(rootProject.file("test-fixtures/kotlin"))
        assets.srcDir(rootProject.file("test-fixtures/catalog"))
        if (providers.gradleProperty("stage7Benchmark").orNull == "true") {
            // Benchmark instrumentation uses data tests; UI/session hosts are debug-only.
            kotlin.directories.clear()
            kotlin.directories.addAll(listOf(
                "src/androidTest/java/com/cosmicpickle/citychain/data",
                rootProject.file("test-fixtures/kotlin").absolutePath,
            ))
            java.directories.clear()
        }
    }
    namespace = "com.cosmicpickle.citychain"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.cosmicpickle.citychain"
        minSdk = 24
        targetSdk = 36
        versionCode = providers.gradleProperty("citychainVersionCode").orNull?.toInt() ?: 1
        versionName = providers.gradleProperty("citychainVersionName").getOrElse("1.0")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        val catalogInfo = groovy.json.JsonSlurper().parseText(providers.fileContents(
            layout.projectDirectory.file("src/main/assets/catalog/catalog-manifest.json")).asText.get()) as Map<*, *>
        val catalogMetadata = catalogInfo["metadata"] as Map<*, *>
        val profileDeclarations = (catalogMetadata["languages"] as String).split(',').joinToString(",") { code ->
            "$code:${catalogMetadata["language.$code.letter_rules_version"]}:${catalogMetadata["language.$code.normalization_version"]}"
        }
        buildConfigField("String", "CATALOG_GAME_PROFILES", groovy.json.JsonOutput.toJson(profileDeclarations))
        buildConfigField("boolean", "PROFILE_SESSION_START", (providers.gradleProperty("profileSessionStart").orNull == "true").toString())
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("benchmark") {
            initWith(getByName("release"))
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".benchmark"
            matchingFallbacks += listOf("release")
        }
    }
    testBuildType = if (providers.gradleProperty("stage7Benchmark").orNull == "true") "benchmark" else "debug"
    // Game-language selection is offline and independent of the device locale.
    bundle { language { enableSplit = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("com.ibm.icu:icu4j:76.1")
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    androidTestImplementation(libs.androidx.room.testing)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)
    implementation(project(":game-core"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

val verifyCatalogAsset by tasks.registering {
    group = "verification"
    description = "Checks that the bundled SQLite file matches its release manifest."
    val database = layout.projectDirectory.file("src/main/assets/catalog/cities-ru.sqlite")
    val manifest = layout.projectDirectory.file("src/main/assets/catalog/catalog-manifest.json")
    inputs.files(database, manifest)
    doLast {
        val info = groovy.json.JsonSlurper().parseText(manifest.asFile.readText()) as Map<*, *>
        val bytes = database.asFile.readBytes()
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val languageDeclaration = when ((info["format_version"] as? Number)?.toInt()) {
            3 -> (info["languages"] as? Map<*, *>)?.keys == setOf("ru", "en", "uk") &&
                (info["metadata"] as? Map<*, *>)?.let { it["format_version"] == "3" && (it["languages"] as? String)?.split(',')?.let { codes -> codes.size == 3 && codes.toSet() == setOf("ru", "en", "uk") } == true } == true
            else -> false
        }
        val metadata = info["metadata"] as? Map<*, *>
        val expectedProfiles = mapOf("ru" to ("russian-separators-v3" to "russian-separators-v3"),
            "en" to ("english-separators-v3" to "english-separators-v3"),
            "uk" to ("ukrainian-stage21-v1" to "ukrainian-separators-v1"))
        val currentProfiles = metadata?.get("schema_version") == "3" && metadata["algorithm_version"] == "fr-v4-pplc-bonus" &&
            expectedProfiles.all { (code, versions) -> metadata["language.$code.letter_rules_version"] == versions.first &&
                metadata["language.$code.normalization_version"] == versions.second && metadata["language.$code.algorithm_version"] == "fr-v4-pplc-bonus" }
        val distributions = listOf(info) + (info["languages"] as Map<*, *>).values.map { it as Map<*, *> }
        check(distributions.all { (it["difficulty_canonical"] as? Map<*, *>)?.keys == setOf("1", "2", "3") })
        check(info["file"] == database.asFile.name && languageDeclaration && currentProfiles &&
            info["sha256"] == sha && (info["size_bytes"] as Number).toLong() == bytes.size.toLong()) {
            "Bundled catalog and manifest disagree; activate a verified release pair."
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(verifyCatalogAsset) }
androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(generateAboutAssets) { it.outputDirectory }
}
