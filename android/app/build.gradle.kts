plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseSigningValues = listOf(
    providers.gradleProperty("ourrouteReleaseStoreFile")
        .orElse(providers.environmentVariable("OURROUTE_RELEASE_STORE_FILE")).orNull,
    providers.gradleProperty("ourrouteReleaseStorePassword")
        .orElse(providers.environmentVariable("OURROUTE_RELEASE_STORE_PASSWORD")).orNull,
    providers.gradleProperty("ourrouteReleaseKeyAlias")
        .orElse(providers.environmentVariable("OURROUTE_RELEASE_KEY_ALIAS")).orNull,
    providers.gradleProperty("ourrouteReleaseKeyPassword")
        .orElse(providers.environmentVariable("OURROUTE_RELEASE_KEY_PASSWORD")).orNull
)
val configuredReleaseSigningValues = releaseSigningValues.count { !it.isNullOrBlank() }
if (configuredReleaseSigningValues != 0 && configuredReleaseSigningValues != releaseSigningValues.size) {
    throw org.gradle.api.GradleException(
        "Release signing requires the keystore path, store password, key alias, and key password; provide all four or none."
    )
}
if (configuredReleaseSigningValues == releaseSigningValues.size &&
    !rootProject.file(requireNotNull(releaseSigningValues[0])).isFile
) {
    throw org.gradle.api.GradleException("The configured OurRoute release keystore file does not exist.")
}

android {
    providers.gradleProperty("ourrouteBuildDir").orNull?.let { layout.buildDirectory.set(file(it)) }
    namespace = "my.ourtech.route"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    defaultConfig { applicationId = "my.ourtech.route"; minSdk = 26; targetSdk = 36; versionCode = 9; versionName = "0.2.7"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    buildFeatures { compose = true }
    if (configuredReleaseSigningValues == releaseSigningValues.size) {
        signingConfigs {
            create("ourrouteRelease") {
                storeFile = rootProject.file(requireNotNull(releaseSigningValues[0]))
                storePassword = requireNotNull(releaseSigningValues[1])
                keyAlias = requireNotNull(releaseSigningValues[2])
                keyPassword = requireNotNull(releaseSigningValues[3])
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (configuredReleaseSigningValues == releaseSigningValues.size) {
                signingConfig = signingConfigs.getByName("ourrouteRelease")
            }
        }
    }
    packaging { jniLibs.excludes += setOf("**/libwg.so", "**/libwg-quick.so") }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17; isCoreLibraryDesugaringEnabled = true }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencyLocking {
    lockAllConfigurations()
}

configurations.configureEach {
    resolutionStrategy.activateDependencyLocking()
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.biometric:biometric:1.4.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("com.wireguard.android:tunnel:1.0.20260102")
    implementation("com.google.zxing:core:3.5.4")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
