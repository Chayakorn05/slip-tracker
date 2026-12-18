// build.gradle.kts ของ module "app": ตั้งค่าตัวแอปจริง

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)  // ทำให้ module นี้ build เป็นแอป Android (.apk)
    alias(libs.plugins.kotlin.compose)       // Compose compiler: แปลง @Composable ให้ทำงานได้
    alias(libs.plugins.ksp)                  // KSP: อ่าน annotation ของ Room และ Hilt แล้วสร้างโค้ดให้ตอน compile
    alias(libs.plugins.room)                 // Room Gradle plugin: จัดการไฟล์ schema สำหรับ migration
    alias(libs.plugins.hilt.android)         // Hilt: สร้างโค้ด dependency injection (D1)
    // หมายเหตุ: AGP 9 มี Kotlin ในตัวแล้ว จึงไม่ต้องใส่ plugin org.jetbrains.kotlin.android
}

android {
    namespace = "com.chayakorn.sliptracker"  // package ของคลาส R และ BuildConfig
    // ใช้ API ของ Android 17 (37.1) ตอน compile เพราะ Compose 1.13 ต้องการ 37.1 ขึ้นไป
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.chayakorn.sliptracker"  // ID ของแอปบนเครื่อง (ห้ามซ้ำกับแอปอื่น)
        minSdk = 26        // Android 8.0 ขึ้นไปถึงจะติดตั้งได้
        targetSdk = 37     // แอปทดสอบกับพฤติกรรมของ Android 17 แล้ว
        versionCode = 1    // เลขเวอร์ชันสำหรับเครื่อง (เพิ่มทุกครั้งที่ปล่อยเวอร์ชันใหม่)
        versionName = "0.1.0"  // เลขเวอร์ชันที่คนเห็น

        // ตัวรัน test ใน src/androidTest (test ที่ต้องรันบน emulator/มือถือ)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // ----- การ sign แอป (B5) -----
    // ทุกแอปที่ติดตั้งบน Android ต้อง "เซ็น" ด้วยกุญแจ (keystore) ระบบใช้ลายเซ็นนี้ยืนยันว่าอัปเดตมาจากเจ้าของเดิม
    // กุญแจจริงเป็นของเจ้าของแอป ห้าม commit: เก็บที่อยู่และรหัสผ่านไว้ใน keystore.properties (อยู่ใน .gitignore)
    // ถ้ายังไม่มีไฟล์นี้ release จะใช้กุญแจ debug ไปก่อน (ใช้ทดสอบในเครื่องตัวเองได้ แต่ห้ามใช้ปล่อยแอปจริง)
    val keystorePropertiesFile = rootProject.file("keystore.properties")
    val hasReleaseKey = keystorePropertiesFile.exists()

    signingConfigs {
        if (hasReleaseKey) {
            val props = Properties().apply { keystorePropertiesFile.inputStream().use { load(it) } }
            create("release") {
                storeFile = rootProject.file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 = เครื่องมือย่อโค้ดตอน build release:
            // - isMinifyEnabled: ตัดคลาส/ฟังก์ชันที่ไม่ได้ใช้ทิ้ง และย่อชื่อให้สั้น (ไฟล์ .dex เล็กลงมาก)
            // - isShrinkResources: ตัดรูป/ข้อความใน res/ ที่ไม่ได้ใช้ (ต้องเปิด minify ด้วย)
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),  // กฎมาตรฐานของ Android
                "proguard-rules.pro",                                      // กฎเพิ่มของเรา (ถ้ามี)
            )
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    // ----- แยก APK ตามชนิด CPU (ABI) (B5) -----
    // ML Kit มีโค้ด native (C++) แยกตาม CPU 4 แบบ รวมกันกว่า 60 MB แต่มือถือแต่ละเครื่องใช้แค่แบบเดียว
    // จึงให้ build ออกมาเป็น APK แยกตาม CPU แล้วติดตั้งเฉพาะไฟล์ที่ตรงกับเครื่อง:
    //   arm64-v8a   = มือถือ Android เกือบทุกรุ่นในปัจจุบัน
    //   armeabi-v7a = มือถือรุ่นเก่า 32-bit
    //   x86_64      = emulator บนคอม
    // (ถ้าจะลง Google Play ใช้ App Bundle (.aab) แทน Play จะแยกให้เอง)
    splits {
        abi {
            isEnable = true
            reset()  // ล้างรายการเริ่มต้น แล้วระบุเฉพาะที่ต้องการ
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false  // ไม่ต้องทำ APK รวมทุก CPU อีกไฟล์
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // เก็บไฟล์โมเดล Tesseract (.traineddata) แบบไม่บีบอัดใน APK
    // เพื่อให้ assets.openFd(...) อ่านขนาดไฟล์จริงได้ทันทีสำหรับเช็ก cache-busting (E2)
    androidResources {
        noCompress += "traineddata"
    }
}

// Room จะเขียนโครงสร้างตารางของแต่ละเวอร์ชันเป็นไฟล์ JSON ไว้ที่ app/schemas/
// ต้อง commit ไฟล์เหล่านี้ เพราะ migration test ใช้เทียบว่าฐานข้อมูลเวอร์ชันเก่าหน้าตาเป็นอย่างไร
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)  // setContent { } สำหรับวาง Compose ใน Activity
    implementation(libs.androidx.lifecycle.viewmodel.compose)  // viewModel() ใน Composable
    implementation(libs.androidx.lifecycle.runtime.compose)    // collectAsStateWithLifecycle()
    implementation(libs.androidx.navigation.compose)           // NavHost: สลับหน้าจอ

    // Compose: BOM (Bill of Materials) กำหนดเวอร์ชันให้ library Compose ทุกตัวเข้ากันได้
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    // Coil: library แสดงรูปจาก Uri ใน Compose (AsyncImage) โดยโหลดรูปนอก main thread ให้เอง
    implementation(libs.coil.compose)

    // ML Kit Barcode Scanning: อ่าน QR จากรูป ประมวลผลในเครื่องทั้งหมด
    implementation(libs.mlkit.barcode.scanning)
    // ML Kit Text Recognition: OCR อ่านตัวอักษรละตินและตัวเลขจากรูป (ภาษาไทยอ่านไม่ได้)
    implementation(libs.mlkit.text.recognition)
    // Tesseract4Android: OCR ภาษาไทยแบบออฟไลน์ เสริม ML Kit เพื่ออ่านชื่อเดือนไทยและชื่อผู้รับ (C3)
    implementation(libs.tesseract4android)
    // ExifInterface ของ AndroidX: อ่าน EXIF จาก InputStream ได้ (ใช้กับ Uri ของ Photo Picker)
    implementation(libs.androidx.exifinterface)
    // ทำให้เขียน task.await() แทน callback addOnSuccessListener { } ได้
    implementation(libs.kotlinx.coroutines.play.services)

    // Room: ฐานข้อมูลในเครื่อง
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)       // ให้ DAO ใช้ suspend fun และ Flow ได้
    ksp(libs.androidx.room.compiler)             // สร้างโค้ด SQL จาก @Dao ตอน compile

    // DataStore: เก็บค่าตั้งค่าของผู้ใช้ (งบรายเดือน C6) แทน SharedPreferences
    implementation(libs.androidx.datastore.preferences)

    // Biometric: ล็อกแอปด้วยลายนิ้วมือหรือรหัสหน้าจอของเครื่อง (F7)
    implementation(libs.androidx.biometric)

    // Glance: widget หน้าจอหลัก (F8)
    implementation(libs.androidx.glance.appwidget)

    // Hilt: dependency injection สร้างและส่งต่อ Database/Repository ให้ ViewModel อัตโนมัติ (D1)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)  // hiltViewModel() ใน Compose Navigation

    // ใช้เฉพาะตอน debug: ทำให้ @Preview แสดงใน Android Studio และให้ Compose UI test เปิด Activity ได้
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // ใช้เฉพาะตอนรัน unit test (โฟลเดอร์ src/test) ไม่ถูกใส่ในแอปจริง
    testImplementation(libs.junit)

    // ใช้เฉพาะตอนรัน instrumented test บนเครื่อง Android (โฟลเดอร์ src/androidTest)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.room.testing)  // MigrationTestHelper: ทดสอบ migration
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)  // Compose UI test (D2)
    androidTestImplementation(libs.androidx.glance.appwidget.testing)  // ทดสอบหน้าตา widget (F8)

    // constraints = ไม่ได้เพิ่ม library ใหม่ แค่บอกว่า "ถ้ามี library นี้ ต้องใช้เวอร์ชันอย่างน้อยเท่านี้"
    // ปัญหา: แอปได้ kotlinx-serialization-core 1.7.3 มาจาก Navigation และ AGP บังคับให้ test ใช้เวอร์ชันเดียวกับแอป
    // แต่ room-testing ต้องใช้ kotlinx-serialization-json 1.8.1 ซึ่งต้องคู่กับ core 1.8.1
    // ถ้าไม่ยกเวอร์ชัน MigrationTest จะ crash ด้วย AbstractMethodError ตอนอ่านไฟล์ schema JSON
    constraints {
        implementation(libs.androidx.work.runtime) {
            because("Glance 1.2.0 ได้ WorkManager 2.7.1 (ปี 2021) มา ใช้รุ่นใหม่ที่รองรับ targetSdk ปัจจุบัน")
        }
        implementation(libs.kotlinx.serialization.core) {
            because("room-testing 2.8.5 ต้องใช้ kotlinx-serialization 1.8.1 แต่แอปได้ 1.7.3 มาจาก Navigation")
        }
    }
}
