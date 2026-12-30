plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    // [暫定] applicationId / namespace は AP-02 で未確定。候補の 1 つを仮置き。
    //        公開後は変更できないため、配布前に必ず確定すること。
    namespace = "com.dendentel.app"
    // [暫定] SDK 版は AP-04 の推奨値（min26 / target36 / compile36）。未承認。
    compileSdk = 36

    defaultConfig {
        applicationId = "com.dendentel.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 78
        versionName = "0.9.40"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // 署名鍵（B-6）は未確定のため、現段階ではデバッグ APK のみを CI で生成する。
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
    packaging {
        resources {
            // JavaMail（android-mail と android-activation）が同じ名前のお知らせファイルを
            // どちらも持っているため、1 つだけ入れる（D-075）。
            excludes += setOf("META-INF/NOTICE.md", "META-INF/LICENSE.md")
        }
    }

    testOptions {
        unitTests {
            // android.util.Log などは PC 上の単体テストでは動かない。
            // 例外を投げる代わりに既定値を返させる（D-067）。
            isReturnDefaultValues = true
        }
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // 録音とノイズ抑制（D-062）
    implementation(project(":audio-recorder"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    // 日次の自動バックアップ（D-073）
    implementation(libs.androidx.work.runtime.ktx)
    // メールの自動送信（D-075）
    implementation(libs.javamail.android)
    implementation(libs.javamail.activation)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
