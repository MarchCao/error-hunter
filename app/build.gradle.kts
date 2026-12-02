plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "top.haice.errorhunter"
    compileSdk = 34

    defaultConfig {
        applicationId = "top.haice.errorhunter"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // CI 仪器测试：TCG 软模拟下安装 11MB APK（含 Compose/Room 的 dexopt）
    // 极慢，AGP 默认的 adb 超时（5 分钟）会在安装中途断开（run 46019892446、
    // 46085305077 两轮均在安装阶段 ShellCommandUnresponsiveException，
    // 约 6.5 分钟后失败，0 测试）。放宽到 15 分钟，让慢安装有机会完成；
    // 真机安装不受此影响（本来就快）。
    adbOptions {
        timeOutInMs = 15 * 60 * 1000
    }

    buildTypes {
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
        // B01 Lint 发现：java.time（LocalDate/ZoneId）在 minSdk 24 上是 NewApi 错误，
        // API 24/25 真机运行时会崩溃；用核心库脱糖使其在 API 24+ 可用。
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    // V0.2：导出 Room schema JSON（app/schemas），供迁移审查与回归核对。
    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.exifinterface)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.sqlite.jdbc)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.espresso.intents)
    // UiDevice（系统前台返回键）：sendKeyDownUpSync 需要 INJECT_EVENTS
    // 权限、测试进程没有（run 46125330942：SecurityException）；
    // UiAutomator 经 UiAutomation 注入，不需要该权限。
    androidTestImplementation(libs.androidx.test.uiautomator)
    // ui-test-junit4 在 version catalog 中无版本号、依赖 BOM 对齐；BOM 的 platform
    // 约束默认只进 implementation 配置，须在 androidTestImplementation 再声明一次，
    // 否则解析为 androidx.compose.ui:ui-test-junit4:（空版本）而失败。
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    // ui-test-junit4 只含 junit4 规则；onNodeWithText/onAllNodesWithText/assertDoesNotExist
    // 等在 ui-test artifact，asAndroidBitmap 在 ui-graphics artifact——须显式声明，
    // 否则 compileDebugAndroidTestKotlin 报 Unresolved reference（run 46008290865）。
    androidTestImplementation(libs.androidx.compose.ui.test)
    androidTestImplementation(libs.androidx.compose.ui.graphics)
    debugImplementation(libs.androidx.compose.ui.tooling.preview)
}
