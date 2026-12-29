plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.android.application)
}

android {
    namespace = "co.adilson889.portugol.plugin"
    compileSdk = 36

    defaultConfig {
        applicationId = "co.adilson889.portugol.plugin"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0"
    }

    buildTypes {
        getByName("debug") { isMinifyEnabled = false }
        getByName("release") {
            isMinifyEnabled = true
            proguardFiles("proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets["main"].kotlin.directories.add("../core")
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    exclude("**/port/**", "**/*.kts")
}

dependencies {
    compileOnly(platform(libs.codeassist.plugin.bom))
    compileOnly("com.github.tyron12233.CodeAssist:plugin-api")
    compileOnly("com.github.tyron12233.CodeAssist:plugin-ui-api")
    compileOnly("com.github.tyron12233.CodeAssist:build-api")
    compileOnly("com.github.tyron12233.CodeAssist:language-api")
    compileOnly("com.github.tyron12233.CodeAssist:analysis-api")
    compileOnly("org.jetbrains.kotlin:kotlin-stdlib:2.4.20")
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    compileOnly("androidx.compose.runtime:runtime:1.11.2")
    compileOnly("androidx.compose.ui:ui:1.11.2")
    compileOnly("androidx.compose.foundation:foundation:1.11.2")
    compileOnly("androidx.compose.material3:material3:1.4.0")
}
