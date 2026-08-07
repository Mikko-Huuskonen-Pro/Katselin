import java.util.regex.Pattern

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
}

android {
    compileSdk = 37
    buildToolsVersion = "36.0.0"

    namespace = "org.servo.servoshell"

    defaultConfig {
        applicationId = "org.servo.servoshell"
        minSdk = getServoMinSdk()
        targetSdk = 34
        versionCode = generatedVersionCode
        versionName = "0.4.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    val signingKeyInfo = getSigningKeyInfo()

    if (signingKeyInfo != null) {
        signingConfigs {
            register("release") {
                storeFile = signingKeyInfo["storeFile"] as File
                storePassword = signingKeyInfo["storePassword"] as String
                keyAlias = signingKeyInfo["keyAlias"] as String
                keyPassword = signingKeyInfo["keyPassword"] as String
            }
        }
    }

    buildTypes {
        debug {
        }

        release {
            signingConfig =
                signingConfigs.getByName(if (signingKeyInfo != null) "release" else "debug")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }

        // Custom build types

        val debug = getByName("debug")
        val release = getByName("release")


        register("armv7Debug") {
            initWith(debug)
            ndk {
                abiFilters.add(getNDKAbi("armv7"))
            }
        }
        register("armv7Release") {
            initWith(release)
            ndk {
                abiFilters.add(getNDKAbi("armv7"))
            }
        }
        register("arm64Debug") {
            initWith(debug)
            ndk {
                abiFilters.add(getNDKAbi("arm64"))
            }
        }
        register("arm64Release") {
            initWith(release)
            ndk {
                abiFilters.add(getNDKAbi("arm64"))
            }
        }
        register("x86Debug") {
            initWith(debug)
            ndk {
                abiFilters.add(getNDKAbi("x86"))
            }
        }
        register("x86Release") {
            initWith(release)
            ndk {
                abiFilters.add(getNDKAbi("x86"))
            }
        }
        register("x64Debug") {
            initWith(debug)
            ndk {
                abiFilters.add(getNDKAbi("x64"))
            }
        }
        register("x64Release") {
            initWith(release)
            ndk {
                abiFilters.add(getNDKAbi("x64"))
            }
        }
    }
    // KOTISATAMA-PATCH: extract native libs to disk so jniLibs executables (libhello/libmeilisearch) can be exec'd — 将native libs解压到磁盘以便exec
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

// Ignore default "debug" and "release" build types
androidComponents {
    beforeVariants {
        if (it.buildType == "release" || it.buildType == "debug") {
            it.enable = false
        }
    }
}

project.afterEvaluate {
    android.applicationVariants.forEach { variant ->
        val pattern = Pattern.compile("^([\\w\\d]+)(Debug|Release)")
        val matcher = pattern.matcher(variant.name)
        if (!matcher.find()) {
            throw GradleException("Invalid variant name for output: " + variant.name)
        }
        val arch = matcher.group(1)
        val debug = variant.name.contains("Debug")
        val finalFolder = getTargetDir(debug, arch)
        val finalFile = File(finalFolder, "servoapp.apk")
        variant.outputs.forEach { output ->
            val copyAndRenameAPKTask =
                project.task<Copy>("copyAndRename${variant.name.capitalize()}APK") {
                    from(output.outputFile.parent)
                    into(finalFolder)
                    include(output.outputFile.name)
                    rename(output.outputFile.name, finalFile.name)
                }
            variant.assembleProvider.get().finalizedBy(copyAndRenameAPKTask)
        }
    }
}

// Assetit tulevat moottorireposta (Kotisatama-fork / engine-submoduuli).
val engineRoot = engineRoot()

tasks.register<Copy>("copyKotisatamaAssets") {
    description = "Copy Kotisatama/Katselin config into APK assets from engine root"
    val whitelist = resolveCuratedWhitelist()
    logger.lifecycle(
        "copyKotisatamaAssets: whitelist ${whitelist.absolutePath} " +
            "(${validateCuratedWhitelist(whitelist)} domains)"
    )
    from(whitelist) {
        into("kotisatama")
        rename { "whitelist.json" }
    }
    from("$engineRoot/config/search-index/documents.json") {
        into("kotisatama")
        rename { "documents.json" }
    }
    from("$engineRoot/resources/resource_protocol") {
        into("kotisatama/resources/resource_protocol")
    }
    // -PexcludeWikiAssets: no index.dump / snapshots (cold-start baseline APK).
    // -PskipWikiIndexCheck: allow missing dump when wiki is optional.
    val excludeWiki = project.hasProperty("excludeWikiAssets")
    val skipWikiCheck = project.hasProperty("skipWikiIndexCheck") || excludeWiki
    val indexDump = File("$engineRoot/index-data/index.dump")
    if (excludeWiki) {
        logger.lifecycle("excludeWikiAssets: skipping index.dump and wiki snapshots")
    } else if (indexDump.isFile) {
        from(indexDump) {
            into("kotisatama")
            rename { "index.dump" }
        }
    } else if (!skipWikiCheck) {
        throw GradleException(
            """
            index.dump missing at ${indexDump.absolutePath}.
            Run wiki sync before building:
              cd Kotisatama && .\scripts\sync-android-wiki-test-data.ps1
            Or pass -PskipWikiIndexCheck / -PexcludeWikiAssets to skip (offline Wikipedia will not work).
            """.trimIndent()
        )
    } else {
        logger.warn("index.dump missing (-PskipWikiIndexCheck); offline Wikipedia search disabled")
    }
    // KOTISATAMA-PATCH: offline wiki snapshots + profile whitelists — 离线维基快照与按配置文件的白名单。
    val cacheDir = File("$engineRoot/index-data/cache")
    listOf("hopeakettu-whitelist.json", "lapsi-whitelist.json").forEach { name ->
        val export = File(cacheDir, name)
        if (export.isFile) {
            from(export) { into("kotisatama") }
        }
    }
    if (!excludeWiki) {
        listOf("snapshots-full", "snapshots-lapsi").forEach { dirName ->
            val snapRoot = File("$engineRoot/index-data/$dirName")
            if (snapRoot.isDirectory) {
                from(snapRoot) { into("kotisatama/$dirName") }
            } else {
                logger.warn("Wiki snapshots missing: ${snapRoot.absolutePath}")
            }
        }
    }
    val meilisearchBin = File("src/main/assets/kotisatama/bin/meilisearch")
    if (meilisearchBin.exists()) {
        from(meilisearchBin) {
            into("kotisatama/bin")
        }
    }
    // Consent-O-Matic standalone bundle (npm run build-katselin in sibling repo).
    val consentBundle = katselinRoot().parentFile.resolve(
        "Katselin-Consent-O-Matic/dist/consent-katselin.js"
    )
    if (consentBundle.isFile) {
        from(consentBundle) {
            into("kotisatama")
            rename { "consent-o-matic.js" }
        }
    } else {
        logger.warn(
            "Consent-O-Matic bundle missing at ${consentBundle.absolutePath} — " +
                "run: cd ../Katselin-Consent-O-Matic && npm run build-katselin"
        )
    }
    into("src/main/assets")
}

tasks.named("preBuild").configure {
    dependsOn("copyKotisatamaAssets")
}

dependencies {
    if (findProject(":servoview-local") != null) {
        implementation(project(":servoview-local"))
    } else {
        implementation(project(":servoview"))
    }
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.material3.compose)
    implementation(libs.androidx.material3.compose.adaptive)
    implementation(libs.androidx.preference)
}
