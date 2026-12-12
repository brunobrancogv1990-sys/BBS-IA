plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.bbs.ai"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bbs.ai"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "4.0.1"

        // NENHUMA chave de API entra no APK (exigência final do Bruno):
        // a chave do Gemini fica somente no servidor (backend). O app
        // conversa com o servidor usando um token pessoal, ou com uma
        // chave que o próprio Bruno colar nas Configurações.
    }

    // Assinatura FIXA (chave guardada como segredo no GitHub): sem ela,
    // cada compilação gerava uma assinatura nova e o Android recusava
    // atualizar por cima ("conflito com pacote já existente").
    signingConfigs {
        create("bbs") {
            val ks = file("bbs-release.p12")
            if (ks.exists()) {
                storeFile = ks
                storePassword = "bbs-ia-assinatura"
                keyAlias = "bbs"
                keyPassword = "bbs-ia-assinatura"
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("bbs")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.security:security-crypto:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Missões em segundo plano: execução persistente que sobrevive ao
    // fechamento da interface e retoma após interrupções/reinício.
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
