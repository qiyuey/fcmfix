import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val miuixVersion = "0.9.5-rc06"
val libxposedVersion = "102.0.0"

android {
    namespace = "com.kooritea.fcmfix"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
            sdkExtension = 25
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.kooritea.fcmfix"
        minSdk = 29
        targetSdk = 37
        versionCode = 55
        versionName = "1.0.0-qiyuey"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val unifiedKeystore = file("${System.getProperty("user.home")}/.android/debug.keystore")
    val localKeystore = rootProject.file(".local/fcmfix.keystore")
    signingConfigs {
        if (unifiedKeystore.exists()) {
            create("local") {
                storeFile = unifiedKeystore
                storePassword = System.getenv("FCMFIX_STORE_PASSWORD") ?: "android"
                keyAlias = System.getenv("FCMFIX_KEY_ALIAS") ?: "androiddebugkey"
                keyPassword = System.getenv("FCMFIX_KEY_PASSWORD") ?: "android"
            }
        } else if (localKeystore.exists()) {
            create("local") {
                storeFile = localKeystore
                storePassword = System.getenv("FCMFIX_STORE_PASSWORD") ?: "fcmfix-local"
                keyAlias = System.getenv("FCMFIX_KEY_ALIAS") ?: "fcmfix"
                keyPassword = System.getenv("FCMFIX_KEY_PASSWORD") ?: "fcmfix-local"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfigs.findByName("local")?.let { signingConfig = it }
        }
        getByName("release") {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfigs.findByName("local")?.let { signingConfig = it }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs.keepDebugSymbols += "**/libandroidx.graphics.path.so"
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_26
        targetCompatibility = JavaVersion.VERSION_26
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        allWarningsAsErrors.set(true)
        jvmTarget.set(JvmTarget.JVM_26)
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:$libxposedVersion")
    implementation("io.github.libxposed:service:$libxposedVersion")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("org.jetbrains.compose.foundation:foundation:1.13.0")

    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-material-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-glass-android:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:$miuixVersion")

    testImplementation("junit:junit:4.13.2")
}
