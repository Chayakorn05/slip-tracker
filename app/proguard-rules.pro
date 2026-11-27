# กฎเพิ่มเติมสำหรับ R8 (ตัวย่อโค้ดของ release build)
#
# R8 ตัดโค้ดที่ "ดูเหมือน" ไม่ได้ใช้ทิ้ง แต่โค้ดที่ถูกสร้างผ่าน reflection (ค้นหาด้วยชื่อตอนรัน)
# R8 มองไม่เห็น อาจถูกตัดผิด ถ้า release มีอาการแปลก ๆ ที่ debug ไม่มี ให้ดู logcat แล้วเพิ่มกฎ -keep ที่นี่
#
# - Room สร้างโค้ดตอน compile (KSP) ไม่ใช้ reflection จึงไม่ต้องมีกฎ
# - Compose, Navigation, Coil มีกฎของตัวเองมาให้แล้ว (consumer rules)

# ----- ML Kit (B5) -----
# อาการที่เจอ: release build อ่าน QR/OCR ไม่ได้ ได้ NullPointerException "Object.getClass() on a null object"
# logcat: "ComponentDiscovery: Could not instantiate com.google.mlkit...Registrar
#          Caused by: NoSuchMethodException: ...Registrar.<init> []"
# สาเหตุ: ML Kit สร้างคลาส *Registrar จากชื่อที่เขียนไว้ใน AndroidManifest ด้วย reflection
#         ไม่มีโค้ดไหนเรียก constructor ตรง ๆ R8 จึงตัด constructor ว่าง ( <init>() ) ทิ้ง
# แก้: บอก R8 ให้เก็บ constructor ว่างของคลาส Registrar ทุกตัวใน ML Kit ไว้
-keep class com.google.mlkit.**.*Registrar { <init>(); }

# ----- Tesseract4Android (C3) -----
# Tesseract เรียกโค้ด C++ (Leptonica / Tesseract) ผ่าน JNI ถ้า R8 ย่อชื่อหรือตัดคลาสสะพานออกจะ crash ตอนรัน release
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
