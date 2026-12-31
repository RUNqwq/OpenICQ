plugins {
    id("com.android.application") version "8.13.2"
    id("org.jetbrains.kotlin.android") version "2.3.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20"
}

android {
    namespace = "org.runlove.oicq"
    compileSdk = 37
    defaultConfig {
        applicationId = "org.runlove.oicq"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    compileOnly(files(rootProject.file("../../!Homs/Tools/Xposed/api-102.0.0.aar")))
    val localServiceDir = providers.gradleProperty("xposedServiceDir").orNull
    if (localServiceDir == null) {
        implementation("io.github.libxposed:service:102.0.0")
    } else {
        implementation(files("$localServiceDir/service-102.0.0.aar", "$localServiceDir/interface-102.0.0.aar"))
    }
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("top.yukonga.miuix.kmp:miuix:0.8.8")
    implementation("androidx.window:window:1.5.0")
}

configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group?.startsWith("androidx.compose.") == true &&
            requested.group != "androidx.compose.material3" && requested.version?.startsWith("1.") == true) {
            useVersion("1.10.6")
        }
    }
}
