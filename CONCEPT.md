# Slip Tracker (Android): เอกสารคอนเซ็ปต์

> เอกสารส่งต่องานให้ Claude Code
> อัปเดตล่าสุด: 28 พ.ย. 2026
> สถานะ: **เฟส A–E1/E2 เสร็จแล้ว**, กำลังทำ **E3** (PR #17 รวมงานเฟส C–E รอ merge ขึ้น `main`) — รายละเอียดอยู่ใน [docs/ROADMAP.md](docs/ROADMAP.md)

---

## 1. ภาพรวม

แอป Android ที่อ่าน **สลิปโอนเงินจากคลังรูปในมือถือ** แล้วบันทึกเป็น **รายจ่ายรายวัน** ของผู้ใช้

- **ผู้ใช้:** เจ้าของเครื่องคนเดียว ใช้ติดตามรายจ่ายของตัวเอง (ไม่ใช่ระบบร้านค้าตรวจสลิปลูกค้า)
- **หลักการ:** ประมวลผลทั้งหมด **ในเครื่อง** ไม่ส่งรูปหรือข้อมูลออกนอกมือถือ ไม่ใช้ API ภายนอก ไม่มีค่าใช้จ่าย
  - บังคับในระดับระบบแล้ว: แอป **ไม่มีสิทธิ์ INTERNET** (ดูหัวข้อ 2) และ **ปิด Auto Backup** ขึ้น Google Drive
- **ไม่ต้องตรวจว่าสลิปจริงหรือปลอม** เพราะเป็นสลิปที่ผู้ใช้โอนเอง

```
คลังรูป ─► Photo Picker หรือ "หาสลิปในอัลบั้ม" ─► อ่าน QR + hash ไฟล์ (กันซ้ำ)
                                                    │
                                                    ▼
           OCR: ML Kit (ตัวเลข/ยอดเงิน/เวลา) + Tesseract ไทย (เดือนไทย/ชื่อผู้รับ)
                                                    │
                  ┌─────────────────────────────────┴──────────────────────────────────┐
                  ▼                                                                    ▼
   สแกนอัลบั้ม / "บันทึกที่เหลือทั้งหมด"                                         หน้ายืนยัน (ทีละใบ)
   (อ่านยอดได้ → บันทึกอัตโนมัติ / อ่านไม่ได้ → เก็บไว้ให้ตรวจเอง)                               │
                  └─────────────────────────────────┬──────────────────────────────────┘
                                                    ▼
                               Room DB ─► สรุปวันนี้ / รอเลือกหมวด / สรุปเดือน

เวลาโอน = วันเวลาบนสลิป (ML Kit + เดือนไทยจาก Tesseract) → EXIF ของรูป → เวลาของไฟล์ → เวลาปัจจุบัน
```

---

## 2. การตัดสินใจที่สรุปแล้ว

| เรื่อง | ตัดสินใจ | เหตุผล |
|---|---|---|
| แพลตฟอร์ม | **Android** อย่างเดียว | ผู้ใช้ใช้ Android |
| ภาษา / UI | **Kotlin + Jetpack Compose** | เป็นมาตรฐานของ Google, ML Kit รองรับ Android โดยตรง, โครงภาษาคล้าย C# ที่ผู้ใช้เคยใช้ |
| IDE | Android Studio (Quail 3 / 2026.1.3) | ฟรี เป็นเครื่องมือหลักของ Android |
| OCR | **Google ML Kit Text Recognition (Latin) แบบ bundled + Tesseract4Android (`tessdata_fast/tha.traineddata` + Otsu)** | ทำงานในเครื่อง 100% ไม่ต้องต่อเน็ต ML Kit อ่านตัวเลขแม่น ส่วน Tesseract เสริมเดือนไทยและชื่อผู้รับ |
| อ่าน QR | **Google ML Kit Barcode Scanning แบบ bundled** | เหตุผลเดียวกัน |
| ฐานข้อมูล | **Room** (SQLite บนมือถือ) | เป็นมาตรฐานของ Android |
| เก็บค่าตั้งค่า | **DataStore Preferences** | รุ่นใหม่ของ SharedPreferences อ่าน/เขียนนอก main thread และเป็น Flow (เก็บงบ, ชื่อบัญชีตัวเอง, เวลาสแกน, คิวรอตรวจ) |
| DI | **Hilt** (ผ่าน KSP) | มาตรฐานของ Android จัดการ `@Singleton` และฉีดเข้า `@HiltViewModel` อัตโนมัติ |
| เลือกรูป | **Android Photo Picker** (เลือกได้สูงสุด 20 ใบ) + ปุ่ม **"หาสลิปในอัลบั้ม"** | Photo Picker ไม่ต้องขอสิทธิ์ ส่วนสแกนอัลบั้มขอสิทธิ์ `READ_MEDIA_IMAGES` (หรือ `READ_EXTERNAL_STORAGE` บน Android 8–12) เฉพาะตอนกดปุ่ม ปฏิเสธได้ |
| สลับหน้าจอ | **Navigation Compose** (route แบบข้อความ) | มาตรฐานของ Compose, เรียนง่ายกว่าแบบ type-safe ที่ต้องเพิ่ม plugin |
| สิทธิ์อินเทอร์เน็ต | **ตัดออก** ด้วย `tools:node="remove"` | ML Kit พ่วง library ส่งสถิติ (`datatransport`) ที่เพิ่มสิทธิ์ INTERNET มาเอง |
| ทดสอบ | **Android Emulator บนคอม** (AVD `Pixel_SlipTracker_36`, Android 16) | ผู้ใช้ตกลงให้ทดสอบบนคอมได้ (image Android 17 crash บนเครื่องนี้ ดูหัวข้อ 9) |
| วิธีพัฒนา | **ทีละขั้นพร้อมอธิบาย** (ดูหัวข้อ 7) | ผู้ใช้ยังไม่เคยเขียนแอปมือถือ ต้องการเข้าใจและแก้โค้ดเองได้ |

### เวอร์ชันเครื่องมือ (ตรวจจากแหล่งทางการเมื่อ 21 พ.ย. 2026)

| เครื่องมือ | เวอร์ชัน | หมายเหตุ |
|---|---|---|
| Android Gradle Plugin | 9.3.3 | สูงสุดที่ Android Studio Quail 3 รองรับ (9.5 ใหม่กว่าแต่ Studio เปิดไม่ได้) / มี Kotlin ในตัว |
| Gradle | 9.5.1 | AGP 9.3 ต้องใช้ 9.5.0 ขึ้นไป |
| Kotlin (Compose compiler) | 2.4.21 | |
| compileSdk / targetSdk / minSdk | 37.1 / 37 / 26 | Compose 1.13 ต้อง compile กับ 37.1 ขึ้นไป |
| Compose BOM | 2026.11.01 | |
| Room / KSP | 2.8.5 / 2.3.14 | |
| ML Kit Barcode / Text Recognition | 17.3.0 / 16.0.1 | แบบ bundled |
| Tesseract4Android | 4.9.0 | OCR ภาษาไทยออฟไลน์ (`tessdata_fast/tha.traineddata`) |
| Navigation Compose | 2.10.2 | |
| DataStore Preferences | 1.3.0 | เก็บค่าตั้งค่าแบบ key-value |
| Hilt | 2.60.1 | DI ผ่าน KSP (รองรับ AGP 9.3) |
| androidx.biometric | 1.4.0 | ล็อกแอปด้วยลายนิ้วมือหรือรหัสหน้าจอของเครื่อง (F7) |
| Glance (appwidget) | 1.2.0 | Widget หน้าจอหลัก (F8) ใช้คู่กับ WorkManager 2.12.0 |
| `hilt-navigation-compose` | 1.4.0 | `hiltViewModel()` ใน Compose Navigation |

---

## 3. ข้อจำกัดสำคัญ: OCR ภาษาไทย

**ข้อเท็จจริงที่ตรวจแล้ว (เอกสาร ML Kit, พ.ย. 2026):** ML Kit Text Recognition v2 รองรับอักษรละติน จีน เทวนาครี ญี่ปุ่น และเกาหลี **ไม่รองรับภาษาไทย**

**ผลจากสลิปจริง (กรุงไทย 1 ใบ):** ตัวเลขอ่านถูก (`50.00`, `0.00`, `19:43`, `2569`) ส่วนคำไทยกลายเป็นตัวอักษรละตินมั่ว ๆ เช่น "จำนวนเงิน" → `auɔutūu`, "พ.ย." → `W.a.`, "บาท" → `Un` / `Uin` และอ่าน `1` ในรหัสอ้างอิงเป็น `l`

**แนวทางปัจจุบัน (เดิม v1 ออกแบบให้ไม่ต้องอ่านภาษาไทย ต่อมาเสริม Tesseract ไทยใน C3/E2):**

| ข้อมูล | ได้มาจาก |
|---|---|
| ยอดเงิน | ML Kit OCR หาตัวเลขรูปแบบเงิน แล้วเลือกบรรทัดที่สูงที่สุด **เฉพาะในบรรทัดที่เป็นตัวเลขเงิน** (ดูหัวข้อ 6) |
| วันเวลา | **วันเวลาที่พิมพ์บนสลิป** (ML Kit + อ่านเดือนไทยด้วย Tesseract จึงแทบไม่ต้องเดาเดือน) ถ้าไม่เจอค่อยใช้ EXIF → เวลาของไฟล์ → เวลาปัจจุบัน |
| กันบันทึกซ้ำ | `slipKey` = ข้อความใน QR (มีรหัสอ้างอิงของรายการอยู่ข้างใน) ถ้าไม่มี QR ใช้ SHA-256 ของไฟล์ |
| หมวดหมู่ | `CategorySuggester` เดาให้ (ตรงชื่อบัญชีตัวเอง → `โอนเข้าบัญชีตัวเอง`, เคยมีประวัติผู้รับ → หมวดล่าสุด, ไม่เคยมี → `ไม่ระบุ` แล้วผู้ใช้แก้ได้) |
| ชื่อผู้รับ | Tesseract + `ThaiSlipParser` เก็บในคอลัมน์ `receiver` (ผู้ใช้แก้ได้) |

### วิธีหาวันเวลาจากสลิป (`TxnTimeResolver`)
- **เดือนภาษาอังกฤษ** เช่น `21 Nov 26 17:45` หรือ **เดือนภาษาไทยที่ Tesseract อ่านได้** เช่น `20 พ.ย. 2569 - 19:43` → ได้วันเวลาครบ (ที่มา "วันเวลาบนสลิป")
- **เดือนภาษาไทยที่ยังอ่านไม่ได้** (กรณีส่วนน้อยที่ Tesseract พลาด) เช่น `20 W.a. 2569- 19:43` → ได้วัน ปี เวลา แต่ไม่รู้เดือน จึง**เดาเดือน**: เลือกเดือนล่าสุดที่ยังไม่เลยเวลาของไฟล์รูป (สลิปต้องถูกเซฟหลังโอนเสมอ) เผื่อนาฬิกาคลาด 10 นาที
- ปี พ.ศ. 4 หลักลบ 543 / ปี 2 หลัก: 60 ขึ้นไปถือเป็น พ.ศ. (69 → 2026) ต่ำกว่า 60 ถือเป็น ค.ศ. (26 → 2026)
- หน้ายืนยันแสดง "ที่มา" ของเวลาเสมอ (เช่น "วันเวลาบนสลิป (เดาเดือน)") และผู้ใช้แก้ได้

---

## 4. ขอบเขต MVP (v1) ✅ ครบแล้ว

1. **หน้าแรก:** ยอดรวมวันนี้ + รายการวันนี้ + ปุ่ม "เพิ่มสลิป" และ "สรุปเดือน"
2. **เลือกรูป:** Photo Picker เลือกได้หลายรูป (สูงสุด 20)
3. **ประมวลผลแต่ละรูป** (QR, OCR, เวลาไฟล์, hash ทำพร้อมกัน):
   - `slipKey = "qr:<ข้อความ>"` ถ้าไม่มี QR ใช้ `"sha256:<hash>"`
   - ถ้า `slipKey` มีในฐานข้อมูลแล้ว แสดง "สลิปนี้บันทึกแล้ว" พร้อมรายการเดิม แล้วไปใบถัดไป
   - OCR → เดายอดเงิน และวันเวลาบนสลิป
4. **หน้ายืนยัน (ทีละใบ):** รูปย่อ, ยอดเงิน (แก้ได้), วันเวลา + ที่มา (แก้ได้), หมวด (chips), หมายเหตุ → บันทึก / ข้าม และดูข้อมูลดิบ QR/OCR ได้
5. **บันทึกลง Room** จบคิวแล้วสรุปผล เช่น "บันทึก 3 ใบ (รวม 1,620.50 บาท) · ข้าม 1"
6. **หน้าสรุปเดือน:** ยอดรวม, แยกตามหมวด (พร้อม %), แยกรายวัน, เลื่อนดูเดือนก่อน/ถัดไปได้
7. **แก้ไข / ลบรายการ** จากหน้าแรกหรือหน้าสรุปเดือน (ลบต้องยืนยัน ลบแล้วเลือกสลิปเดิมบันทึกใหม่ได้)

### นอกขอบเขต v1 (ไว้ทำทีหลัง)
- ~~สแกนอัลบั้มแอปธนาคารอัตโนมัติ (ต้องขอสิทธิ์ `READ_MEDIA_IMAGES`)~~ ทำแล้ว (C5, บันทึกอัตโนมัติใน E1)
- ~~อ่านชื่อผู้รับภาษาไทย (Tesseract บน Android)~~ ทำแล้ว (C3, ปรับความแม่นใน E2)
- ~~จัดหมวดอัตโนมัติจากชื่อผู้รับ~~ ทำแล้ว (C4)
- ~~กราฟ, export CSV, backup~~ ทำแล้ว (C1, C2)
- ~~งบประมาณ~~ ทำแล้ว (C6) / รายรับ / แจ้งเตือนผ่าน notification ของระบบ

---

## 5. โมเดลข้อมูล (Room)

```kotlin
@Entity(tableName = "transactions", indices = [Index(value = ["slipKey"], unique = true)])
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val slipKey: String,          // "qr:..." หรือ "sha256:..." ใช้กันบันทึกซ้ำ
    val txnTime: Long,            // epoch millis
    val amountSatang: Long,       // ยอดเงินหน่วยสตางค์ เช่น 50.50 บาท = 5050
    val category: String = "ไม่ระบุ",
    val receiver: String? = null,
    val note: String? = null,
    val imageUri: String? = null, // URI ของรูปต้นฉบับ (อาจหมดอายุ ดูหัวข้อ 8)
    val createdAt: Long = System.currentTimeMillis(),
    val thumbnailFile: String? = null, // ชื่อไฟล์รูปย่อใน filesDir/thumbnails/ (v3)
)
```

- ชื่อคลาสเป็น `TransactionEntity` (ไม่ใช่ `Transaction`) เพราะชนกับ annotation `@Transaction` ของ Room
- insert ใช้ `OnConflictStrategy.IGNORE`: `slipKey` ซ้ำจะได้ `-1` ไม่เขียนทับของเดิม
- สรุปรายวันใช้ `GROUP BY strftime('%Y-%m-%d', txnTime / 1000, 'unixepoch', 'localtime')`

```kotlin
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val sortOrder: Int,
    val isSystem: Boolean,
    val budgetSatang: Long? = null, // งบรายเดือนหน่วยสตางค์ (F5) null = ยังไม่ตั้ง
)
```

หมวดเริ่มต้น (เติมผ่าน `AppDatabase.SEED_CALLBACK` ตอนสร้างฐานข้อมูลใหม่ และ `MIGRATION_3_4` ตอนอัปเกรด): อาหาร, เดินทาง, ช้อปปิ้ง, ที่พัก/บิล, การเรียน, อื่น ๆ, โอนเข้าบัญชีตัวเอง (`isSystem=true`, ไม่นับเป็นรายจ่าย), ไม่ระบุ (`isSystem=true`, อยู่ท้ายสุดเสมอ)

### เวอร์ชันของฐานข้อมูล
| version | เปลี่ยนอะไร | Migration |
|---|---|---|
| 1 | MVP: `amount REAL` (บาท, `Double`) | - |
| 2 | B3: `amountSatang INTEGER` (สตางค์, `Long`) เพราะ `Double` บวกทศนิยมแล้วคลาด (0.1 × 10 ≠ 1.0) | `MIGRATION_1_2`: สร้างตารางใหม่ → คัดลอกด้วย `CAST(ROUND(amount * 100) AS INTEGER)` → สลับตาราง → สร้าง index ใหม่ |
| 3 | A4: `thumbnailFile TEXT` (ชื่อไฟล์รูปย่อ) | `MIGRATION_2_3`: `ALTER TABLE ... ADD COLUMN` (รายการเก่าได้ค่า NULL = ไม่มีรูป) |
| 4 | F4: ตาราง `categories` (`name`, `sortOrder`, `isSystem`) สำหรับจัดการหมวดเอง (คง `transactions.category` เป็น `String` เดิม) | `MIGRATION_3_4`: สร้างตาราง `categories` → เติมหมวดเริ่มต้น 8 หมวด → ดึงหมวดจากรายการเดิมที่ไม่อยู่ในค่าเริ่มต้นต่อท้าย |
| 5 | F5: เพิ่มคอลัมน์ `budgetSatang INTEGER` (nullable) ในตาราง `categories` สำหรับงบรายหมวด (เปลี่ยนชื่อหมวดคงงบเดิมอัตโนมัติ / ลบหมวดลบงบตามไม่ย้ายไปหมวดปลายทาง) | `MIGRATION_4_5`: `ALTER TABLE \`categories\` ADD COLUMN \`budgetSatang\` INTEGER` |

- ปัจจุบันฐานข้อมูลเป็น **version 5** (เพิ่มคอลัมน์ `budgetSatang` ใน `categories` สำหรับ F5)

- โครงสร้างแต่ละเวอร์ชันอยู่ใน `app/schemas/` (Room Gradle plugin สร้างให้ ต้อง commit)
- `MigrationTest` ทดสอบด้วย `MigrationTestHelper` และทดสอบอัปเกรดแอปทับข้อมูลจริงบน emulator แล้ว ยอดตรงเดิมทุกรายการ
- แปลงข้อความ ↔ สตางค์ด้วย `AmountInput` โดยไม่ผ่าน `Double` เลย

---

## 6. วิธีหายอดเงินจากข้อความ OCR (`SlipParser`)

1. รวมทุกบรรทัดจาก OCR
2. หาตัวเลขรูปแบบเงิน: `[0-9]{1,3}(,[0-9]{3})+(\.[0-9]{2})?` หรือ `[0-9]{1,7}\.[0-9]{2}`
   - มี lookaround `(?<![0-9.,])` และ `(?![0-9])` กันการจับแค่บางส่วนของเลขยาว ๆ
   - เวลา (`19:43`), ปี (`2569`), เลขบัญชี, เลขอ้างอิง ไม่ถูกจับเพราะไม่มีจุดทศนิยมหรือลูกน้ำ
   - ไม่ต้องหาคำว่า "บาท" เพราะ OCR อ่านเป็น `Un` บ้าง `Uin` บ้าง
3. ตัดค่า `0.00` (ค่าธรรมเนียม)
4. เลือกค่าในบรรทัดที่ **สูงที่สุด** (`boundingBox`) ถ้าสูงเท่ากันเลือกค่ามากกว่า
   - **สำคัญ:** เทียบความสูงเฉพาะบรรทัดที่ผ่านข้อ 2 เท่านั้น สลิปกรุงไทยจริงมีไอคอน `e` (สูง 75) และคำไทยมั่ว ๆ (สูง 71) ที่สูงกว่าบรรทัดยอดเงิน (65)
5. เดิมผู้ใช้ต้องยืนยันทุกใบ ตั้งแต่ E1 สลิปจากการสแกนอัลบั้ม (และปุ่ม "บันทึกที่เหลือทั้งหมด") บันทึกอัตโนมัติเมื่ออ่านยอดได้ ส่วนใบที่อ่านยอดไม่ได้ต้องให้ผู้ใช้ตรวจเองเสมอ (ห้ามบันทึก 0 บาท) และแก้ไขภายหลังได้ทุกรายการ

เขียนเป็นฟังก์ชันล้วนใน `domain/` พร้อม unit test 15 ข้อ (รวมข้อความ OCR จริงจากสลิปกรุงไทย ที่เปลี่ยนรหัสอ้างอิง เลขบัญชี และชื่อเป็นค่าปลอมแล้ว)

**บทเรียนจาก prototype Python** ใช้ได้ถ้าเพิ่ม Tesseract ภาษาไทยใน v2:
- `\d` ใน regex จับเลขไทย (๐-๙) ด้วย ให้ใช้ `[0-9]` (ใช้แล้วใน v1)
- Tesseract มักอ่าน "ำ" เป็น "ํา" หรือ "้า" ต้อง normalize ก่อนหา label

---

## 7. แผนพัฒนาทีละขั้น (โหมดสอน)

แต่ละขั้นต้อง **รันได้** ก่อนไปขั้นต่อไป (บน emulator หรือมือถือ) และต้องอธิบายว่าโค้ดทำอะไร ทำไมถึงเขียนแบบนี้

| ขั้น | เป้าหมาย | สิ่งที่ได้เรียน | สถานะ |
|---|---|---|---|
| 0 | สร้างโปรเจกต์ Compose แล้วรันบน emulator | โครงสร้างโปรเจกต์, Gradle, การรันแอป | ✅ |
| 1 | ปุ่ม "เลือกรูป" → แสดงรูปที่เลือก | Composable, state, Photo Picker, Coil | ✅ |
| 2 | อ่าน QR จากรูป | dependency, ML Kit Barcode, coroutine | ✅ |
| 3 | OCR แสดงข้อความทั้งหมด | ML Kit Text Recognition, Text/Block/Line | ✅ |
| 4 | `parseAmount()` + unit test | ฟังก์ชันล้วน, regex, JUnit | ✅ |
| 5 | หาเวลาโอน (สลิป → EXIF → เวลาไฟล์) | ExifInterface, ContentResolver, java.time | ✅ |
| 6 | หน้ายืนยัน: แก้ยอดเงิน วันที่ หมวด | ฟอร์มใน Compose, ViewModel, StateFlow | ✅ |
| 7 | บันทึกลง Room, กันซ้ำด้วย `slipKey` | Room, DAO, KSP, Flow, instrumented test | ✅ |
| 8 | หน้าแรก: ยอดรวมวันนี้ + รายการ | LazyColumn, query ตามช่วงเวลา, flatMapLatest | ✅ |
| 9 | หน้าสรุปเดือน + แก้ไข / ลบ | Navigation, GROUP BY, combine, SavedStateHandle | ✅ |
| 10 | เลือกหลายรูป ยืนยันทีละใบ | คิว / state ที่ซับซ้อนขึ้น | ✅ |

### สถาปัตยกรรม (ตามที่ทำจริง)
```
SlipTrackerApp.kt, MainActivity.kt  ← @HiltAndroidApp / @AndroidEntryPoint
ui/      ← AppNavHost, AppViewModel, HomeScreen, HomeViewModel, SlipScreen, SlipViewModel,
           UncategorizedScreen, UncategorizedViewModel, MonthScreen, MonthViewModel,
           EditScreen, EditViewModel, SearchScreen, SearchViewModel, CategoryScreen, CategoryViewModel,
           YearScreen, YearViewModel, AppLock, AppLockViewModel, DataScreen, DataViewModel, TransactionForm, BudgetViews, Charts, Common, theme/Theme
widget/  ← Widget หน้าจอหลัก (Glance): SpendingWidget, WidgetState, WidgetUpdater
domain/  ← ฟังก์ชันล้วน (ทดสอบบนคอมได้): AmountInput, AutoImportSummary, AutoScanPolicy, BatchSummary,
           Budget, CategoryBudget, CategoryRules, CategorySuggester, ChartMath, Csv, ImageSizing, ModelFileCheck,
           AppLockPolicy, MonthComparison, TodayFlow,
           OcrModels, OtsuThreshold, OwnerNameLearner, SlipAlbumMatcher, SlipKey, SlipParser,
           ThaiDateFormat, ThaiSlipParser, TimeRange, TransactionFilter, TxnTime
data/    ← AppDatabase, Migrations, TransactionEntity, TransactionDao, TransactionRepository,
           CategoryEntity, CategoryDao, CategoryRepository,
           SettingsRepository, ThumbnailStore, BackupCodec, BackupManager
di/      ← AppModule (Hilt @Singleton: Database, DAO, Repository, CategoryRepository,
           ThumbnailStore, SettingsRepository, BackupManager, AlbumSlipScanner)
ml/      ← QrReader, TextReader, ThaiTextReader, ImageTimeReader, AlbumSlipScanner, SlipImporter
```

### Test
- **Unit test (รันบนคอม):** 210 ข้อ ใน `app/src/test` → `.\gradlew.bat :app:testDebugUnitTest` (GitHub Actions รันให้ทุก PR)
- **Instrumented test (รันบน emulator):** 45 ข้อ (DAO, Migration, รูปย่อ/ลบ/เลิกทำ, สำรอง/กู้คืน, Tesseract และ Compose UI) ใน `app/src/androidTest` → `$env:ANDROID_SERIAL = 'emulator-5554'; .\gradlew.bat :app:connectedDebugAndroidTest`
  (อย่ารันตอนมือถือจริงต่ออยู่โดยไม่ระบุ `ANDROID_SERIAL` เพราะ Gradle จะถอนแอปแล้วติดตั้งใหม่ ข้อมูลในแอปจะหาย; หรือรันเฉพาะ UI test ด้วย `adb -s emulator-5554 shell am instrument -w -e package com.chayakorn.sliptracker.ui com.chayakorn.sliptracker.test/androidx.test.runner.AndroidJUnitRunner`)

---

## 8. ข้อสันนิษฐาน และผลจากการทดสอบ

ทดสอบบน emulator ด้วยสลิปจริงกรุงไทย **1 ใบ** และสลิปจำลองที่สร้างเอง 3 ใบ
แล้วทดสอบบน **มือถือจริงของผู้ใช้** (Samsung Galaxy A52 5G, Android 14) ด้วยสลิปจริง **7 ใบจาก K PLUS (กสิกรไทย)** ผู้ใช้ยืนยันว่ายอดและวันที่ถูกทั้งหมด (A2)

| ข้อสันนิษฐาน | ผล | ทำอะไรต่อ |
|---|---|---|
| รูปจาก Photo Picker ยังมีข้อมูลวันเวลา | ❌ **ไม่จริงกับสลิปจริง** ไม่มี EXIF วันที่เลย MediaStore ไม่มี `datetaken` มีแค่เวลาของไฟล์ | อ่านวันเวลาบนสลิปด้วย OCR แทน (หัวข้อ 3) |
| เวลาที่รูปถูกบันทึก ≈ เวลาโอน | ❌ **ไม่จริงกับไฟล์ที่ได้มา** เวลาไฟล์ 21 พ.ย. 18:52 แต่โอนจริง 20 พ.ย. 19:43 (ไฟล์ชื่อเป็น UUID อาจผ่านการส่งต่อมา) | ใช้เวลาไฟล์แค่ช่วยเดาเดือน และเป็นทางเลือกสุดท้าย |
| ML Kit อ่านตัวเลขบนสลิปที่มีภาษาไทยปนได้แม่นพอ | ✅ ยอดเงิน วันที่ เวลา ถูกต้อง (แต่อ่าน `1` เป็น `l` ในรหัสอ้างอิง) | ใช้ QR เป็นตัวกันซ้ำ ไม่ใช้รหัสอ้างอิงจาก OCR |
| ยอดเงินคือตัวอักษรที่สูงที่สุด | ⚠️ ใช้ได้ **เฉพาะเมื่อเทียบในบรรทัดที่เป็นตัวเลขเงิน** | แก้ใน `SlipParser` แล้ว (หัวข้อ 6) |
| ML Kit อ่าน QR บนรูปสลิปได้ | ✅ อ่านได้ และใน QR มีรหัสอ้างอิงของรายการ บนมือถือจริงเลือกสลิปเดิมซ้ำ 3 ใบ → "ซ้ำ 3" ถูกต้อง | ใช้เป็น `slipKey` |
| แอปทำงานบนมือถือจริงได้ (ไม่ใช่แค่ emulator) | ✅ release arm64 (19.7 MB) บน Samsung A52 5G / Android 14: เปิดแอป 0.4 วินาที ไม่ขอสิทธิ์ใด ๆ ไม่มี crash สลิปจริง 7 ใบ ยอดและวันที่ (รวมเดือน) ถูกทั้งหมด | ทดสอบ Android เวอร์ชันเก่า (minSdk 26) บน emulator เพิ่ม |
| URI จาก Photo Picker เปิดซ้ำได้ภายหลัง | ❓ ยังไม่ได้ทดสอบ (v1 เก็บ `imageUri` ไว้แต่ยังไม่ได้แสดงรูปย้อนหลัง) | ถ้าจะโชว์รูปภายหลัง ต้องคัดลอกรูปย่อเก็บในแอป |
| รูปแบบสลิปแต่ละธนาคารต่างกัน | ✅ ใช้ได้แล้ว 2 ธนาคาร: **กรุงไทย** (1 ใบ บน emulator) และ **กสิกรไทย K PLUS** (8 ใบ บนมือถือจริง) มี test case ทั้งสองธนาคารแล้ว / K PLUS: OCR อ่านวันกับเดือนติดกัน (`1A.A. 69`) และมีแบนเนอร์ตัวใหญ่ท้ายสลิป | เพิ่ม test case เมื่อมีสลิปธนาคารอื่น (วางใน `real-slips/` ซึ่งถูก .gitignore ไว้) |

---

## 9. ข้อมูลผู้พัฒนา (สำหรับ Claude Code)

- นักศึกษาวิทยาการคอมพิวเตอร์ ปี 2 **ยังไม่เคยเขียนแอปมือถือ**
- เคยใช้ C# / WPF / .NET และ Python
- เครื่องพัฒนา: **Windows 11 + PowerShell**, มือถือ Android
- ต้องการ **เข้าใจโค้ดจนแก้และอธิบายเองได้** (ใช้เป็นผลงานตอนหาที่ฝึกงานด้วย)
- ตอบเป็นภาษาไทย ใช้ศัพท์เทคนิคภาษาอังกฤษพร้อมอธิบายเมื่อเจอครั้งแรก
- แยกข้อมูลที่ตรวจสอบแล้วกับข้อสันนิษฐานให้ชัด และห้ามอ้างว่ารันหรือทดสอบแล้วถ้ายังไม่ได้ทำ
- ตรวจเวอร์ชัน library ปัจจุบัน (ML Kit, Compose BOM, Room, AGP) จากเอกสารล่าสุดก่อนใส่ใน Gradle

### สภาพแวดล้อมทดสอบ
- ใช้ AVD **`Pixel_SlipTracker_36`** (Android 16 / API 36, Google Play, x86_64)
- **อย่าใช้** AVD `Pixel_SlipTracker` (Android 17 / API 37): `surfaceflinger` crash วนตลอดบนเครื่องนี้ ลองเปลี่ยน GPU mode แล้วไม่หาย
- รัน Gradle ด้วย JDK ของ Android Studio (`C:\Program Files\Android\Android Studio\jbr`)
- คีย์บอร์ด Gboard บน emulator อาจเด้งหน้าต่าง "Try out your stylus" มาแย่งตัวอักษร ให้กด Cancel

---

## 10. สิ่งที่มีอยู่แล้ว

- **GitHub repo:** `https://github.com/Chayakorn05/slip-tracker` (Private)
  - `main`: ปัจจุบันมีโค้ดถึง PR #16 + เอกสารนี้ + [README.md](README.md) (PR #17 รวมงานเฟส C–E รอ merge)
  - GitHub Actions (`.github/workflows/unit-tests.yml`) รัน unit test ทุกครั้งที่ push เข้า `main` และทุก Pull Request
- **Prototype Python** (`slip-tracker.zip`): CLI สแกนสลิปด้วย Tesseract + OpenCV + SQLite บนคอม
  ไม่ใช้ในแอป Android แต่มี logic ให้อ้างอิง: regex ยอดเงิน, การแปลงวันที่ไทย, การกันซ้ำด้วย QR, schema และ test case
  ทดสอบผ่าน 28 ข้อ แต่ทดสอบกับ **สลิปจำลองเท่านั้น** (ยังไม่ได้นำไฟล์นี้เข้ามาในโปรเจกต์ Android)

---

## 11. คำถามที่ยังเปิดอยู่

- ~~จะเก็บ repo เดิมหรือแยก repo ใหม่~~ → ใช้ repo เดิม วางโปรเจกต์ Android ที่ root
- ผู้ใช้ใช้แอปธนาคารอะไรบ้าง → ตรวจสอบชื่อโฟลเดอร์จริงบน Samsung A52 แล้ว: **`Pictures/K PLUS`**, **`Pictures/Krungthai NEXT`**, **`Pictures/MAKE by KBank`**, **`Pictures/PaoTang`**, **`Pictures/TrueMoney`** (ใส่รองรับทั้งหมดใน C5 แล้ว)
- ~~มือถือรุ่นอะไร~~ → Samsung Galaxy A52 5G (SM-A526B), Android 14, arm64

---

## 12. ข้อจำกัดที่รู้แล้ว / งานที่น่าทำต่อ

### ทำแล้วหลัง MVP
| PR | งาน |
|---|---|
| F8 | **Widget หน้าจอหลัก (`widget/SpendingWidget.kt`, `widget/WidgetState.kt`, `widget/WidgetUpdater.kt`, `domain/TodayFlow.kt`, `SlipTrackerApp.kt`, `MainActivity.kt`, `res/xml/spending_widget_info.xml`, `res/layout/spending_widget_preview.xml`):** Jetpack Glance 1.2.0 ขนาดเริ่มต้น 2×2 แสดงยอดใช้วันนี้และแถบงบเดือนนี้ ย่อเหลือแถวเดียวได้ (แสดงแค่ยอด) / อัปเดตโดยฟังตาราง `transactions` ผ่าน `InvalidationTracker` ของ Room ที่ระดับ Application จึงครอบคลุมทุกทางที่ข้อมูลเปลี่ยนโดยไม่ต้องแก้ `TransactionRepository` และฟังงบกับสวิตช์ล็อกแอปด้วย / ขึ้นวันใหม่ใช้ `AlarmManager.setWindow` แบบไม่ปลุกเครื่อง (ช้าได้ไม่เกิน 10 นาที ไม่ต้องขอสิทธิ์ exact alarm) มีรอบ 30 นาทีของระบบเป็นแผนสำรอง และรับ `TIME_SET`/`TIMEZONE_CHANGED` / **เปิดล็อกแอปอยู่จะแสดง "••••" และไม่อ่านยอดจากฐานข้อมูลเลย** และไม่ให้วางบนหน้าจอล็อก (`not_keyguard`) / แตะแล้วเปิดหน้าแรก ยกเว้นกำลังเพิ่มสลิปหรือแก้ไขรายการอยู่จะอยู่หน้าเดิม ไม่ให้สิ่งที่กรอกหาย / Glance ใช้ WorkManager จึงมีสิทธิ์ `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` เพิ่ม แต่ยังไม่มี `INTERNET` / รวม `today` flow ที่ซ้ำกันใน 3 ViewModel เป็น `todayFlow()` / test: `WidgetStateTest`, `SpendingWidgetContentTest` / ผล: unit 273 + instrumented 82 ผ่านทั้ง Android 16 และ 8.0 / **ลองบน emulator:** เพิ่ม แก้ ลบ เลิกทำ แล้วยอดบน widget ตรงกับหน้าแรก, ข้ามเที่ยงคืนขณะแอปถูกปิด → ยอดเปลี่ยนเองตอน 00:04, ล็อกแอป → ซ่อนยอด, โหมดมืด, release build ที่ผ่าน R8 วาด widget ได้ (Android 8.0) / ข้อจำกัด: ต่ำกว่า Android 12 widget เป็นมุมเหลี่ยม และหน้าเลือก widget แสดงไอคอนแอปแทนตัวอย่าง / ยังไม่ได้ลองบนมือถือจริง |
| F7 | **ล็อกแอป (`domain/AppLockPolicy.kt`, `ui/AppLock.kt`, `ui/AppLockViewModel.kt`, `MainActivity.kt`, `ui/DataScreen.kt`, `data/SettingsRepository.kt`):** สวิตช์ "ล็อกแอป" ในหน้า "ข้อมูล" (ค่าเริ่มต้นปิด) ใช้ `BiometricPrompt` ของ `androidx.biometric` 1.4.0 คือลายนิ้วมือหรือรหัสหน้าจอของเครื่อง ไม่มี PIN ของแอปเองและไม่เก็บรหัสใด ๆ / ชนิดการยืนยัน: Android 11 ขึ้นไปใช้ `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` ต่ำกว่านั้นใช้ `BIOMETRIC_WEAK or DEVICE_CREDENTIAL` เพราะเอกสารระบุว่าแบบ STRONG คู่กับรหัสหน้าจอใช้ไม่ได้บน API 28–29 / ล็อกเมื่อเปิดโปรเซสใหม่ หรือกลับเข้าแอปหลังออกไปเกิน 1 นาที (`MainActivity` เปลี่ยนเป็น `FragmentActivity` และย้าย `navController` ขึ้นมาเหนือหน้าล็อก ปลดล็อกแล้วกลับหน้าเดิม) / ตอนล็อกไม่วาดเนื้อหาแอปเลย / เปิดฟีเจอร์อยู่จะซ่อนภาพในหน้าแอปล่าสุดตลอด (Android 13 ขึ้นไปใช้ `setRecentsScreenshotEnabled(false)` ต่ำกว่านั้นใช้ `FLAG_SECURE`) / เปิดสวิตช์ต้องยืนยันตัวตนก่อน และเครื่องที่ไม่ได้ตั้งล็อกหน้าจอเปิดไม่ได้พร้อมบอกเหตุผล / ถ้าภายหลังผู้ใช้ลบล็อกหน้าจอของเครื่อง แอปจะปิดล็อกแอปให้เองพร้อมแจ้ง กันผู้ใช้เข้าแอปตัวเองไม่ได้ / test: `AppLockPolicyTest`, `LockContentTest` / ผล: unit 269 + instrumented 78 ผ่าน / **ลองบน emulator Android 16 (API 36) และ Android 8.0 (API 26):** ไม่มี PIN → เปิดสวิตช์ไม่ได้, ตั้ง PIN แล้วเปิดสวิตช์ → ยืนยัน PIN, ปิดแอปแล้วเปิดใหม่ → ล็อก, กดยกเลิก → ค้างที่หน้าล็อก, ปลดล็อก → กลับหน้าเดิม (เดือน พ.ย.), ออกไปไม่ถึง 1 นาทีไม่ล็อก เกิน 1 นาทีล็อก (ทดสอบบน API 36), หน้าแอปล่าสุดเป็นการ์ดว่าง, ลบ PIN ของเครื่อง → แอปปิดล็อกให้เองพร้อมข้อความ / Android 8.0 ใช้หน้ายืนยันรหัสของระบบ (ConfirmLockPassword) / ยังไม่ได้ลองบนมือถือจริงที่มีลายนิ้วมือ |
| F6 | **รายงานเปรียบเทียบ (`domain/MonthComparison.kt`, `domain/TimeRange.kt`, `domain/ThaiDateFormat.kt`, `data/TransactionDao.kt`, `ui/MonthScreen.kt`, `ui/MonthViewModel.kt`, `ui/YearScreen.kt`, `ui/YearViewModel.kt`, `ui/Charts.kt`, `ui/AppNavHost.kt`):** หน้าสรุปเดือนมีการ์ด "เทียบกับเดือนก่อน" (ต่างกันกี่บาท / กี่ % และหมวดที่เพิ่มขึ้นมากที่สุด) โดยถ้าเดือนนี้ยังไม่จบจะเทียบกับช่วงวันเดียวกันของเดือนก่อน (วันสุดท้ายไม่เกินความยาวเดือนก่อน เช่น 31 มี.ค. เทียบ 1–28 ก.พ.) พร้อมบอกช่วงบนจอ, ไม่แสดงสำหรับเดือนอนาคต / "เฉลี่ยวันละ" (เดือนปัจจุบันหารด้วยวันที่ผ่านไป) / ผู้รับที่จ่ายมากที่สุด 5 อันดับ (รวมชื่อด้วย `CategorySuggester.normalizeKey`) / หน้า "สรุปรายปี" ใหม่ (route `year/{year}`) แสดงยอดทั้งปี เฉลี่ยต่อเดือน กราฟแท่ง 12 เดือน (ปี พ.ศ.) และรายการ 12 เดือน แตะแท่งหรือแถวแล้วไปหน้าสรุปเดือนนั้น (route `month?ym=yyyy-MM`) / ทุกตัวเลขไม่นับ `โอนเข้าบัญชีตัวเอง` / ไม่เปลี่ยนโครงสร้างฐานข้อมูล (เพิ่มแค่ query รายเดือน) / test: `MonthComparisonTest` (เดือนก่อนไม่มีข้อมูล, เดือน 28/29/30/31 วัน, ข้ามปี, ปัดเศษ, รวมชื่อผู้รับ) + `ThaiDateFormatTest`, `TimeRangeTest`, `TransactionDaoTest`, `YearContentTest` / ผล: unit 262 + instrumented 76 ผ่าน / **ลองบน emulator:** ธ.ค. (วันที่ 4) เทียบ "1–4 ธ.ค. 2569 เทียบกับ 1–4 พ.ย. 2569" มากขึ้น 1,881.00 บาท (+741%) หมวดที่เพิ่มมากสุด "ไม่ระบุ" +1,602.00 และเฉลี่ยวันละ 533.75 บาท (4 วัน) ตรงกับที่คำนวณจากฐานข้อมูลเอง, พ.ย. ขึ้น "เดือนก่อนไม่มีรายจ่าย" และเฉลี่ย 303.42 บาท (30 วัน), ผู้รับที่โอนให้ 5 ครั้งรวมเป็นแถวเดียว 533.00 บาท, ม.ค. 2570 ไม่แสดงการ์ดเทียบ, หน้ารายปี 2569 รวม 11,237.50 บาท / 31 รายการ เฉลี่ยเดือนละ 936.46 บาท แตะแท่ง พ.ย. และแถว ธ.ค. ไปหน้าเดือนถูกต้อง / ยังไม่ได้ลองบนมือถือจริง |
| F5 | **งบรายหมวด (`domain/CategoryBudget.kt`, `data/CategoryEntity.kt`, `data/CategoryDao.kt`, `data/CategoryRepository.kt`, `data/Migrations.kt`, `ml/SlipImporter.kt`, `ui/CategoryScreen.kt`, `ui/MonthScreen.kt`, `data/BackupCodec.kt`):** เพิ่มคอลัมน์ `budgetSatang` (nullable) ใน `categories` (Room v5 + `MIGRATION_4_5`) ทำให้เปลี่ยนชื่อหมวดแล้วงบตามไปอัตโนมัติ และลบหมวดแล้วงบถูกลบตามไม่ย้ายไปหมวดปลายทาง / ตั้ง แก้ ลบ งบได้ที่หน้าจัดการหมวด (ห้ามตั้งให้หมวดระบบ) พร้อมคำเตือนแบบไม่บล็อกเมื่อผลรวมเกินงบรวมทั้งเดือน / หน้าสรุปเดือนแสดงส่วน "งบรายหมวด" เรียง OVER → NEAR → UNDER / เตือนหลังบันทึกสลิปเฉพาะหมวดที่มีรายจ่ายในชุดนั้นที่ถึง 80% หรือเกินงบ / สำรองเป็น `category_budgets.txt` (`name<TAB>budgetSatang`) ใน `.zip` (คง `FORMAT_VERSION = 1`) และกู้คืนเฉพาะหมวดที่ยังไม่มีงบ / test: `CategoryBudgetsTest` ใหม่ + เพิ่มใน `CategoryRulesTest`, `BackupCodecTest`, `AutoImportSummaryTest`, `MigrationTest` (4→5), `CategoryDaoTest`, `BackupManagerTest`, `CategoryContentTest` / ผล: unit 245 + instrumented 72 ผ่าน / **ลองบน emulator:** ติดตั้งทับข้อมูลเดิม (DB v4 → v5) ยอด พ.ย. 9,102.50 บาท / 22 รายการเท่าเดิม, ตั้งงบ "อาหาร" 500 + "เดินทาง" 9,000 แล้วหน้าต่างตั้งงบเตือน "รวมงบรายหมวดเกินงบรวมทั้งเดือน 1,500.00 บาท" (งบรวม 8,000), หน้าสรุป พ.ย. แสดง "อาหาร" 94% ใกล้หมดงบ เรียงก่อน "เดินทาง" 15%, เปลี่ยนชื่อหมวดที่มีงบแล้วงบตามไป, ลบแล้วเพิ่มชื่อเดิมกลับมาเป็น "ยังไม่ตั้งงบ", สแกนอัลบั้มเจอสลิปจำลองของผู้รับที่เรียนรู้หมวด "อาหาร" ไว้ → ข้อความสรุปต่อท้าย `ธันวาคม 2569 หมวด "อาหาร" เกินงบแล้ว 33.00 บาท (งบ 500.00 บาท)` (ยอด 533 บาท) โดยไม่เตือนงบรวมที่ยังใช้ 26% / ยังไม่ได้ติดตั้งทับบนมือถือจริง |
| F4 | **จัดการหมวดเอง (ทางเลือก 2 แบบตาราง: `data/CategoryEntity.kt`, `data/CategoryDao.kt`, `data/CategoryRepository.kt`, `data/Migrations.kt`, `domain/CategoryRules.kt`, `ui/CategoryScreen.kt`, `ui/CategoryViewModel.kt`):** คง `transactions.category` เป็น `String` เดิมและเพิ่มตาราง `categories` (Room v4 + `MIGRATION_3_4` + `AppDatabase.SEED_CALLBACK` เติม 8 หมวดเริ่มต้น และดึงหมวดตกค้างจาก `transactions` เดิมมาต่อท้าย) / เพิ่ม, แก้ชื่อ (อัปเดตทั้ง `categories` และ `transactions` ใน `@Transaction` เดียว), ลบพร้อมย้ายรายการ (รวมถึงรวมหมวด, ค่าเริ่มต้น `ไม่ระบุ`), และเรียงขึ้น-ลงโดย `ไม่ระบุ` อยู่ท้ายสุดและหมวดระบบ (`โอนเข้าบัญชีตัวเอง`, `ไม่ระบุ`) แก้/ลบไม่ได้ / ชิปหมวดในฟอร์ม, หน้า "รอเลือกหมวด", และหน้าค้นหาใช้รายชื่อสดจากฐานข้อมูล / สำรอง `categories.txt` ลง `.zip` (คง `FORMAT_VERSION = 1`) และกู้คืนแบบรวมโดยสร้างหมวดจากรายการที่กู้คืนด้วยสำหรับไฟล์สำรองรุ่นเก่า / สีและไอคอนเลื่อนไปทำทีหลังเพราะกราฟยังใช้สีเดียว / เขียน test (`CategoryRulesTest`, `BackupCodecTest`, `MigrationTest`, `CategoryDaoTest`, `BackupManagerTest`, `CategoryContentTest`, `TransactionFormTest`) / ผล: unit 236 + instrumented 64 ผ่าน / **ลองบน emulator:** ติดตั้งทับข้อมูลเดิม (DB v3 → v4) ยอด พ.ย. 9,102.50 บาท / 22 รายการเท่าเดิม หมวดเริ่มต้นครบพร้อมจำนวนรายการ, เพิ่มหมวด → ย้ายรายการเข้า → เปลี่ยนชื่อแล้วรายการเปลี่ยนตาม → ลบพร้อมย้ายไป "อาหาร" ยอดกลับครบ, เรียงลำดับแล้วชิปในหน้าเลือกหมวดเรียงตาม, ชื่อซ้ำกดบันทึกไม่ได้ / ยังไม่ได้ติดตั้งทับบนมือถือจริง |
| F3 | **สแกนสลิปใหม่อัตโนมัติตอนเปิดแอป (`domain/AutoScanPolicy.kt`, `ui/HomeViewModel.kt`, `ui/HomeScreen.kt`, `data/SettingsRepository.kt`, `ui/DataScreen.kt`, `ui/DataViewModel.kt`):** เมื่อหน้าแรกเข้าสู่ `ON_START` และได้รับสิทธิ์อ่านรูปแล้ว จะสแกนอัลบั้มธนาคารด้วย pipeline เดิมโดยไม่ขอสิทธิ์เพิ่ม และเว้นระยะอย่างน้อย 10 นาที (เก็บเวลาสแกนอัตโนมัติล่าสุดในหน่วยความจำเพื่อให้เปิดโปรเซสใหม่สแกนได้ทันที) / เงียบเมื่อไม่พบสลิปใหม่หรือเกิดข้อผิดพลาด แสดงสรุปเฉพาะเมื่อพบสลิปใหม่ / เพิ่มสวิตช์เปิด-ปิดในหน้า "ข้อมูล" (ค่าเริ่มต้น = เปิด) (กดได้ทั้งแถว TalkBack อ่านเป็นสวิตช์) / กดสแกนเองก็นับเป็นรอบล่าสุด ไม่สแกนอัตโนมัติซ้ำใน 10 นาที / test: `AutoScanPolicyTest` 8 ข้อ, unit 226 + instrumented 49 ผ่าน / **ลองบน emulator ด้วยสลิปจำลอง:** เปิดแอปใหม่ → บันทึกสลิปใหม่ให้เองพร้อมข้อความสรุป, สลับแอป/เปลี่ยนหน้าภายใน 10 นาที → ไม่สแกนซ้ำ, ปิดสวิตช์ → ไม่สแกน, ไม่มีสิทธิ์อ่านรูป → ไม่สแกนและไม่ถามสิทธิ์, เปิดกลับ/ให้สิทธิ์คืน → สแกนตามปกติ / ยังไม่ได้ลองบนมือถือจริง |
| test ไม่ลบข้อมูลจริง | **แก้ test ที่ลบข้อมูลจริงของแอป:** `BackupManagerTest` และ `ThumbnailRepositoryTest` ลบโฟลเดอร์ `filesDir/thumbnails` ของแอปจริงทุกครั้งที่รัน (เจอตอนลองบน emulator: รายการที่บันทึกแล้วขึ้น "ไม่มีรูปสลิป") และ `BackupManagerTest` ล้างงบรายเดือนจริง → `ThumbnailStore` รับโฟลเดอร์จาก constructor ได้ (ค่าเริ่มต้นเหมือนเดิม) ให้ test ใช้โฟลเดอร์ใน `cacheDir` ของตัวเอง และจำงบเดิมไว้คืนหลัง test / ตรวจแล้ว: ไฟล์ในโฟลเดอร์รูปย่อจริงและงบ 8,000 บาทยังอยู่หลังรัน test ครบ 49 ข้อ |
| F2 | **ค้นหาและกรองรายการ (`domain/TransactionFilter.kt`, `ui/SearchViewModel.kt`, `ui/SearchScreen.kt`):** กรองในชั้น Kotlin จาก `repository.observeAll()` โดย normalize ชื่อผู้รับ/หมายเหตุด้วย `CategorySuggester.normalizeKey` (ไม่สนคำนำหน้า/ช่องว่าง/ตัวพิมพ์เล็กใหญ่) + กรองหลายหมวด (รวม `ไม่ระบุ` และ `โอนเข้าบัญชีตัวเอง`), ช่วงวันที่ (พ.ศ., รวมวันปลายทาง), ช่วงยอดเงิน (`AmountInput`), สรุปยอดแยกรายจ่ายกับโอนเข้าบัญชีตัวเอง, เก็บเงื่อนไขใน `SavedStateHandle`, ทางเข้าจากหน้าแรกและหน้าสรุปเดือน (ส่งช่วงเดือนเริ่มต้นให้) + เพิ่ม `TransactionFilterTest` 8 ข้อ และ `SearchContentTest` 3 ข้อ / ผล: unit test 218 ข้อ + instrumented 49 ข้อผ่าน, ลองบน emulator: ค้น "test slip" / "testslip" เจอชื่อ "TEST SLIP", กรองหมวด + ยอดขั้นต่ำถูก, ยอดเดือน พ.ย. ในหน้าค้นหาตรงกับหน้าสรุปเดือน |
| F1 | **วัดความแม่นชื่อผู้รับกับชื่อจริง + อ่านบรรทัดผู้รับซ้ำ:** `tools/receiver_accuracy.py` เทียบผล `ThaiOcrBenchmarkTest` กับคำตอบจริง แบ่ง ตรงทุกตัว / ใกล้เคียง (Levenshtein ≤ 2 หลัง normalize แบบ CategorySuggester และตัดส่วนที่บัง `***`) / ผิด แยกตามธนาคาร พร้อมจัดกลุ่มสาเหตุ / หน้า `real-slips/bench/review.html` (ในเครื่อง ไม่ commit) ให้ผู้ใช้ตรวจคำตอบจริงทีละใบพร้อมรูป / **ก่อนแก้ (เกณฑ์เข้ม):** ถูก/ใกล้เคียง 74/142 (52%) — K PLUS 16/46, Krungthai 46/80; สาเหตุ: ชื่ออังกฤษที่ ML Kit อ่านไม่ได้ 37, OCR อ่านตัวอักษรไทยผิด 17, หยิบผิดบรรทัด 11, ว่าง 3 / ลอง `tessdata_best` ด้วยเกณฑ์นี้: 76/142 (ดีขึ้นแค่ 2 ใบ ช้ากว่า 3.7 เท่า → ไม่ใช้) / **แก้:** อ่านบรรทัดชื่อผู้รับซ้ำโดยตัดเฉพาะบรรทัด ขยาย 3 เท่า อ่านแบบบรรทัดเดียว (`ThaiTextReader.readLineRegion`) เฉพาะสลิปที่ไม่มีป้าย "ไปยัง" (Krungthai ที่มีป้ายแย่ลงถ้าอ่านซ้ำ) / **หลังแก้:** 84/142 (59%) ตรงทุกตัว 37 → 55, K PLUS 16 → 27/46, ใช้เวลาเพิ่มเฉลี่ย ~0.06 วินาทีต่อใบ / คำตอบจริงตอนนี้มาจาก AI อ่านรูป รอผู้ใช้ตรวจใน review.html แล้ววัดซ้ำ |
| เรียนรู้ชื่อเจ้าของ | **จับ "โอนเข้าบัญชีตัวเอง" จากชื่อผู้รับ โดยไม่ต้องกรอกอะไร (`domain/OwnerNameLearner.kt`):** ผู้ใช้ไม่อยากกรอกเลขบัญชี จึงเอาช่องกรอกเลขบัญชี (PR #20) ออก แล้วให้แอปเรียนรู้ชื่อเจ้าของจาก**ชื่อผู้โอน**ในสลิปที่บันทึก (สลิปในเครื่องเกือบทั้งหมดเป็นของเจ้าของโอนเอง) เก็บจำนวนครั้งใน DataStore รวมชื่อที่ OCR สะกดเพี้ยนเป็นกลุ่มเดียว (ต้องเจอ ≥ 3 ใบและ ≥ 30%) แล้วถ้าชื่อผู้รับตรงกับชื่อเจ้าของ (คล้ายกัน ≥ 0.8) เลือกหมวด "โอนเข้าบัญชีตัวเอง" ให้ หน้า "ข้อมูล" แสดงชื่อที่เรียนรู้และปุ่มล้าง / แนวคิดคล้ายเหมียวจด (KBTG) ที่เทียบชื่อผู้ส่งกับผู้รับบนสลิป / **แก้บั๊ก:** สลิปจ่ายบิล Krungthai 14 ใบ parser หยิบบรรทัดผู้โอนมาเป็นผู้รับ → `ThaiSlipParser.findSenderLineIndex` และห้ามใช้บรรทัดผู้โอนเป็นผู้รับ / **ผลกับสลิปจริง 142 ใบ:** เรียนรู้ชื่อเจ้าของถูก (พบ 128/129 ใบ), จับโอนเข้าบัญชีตัวเองถูก 10 ผิด 0 หลุด 2 (ก่อนแก้บั๊กจับผิด 14), ชื่อผู้รับแบบไทยปนอังกฤษถูก/ใกล้เคียง 3 → 8 ใบ |
| เลขบัญชีตัวเอง + TrueMoney | **จับ "โอนเข้าบัญชีตัวเอง" ด้วยเลขบัญชี (`domain/OwnAccountMatcher.kt`):** ชื่อตัวเองที่ OCR อ่านพลาดทำให้จับจากชื่อไม่ได้ จึงให้ผู้ใช้ใส่เลขบัญชี/เบอร์พร้อมเพย์ของตัวเอง (10 หลัก เก็บใน DataStore ในเครื่องเท่านั้น หน้า "ข้อมูล") แล้วเทียบกับเลขบัญชีที่ถูกบังบนสลิปทีละหลัก (`XXX-X-X1234-X`, `XXX-XXX-1234`, `XXX-X-XX123-4`) เฉพาะชุด**ล่าง**เมื่อสลิปมี 2 ชุด (สลิปที่มีชุดเดียวมักเป็นบัญชีผู้โอนเอง) / **TrueMoney:** ผู้รับอยู่บรรทัดแรกหลังลูกศร `<<<` (เดิมหยิบชื่อผู้โอนที่บังด้วย `***`) และไม่ใช้กฎชื่ออังกฤษบรรทัดเดียวกับสลิปแบบนี้ (เคยได้ที่อยู่ "Chang Wat Phayao,") / ผลกับคำตอบที่ถูก: TrueMoney โอนวอลเล็ต 0/3 → 3/3 (ตรงเป๊ะหรือใกล้เคียง) ธนาคารอื่นไม่เปลี่ยน / ยังเหลือ: TrueMoney จ่ายบิล 2 ใบ, เลขบัญชีตัวเองยังวัดกับข้อมูลจริงไม่ได้ (ไม่มีเลขบัญชีจริงในชุดคำตอบ) |
| ชื่ออังกฤษ | **วัดความแม่นจริงเทียบรูปสลิป 142 ใบ + ชื่อผู้รับภาษาอังกฤษ:** ให้ sub-agent ของ Claude อ่านคำตอบที่ถูกจากรูป (เก็บใน `real-slips/bench/truth_*.jsonl` ไม่ commit) แล้วเทียบกับผลของแอป / **ก่อนแก้:** ยอด 141/142, วันเวลา 139/142, ชื่อผู้รับไทยถูก/ใกล้เคียง 69 จาก ~83 แต่ชื่ออังกฤษ (59 ใบ ส่วนใหญ่ Krungthai PromptPay) ผิดทั้งหมด เพราะเอาชื่อจาก Tesseract ไทยอย่างเดียว / **แก้:** (1) วันที่สลิปจ่ายบิล K PLUS ที่เดือนอ่านมีตัวเลขปน (`6a.1. 69`) เคยได้วันที่ 1 → แก้ regex (2) `ReceiverResolver` ใหม่: Tesseract ส่งตำแหน่ง+confidence ของแต่ละบรรทัด ใช้ป้ายไทยหาตำแหน่งผู้รับ แล้วใช้ข้อความ ML Kit ตรงตำแหน่งนั้นเมื่อเป็นชื่ออังกฤษที่ ML Kit มั่นใจ ≥ 0.70 (confidence ของ Tesseract แยกไทย/อังกฤษไม่ได้ แต่ของ ML Kit แยกได้) + ถ้าทั้งสลิปมีบรรทัดชื่ออังกฤษที่ผ่านเกณฑ์ (มั่นใจ ≥ 0.75 ไม่ใช่ป้าย/รหัสอ้างอิง) อยู่บรรทัดเดียว ใช้บรรทัดนั้น (จำลองกับข้อมูลจริงก่อนเขียน: แก้ 13 ใบ พัง 0) / **หลังแก้:** วันเวลา 142/142, ชื่ออังกฤษถูก/ใกล้เคียง 20/32, ชื่อไทยเท่าเดิม / **ยังเหลือ:** ชื่อแบบไทยปนอังกฤษ 24 ใบ (ส่วนใหญ่ ML Kit อ่านชื่อไม่ออกเลย), TrueMoney 5 ใบ (ตำแหน่งชื่อต่างจากธนาคารอื่น) |
| A3.1 | **test case จากสลิปจริง 5 ธนาคาร + แก้ 2 บั๊กที่เจอ:** สร้าง `RealSlipRegressionTest` 12 ข้อ (K PLUS, Krungthai, MAKE, TrueMoney ธนาคารละ 3) จากผลอ่านจริงบน emulator โดยสคริปต์ปิดข้อมูลอัตโนมัติ (ทุกบรรทัดยกเว้นยอดเงินและวันเวลา ตัวอักษร→X ตัวเลข→0) และใช้เฉพาะสลิปที่ ML Kit กับ Tesseract อ่านยอดตรงกันและวันที่สอดคล้องกับไฟล์ / **บั๊ก 1:** สลิปเป๋าตังยอดเป็นจำนวนเต็ม (`50 บาท` → ML Kit อ่าน `50 unn`) หายอดไม่เจอ → `SlipParser` รับบรรทัดที่มีแค่จำนวนเต็ม + คำว่าบาทแบบที่ OCR อ่าน (`Un/Uin/unn/uNn/um/...`) / **บั๊ก 2:** Tesseract อ่านเดือนไทยผิดเป็นเดือนถัดไป (17 พ.ย. → ธ.ค.) → `TxnTimeResolver` ไม่เชื่อเดือนไทยที่ทำให้วันโอนอยู่หลังเวลาเซฟรูปเกิน 1 วัน แล้วเดาเดือนแทน / ผลวัดซ้ำ 142 ใบ: หายอดเจอ 97.9% → 99.3%, เดือนตรงกับไฟล์ 99.3% → 100% / สลิปที่ชื่อผู้รับตรงกับผู้โอนเหลือ 1 ใบ (กรุงไทย → กสิกรไทย คนละบัญชี น่าจะเป็นการโอนเข้าบัญชีตัวเองจริง) |
| E2 | **OCR ภาษาไทยแม่นขึ้นด้วยการปรับภาพ + จูน parser (วัดด้วยสลิปจริง 142 ใบ):** ปรับภาพเป็นขาวดำแบบ Otsu ก่อนส่ง Tesseract เป็นค่าเริ่มต้น / ลอง `tessdata_best` แล้วไม่ใช้ (ผลเท่ากันแต่ช้ากว่า 3.7 เท่า แอปใหญ่ขึ้น 6.5 MB) / บังคับอัปเดตไฟล์โมเดลเมื่อขนาดเปลี่ยน / จูน `ThaiSlipParser` สำหรับ Krungthai (ชื่อผู้รับอยู่บรรทัดถัดจาก "ไปยัง") และ K PLUS (ขยะหน้าคำนำหน้าชื่อ) + เดือนย่อแบบ `พุย.` / ผล: ชื่อผู้รับที่ดูถูกต้อง 61 → 137 จาก 142 ใบ, ต้องเดาเดือน 8 → 3 ใบ, เวลา ~440 ms/ใบเท่าเดิม / เพิ่ม `ThaiOcrBenchmarkTest` (ข้ามเองถ้าไม่มีรูปใน `/sdcard/Download/slipbench/`) รายละเอียดใน docs/ROADMAP.md |
| E1 | **บันทึกสลิปอัตโนมัติ (`ml/SlipImporter.kt`):** pipeline นำเข้าสลิป 1 ใบใช้ร่วมกันทั้งหน้ายืนยัน การสแกนอัลบั้ม และปุ่ม "บันทึกที่เหลือทั้งหมด" (เช็กซ้ำก่อนรัน OCR, อ่านยอดไม่ได้ → ไม่บันทึก) / สแกนอัลบั้มบันทึกให้เลยพร้อม progress และสรุป "บันทึกแล้ว X · รอเลือกหมวด Y · ซ้ำ Z · อ่านยอดไม่ได้ W" + เตือนงบ / ชิป "รอเลือกหมวด (n)" → หน้ารายการ `ไม่ระบุ` → bottom sheet แตะหมวดครั้งเดียว / ชิป "อ่านยอดไม่ได้ (n) — ตรวจเอง" เก็บ Uri ใน DataStore ถาวร / สแกนไล่จากเก่าไปใหม่และเลื่อนเวลาสแกนไปแค่ใบที่อ่านจริง (กันสลิปหายเมื่อติดเพดาน) / `ImageTimeReader` อ่าน `DATE_MODIFIED` ของ MediaStore เมื่อไม่มีเวลาอื่น / โค้ดส่วนใหญ่เขียนโดย Antigravity CLI แล้ว Claude ตรวจ แก้ compile error และบั๊ก 3 ข้อจากรีวิว ทดสอบ end-to-end บน emulator ด้วย release APK |
| #1 | MVP ขั้น 0–10 |
| #2 | GitHub Actions รัน unit test, `.gitattributes` (`gradlew` เป็น LF และ executable), README พร้อมภาพหน้าจอ |
| #3 | **Process death:** คิวสลิป ค่าในฟอร์ม และผลสรุป เก็บใน `SavedStateHandle` ทดสอบด้วย `adb shell am kill` แล้ว (พบว่าสิทธิ์อ่านรูปของ Photo Picker ยังอยู่หลัง process death บน Android 16) |
| #4 | **เงินเป็นสตางค์ (`Long`)** + Room migration 1→2 + `MigrationTest` |
| A4 | **ปิด Android Auto Backup** (`allowBackup="false"`): ระบบเคยสำรองฐานข้อมูลและรูปย่อขึ้น Google Drive ได้ ซึ่งขัดกับหลัก "ไม่ส่งข้อมูลออกนอกมือถือ" ตรวจแล้วด้วย `bmgr backupnow` → "Backup is not allowed" |
| A4 | **เก็บรูปย่อของสลิปในแอป** (ด้านยาว ≤ 1280 px, JPEG ~60 KB) แสดงในหน้าแก้ไข ลบรายการแล้วลบรูปด้วย ทดสอบแล้วว่าลบรูปต้นฉบับในคลังรูปทิ้ง ก็ยังเปิดดูสลิปได้ |
| C1 | **ส่งออก CSV / สำรอง / กู้คืนเป็นไฟล์** (หน้า "ข้อมูล") ผ่าน Storage Access Framework ไฟล์สำรองเป็น .zip (manifest + `transactions.csv` + รูปย่อ) กู้คืนแบบรวม ข้ามรายการซ้ำ กัน Zip Slip ทดสอบแล้ว: ล้างข้อมูลแอป → กู้คืน → ได้รายการและรูปย่อคืนครบ |
| C5 | **ปุ่ม "หาสลิปในอัลบั้ม" (`ml/AlbumSlipScanner.kt`, `domain/SlipAlbumMatcher.kt`):** เพิ่มปุ่มบนหน้าแรกที่ขอสิทธิ์ `READ_MEDIA_IMAGES` (Android 13+) / `READ_EXTERNAL_STORAGE` (`maxSdkVersion=32`, Android 8–12) เฉพาะตอนกดปุ่ม พร้อมกล่องอธิบายว่าค้นเฉพาะโฟลเดอร์สลิปธนาคารและแอปไม่มีสิทธิ์อินเทอร์เน็ต (ปฏิเสธก็ยังใช้ Photo Picker ได้เหมือนเดิม) / Query `MediaStore` เฉพาะโฟลเดอร์แอปธนาคาร (`K PLUS`, `Krungthai NEXT`, `MAKE by KBank`, `PaoTang`, `TrueMoney` ที่ตรวจจริงจาก Samsung A52 + ธนาคารไทยหลักอื่น ๆ) โดยครั้งแรกย้อนหลัง 30 วัน ครั้งถัดไปใช้เวลาสแกนล่าสุดใน DataStore (เผื่อทับซ้อน 5 นาที) ข้ามใบที่บันทึกแล้วด้วย `slipKey` และส่งเข้าคิวหน้ายืนยันโดยไม่เปิด Photo Picker (จำกัดชุดละ 20 ใบ) / ทดสอบบน emulator และติดตั้งทดสอบบนมือถือจริง Samsung A52 5G แล้ว (28 พ.ย. 2026) → ต่อยอดเป็นเฟส E1 (Auto-save) ใน `docs/ROADMAP.md` |
| C4 | **จัดหมวดอัตโนมัติจากชื่อผู้รับ + ชื่อบัญชีตัวเอง (`domain/CategorySuggester.kt`):** Query ประวัติ `(receiver, category)` ล่าสุดจากตาราง `transactions` เดิม (ไม่ต้องทำ migration) + เก็บรายชื่อบัญชีตัวเองใน DataStore (`SettingsRepository`, ตั้งค่าได้ในหน้า "ข้อมูล") / normalize ชื่อผู้รับโดยตัดคำนำหน้า (`นาย/นาง/นางสาว/น.ส./Mr./Ms.`), ยุบช่องว่าง/จุด/ดอกจัน และรวมสระ `ํา` → `ำ` (รองรับชื่อที่ธนาคารบังท้ายด้วย `***`) / ลำดับความสำคัญ: ตรงชื่อบัญชีตัวเอง → เลือก `โอนเข้าบัญชีตัวเอง`, เคยมีประวัติ → เลือกหมวดล่าสุดพร้อมข้อความ `"ที่มา: เลือกให้จากครั้งก่อน"` (ผู้ใช้เปลี่ยนได้เสมอ และแตะเลือกเองจะล้างป้ายที่มา) |
| C3 | **OCR ภาษาไทย (`tesseract4android 4.9.0` + `tessdata_fast/tha.traineddata` 1.02 MB):** ใช้ `ml/ThaiTextReader.kt` (ล็อกด้วย `Mutex`, ย่อรูปด้านยาว ≤ 1280 px, คัดลอก `tha.traineddata` ลง `filesDir` ครั้งแรก) รันคู่ขนานกับ ML Kit (ML Kit อ่านตัวเลข, Tesseract เสริมเดือนไทยและชื่อผู้รับ) + `domain/ThaiSlipParser.kt` (normalize `ํา` → `ำ`, รองรับเดือนย่อที่ติดสระล่างอย่าง `พ.ุย.`, ขยะไอคอนหน้าคำว่า `ไปยัง`, และเลขบัญชีที่อ่านเป็น `%%%`) / เก็บชื่อผู้รับในคอลัมน์ `receiver` เดิม (ไม่ต้องทำ migration) แสดงและแก้ได้ในหน้ายืนยัน หน้าแก้ไข และแถวรายการ / **ผลวัดจริงบน emulator (`Pixel_SlipTracker_36`):** เวลาอ่านต่อใบ ~354 ms (สลิปจำลองใน `ThaiTextReaderTest`), ขนาด release APK `arm64-v8a` = 27.92 MB (เดิม ~19.7 MB, +8.2 MB), `armeabi-v7a` = 20.30 MB, `x86_64` = 29.80 MB / สลิปจริงกรุงไทย 1/1 ใบใน release APK: อ่านเดือนไทยถูก (`20/11/2569 19:43`, ที่มา `วันเวลาบนสลิป` ไม่ใช่เดาเดือน) และดึงชื่อผู้รับไทยเติมในฟอร์มถูกต้อง / เพิ่มกฎ `-keep` JNI ของ Tesseract/Leptonica ใน `proguard-rules.pro` |
| D1 | **Hilt Dependency Injection:** เพิ่ม Hilt `2.60.1` (รองรับ AGP 9.3 + KSP) และ `hilt-navigation-compose 1.4.0` สร้าง `di/AppModule.kt` จัดการ `@Singleton` ของ `AppDatabase`, `TransactionDao`, `ThumbnailStore`, `TransactionRepository`, `SettingsRepository`, `BackupManager` / ใส่ `@HiltAndroidApp` ที่ `SlipTrackerApp` และ `@AndroidEntryPoint` ที่ `MainActivity` / ย้าย ViewModel ทั้ง 6 ตัวเป็น `@HiltViewModel` + `@Inject constructor` (เลิกใช้ `AndroidViewModel` และ `as SlipTrackerApp`) และใช้ `androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()` ใน Compose ทั้ง 6 จุด / ทดสอบ unit 102 + instrumented 35 ผ่าน และติดตั้ง release APK บน emulator อ่านสลิปด้วย ML Kit ได้ปกติ |
| D2 | **Compose UI test (10 ข้อ):** เพิ่ม `ui-test-junit4` (ใช้ `v2.createComposeRule` ของ Compose BOM 2026.11.01) และ `ui-test-manifest` ทดสอบส่วนวาดล้วน 3 จุดบน emulator: `HomeContentTest` (4 ข้อ: ยอดวันนี้ พ.ศ., การ์ดงบ+เกินงบ+TalkBack, โอนเข้าบัญชีตัวเอง, กดปุ่ม/แถว), `BudgetDialogTest` (3 ข้อ: ค่าผิดปุ่มปิด, ค่าถูกคืนสตางค์, ลบงบ), `TransactionFormTest` (3 ข้อ: วันที่ พ.ศ.+ที่มาเวลา, เลือก/ยกเลิกชิปหมวด, ตรวจยอดเงิน) ผ่านครบ 35/35 |
| D3 | **แสดงปีเป็น พ.ศ. (`ThaiDateFormat`):** รวมตัวจัดรูปแบบวันเวลาฝั่ง UI ไว้ที่ `domain/ThaiDateFormat.kt` (บวก 543 เอง + ชื่อเดือนไทยคงที่ ทำงานเหมือนกันตั้งแต่ Android 8 ถึง unit test) แสดง พ.ศ. ที่หน้าแรก (`27/11/2569`), หน้าสรุปเดือน (`พฤศจิกายน 2569`), หน้ายืนยัน, หน้าแก้ไข และข้อความเตือนงบ / ฐานข้อมูล, CSV ส่งออก และไฟล์สำรองยังเก็บเป็น ค.ศ. ตามมาตรฐานสากล |
| C6.1 | **เก็บงบรายเดือนในไฟล์สำรอง .zip:** เพิ่ม `BackupCodec.encodeManifest` / `decodeManifest` ใส่ `monthlyBudgetSatang=...` ใน `slip-tracker-backup.txt` ตอนกู้คืนใช้ `SettingsRepository.setMonthlyBudgetIfUnset` กู้งบเฉพาะเมื่อเครื่องยังไม่ได้ตั้ง (ไม่ทับงบเดิม) รองรับไฟล์สำรองเก่าที่ไม่มีบรรทัดนี้ และแสดงในข้อความผลกู้คืนว่ากู้งบคืนหรือคงงบเดิมไว้ |
| โอนเข้าบัญชีตัวเอง | **ไม่นับเงินโอนเข้าบัญชีตัวเองเป็นรายจ่าย** (ไอเดียจากคำถามในโพสต์ของแอปอื่น): เพิ่มหมวด `โอนเข้าบัญชีตัวเอง` (`OWN_TRANSFER`) ต่อท้ายหมวดเริ่มต้น รายการหมวดนี้ยังบันทึกและกันซ้ำตามปกติ แต่ไม่นับในยอดวันนี้ ยอดเดือน กราฟ % ของหมวด และงบ แสดงแยกเป็นบรรทัด "ไม่นับ..." ใช้หมวดแทนคอลัมน์ใหม่ จึง**ไม่ต้องทำ migration** / SQL รับชื่อหมวดที่ไม่นับเป็นพารามิเตอร์ (`:excludedCategory`) / หัวข้อรายวันคำนวณจากรายการ วันที่มีแต่ยอดโอนจึงยังแสดง / บันทึกแต่สลิปโอนจะไม่ขึ้นเตือนงบ |
| Android 8 | **ทดสอบบน Android 8.0 (API 26 = minSdk)** ด้วย emulator `Pixel_SlipTracker_26`: instrumented test ผ่าน 21/21 และลองด้วยมือ (เลือกสลิป → OCR → บันทึก, สรุปเดือน + งบ, ลบ + เลิกทำ, สำรอง → ล้างข้อมูล → กู้คืน, ส่งออก CSV) ผ่านทั้งหมด **เจอบั๊ก:** Android 8–10 ไม่มี Photo Picker AndroidX จึงเปิดหน้าเลือกไฟล์ DocumentsUI แทน และ Uri แบบนั้นไม่มีคอลัมน์ `DATE_TAKEN` แอปจึงหาเวลาไฟล์ไม่เจอแล้วใช้เวลาปัจจุบัน แก้ให้อ่าน `last_modified` ของ `DocumentsContract` เป็นลำดับสุดท้าย / แก้ข้อความยืนยันการลบที่ยังบอกว่า "กู้คืนไม่ได้" ทั้งที่มีเลิกทำแล้ว / Android 8 ไม่มี dynamic color แอปจึงใช้ชุดสีสำรอง (ม่วง) |
| C6 | **งบประมาณรายเดือน:** ตั้งงบ 1 ค่าใช้กับทุกเดือน (หน้าสรุปเดือน → "ตั้งงบรายเดือน") เก็บใน **DataStore Preferences** หน้าแรกและหน้าสรุปเดือนแสดงแถบงบ (ใช้ไปกี่ % / เหลือเท่าไร) ตั้งแต่ 80% ขึ้นคำว่า "ใกล้หมดงบ" เกินงบเป็นสีแดงพร้อมคำว่า "เกินงบ" (ไม่ใช้สีอย่างเดียว) หลังบันทึกสลิปครบชุด ข้อความสรุปจะเตือนเดือนที่ใช้ถึง 80% หรือเกินงบ **ไม่ใช้ notification ของระบบ** เพราะงบเปลี่ยนตอนผู้ใช้กำลังบันทึกในแอปเท่านั้น (แอปไม่มีงานเบื้องหลัง) notification จะเด้งตอนที่ผู้ใช้ดูแอปอยู่แล้ว และต้องขอสิทธิ์ `POST_NOTIFICATIONS` เพิ่ม |
| A3 | **test case สลิป K PLUS:** ดึงข้อความ OCR จริงจากมือถือ (ปิดชื่อ เลขบัญชี เลขอ้างอิง) เพิ่มใน `SlipParserTest` / `TxnTimeResolverTest` **เจอบั๊ก:** OCR อ่าน "1 ม.ค." เป็น `1A.A.` (ไม่มีช่องว่าง) regex เดิมบังคับช่องว่าง จึงหาวันที่บนสลิป K PLUS ไม่เจอ และใช้เวลาของไฟล์แทน (บังเอิญถูกเพราะ K PLUS เซฟสลิปทันที) แก้ให้ช่องว่างไม่บังคับ |
| A2 | **ทดสอบบนมือถือจริง:** ติดตั้ง release arm64 บน Samsung A52 5G (Android 14) ผ่าน USB debugging สลิปจริง 7 ใบจาก K PLUS ยอด/วันที่ถูกทั้งหมด กันซ้ำทำงาน ไม่มี crash (อ่านหน้าจอเป็นข้อความด้วย uiautomator ไม่แคปหน้าจอ ไม่เปิดคลังรูปของผู้ใช้) |
| C2 | **กราฟในหน้าสรุปเดือน:** กราฟแท่งรายวัน (วาดเองด้วย Canvas สีเดียว แท่งบาง มุมบนมน เส้นตาราง 1px ใส่ตัวเลขเฉพาะวันที่สูงสุด แตะแท่งเพื่อดูยอด แกน Y เลขกลม 1/2/3/4/5/6/8×10ⁿ) + แท่งสัดส่วนใต้แต่ละหมวด (เรียงมากไปน้อย ไม่ใช้กราฟวงกลม) มีคำอธิบายสำหรับ TalkBack ตรวจแล้วทั้งโหมดสว่างและมืด |
| B5 | **Release build:** R8 ย่อโค้ด + แยก APK ตามชนิด CPU → ~80 MB เหลือ ~20 MB (arm64) / sign ด้วยกุญแจจาก `keystore.properties` (ไม่ commit) ถ้าไม่มีใช้กุญแจ debug / CI build release ด้วย / **บทเรียน:** R8 ตัด constructor ของคลาส Registrar ของ ML Kit (สร้างด้วย reflection) ทำให้ release อ่าน QR/OCR ไม่ได้ แก้ด้วยกฎ `-keep` ใน `app/proguard-rules.pro` |
| B4 | **เลิกทำหลังลบ:** Snackbar "ลบแล้ว [เลิกทำ]" ~10 วินาที ลบแถวทันทีแต่เก็บรูปย่อไว้จนหมดเวลา เลิกทำได้เฉพาะรายการล่าสุด เปิดแอปแล้วเก็บกวาดไฟล์รูปย่อที่ไม่มีรายการใช้ (เก่ากว่า 1 ชั่วโมง) |

### ยังเหลือ

> รายละเอียดงานที่เหลือ (ขอบเขต วิธีทำ เกณฑ์ว่าเสร็จ และสิ่งที่ต้องตัดสินใจ) อยู่ใน [docs/ROADMAP.md](docs/ROADMAP.md) ส่วนนี้เป็นข้อจำกัดที่รู้แล้ว

- **test case เพิ่มเติม:** สลิป K PLUS แบบอื่น (จ่ายบิล, สแกน QR ร้านค้า) และธนาคารอื่น (SCB ฯลฯ)
- **ยังไม่ได้วัดความเร็วอ่านสลิปบนมือถือจริงแบบเป็นตัวเลข**
- **งบมีค่าเดียวทุกเดือน** ยังตั้งงบแยกรายหมวดหรือแยกรายเดือนไม่ได้ / แก้ยอดในหน้าแก้ไขจนเกินงบ จะเห็นแค่ที่แถบงบ ไม่มีข้อความเตือน
- **รายการที่บันทึกก่อน A4 ไม่มีรูปย่อ** (สร้างย้อนหลังไม่ได้ ถ้ารูปต้นฉบับเปิดไม่ได้แล้ว)
- **ไม่มี backup ขึ้น cloud (ตั้งใจ):** ผู้ใช้ต้องกด "สำรองข้อมูล" เองแล้วเก็บไฟล์ไว้ที่อื่น ยังไม่มีการเตือนให้สำรองเป็นระยะ
- **ไฟล์สำรองไม่ได้เข้ารหัส:** ใครได้ไฟล์ .zip ไปก็อ่านรายการได้ (ถ้าต้องการ ทำรหัสผ่านทีหลัง)
- **hash ไฟล์กันซ้ำได้เฉพาะไฟล์ที่เหมือนกันทุก byte** รูปเดียวกันที่ถูกบีบอัดใหม่ (ส่งผ่าน LINE) จะได้ hash ต่างกัน (สลิปที่มี QR ไม่มีปัญหานี้)
- **การเดาเดือน** อาจผิดถ้าเซฟสลิปไว้นานเกิน 1 เดือนแล้วค่อยเพิ่ม หรือเวลาไฟล์เพี้ยน
- **อ่านวันที่บนสลิปได้เฉพาะเมื่อวันที่กับเวลาอยู่บรรทัดเดียวกันใน OCR**
- **ตัวเลือกวันที่ (`DatePickerDialog`) ของ Material 3 แสดงปี ค.ศ.** ตามค่ามาตรฐานของไลบรารี (ปุ่มวันที่และทุกหน้าจอในแอปแสดง พ.ศ. แล้ว)
- **เลิกทำได้เฉพาะการลบล่าสุด** และถ้าหมุนจอระหว่าง Snackbar แสดง จะถือว่ายืนยันการลบ
- **ยังไม่มีกุญแจ release จริง** (ผู้ใช้ต้องสร้างเอง ดู README) ตอนนี้ release ใช้กุญแจ debug
- **release build ทดสอบด้วยมือ (emulator + มือถือจริง)** ไม่มี instrumented test ที่รันกับ release (ปัญหา R8 บางอย่างโผล่ตอนรันเท่านั้น)
- **`kotlinx-serialization-core` ถูกบังคับเป็น 1.8.1** (constraint ใน `app/build.gradle.kts`) เพื่อให้ `room-testing` ทำงาน ถ้าอัปเกรด Navigation หรือ Room ให้ตรวจว่ายังต้องใช้อยู่ไหม
