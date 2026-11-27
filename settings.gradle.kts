// settings.gradle.kts: บอก Gradle ว่าโปรเจกต์ชื่ออะไร มี module อะไรบ้าง
// และจะดาวน์โหลด plugin/library จากที่ไหน

pluginManagement {
    repositories {
        google()            // Google Maven: AGP, AndroidX, ML Kit
        mavenCentral()      // Maven Central: Kotlin และ library ทั่วไป
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // ห้าม module ไปประกาศ repository เอง ให้ใช้ชุดเดียวกันจากตรงนี้
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }  // tesseract4android (C3)
    }
}

rootProject.name = "SlipTracker"
include(":app")
