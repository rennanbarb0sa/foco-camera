import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.rennan.foco"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rennan.foco"
        minSdk = 29
        targetSdk = 35
        // O número da compilação do GitHub vira o versionCode: cada versão nova é sempre maior.
        versionCode = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 4
        versionName = "1.0.0-dev"
        // Só o processador dos celulares atuais (como o S24): deixa o APK bem menor.
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // Assinatura fixa: sem ela o Android recusa instalar uma versão por cima da outra.
    // A chave fica cifrada em assinatura/foco.jks.enc e só é aberta no GitHub com o segredo FOCO_SENHA.
    val chave = file("foco.jks")
    signingConfigs {
        create("foco") {
            if (chave.exists()) {
                storeFile = chave
                storePassword = System.getenv("FOCO_SENHA")
                keyAlias = "foco"
                keyPassword = System.getenv("FOCO_SENHA")
            }
        }
    }

    buildTypes {
        release {
            // R8: tira do APK o código que o app não usa (ícones, partes das bibliotecas).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "regras-r8.pro")
            signingConfig = if (chave.exists()) signingConfigs.getByName("foco") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    lint {
        // O CI roda o lint em todo envio; erro grave bloqueia a publicação.
        checkReleaseBuilds = false // o lint completo roda numa etapa própria do CI
        abortOnError = true
        warningsAsErrors = false
        xmlReport = false
        htmlReport = true
    }
    androidResources {
        noCompress += "task"
    }
}

// Baixa o modelo de gestos (mão aberta) do Google na primeira compilação.
val baixarModeloGestos by tasks.registering {
    val destino = file("src/main/assets/gesture_recognizer.task")
    outputs.file(destino)
    doLast {
        if (!destino.exists()) {
            destino.parentFile.mkdirs()
            val url = "https://storage.googleapis.com/mediapipe-models/gesture_recognizer/gesture_recognizer/float16/latest/gesture_recognizer.task"
            URI(url).toURL().openStream().use { entrada ->
                destino.outputStream().use { entrada.copyTo(it) }
            }
        }
    }
}
tasks.named("preBuild") { dependsOn(baixarModeloGestos) }

dependencies {
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("androidx.camera:camera-extensions:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    implementation("androidx.concurrent:concurrent-futures-ktx:1.2.0")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Rosto, sorriso e olhos (roda no aparelho, sem internet)
    implementation("com.google.mlkit:face-detection:16.1.7")
    implementation("com.google.mlkit:segmentation-selfie:16.0.0-beta6")
    // Mão aberta (roda no aparelho, sem internet)
    implementation("com.google.mediapipe:tasks-vision:0.10.14")

    testImplementation("junit:junit:4.13.2")
}
