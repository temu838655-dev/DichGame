plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("kotlin-parcelize")
}

// Số bản dựng do GitHub Actions truyền vào (-PbuildNo=<số lần chạy>), build ở máy thì là 0.
val buildNo = (project.findProperty("buildNo") as String?)?.toIntOrNull() ?: 0
// -PnoNative bỏ qua việc dựng engine Remote Play (nặng, mất vài chục phút): dùng cho bản thử giao diện trên máy ảo x86.
val withNative = !project.hasProperty("noNative")

// Thư viện đọc giọng offline (sherpa-onnx, Apache-2.0). File .aar khá nặng nên không để trong git:
// Gradle tự tải về thư mục app/libs/ ở lần build đầu tiên.
val sherpaVersion = "2.0.1"
val sherpaAar = layout.projectDirectory.file("libs/sherpa-onnx-static-link-onnxruntime-$sherpaVersion.aar").asFile
val downloadSherpa by tasks.registering {
    outputs.file(sherpaAar)
    onlyIf { !sherpaAar.exists() }
    doLast {
        sherpaAar.parentFile.mkdirs()
        val url = uri("https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaVersion/${sherpaAar.name}").toURL()
        val part = File(sherpaAar.path + ".part")
        url.openStream().use { input -> part.outputStream().use { output -> input.copyTo(output) } }
        check(part.length() > 1_000_000) { "Tải thư viện sherpa-onnx lỗi" }
        part.renameTo(sherpaAar)
    }
}

android {
    namespace = "com.dichgame.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.dichgame.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 20 + buildNo
        // -PappVersionName=x.y.z do workflow "Bản chính thức" truyền vào; không có thì dùng số theo bản dựng.
        versionName = (project.findProperty("appVersionName") as String?)?.takeIf { it.isNotBlank() }
            ?: if (buildNo > 0) "2.0.$buildNo" else "2.0"
        buildConfigField("int", "BUILD_NO", "$buildNo")
        // Bản đưa lên Google Play (buildType "play"): không có bộ tự cập nhật và quyền cài APK.
        buildConfigField("boolean", "PLAY_BUILD", "false")
        // Engine Remote Play (chiaki-ng) chỉ dựng cho chip arm64 (gần như mọi điện thoại hiện nay).
        // Bản armeabi-v7a và x86_64 vẫn chạy bình thường nhưng không có phần chơi PS5 trong app.
        externalNativeBuild {
            cmake {
                abiFilters("arm64-v8a")
                arguments(
                    "-DCHIAKI_ENABLE_TESTS=OFF",
                    "-DCHIAKI_ENABLE_CLI=OFF",
                    "-DCHIAKI_ENABLE_GUI=OFF",
                    "-DCHIAKI_ENABLE_SETSU=OFF",
                    "-DCHIAKI_ENABLE_ANDROID=ON",
                    "-DCHIAKI_ENABLE_FFMPEG_DECODER=OFF",
                    "-DCHIAKI_ENABLE_PI_DECODER=OFF",
                    "-DCHIAKI_LIB_ENABLE_OPUS=OFF",
                    "-DCHIAKI_LIB_OPENSSL_EXTERNAL_PROJECT=ON",
                    "-DCHIAKI_LIB_JSONC_EXTERNAL_PROJECT=ON",
                    "-DCHIAKI_LIB_MINIUPNPC_EXTERNAL_PROJECT=ON",
                    "-DCHIAKI_ENABLE_STEAM_SHORTCUT=OFF",
                    "-DCHIAKI_ENABLE_STEAMDECK_NATIVE=OFF",
                    "-DANDROID_STL=c++_shared",
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"
                )
            }
        }
    }
    ndkVersion = "28.2.13676358"
    // Phần cập nhật trong app dùng chung với app TV (update-common/)
    sourceSets.getByName("main").java.srcDir("$rootDir/update-common/src")
    if (withNative) {
        externalNativeBuild {
            cmake {
                path = file("../third_party/chiaki-ng/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }
    // Ngoài file APK đủ mọi loại máy (universal) còn có file riêng cho từng loại chip, nhẹ hơn nhiều.
    // Máy điện thoại đời mới dùng bản arm64-v8a. Không đóng gói x86 32-bit (gần như không còn máy nào).
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }
    // Giữ khóa ký lịch sử tương thích các bản 1251+; Secrets có thể ghi đè khi đã cấu hình.
    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("KEYSTORE_FILE") ?: "$rootDir/keystore/dichgame.jks")
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: "dichgame123"
            keyAlias = System.getenv("KEY_ALIAS") ?: "dichgame"
            keyPassword = System.getenv("KEY_PASSWORD") ?: "dichgame123"
        }
    }
    // Khóa tải lên Google Play: chỉ nạp từ biến môi trường, không có giá trị mặc định và không bao giờ nằm trong repo.
    // Thiếu biến thì gói AAB ra không ký (workflow "Bản chính thức" từ chối chạy khi thiếu khóa).
    val playKeystore = System.getenv("PLAY_KEYSTORE_FILE")
    if (!playKeystore.isNullOrBlank()) {
        signingConfigs.create("play") {
            storeFile = file(playKeystore)
            storePassword = System.getenv("PLAY_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("PLAY_KEY_ALIAS")
            keyPassword = System.getenv("PLAY_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
        create("play") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            signingConfig = signingConfigs.findByName("play")
            buildConfigField("boolean", "PLAY_BUILD", "true")
        }
        // Debug dùng khóa debug mặc định do Android Gradle Plugin tạo.
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += "-opt-in=kotlin.ExperimentalUnsignedTypes"
    }
    buildFeatures {
        buildConfig = true
        prefab = true
    }
    packaging {
        jniLibs {
            excludes += "lib/x86/**"
            pickFirsts += "**/libc++_shared.so"
        }
        resources {
            excludes += setOf("META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES", "META-INF/AL2.0", "META-INF/LGPL2.1")
        }
    }
}

tasks.named("preBuild") { dependsOn(downloadSherpa) }

dependencies {
    implementation("com.github.mwiede:jsch:0.2.26")
    testImplementation("junit:junit:4.13.2")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mlkit:text-recognition-japanese:16.0.1")
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    implementation("com.google.mlkit:text-recognition-devanagari:16.0.1")
    // Giọng đọc offline: sherpa-onnx (file .aar tải tự động ở trên) + giải nén gói giọng .tar.bz2
    implementation(files(sherpaAar).builtBy(downloadSherpa))
    implementation("org.apache.commons:commons-compress:1.26.2")
    // Âm thanh độ trễ thấp cho Remote Play (engine chiaki-ng tìm thư viện này qua prefab)
    implementation("com.google.oboe:oboe:1.10.0")
    testImplementation("junit:junit:4.13.2")
    // org.json thật cho bài thử LgTv (trong test đơn vị, org.json của android.jar chỉ là bản rỗng)
    testImplementation("org.json:json:20231013")
}
