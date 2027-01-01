plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Launcher icon PNGs are stored base64-encoded in icon-assets.b64.txt
// (the GitHub push path is text-only) and decoded into a generated
// resource directory at build time.
val iconResDir = layout.buildDirectory.dir("generated/iconRes")
val decodeIconAssets by tasks.registering {
    val source = layout.projectDirectory.file("icon-assets.b64.txt")
    inputs.file(source)
    outputs.dir(iconResDir)
    doLast {
        val outRoot = iconResDir.get().asFile
        source.get().asFile.readLines().filter { it.isNotBlank() }.forEach { line ->
            val path = line.substringBefore(':')
            val data = java.util.Base64.getDecoder().decode(line.substringAfter(':'))
            val target = outRoot.resolve(path)
            target.parentFile.mkdirs()
            target.writeBytes(data)
        }
    }
}
tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("Resources") ||
        name.startsWith("process") && name.endsWith("Resources") ||
        name == "preBuild"
    ) {
        dependsOn(decodeIconAssets)
    }
}

android {
    namespace = "com.chronicproductions.launcher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.chronicproductions.launcher"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets {
        getByName("main") {
            res.srcDir(iconResDir.get().asFile)
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
