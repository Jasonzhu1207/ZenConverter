import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val ffmpegKitLocalAar = file("libs/ffmpeg-kit-next-7.1.0.aar")
check(ffmpegKitLocalAar.isFile) {
    "Missing self-built FFmpegKitNext AAR at ${ffmpegKitLocalAar.path}. " +
        "Build the recorded arthenica/ffmpeg-kit-next package before Gradle sync."
}
val smartExceptionCommonLocalJar = file("libs/smart-exception-common-0.2.1.jar")
val smartExceptionJavaLocalJar = file("libs/smart-exception-java-0.2.1.jar")
val pdfBoxAndroidLocalAar = file("libs/pdfbox-android-2.0.27.0.aar")
val bouncyCastleProvLocalJar = file("libs/bcprov-jdk15to18-1.72.jar")
val bouncyCastlePkixLocalJar = file("libs/bcpkix-jdk15to18-1.72.jar")
val bouncyCastleUtilLocalJar = file("libs/bcutil-jdk15to18-1.72.jar")
val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localPropertiesFile.inputStream().use { localProperties.load(it) }
}

fun localProperty(name: String): String? =
    localProperties.getProperty(name)?.takeIf { it.isNotBlank() }

val appVersionName = providers.gradleProperty("zenconverter.versionName")
    .orElse(localProperty("ZENCONVERTER_VERSION_NAME") ?: "0.1.0")
val appVersionCode = providers.gradleProperty("zenconverter.versionCode")
    .orElse(localProperty("ZENCONVERTER_VERSION_CODE") ?: "1000001")
    .map { value -> value.toInt() }
check(pdfBoxAndroidLocalAar.isFile) {
    "Missing PDFBox-Android AAR at ${pdfBoxAndroidLocalAar.path}. " +
        "Download com.tom-roush:pdfbox-android:2.0.27.0 before Gradle sync."
}
check(
    bouncyCastleProvLocalJar.isFile &&
        bouncyCastlePkixLocalJar.isFile &&
        bouncyCastleUtilLocalJar.isFile
) {
    "Missing Bouncy Castle jars required by PDFBox-Android under app/libs."
}

android {
    namespace = "org.zenconverter.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.zenconverter.app"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode.get()
        versionName = appVersionName.get()
        buildConfigField("boolean", "ENABLE_GITHUB_UPDATES", "true")

        ndk {
            // Release APKs are arm64-only to match the native Office2PDF and
            // FFmpeg inputs while keeping the single APK smaller.
            abiFilters += "arm64-v8a"
        }
    }

    val releaseStoreFile = localProperty("RELEASE_STORE_FILE")
        ?.let { rootProject.file(it) }
        ?: rootProject.file("ZenConverter.jks")
    val releaseStorePassword = localProperty("RELEASE_STORE_PASSWORD")
    val releaseKeyAlias = localProperty("RELEASE_KEY_ALIAS")
    val releaseKeyPassword = localProperty("RELEASE_KEY_PASSWORD")
    val hasReleaseSigning =
        releaseStoreFile.isFile &&
            releaseStorePassword != null &&
            releaseKeyAlias != null &&
            releaseKeyPassword != null

    val playStoreFile = localProperty("PLAY_STORE_FILE")
        ?.let { rootProject.file(it) }
    val playStorePassword = localProperty("PLAY_STORE_PASSWORD")
    val playKeyAlias = localProperty("PLAY_KEY_ALIAS")
    val playKeyPassword = localProperty("PLAY_KEY_PASSWORD")
    val hasPlaySigning =
        playStoreFile?.isFile == true &&
            playStorePassword != null &&
            playKeyAlias != null &&
            playKeyPassword != null

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
        if (hasPlaySigning) {
            create("play") {
                storeFile = playStoreFile
                storePassword = playStorePassword
                keyAlias = playKeyAlias
                keyPassword = playKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        create("play") {
            initWith(getByName("release"))
            // Never fall back to the GitHub release key when Play signing is absent.
            signingConfig = null
            buildConfigField("boolean", "ENABLE_GITHUB_UPDATES", "false")
            if (hasPlaySigning) {
                signingConfig = signingConfigs.getByName("play")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        jniLibs {
            // Some vendor linkers fail RELRO setup when FFmpegKit libs are mmap'ed
            // directly from base.apk. Extracting them avoids that device-specific path.
            useLegacyPackaging = true
        }
        resources {
            // Exclude Bouncy Castle PQC parameter matrices and properties (~4.0 MB compressed APK saving)
            excludes += "org/bouncycastle/pqc/**"
            excludes += "org/bouncycastle/x509/CertPathReviewerMessages*.properties"
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/DEPENDENCIES"
            excludes += "META-INF/LICENSE-1DS"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    // Pin commonmark-java to 0.21.0: 0.22+ requires Java 11 APIs (e.g., List.of) unavailable on minSdk 26 without desugaring.
    implementation("org.commonmark:commonmark:0.21.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.21.0")
    implementation("org.commonmark:commonmark-ext-gfm-strikethrough:0.21.0")
    implementation("org.commonmark:commonmark-ext-autolink:0.21.0")
    implementation("org.commonmark:commonmark-ext-task-list-items:0.21.0")
    implementation("org.commonmark:commonmark-ext-yaml-front-matter:0.21.0")
    implementation(files(pdfBoxAndroidLocalAar))
    implementation(
        files(
            bouncyCastleProvLocalJar,
            bouncyCastlePkixLocalJar,
            bouncyCastleUtilLocalJar
        )
    )
    implementation(files(ffmpegKitLocalAar))
    if (smartExceptionCommonLocalJar.isFile && smartExceptionJavaLocalJar.isFile) {
        implementation(files(smartExceptionCommonLocalJar, smartExceptionJavaLocalJar))
    } else {
        implementation("com.arthenica:smart-exception-common:0.2.1")
        implementation("com.arthenica:smart-exception-java:0.2.1")
    }

    debugImplementation("androidx.compose.ui:ui-tooling")
}
