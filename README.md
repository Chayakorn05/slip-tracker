# Slip Tracker

[![Unit tests](https://github.com/Chayakorn05/slip-tracker/actions/workflows/unit-tests.yml/badge.svg)](https://github.com/Chayakorn05/slip-tracker/actions/workflows/unit-tests.yml)

แอป Android ที่อ่าน **สลิปโอนเงิน** จากคลังรูปในมือถือ แล้วบันทึกเป็น **รายจ่ายรายวัน** ให้อัตโนมัติ
ประมวลผลทั้งหมด **ในเครื่อง** ไม่ส่งรูปหรือข้อมูลออกนอกมือถือ (แอปไม่มีสิทธิ์ใช้อินเทอร์เน็ตเลย)

*An Android app that turns Thai bank-transfer slips in your photo gallery into a daily expense log, fully on-device (no network permission).*

| หน้าแรก | ยืนยันสลิป | สรุปเดือน | แก้ไข / ลบ |
|---|---|---|---|
| ![หน้าแรก](docs/screenshots/home.png) | ![ยืนยันสลิป](docs/screenshots/confirm.png) | ![สรุปเดือน](docs/screenshots/month.png) | ![แก้ไข](docs/screenshots/edit.png) |

> ภาพหน้าจอใช้สลิปจำลอง ("DEMO BANK") ไม่ใช่ข้อมูลจริง

## ฟีเจอร์

- เลือกสลิปจาก **Photo Picker** ได้ครั้งละหลายใบ หรือกด **"หาสลิปในอัลบั้ม"** เพื่อดึงสลิปใหม่จากโฟลเดอร์แอปธนาคาร (`K PLUS`, `Krungthai NEXT`, `MAKE by KBank`, `PaoTang`, `TrueMoney` ฯลฯ) และข้ามใบที่บันทึกแล้วให้อัตโนมัติ (ขอสิทธิ์อ่านรูปเฉพาะตอนกดปุ่ม ปฏิเสธได้และยังใช้ Photo Picker ต่อได้ปกติ)
- อ่าน **QR**, **ตัวเลข (ML Kit)** และ **ภาษาไทย (Tesseract 4.9 + `tha.traineddata`)** บนสลิปแบบออฟไลน์ในเครื่อง
- **เดายอดเงิน เวลาโอน (รวมเดือนภาษาไทย) ชื่อผู้รับ / ร้านค้า และจัดหมวดอัตโนมัติ** (จำจากครั้งก่อนและรองรับชื่อบัญชีตัวเอง → "โอนเข้าบัญชีตัวเอง") แล้วให้ผู้ใช้ตรวจ/แก้ทีละใบก่อนบันทึก
- **กันบันทึกซ้ำ** ด้วยข้อความใน QR (มีรหัสอ้างอิงของรายการ) หรือ SHA-256 ของไฟล์
- **เก็บรูปย่อของสลิปไว้ในแอป** เปิดดูย้อนหลังได้ แม้ลบรูปต้นฉบับในคลังรูปไปแล้ว
- **Widget หน้าจอหลัก** แสดงยอดใช้วันนี้และงบเดือนนี้ (ซ่อนยอดเมื่อเปิดล็อกแอป)
- **ตรวจจับรายจ่ายประจำ** (ค่าหอ ค่าเน็ต subscription) จากประวัติสลิป แล้วบอกยอดรวมต่อเดือนโดยประมาณ
- **ส่งออก CSV** (เปิดใน Excel ได้) และ **สำรอง / กู้คืน** เป็นไฟล์ .zip ที่ผู้ใช้เลือกที่เก็บเอง
- หน้าแรกแสดง **ยอดใช้วันนี้**, หน้า **สรุปเดือน** มีกราฟแท่งรายวัน (แตะดูยอดได้) และแท่งสัดส่วนตามหมวด, **งบประมาณรายเดือน** (แถบงบที่หน้าแรก เตือนเมื่อใช้ถึง 80% หรือเกินงบ), หมวด **โอนเข้าบัญชีตัวเอง** ที่ไม่นับเป็นรายจ่าย, **แก้ไข / ลบ** รายการได้ (ลบแล้วกด **เลิกทำ** ได้)

## ทำงานอย่างไร

```
รูปสลิป ──┬─► QR (ML Kit) ────────────┐
         ├─► SHA-256 ของไฟล์ ─────────┴─► slipKey ─► เคยบันทึกแล้ว? ─► แจ้ง "บันทึกแล้ว"
         ├─► OCR (ML Kit Latin) ─┬─► SlipParser ─► ยอดเงิน
         │                       └─► TxnTimeResolver ─► เวลาโอน
         └─► EXIF / เวลาไฟล์ ─────────────┘
                                          ▼
                       หน้ายืนยัน (ผู้ใช้แก้ได้) ─► Room ─► สรุปวัน / เดือน
```

**ปัญหาหลัก:** ML Kit อ่านภาษาไทยไม่ได้ จึงออกแบบให้ไม่ต้องพึ่งคำไทยเลย

### สิ่งที่เรียนรู้จากสลิปจริง
ผมทดสอบกับสลิปจริงของธนาคารกรุงไทย แล้วพบว่าแผนแรกใช้ไม่ได้ 2 จุด

1. **ยอดเงินไม่ได้อยู่ในบรรทัดที่ตัวใหญ่ที่สุดเสมอไป**
   ไอคอนและคำไทยที่ OCR อ่านเป็นตัวอักษรมั่ว ๆ สูงกว่าบรรทัดยอดเงิน
   → `SlipParser` จึงกรองเฉพาะบรรทัดที่เป็นรูปแบบตัวเลขเงินก่อน แล้วค่อยเทียบความสูง
2. **เวลาของไฟล์รูปไม่ใช่เวลาโอน**
   ไฟล์ไม่มี EXIF วันที่ และเวลาของไฟล์คลาดจากเวลาโอนจริงเกือบ 1 วัน
   → `TxnTimeResolver` อ่านวันเวลาที่พิมพ์บนสลิปก่อน
   เดือนภาษาไทยที่ OCR อ่านไม่ออก (เช่น "พ.ย." → `W.a.`) จะเดาจากเวลาของไฟล์
   และแสดงที่มาของเวลาให้ผู้ใช้ตรวจเสมอ

รายละเอียดทั้งหมดอยู่ใน [CONCEPT.md](CONCEPT.md)

## สถาปัตยกรรม

MVVM + Repository + Hilt DI แบ่งเป็น 5 ส่วน

```
app/src/main/java/com/chayakorn/sliptracker/
├── ui/       Compose screens, ViewModel (StateFlow + @HiltViewModel), Navigation
├── domain/   ฟังก์ชันล้วน (Kotlin ล้วน ไม่มีคลาส Android) → ทดสอบบนคอมได้ทันที
│             SlipParser, TxnTimeResolver, SlipKey, TimeRange, AmountInput, BatchSummary, ThaiDateFormat
├── data/     Room: Entity, DAO (GROUP BY รายวัน/หมวด), Database, Repository, DataStore, BackupManager
├── di/       Hilt Module (AppModule) จัดการ Singleton ของฐานข้อมูลและ Repository
├── widget/   Widget หน้าจอหลัก (Jetpack Glance): ยอดวันนี้ + งบเดือนนี้
└── ml/       ตัวห่อ ML Kit และการอ่านไฟล์รูป: QrReader, TextReader, ImageTimeReader
```

## เทคโนโลยี

| ส่วน | ที่ใช้ |
|---|---|
| ภาษา / UI | Kotlin, Jetpack Compose (Material 3), Navigation Compose |
| สถาปัตยกรรม | ViewModel, StateFlow, Coroutines / Flow, Hilt 2.60 (DI via KSP) |
| ฐานข้อมูล | Room 2.8 (KSP) พร้อม migration และ schema export, DataStore Preferences, เงินเก็บเป็นสตางค์ (`Long`) |
| อ่านสลิป | ML Kit Barcode Scanning + Text Recognition (bundled), Tesseract4Android 4.9 (`tessdata_fast/tha.traineddata`), ExifInterface |
| แสดงรูป | Coil 3 |
| Build | Android Gradle Plugin 9.3 (built-in Kotlin), Gradle 9.5, version catalog |
| Test | JUnit 4 (unit), AndroidX Test + Compose UI Test (บน emulator), GitHub Actions |

minSdk 26 (Android 8.0, ทดสอบบน emulator แล้ว) / targetSdk 37

## Build และรัน

ต้องมี Android Studio (Quail 3 ขึ้นไป) และ JDK 17+

```powershell
# build debug APK
.\gradlew.bat :app:assembleDebug

# ติดตั้งลง emulator หรือมือถือที่ต่ออยู่
.\gradlew.bat :app:installDebug

# build release (ย่อโค้ดด้วย R8) ได้ APK แยกตามชนิด CPU ใน app/build/outputs/apk/release/
.\gradlew.bat :app:assembleRelease
```

| APK (release) | ใช้กับ | ขนาด |
|---|---|---|
| `app-arm64-v8a-release.apk` | มือถือ Android เกือบทุกรุ่น | ~28 MB |
| `app-armeabi-v7a-release.apk` | มือถือรุ่นเก่า 32-bit | ~20 MB |
| `app-x86_64-release.apk` | emulator บนคอม | ~30 MB |

(เดิมก่อนใส่ Tesseract `arm64` ~20 MB และก่อนเปิด R8 + แยก CPU ขนาด ~80 MB)

### กุญแจ sign แอป release
ถ้ายังไม่มีไฟล์ `keystore.properties` release จะ sign ด้วยกุญแจ debug (ใช้ทดสอบในเครื่องตัวเองได้)
ก่อนเอาไปใช้จริง ให้สร้างกุญแจของตัวเอง **เก็บไว้นอกโฟลเดอร์โปรเจกต์ และอย่าทำหาย** (ถ้าหาย จะอัปเดตแอปทับของเดิมไม่ได้):

```powershell
& "C:\Program Files\Android\Android Studio\jbrin\keytool.exe" -genkeypair -v -keystore "$env:USERPROFILE\keys\slip-tracker-release.jks" -alias sliptracker -keyalg RSA -keysize 4096 -validity 10000
```

แล้วสร้างไฟล์ `keystore.properties` ที่ root ของโปรเจกต์ (อยู่ใน `.gitignore` แล้ว จะไม่ถูก commit):

```properties
storeFile=C:/Users/<ชื่อผู้ใช้>/keys/slip-tracker-release.jks
storePassword=<รหัสผ่านที่ตั้ง>
keyAlias=sliptracker
keyPassword=<รหัสผ่านที่ตั้ง>
```

> แอปที่ sign ด้วยกุญแจต่างกันติดตั้งทับกันไม่ได้ ถ้าเครื่องมีแอปที่ sign ด้วยกุญแจ debug อยู่ ต้องสำรองข้อมูล ถอนแอป แล้วติดตั้งใหม่และกู้คืน

หรือเปิดโฟลเดอร์นี้ใน Android Studio แล้วกด ▶ Run

## Test

```powershell
# unit test 132 ข้อ (รันบนคอม ไม่ต้องใช้ emulator)
.\gradlew.bat :app:testDebugUnitTest

# instrumented test 41 ข้อ (Room, migration, รูปย่อ, เลิกทำการลบ, สำรอง/กู้คืนรวมงบ, Tesseract OCR, Compose UI 14 ข้อ)
# หมายเหตุ: อย่ารันคำสั่งนี้ตอนมือถือจริงต่ออยู่ (ข้อมูลในแอปจะถูกล้าง) ให้กำหนด ANDROID_SERIAL=emulator-5554
$env:ANDROID_SERIAL = 'emulator-5554'; .\gradlew.bat :app:connectedDebugAndroidTest

# หรือรันเฉพาะ Compose UI test ผ่าน adb บน emulator
adb -s emulator-5554 shell am instrument -w -e package com.chayakorn.sliptracker.ui com.chayakorn.sliptracker.test/androidx.test.runner.AndroidJUnitRunner
```

GitHub Actions รัน unit test และ build release ให้อัตโนมัติทุกครั้งที่ push เข้า `main` และทุก Pull Request

## ความเป็นส่วนตัว

- **ประมวลผลในเครื่องทั้งหมด:** ML Kit ใช้โมเดลที่อยู่ในแอป ไม่ต้องต่อเน็ต
- **แอปไม่มีสิทธิ์ `INTERNET`:** ML Kit พ่วง library ส่งสถิติการใช้งานที่เพิ่มสิทธิ์นี้มาให้เอง จึงตัดออกด้วย `tools:node="remove"` ใน [AndroidManifest.xml](app/src/main/AndroidManifest.xml)
- **ปิด Android Auto Backup:** ระบบจะไม่สำรองฐานข้อมูลและรูปสลิปขึ้น Google Drive (`android:allowBackup="false"`)
- **เข้าถึงคลังรูปแบบควบคุมได้:** ปุ่ม "เพิ่มสลิป" ใช้ Photo Picker (แอปเห็นเฉพาะรูปที่เลือกโดยไม่ขอสิทธิ์) ส่วนปุ่ม "หาสลิปในอัลบั้ม" ขอสิทธิ์อ่านรูปเฉพาะตอนผู้ใช้กดปุ่มและค้นเฉพาะโฟลเดอร์สลิปธนาคารเท่านั้น (ปฏิเสธสิทธิ์ได้)
- **ไม่มีสลิปจริงใน repo:** test ที่ใช้ข้อความ OCR จากสลิปจริงเปลี่ยนรหัสอ้างอิง เลขบัญชี และชื่อเป็นค่าปลอมแล้ว

## สถานะ

**MVP v1 ครบแล้ว** ทดสอบบน Android Emulator และ**มือถือจริง** (Samsung Galaxy A52 5G, Android 14) ด้วยสลิปจริงของกรุงไทยและกสิกรไทย (K PLUS) ยอดและวันที่ถูกทั้งหมด มี test case อัตโนมัติจากข้อความ OCR จริงของทั้งสองธนาคาร (ปิดข้อมูลส่วนตัวแล้ว)
ข้อจำกัดที่รู้แล้วอยู่ใน [CONCEPT.md หัวข้อ 12](CONCEPT.md#12-ข้อจำกัดที่รู้แล้ว--งานที่น่าทำต่อ) และแผนงานที่เหลืออยู่ใน [docs/ROADMAP.md](docs/ROADMAP.md)
