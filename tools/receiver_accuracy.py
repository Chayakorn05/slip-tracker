"""วัดความแม่นของชื่อผู้รับเทียบกับคำตอบจริง (F1)

อ่าน 2 อย่าง (ทั้งคู่อยู่ใน real-slips/ ซึ่งถูก .gitignore ห้าม commit):
  1. ผลจาก ThaiOcrBenchmarkTest (.tsv) ที่ดึงมาจาก emulator
  2. คำตอบจริง: truth_verified.json (จากหน้า review.html ที่ผู้ใช้ตรวจแล้ว)
     หรือ truth_*.jsonl (คำตอบที่ AI อ่านจากรูป ใช้ได้ก่อนผู้ใช้ตรวจ)

ผลแบ่ง 3 ระดับแยกตามธนาคาร:
  - ตรงทุกตัว    : เหมือนกันหลัง normalize
  - ใกล้เคียง     : ต่างกันไม่เกิน 2 ตัวอักษร (Levenshtein) หลัง normalize
  - ผิด / ว่าง

normalize แบบเดียวกับ CategorySuggester: ตัดคำนำหน้า, ยุบช่องว่าง/จุด/ดอกจัน, รวมสระ "ํา" → "ำ",
ตัวพิมพ์เล็ก และตัดส่วนที่ถูกบัง (*** และตัวอักษรหลังจากนั้น) เพราะธนาคารบังนามสกุลไม่เท่ากัน

ใช้:
  python tools/receiver_accuracy.py real-slips/bench/<run>.tsv real-slips/bench/truth_verified.json
  python tools/receiver_accuracy.py real-slips/bench/<run>.tsv real-slips/bench/truth_a.jsonl truth_b.jsonl ...
เพิ่ม --causes เพื่อแสดงจำนวนใบตามสาเหตุที่ผิด
"""
import csv
import json
import re
import sys
from collections import Counter, defaultdict

HONORIFIC = re.compile(r"^(?:นางสาว|นาย|นาง|น\.ส\.|ด\.ช\.|ด\.ญ\.|คุณ|MRS\.?|MR\.?|MS\.?|MISS)\s*", re.I)
THAI = re.compile(r"[฀-๿]")
LATIN = re.compile(r"[A-Za-z]")


def normalize(name):
    s = (name or "").strip().replace("ํา", "ำ")
    s = HONORIFIC.sub("", s)
    s = re.sub(r"\*.*$", "", s)              # ส่วนที่ถูกบังด้วย *** ไม่นำมาเทียบ
    s = re.sub(r"[\s.,'\"”“()]", "", s)
    return s.lower()


def levenshtein(a, b):
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return prev[-1]


def script_of(name):
    t, l = bool(THAI.search(name or "")), bool(LATIN.search(name or ""))
    return "mixed" if t and l else "thai" if t else "english" if l else "none"


def load_truth(paths):
    truth = {}
    for p in paths:
        text = open(p, encoding="utf-8").read().strip()
        rows = json.loads(text) if text.startswith("[") else [json.loads(l) for l in text.splitlines() if l.strip()]
        for r in rows:
            prev = truth.get((r["bank"], r["file"]), {})
            truth[(r["bank"], r["file"])] = {**prev, **r}
    return truth


def grade(truth_name, app_name):
    t, a = normalize(truth_name), normalize(app_name)
    if not t:
        return "no-receiver-in-truth"
    if not a:
        return "missing"
    if t == a:
        return "exact"
    # ชื่อแบบปน (เช่น "MR SOMCHAI J (สมชาย)"): ได้ส่วนใดส่วนหนึ่งถูกก็นับเทียบกับส่วนนั้น
    parts = [t]
    if script_of(truth_name) == "mixed":
        parts += [normalize(re.sub(r"[฀-๿]+", " ", truth_name)), normalize(re.sub(r"[A-Za-z]+", " ", truth_name))]
    best = min(levenshtein(p, a) for p in parts if p)
    if best == 0:
        return "exact"
    return "close" if best <= 2 else "wrong"


def cause(t, r):
    """เดาสาเหตุที่ผิดจากข้อมูลที่มี (ใช้จัดกลุ่ม ไม่ใช่คำตอบแน่นอน)"""
    app, truth_name = r.get("receiver", ""), t.get("receiver") or ""
    if not normalize(app):
        return "อ่านไม่ได้เลย (ว่าง)"
    if t.get("sender") and levenshtein(normalize(t["sender"]), normalize(app)) <= 2:
        return "หยิบชื่อผู้โอนมา"
    sc = script_of(truth_name)
    if sc in ("english", "mixed") and r.get("receiverSource") != "ENGLISH":
        return "ชื่ออังกฤษแต่แอปใช้ OCR ไทย"
    dist = levenshtein(normalize(truth_name), normalize(app))
    if dist <= max(4, len(normalize(truth_name)) // 3):
        return "บรรทัดถูก แต่ OCR อ่านตัวอักษรผิด"
    return "หยิบผิดบรรทัด / อื่น ๆ"


def main(argv):
    show_causes = "--causes" in argv
    args = [a for a in argv if a != "--causes"]
    bench_path, truth_paths = args[0], args[1:]
    bench = {(r["bank"], r["fileName"]): r for r in csv.DictReader(open(bench_path, encoding="utf-8"), delimiter="\t")}
    truth = load_truth(truth_paths)

    per_bank = defaultdict(Counter)
    causes = defaultdict(Counter)
    for key, t in truth.items():
        r = bench.get(key)
        if r is None:
            continue
        g = grade(t.get("receiver"), r.get("receiver"))
        per_bank[key[0]][g] += 1
        per_bank["รวม"][g] += 1
        if g in ("wrong", "missing"):
            c = cause(t, r)
            causes[key[0]][c] += 1
            causes["รวม"][c] += 1

    print(f"{'ธนาคาร':16} {'ตรงทุกตัว':>9} {'ใกล้เคียง':>9} {'ผิด':>5} {'ว่าง':>5} {'ไม่มีผู้รับ':>10}  ตรง+ใกล้เคียง")
    for bank in sorted(per_bank, key=lambda b: (b == "รวม", b)):
        c = per_bank[bank]
        graded = c["exact"] + c["close"] + c["wrong"] + c["missing"]
        ok = c["exact"] + c["close"]
        pct = f"{ok * 100 / graded:.0f}%" if graded else "-"
        print(f"{bank:16} {c['exact']:>9} {c['close']:>9} {c['wrong']:>5} {c['missing']:>5} {c['no-receiver-in-truth']:>10}  {ok}/{graded} ({pct})")
    if show_causes:
        print("\nสาเหตุที่ผิด (จำนวนใบ):")
        for c, n in causes["รวม"].most_common():
            detail = ", ".join(f"{b} {causes[b][c]}" for b in sorted(causes) if b != "รวม" and causes[b][c])
            print(f"  {n:3}  {c}  ({detail})")


if __name__ == "__main__":
    main(sys.argv[1:])
