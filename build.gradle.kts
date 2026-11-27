// build.gradle.kts ระดับโปรเจกต์: ประกาศ plugin ไว้ล่วงหน้า แต่ยังไม่เปิดใช้ (apply false)
// module ไหนต้องใช้ก็ไปเปิดใน build.gradle.kts ของตัวเอง (ดู app/build.gradle.kts)
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.hilt.android) apply false
}
