# แผนงานที่เหลือ (Roadmap)

รายละเอียดงานที่ยังไม่ได้ทำของ Slip Tracker ต่อจาก [CONCEPT.md](../CONCEPT.md)
งานที่ทำเสร็จแล้วดูได้ที่ CONCEPT.md หัวข้อ 12 ("ทำแล้วหลัง MVP") ส่วนข้อจำกัดที่รู้แล้วอยู่ในหัวข้อเดียวกัน

อัปเดตล่าสุด: 28 พ.ย. 2026 (เพิ่มแผนเฟส E จากผลใช้งานจริงบน Samsung A52 5G — ส่งต่อให้ Claude Code)

---

## ภาพรวม

| เฟส | เป้าหมาย | สถานะ |
|---|---|---|
| **A** ปิดงาน v1 ให้ใช้จริงได้ | ใช้กับมือถือจริงและสลิปจริง | ✅ ครบ (A1–A5) |
| **B** คุณภาพโค้ด | CI, เงินเป็นสตางค์, เลิกทำ, release build | ✅ ครบ (B1–B5) + ทดสอบ Android 8.0 แล้ว |
| **C** ฟีเจอร์ v2 | ฟีเจอร์ที่ผู้ใช้เห็น | ✅ ครบทุกข้อ (C1–C6, C6.1, โอนเข้าบัญชีตัวเอง) — ทดสอบบนมือถือจริงแล้ว |
| **D** เสริมสำหรับพอร์ต | สิ่งที่บริษัทมักถามถึง | ✅ ครบ (D1–D3) |
| **E** ปรับ UX และความแม่นจากผลใช้จริง | บันทึกสลิปอัตโนมัติ + อัปเกรด OCR ภาษาไทย + ซิงก์ GitHub | ⚪ พร้อมเริ่ม (ส่งต่อให้ Claude Code) |

### สรุปงานที่เหลือ

| รหัส | งาน | ขนาด | สถานะ / ต้องรออะไร |
|---|---|---|---|
| [E1](#e1-บันทึกสลิปอัตโนมัติ-auto-save-และจัดหมวดย้อนหลัง) | บันทึกสลิปอัตโนมัติตอนสแกน + หน้ารายการรอเลือกหมวด | M | **ทำได้เลย (งานด่วนสุด)** |
| [E2](#e2-อัปเกรด-ocr-ภาษาไทยและจูน-parser-กับสลิปจริง) | อัปเกรด OCR ภาษาไทย (`tessdata_best` + preprocessing) และจูน parser | M–L | **ทำได้เลย (ขั้นจูน parser ใช้สลิปจริงแบบ redact)** |
| [E3](#e3-ปิดงาน-release-อัปเดต-apk-และ-sync-github) | ทดสอบบนมือถือจริง + อัปเดต APK บน Drive + push/merge ขึ้น `origin/main` | S | **ทำหลัง E1–E2 เสร็จ** |
| [A3.1](#a31-test-case-สลิปแบบอื่น) | test case สลิปแบบอื่น / ธนาคารอื่น | S ต่อใบ | **สลิปจริงจากผู้ใช้ (ทำควบคู่ E2 ได้)** |
| [B5.1](#b51-กุญแจ-release-ของผู้ใช้) | กุญแจ release ของผู้ใช้ | S | **ผู้ใช้ทำเอง** |

ขนาดงาน: **S** = ไม่เกินครึ่งวัน · **M** = 1–2 วัน · **L** = หลายวัน ต้องทดลองก่อน

**ลำดับที่แนะนำให้ทำต่อ (เฟส E):**
1. **E1** Auto-save ตอนสแกนสลิป + รายการรอเลือกหมวด (`ไม่ระบุ`) + บันทึกที่เหลือทั้งหมด
2. **E2** อัปเกรด OCR ภาษาไทย (`tessdata_best` + cache-busting + preprocessing) + จูน `ThaiSlipParser` (หรือประเมิน PaddleOCR ONNX ถ้ายังไม่แม่นพอ)
3. **E3** Build release + ติดตั้งทดสอบบน Samsung A52 + อัปเดตไฟล์ Google Drive + push/merge ขึ้น GitHub & ตรวจ CI

**ลำดับที่ทำเสร็จแล้ว (เฟส C–D):**
1. ~~D3 + C6.1 รวมเป็น PR เดียว~~ ✅ ทำแล้ว
2. ~~D2 Compose UI test~~ ✅ ทำแล้ว
3. ~~D1 Hilt DI~~ ✅ ทำแล้ว (เฟส D ครบ)
4. ~~C3 OCR ภาษาไทย~~ ✅ ทำแล้ว
5. ~~C4 จัดหมวดอัตโนมัติ~~ ✅ ทำแล้ว
6. ~~C5 ปุ่มหาสลิปในอัลบั้ม~~ ✅ ทำแล้ว (เฟส C ครบทุกฟีเจอร์)

---

## เฟส E: ปรับปรุงจากผลใช้งานจริง (ส่งต่อให้ Claude Code)

> **บริบทส่งต่อสำหรับ Claude Code (ณ 28 พ.ย. 2026)**
> - **Branch ปัจจุบัน:** `feature/album-slip-scan` (`fe09bde`) — มี 6 local branches ซ้อนกันอยู่เหนือ `origin/main` (`6964594`) ที่ยังไม่ได้ push ขึ้น GitHub:
>   1. `feature/thai-year-budget-backup` (`505f58c`) — D3 + C6.1
>   2. `feature/compose-ui-test` (`18b400b`) — D2
>   3. `feature/hilt-di` (`e397e5a`) — D1
>   4. `feature/thai-ocr` (`a6b9858`) — C3
>   5. `feature/auto-categorize` (`b517a53`) — C4
>   6. `feature/album-slip-scan` (`fe09bde`, HEAD) — C5
> - **สถานะ Test ล่าสุด:** Unit test **132/132** ผ่าน (`:app:testDebugUnitTest`), Instrumented test **41/41** ผ่านบน emulator `Pixel_SlipTracker_36` (`emulator-5554`), `:app:assembleRelease` ผ่าน 0 warnings
> - **เครื่องมือบนเครื่อง:** Windows 11 + PowerShell 5.1 (คั่นคำสั่งด้วย `;` ไม่ใช่ `&&`), JDK ของ Android Studio (`C:\Program Files\Android\Android Studio\jbr`), `adb` ที่ `C:\Users\chaya\AppData\Local\Android\Sdk\platform-tools\adb.exe`
> - **คำเตือนสำคัญเรื่องอุปกรณ์:** มือถือจริง Samsung Galaxy A52 5G (`RZCR4002L7F`) อาจต่อ USB อยู่พร้อม emulator — **ห้ามรัน `:app:connectedDebugAndroidTest`** เพราะ Gradle จะติดตั้งและล้างข้อมูลแอปทุกเครื่องที่ต่ออยู่ ให้ติดตั้งและรัน instrumented test เฉพาะ emulator ด้วย `adb -s emulator-5554 install -r` และ `adb -s emulator-5554 shell am instrument ...` เท่านั้น
> - **APK ล่าสุดที่ส่งมอบแล้ว:** `app-arm64-v8a-release.apk` (27.92 MB) ติดตั้งลง Samsung A52 5G และอัปโหลดขึ้น Google Drive แล้ว (File ID: `15PeaMUbgpmBKxHCqpaIj21fbDj0aUbN0`)
> - **แนวทางแตก Branch:** แตก branch ใหม่ต่อจาก `feature/album-slip-scan` (เช่น `feature/auto-save-import` สำหรับ E1, `feature/thai-ocr-upgrade` สำหรับ E2)

---

### E1 บันทึกสลิปอัตโนมัติ (Auto-save) และจัดหมวดย้อนหลัง
**ทำไม (จากผลใช้งานจริง 28 พ.ย. 2026):** เวลาผู้ใช้กด "หาสลิปในอัลบั้ม" แล้วเจอสลิปใหม่หลายใบ แอปเปิดหน้ายืนยันบังคับให้กด "บันทึก" ทีละใบ ทำให้ช้าและเสียเวลา ผู้ใช้ต้องการให้แอปอ่านและบันทึกให้เลยโดยอัตโนมัติ แล้วค่อยมาเลือกหมวดหมู่หรือแก้ไขรายการทีหลัง

**ขอบเขต**
1. **แยก Pipeline นำเข้าสลิป 1 ใบให้ใช้ร่วมกันได้** (เช่น `ml/SlipImporter.kt` หรือ use case):
   - อ่าน QR + hash ไฟล์เช็กซ้ำ (`QrReader`, `SlipKey`, `TransactionRepository.existsBySlipKey`)
   - รัน ML Kit + Tesseract แบบคู่ขนาน (`TextReader`, `ThaiTextReader`) + แปลงยอด/เวลา/ชื่อผู้รับ (`SlipParser`, `ThaiSlipParser`, `TxnTimeResolver`)
   - เดาหมวดอัตโนมัติจากชื่อผู้รับและชื่อบัญชีตัวเอง (`CategorySuggester`) — ถ้าเดาไม่ได้ให้ใช้ `"ไม่ระบุ"`
   - ย่อรูปเก็บใน `ThumbnailStore` แล้วบันทึกเข้า Room (`TransactionRepository.insert`)
2. **เปลี่ยน Flow ของปุ่ม "หาสลิปในอัลบั้ม" (`HomeViewModel`, `HomeScreen`):**
   - ระหว่างสแกนและบันทึก แสดงความคืบหน้าให้เห็นชัด (เช่น `กำลังอ่านและบันทึก 3/12...`)
   - สลิปที่**อ่านยอดได้ (> 0) และไม่ซ้ำ** → บันทึกทันทีโดยไม่เด้งหน้ายืนยันทีละใบ
   - สลิปที่**อ่านยอดไม่ได้** (เช่น รูปในอัลบั้มที่ไม่ใช่สลิป หรือ OCR พลาด) → **ห้ามแอบบันทึกเป็น 0 บาท** ให้แยกไว้เป็นรายการที่ต้องตรวจเอง (เช่น เสนอปุ่มเปิดหน้ายืนยันเฉพาะใบที่อ่านไม่ได้ หรือข้าม)
   - หลังสแกนจบ แสดงสรุปผลชัดเจน (เช่น `บันทึกแล้ว X ใบ · รอเลือกหมวด Y ใบ · ซ้ำ Z ใบ · อ่านยอดไม่ได้ W ใบ`) พร้อมข้อความเตือนงบรายเดือนเหมือนเดิม (C6) และบันทึกเวลาสแกนล่าสุดใน DataStore เฉพาะเมื่อสแกนเสร็จจริง
   - พิจารณาเพิ่มขีดจำกัดต่อรอบหรือให้กดสแกนต่อได้ง่ายกรณีมีสลิปค้างเกิน 20 ใบ
3. **เพิ่มส่วน "รอเลือกหมวด" ให้จัดหมวดย้อนหลังได้เร็ว (`HomeScreen`, `HomeViewModel`, `TransactionDao`):**
   - Query หรือนับจำนวนรายการที่ `category == "ไม่ระบุ"`
   - แสดงการ์ด/แถบหรือชิปกรองบนหน้าแรกเมื่อมีรายการ `"ไม่ระบุ"` (เช่น `"รอเลือกหมวด (5)"`) กดแล้วกรองดูเฉพาะรายการที่ยังไม่จัดหมวด
   - แตะรายการเพื่อเลือกหมวดได้ไว (เปิด `EditScreen` ที่มีอยู่แล้ว หรือเพิ่ม bottom sheet เลือกหมวด 1 แตะให้บันทึกทันที — เลือกวิธีที่ UX ลื่นและโค้ดไม่ซับซ้อน)
4. **เสริม Flow ของ Photo Picker (`SlipViewModel`, `SlipScreen`):**
   - เพิ่มปุ่ม **"บันทึกที่เหลือทั้งหมด"** ในหน้ายืนยัน (หรือให้เลือกบันทึกอัตโนมัติได้เมื่อเลือกรูปหลายใบ) เพื่อให้คนใช้ Photo Picker ก็ไม่ต้องกดทีละใบเช่นกัน

**ไฟล์ที่เกี่ยวข้อง:** `ml/AlbumSlipScanner.kt`, `ml/TextReader.kt`, `ml/ThaiTextReader.kt`, `ml/QrReader.kt`, `ml/ImageTimeReader.kt`, `data/ThumbnailStore.kt`, `data/TransactionDao.kt`, `data/TransactionRepository.kt`, `domain/CategorySuggester.kt`, `domain/BatchSummary.kt`, `ui/HomeViewModel.kt`, `ui/HomeScreen.kt`, `ui/SlipViewModel.kt`, `ui/SlipScreen.kt`, `ui/AppViewModel.kt`, `ui/AppNavHost.kt`

**เสร็จเมื่อ**
- [ ] กด "หาสลิปในอัลบั้ม" แล้วสลิปใหม่ที่อ่านยอดได้ถูกบันทึกทันทีโดยไม่ต้องกดยืนยันทีละใบ พร้อมแสดง progress และสรุปผล + เตือนงบ
- [ ] สลิปที่อ่านยอดไม่ได้ไม่ถูกบันทึกยอด 0 บาท และผู้ใช้สามารถเปิดตรวจ/แก้เองเฉพาะใบนั้นได้
- [ ] มีทางเข้ากรองดูรายการ `"ไม่ระบุ"` และเลือกหมวดย้อนหลังได้สะดวกจากหน้าแรก
- [ ] มีปุ่มบันทึกที่เหลือทั้งหมดในหน้ายืนยัน (กรณีใช้ Photo Picker)
- [ ] มี unit test ของ batch auto-save (รวมกรณีซ้ำ / อ่านยอดไม่ได้ / เดาหมวดได้ vs ไม่ระบุ) + DAO/Compose UI test และ test เดิมทั้งหมดผ่าน
- [ ] ทดสอบ end-to-end บน emulator ด้วย release APK ผ่าน

---

### E2 อัปเกรด OCR ภาษาไทยและจูน Parser กับสลิปจริง
**ทำไม (ข้อเท็จจริงที่ตรวจแล้ว 28 พ.ย. 2026):**
- Google ML Kit Text Recognition ยังไม่รองรับภาษาไทย
- แอปใช้ `cz.adaptech.tesseract4android:tesseract4android:4.9.0` ซึ่งเป็นรุ่นล่าสุดแล้ว (ห่อ Tesseract `5.5.1` + Leptonica `1.85.0`)
- แต่ปัจจุบันฝังโมเดล **`tessdata_fast/tha.traineddata` (~1.02 MB)** ที่เน้นเร็วแต่แม่นน้อยกว่า, ยังไม่มี image preprocessing (grayscale / contrast), และ `ThaiSlipParser` เพิ่งจูนด้วยสลิปจริงกรุงไทยแค่ 1 ใบ ยังไม่เคยจูนกับสลิปจริง K PLUS / MAKE by KBank / PaoTang / TrueMoney ทำให้ผู้ใช้รู้สึกว่า OCR ภาษาไทยยังอ่านไม่ค่อยได้บนสลิปจริง

**แนวทางทำเป็นขั้น (วัดผลจริงเทียบก่อน–หลัง)**
1. **อัปเกรดโมเดลเป็น `tessdata_best/tha.traineddata` (~7.5 MB):**
   - ดาวน์โหลดจากแหล่งทางการ `tesseract-ocr/tessdata_best` (Apache-2.0) แทนไฟล์เดิมที่ `app/src/main/assets/tessdata/tha.traineddata`
   - **สำคัญมาก (Cache Busting):** `ThaiTextReader.kt` คัดลอกไฟล์จาก `assets` ลง `filesDir` เฉพาะเมื่อไฟล์ปลายทางยังไม่มี — ต้องเพิ่มการตรวจขนาดไฟล์หรือ version marker เพื่อบังคับเขียนทับไฟล์ `tessdata_fast` เก่าบนเครื่องที่เคยติดตั้งแอปมาก่อน!
   - พิจารณาทดลองเพิ่ม `eng.traineddata` (โหมด `tha+eng`) ถ้าช่วยอ่านชื่อร้าน/คำอังกฤษปนไทยได้ดีขึ้นโดยขนาดและเวลาไม่พุ่งเกินไป
2. **เพิ่ม Image Preprocessing ใน `ThaiTextReader.kt`:**
   - ทดลองปรับภาพก่อนส่ง Tesseract: แปลง grayscale, เพิ่ม contrast / adaptive threshold หรือ sharpen เบา ๆ และเช็กความละเอียด (`maxSidePx` 1280 vs 1600 สำหรับตัวอักษรบางของ K PLUS) + ทดลอง `PageSegMode` (`PSM_AUTO` / `PSM_SPARSE_TEXT`)
   - วัดตัวเลขจริงบน emulator (และมือถือจริงถ้าต่ออยู่): ขนาด release APK (`arm64-v8a`), เวลาอ่านต่อใบ (ms), และความแม่นยำเทียบก่อน–หลัง
3. **จูน `ThaiSlipParser.kt` ด้วยสลิปจริงหลายธนาคาร (ทำควบคู่ A3.1):**
   - เก็บข้อความ OCR จากสลิปจริงของผู้ใช้ (K PLUS, MAKE by KBank, PaoTang, TrueMoney) ด้วยวิธีรักษาความเป็นส่วนตัว (ปิดชื่อจริง เลขบัญชี เลขอ้างอิง ก่อนใส่ test เสมอ ห้าม commit รูปหรือข้อมูลจริง)
   - ปรับ regex จับเดือนไทย ชื่อผู้รับ (`ไปยัง`, `ถึง`, `ผู้รับเงิน`, ฯลฯ) และ noise จากลายน้ำ/ไอคอนของแต่ละธนาคาร + เพิ่ม unit test ใน `ThaiSlipParserTest.kt`
4. **ทางเลือกสำรอง (ถ้า `tessdata_best` + preprocessing ยังอ่าน K PLUS ไม่แม่นพอ):**
   - ประเมินเปลี่ยน engine ภาษาไทยเป็น **PaddleOCR (`th_PP-OCRv5_mobile_rec` + text detection) ผ่าน ONNX Runtime Mobile** แบบ offline 100% — ให้สรุปขนาด APK และความเร็วเปรียบเทียบให้ผู้ใช้ตัดสินใจก่อนลงมือเปลี่ยน engine

**ไฟล์ที่เกี่ยวข้อง:** `app/src/main/assets/tessdata/tha.traineddata`, `ml/ThaiTextReader.kt`, `domain/ThaiSlipParser.kt`, `app/src/test/java/com/chayakorn/sliptracker/domain/ThaiSlipParserTest.kt`, `app/src/androidTest/java/com/chayakorn/sliptracker/ml/ThaiTextReaderTest.kt`

**เสร็จเมื่อ**
- [ ] อัปเกรดเป็น `tessdata_best` พร้อมกลไกอัปเดตไฟล์ใน `filesDir` อัตโนมัติเมื่อขนาด/เวอร์ชันโมเดลเปลี่ยน (มี test รองรับ)
- [ ] เพิ่ม preprocessing ที่วัดผลแล้วว่าช่วยให้อ่านแม่นขึ้นจริง พร้อมบันทึกตัวเลขเปรียบเทียบ (ขนาด APK, ms/ใบ) ใน `CONCEPT.md`
- [ ] เพิ่ม test case ที่ redact แล้วสำหรับ K PLUS และธนาคารอื่นของผู้ใช้อย่างน้อย 1 ธนาคารใน `ThaiSlipParserTest`
- [ ] ทดสอบกับสลิปจริงแล้วอ่านเดือนไทยและชื่อผู้รับได้แม่นขึ้นชัดเจน (หากยังไม่ผ่านเกณฑ์ ให้สรุปผลการทดลองและทางเลือก PaddleOCR ONNX ให้ผู้ใช้ตัดสินใจ)

---

### E3 ปิดงาน Release, อัปเดต APK และ Sync GitHub
**ทำไม:** ตอนนี้โค้ดเฟส C–D (6 branches) ยังอยู่เฉพาะในเครื่อง ยังไม่ได้ push ขึ้น GitHub และหลังทำ E1–E2 เสร็จต้องส่งมอบ APK รุ่นใหม่ให้ผู้ใช้ทดสอบจริง

**ขอบเขต**
- รันชุดทดสอบครบ: `:app:testDebugUnitTest`, instrumented test ทั้งหมดบน `emulator-5554` (ห้ามรันบนมือถือจริง), และ `:app:assembleRelease`
- ติดตั้ง `app/build/outputs/apk/release/app-arm64-v8a-release.apk` ลง Samsung Galaxy A52 5G (`RZCR4002L7F`) ให้ผู้ใช้ลองใช้งานจริง
- อัปเดตไฟล์ APK บน Google Drive (File ID เดิม: `15PeaMUbgpmBKxHCqpaIj21fbDj0aUbN0`) ถ้าผู้ใช้ต้องการ
- Push และ merge ทุก branch ที่พร้อมแล้วเข้า `origin/main` (เมื่อผู้ใช้ยืนยัน) และตรวจผล GitHub Actions (`.github/workflows/unit-tests.yml`) ให้ผ่านสีเขียว

**เสร็จเมื่อ**
- [ ] ผู้ใช้ทดสอบ E1 และ E2 บนมือถือจริง Samsung A52 5G ผ่าน
- [ ] อัปเดต `CONCEPT.md` / `docs/ROADMAP.md` ให้ตรงสถานะล่าสุด
- [ ] โค้ดทั้งหมด merge ขึ้น `origin/main` และ GitHub Actions unit tests ผ่านครบ

---

## งานที่ทำเสร็จแล้ว (เฟส D)

### D3 แสดงปีเป็น พ.ศ. ✅ ทำแล้ว
**ทำไม:** ตอนนี้หน้าสรุปเดือนแสดง "พฤศจิกายน 2026" คนไทยคุ้นกับ "พฤศจิกายน 2569" มากกว่า

**ขอบเขต**
- ทุกจุดที่แสดงปีให้ผู้ใช้เห็น:
  - ชื่อเดือนในหน้าสรุปเดือน (`MonthScreen`)
  - ข้อความเตือนงบ (`SlipViewModel`)
  - วันที่ในหน้าแรก, หน้ายืนยัน และหน้าแก้ไข (`dd/MM/yyyy`)
- **ไม่เปลี่ยน**ข้อมูลที่เก็บ: ฐานข้อมูล, CSV และไฟล์สำรองยังเป็น ค.ศ. เพื่อให้ Excel และโปรแกรมอื่นอ่านได้ถูก

**วิธีทำ (ที่ทำจริง)**
- สร้าง `domain/ThaiDateFormat.kt` บวก 543 เองและใช้ชื่อเดือนไทยคงที่ (ทำงานเหมือนกันตั้งแต่ Android 8.0 จนถึง unit test บนคอม)
- ตัวเลือกวันที่ (`DatePickerDialog`) ของ Material 3 แสดงปี ค.ศ. ตาม locale คงไว้ตามค่ามาตรฐานของไลบรารี

**เสร็จเมื่อ**
- [x] ทุกจุดที่แสดงวันที่ให้ผู้ใช้เห็นเป็น พ.ศ. มี unit test ของตัวจัดรูปแบบ (`ThaiDateFormatTest`)
- [x] CSV และไฟล์สำรองยังเป็น ค.ศ. (test เดิมผ่าน)
- [x] เช็กบน emulator (หน้าแรก `27/11/2569`, หน้าสรุปเดือน `พฤศจิกายน 2569` และ `TransactionFormFields` ใช้ร่วมกันทั้งหน้ายืนยัน/แก้ไข)

---

### C6.1 เก็บงบไว้ในไฟล์สำรอง ✅ ทำแล้ว
**ทำไม:** ตอนนี้งบเก็บใน DataStore แยกจากฐานข้อมูล ไฟล์สำรอง .zip จึงไม่มีงบ กู้คืนแล้วต้องตั้งงบใหม่เอง

**ขอบเขต**
- ตอนสำรอง: ใส่งบลงในไฟล์ manifest (`slip-tracker-backup.txt`) ที่มีอยู่แล้ว เช่น บรรทัด `monthlyBudgetSatang=700000`
- ตอนกู้คืน: ถ้าในเครื่อง**ยังไม่ได้ตั้งงบ** ให้ใช้งบจากไฟล์ ถ้าตั้งไว้แล้วให้คงค่าในเครื่องไว้ เพราะการกู้คืนเป็นแบบ "รวม" ไม่ใช่ "ทับ"
- ไฟล์สำรองเก่าที่ไม่มีบรรทัดนี้ต้องยังกู้คืนได้เหมือนเดิม

**ไฟล์ที่เกี่ยวข้อง:** `data/BackupCodec.kt`, `data/BackupManager.kt`, `data/SettingsRepository.kt`, `SlipTrackerApp.kt`, `ui/DataViewModel.kt`, `ui/DataScreen.kt`

**เสร็จเมื่อ**
- [x] unit test ของ `BackupCodec`: เขียน/อ่าน manifest ที่มีงบ และ manifest เก่าที่ไม่มีงบ
- [x] instrumented test ของ `BackupManager`: สำรอง → ล้างข้อมูล → กู้คืน → ได้งบคืน / กู้คืนตอนมีงบอยู่แล้ว → งบเดิมไม่ถูกทับ / กู้คืนไฟล์เก่ารุ่นไม่มีงบ
- [x] ข้อความหลังกู้คืนบอกว่ากู้งบคืนด้วยหรือคงงบเดิมไว้ (พร้อม unit test `RestoreMessageTest`)

---

### D2 Compose UI test ✅ ทำแล้ว
**ทำไม:** ตอนนี้ test อัตโนมัติมีแค่ส่วน logic (unit) และฐานข้อมูล (instrumented) หน้าจอทดสอบด้วยมือทั้งหมด UI test จะกดปุ่มและอ่านข้อความบนจอให้เอง ช่วยกันหน้าจอพังตอนแก้โค้ด และเป็นทักษะที่ใช้ในงานจริง

**ขอบเขต (เริ่มจากหน้าที่ไม่ต้องใช้รูป)**
- `HomeContent`: แสดงยอดวันนี้, การ์ดงบตอนมีงบ / ไม่มีงบ, บรรทัด "ไม่นับโอนเข้าบัญชีตัวเอง", กดปุ่มและแถวรายการ (`HomeContentTest` 4 ข้อ)
- `BudgetDialog`: ใส่ตัวเลขผิดแล้วปุ่มบันทึกกดไม่ได้, ใส่ถูกแล้วได้ค่าสตางค์ถูก, ลบงบเดิม (`BudgetDialogTest` 3 ข้อ)
- `TransactionForm`: แสดงวันที่ พ.ศ. + ที่มาเวลา, เลือก/ยกเลิกชิปหมวด, ตรวจยอดเงิน (`TransactionFormTest` 3 ข้อ)
- หน้าที่ต้องใช้ Photo Picker และ ML Kit ยังไม่ทำ เพราะต้องจำลองรูปและผลอ่าน ซึ่งยากกว่ามาก

**วิธีทำ (ที่ทำจริง)**
- เพิ่ม `androidx.compose.ui:ui-test-junit4` (ผ่าน Compose BOM) และ `ui-test-manifest` แบบ debug
- ใช้ `androidx.compose.ui.test.junit4.v2.createComposeRule()` + `setContent { ... }` ส่งข้อมูลจำลองเข้าไปตรง ๆ
- รันเป็น instrumented test บน emulator (`ANDROID_SERIAL=emulator-5554` หรือ `adb -s emulator-5554 shell am instrument ...`)

**เสร็จเมื่อ**
- [x] มี UI test 10 ข้อครอบคลุม 3 ส่วนข้างบน และผ่านทั้งหมด (35/35 instrumented tests) บน emulator
- [x] README และ CONCEPT บอกวิธีรันอย่างปลอดภัยเมื่อมีมือถือจริงต่ออยู่

---

### D1 Hilt (dependency injection) ✅ ทำแล้ว
**ทำไม:** ตอนนี้ใช้ "manual DI" คือสร้างของทุกอย่างใน `SlipTrackerApp` แล้วให้ ViewModel ดึงไปใช้ ซึ่งพอสำหรับแอปขนาดนี้ Hilt เป็นมาตรฐานที่บริษัทใช้ ทำเพื่อพอร์ตและการเรียนรู้ **ผู้ใช้ไม่เห็นความต่าง**

**ขอบเขต (ที่ทำจริง)**
- Hilt `2.60.1` + `hilt-navigation-compose 1.4.0` (เข้ากับ AGP 9.3.3 / Kotlin 2.4.21 / KSP 2.3.14)
- `@HiltAndroidApp` ที่ `SlipTrackerApp`, `@AndroidEntryPoint` ที่ `MainActivity`
- `di/AppModule.kt` ให้ `@Singleton` ของ `AppDatabase`, `TransactionDao`, `TransactionRepository`, `ThumbnailStore`, `BackupManager`, `SettingsRepository`
- ViewModel ทั้ง 6 ตัวเป็น `@HiltViewModel` + `@Inject constructor` เลิกใช้ `AndroidViewModel` และ cast `application as SlipTrackerApp`
- ใช้ `androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()` แทน `viewModel()` ใน Compose ทั้ง 6 จุด

**เสร็จเมื่อ**
- [x] ไม่มี `as SlipTrackerApp` เหลือใน ViewModel
- [x] unit (102) + instrumented (35) test ผ่านทั้งหมด
- [x] release build ติดตั้งบน emulator (`Pixel_SlipTracker_36`) แล้วเปิด Photo Picker และอ่านสลิปด้วย ML Kit ได้ปกติ (`1250.00`, `21/11/2569 17:45`)

---

## งานที่ทำเสร็จแล้ว (เฟส C)

### C3 OCR ภาษาไทย ✅ ทำแล้ว
> **การตัดสินใจ (27 พ.ย. 2026):** ทำเลย ยอมให้ขนาดแอปใหญ่ขึ้นได้เพื่อให้ได้ทั้ง C3 (อ่านเดือนไทย + ชื่อผู้รับ) และ C4 (จัดหมวดอัตโนมัติ)

**ผลที่ทำจริงและตัวเลขที่วัดได้**
- ใช้ `cz.adaptech.tesseract4android:tesseract4android:4.9.0` + `tessdata_fast/tha.traineddata` (1.02 MB) เสริม ML Kit (รันคู่ขนานใน `SlipViewModel`)
- **ขนาด release APK:** `arm64-v8a` = **27.92 MB** (เดิม ~19.7 MB, +8.2 MB), `armeabi-v7a` = **20.30 MB**, `x86_64` = **29.80 MB**
- **ความเร็ว:** ~354 ms ต่อใบ บน emulator (`Pixel_SlipTracker_36`, จาก `ThaiTextReaderTest`)
- **ความแม่นบนสลิปจริงกรุงไทย (release APK):** 1/1 ใบ อ่านเดือนไทย (`20 พ.ย. 2569 - 19:43` → ที่มา `วันเวลาบนสลิป`) และดึงชื่อผู้รับไทยเติมลงช่อง `ผู้รับ / ร้านค้า` ได้ถูกต้อง (ยังต้องทดสอบเพิ่มกับสลิปจริง K PLUS บนมือถือ)

**เสร็จเมื่อ**
- [x] มีผลทดลองเป็นตัวเลข (ขนาดแอป, เวลาต่อใบ, ผลสลิปจริงกรุงไทย) บันทึกใน CONCEPT
- [x] อ่านชื่อเดือนไทยได้ ที่มาของเวลาเป็น "วันเวลาบนสลิป" ไม่ใช่ "(เดาเดือน)" และหน้ายืนยัน/แก้ไข/แถวรายการแสดงชื่อผู้รับ (เก็บในคอลัมน์ `receiver` เดิม ไม่ต้องทำ migration)

---

### C4 จัดหมวดอัตโนมัติ ✅ ทำแล้ว

**วิธีที่ทำจริง**
- เลือก **ทางเลือก 1** (query ประวัติ `(receiver, category)` เรียงจากล่าสุดในตาราง `transactions` ที่มีอยู่ + เก็บรายชื่อบัญชีของตัวเองใน DataStore) จึง**ไม่ต้องทำ migration**
- `domain/CategorySuggester.kt` normalize ชื่อผู้รับ (ตัดคำนำหน้า `นาย/นาง/นางสาว/น.ส./ด.ช./ด.ญ./คุณ/Mr./Mrs./Ms.`, ยุบช่องว่าง/จุด/ดอกจัน, รวมสระ `ํา` → `ำ`) รองรับชื่อที่ธนาคารบังท้ายด้วย `***`
- หน้ายืนยันแสดง `"ที่มา: เลือกให้จากครั้งก่อน"` หรือ `"ที่มา: ตรงกับชื่อบัญชีตัวเอง"` ใต้ชิปหมวด (แตะเปลี่ยนเองได้เสมอ) และหน้า "ข้อมูล" มีการ์ดตั้งชื่อบัญชีของตัวเอง

**เสร็จเมื่อ**
- [x] unit test ของตัวเลือกหมวด (`CategorySuggesterTest` 7 ข้อ: ผู้รับเคยมี / ไม่เคยมี / ชื่อบัญชีตัวเอง / ชื่อบังท้าย `***`) + DAO test (`TransactionDaoTest`) + UI test (`TransactionFormTest`)
- [x] ชื่อผู้รับเขียนต่างกันเล็กน้อย (ช่องว่าง, คำนำหน้า, สระ `ํา`) จับคู่ได้ถูกต้อง (ข้อจำกัด: ถ้าชื่อสะกดผิดต่างตัวอักษรจาก OCR จะไม่จับคู่ ต้องแก้ชื่อให้ตรงก่อนบันทึก)

---

### C5 ดึงสลิปจากอัลบั้มเอง ✅ ทำแล้ว
> **การตัดสินใจ (27 พ.ย. 2026):** ทำปุ่ม "หาสลิปในอัลบั้ม" โดยขอสิทธิ์อ่านรูปเฉพาะตอนผู้ใช้กดปุ่ม (ถ้าปฏิเสธยังใช้ Photo Picker ได้เหมือนเดิม)

**วิธีที่ทำจริง**
- ตรวจรายชื่อโฟลเดอร์จริงบน Samsung A52: `Pictures/K PLUS`, `Pictures/Krungthai NEXT`, `Pictures/MAKE by KBank`, `Pictures/PaoTang`, `Pictures/TrueMoney` (รวมธนาคารไทยหลักอื่น ๆ ใน `domain/SlipAlbumMatcher.kt`)
- `ml/AlbumSlipScanner.kt` query `MediaStore` เฉพาะโฟลเดอร์สลิปธนาคาร (ครั้งแรกย้อนหลัง 30 วัน ครั้งถัดไปใช้เวลาสแกนล่าสุดเผื่อทับซ้อน 5 นาที), ข้ามใบที่บันทึกแล้วด้วย `slipKey`, และส่งเข้าคิวหน้ายืนยันได้ชุดละสูงสุด 20 ใบ
- ขอสิทธิ์ `READ_MEDIA_IMAGES` (Android 13+) / `READ_EXTERNAL_STORAGE` (`maxSdkVersion=32`, Android 8–12) เฉพาะตอนกดปุ่ม พร้อมกล่องอธิบายว่าไม่มีสิทธิ์อินเทอร์เน็ต (รองรับ `READ_MEDIA_VISUAL_USER_SELECTED` บน Android 14+)

**เสร็จเมื่อ**
- [x] ขอสิทธิ์ตอนผู้ใช้กดปุ่ม ไม่ใช่ตอนเปิดแอป และปฏิเสธสิทธิ์แล้วแอปยังใช้ Photo Picker ได้ตามเดิม (ทดสอบบน emulator ด้วย release APK แล้ว)
- [x] ติดตั้ง release APK (`arm64-v8a`) ทดสอบบนมือถือจริง Samsung A52 5G แล้ว (28 พ.ย. 2026) → พบประเด็นอยากให้บันทึกอัตโนมัติและปรับ OCR ภาษาไทยให้แม่นขึ้น จึงต่อยอดเป็น [เฟส E](#เฟส-e-ปรับปรุงจากผลใช้งานจริง-ส่งต่อให้-claude-code)

---

## งานที่ต้องใช้ของจากผู้ใช้

### A3.1 test case สลิปแบบอื่น
**ทำไม:** ตอนนี้มี test case จากสลิปจริงแค่ K PLUS (โอนเงิน) และกรุงไทย สลิปแบบอื่นอาจวางยอดหรือวันที่ต่างไป

**ต้องการ:** สลิป K PLUS แบบจ่ายบิล / สแกน QR ร้านค้า และสลิปธนาคารอื่น (SCB, กรุงเทพ, เป๋าตัง ฯลฯ)

**วิธีเก็บแบบรักษาความเป็นส่วนตัว (วิธีเดียวกับ A3)**
1. ผู้ใช้เปิดหน้ายืนยันของสลิปค้างไว้ในแอปบนมือถือ
2. Claude อ่านข้อความ OCR ผ่าน `uiautomator` (ไม่แคปหน้าจอ ไม่เปิดคลังรูป)
3. **เปลี่ยนชื่อ เลขบัญชี เลขอ้างอิง และ QR เป็นค่าปลอม**ก่อนใส่ใน test
4. รูปจริงอยู่ใน `real-slips/` เท่านั้น (อยู่ใน `.gitignore` ห้าม commit)

---

### B5.1 กุญแจ release ของผู้ใช้
**ทำไม:** ตอนนี้ release build sign ด้วยกุญแจ debug ถ้าจะปล่อยแอปจริงหรือขึ้น Google Play ต้องใช้กุญแจของผู้ใช้เอง

**ผู้ใช้ต้องทำเอง** เพราะเกี่ยวกับรหัสผ่าน วิธีทำอยู่ใน [README หัวข้อ "กุญแจ sign แอป release"](../README.md#กุญแจ-sign-แอป-release)

**ข้อควรระวัง:** แอปบนมือถือตอนนี้ sign ด้วยกุญแจ debug ถ้าเปลี่ยนเป็นกุญแจใหม่ ติดตั้งทับไม่ได้ ต้องทำตามลำดับนี้:
1. สำรองข้อมูลในแอป
2. ถอนแอป
3. ติดตั้งตัวใหม่
4. กู้คืน (จะได้ทั้งรายการ รูปสลิป และงบรายเดือนคืนด้วยจาก C6.1)

---

## ไม่อยู่ในแผน (ตัดสินใจแล้ว)

| เรื่อง | เหตุผล |
|---|---|
| จดรายการเงินสดด้วยการพิมพ์หรือพูด | ผู้ใช้ตัดสินใจไม่เอา (27 พ.ย. 2026) แอปอ่านจากสลิปอย่างเดียว |
| สำรองขึ้น cloud อัตโนมัติ / บัญชีผู้ใช้ / เซิร์ฟเวอร์ | ขัดกับหลัก "ข้อมูลอยู่ในเครื่องเท่านั้น" แอปไม่มีสิทธิ์อินเทอร์เน็ต |
| แจ้งเตือนงบผ่าน notification ของระบบ | ยอดเปลี่ยนเฉพาะตอนผู้ใช้บันทึกในแอป จึงเตือนในข้อความสรุปแทน (ดู C6 ใน CONCEPT) |
| iOS | โปรเจกต์นี้เป็น Android (Kotlin + Compose) |
