plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Launcher icon PNGs are stored base64-encoded in icon-assets.b64.txt
// (the GitHub push path is text-only) and decoded into res/ here,
// before AGP reads resources. Generated PNGs are gitignored.
System.out.println("::warning title=Diag::script evaluated")
gradle.buildFinished {
    failure?.let {
        System.out.println("::error title=Gradle failure::" + it.toString().replace("\n", " "))
        it.cause?.let { c ->
            System.out.println("::error title=Gradle cause::" + c.toString().replace("\n", " "))
        }
    }
}

run {
    val assets = file("icon-assets.b64.txt")
    val resDir = file("src/main/res")
    assets.readLines().filter { it.isNotBlank() }.forEach { line ->
        val target = resDir.resolve(line.substringBefore(':'))
        target.parentFile.mkdirs()
        target.writeBytes(
            java.util.Base64.getDecoder().decode(line.substringAfter(':'))
        )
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
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
