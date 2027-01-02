import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Launcher icon PNGs are stored base64-encoded in icon-assets.b64.txt
// (the GitHub push path is text-only) and decoded into res/ here,
// before AGP reads resources. Generated PNGs are gitignored.
run {
    val assets = file("icon-assets.b64.txt")
    val resDir = file("src/main/res")
    assets.readLines().filter { it.isNotBlank() }.forEach { line ->
        val target = resDir.resolve(line.substringBefore(':'))
        target.parentFile.mkdirs()
        target.writeBytes(
            Base64.getDecoder().decode(line.substringAfter(':'))
        )
    }
}

// Stable signing key, stored base64-encoded in signing/chronic.keystore.b64.txt
// (same text-only push pattern as the icons) and decoded here. Every build —
// local, CI, debug, release — is signed with this one key, so updates install
// over the existing app. Without it, each CI runner invents a fresh debug key
// and Android refuses updates with "package conflicts with an existing package".
// This is a free beta app; the key/password are intentionally public in-repo.
val chronicKeystore = file("signing/chronic.keystore")
run {
    val encoded = file("signing/chronic.keystore.b64.txt").readText()
        .replace(Regex("\\s"), "")
    chronicKeystore.parentFile.mkdirs()
    chronicKeystore.writeBytes(Base64.getDecoder().decode(encoded))
}

android {
    namespace = "com.chronicproductions.launcher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.chronicproductions.launcher"
        minSdk = 26
        targetSdk = 34
        versionCode = 10
        versionName = "0.1.9"
    }

    signingConfigs {
        create("stable") {
            storeFile = chronicKeystore
            storePassword = "chroniclauncher"
            keyAlias = "chronic"
            keyPassword = "chroniclauncher"
            storeType = "PKCS12"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("stable")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("stable")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
