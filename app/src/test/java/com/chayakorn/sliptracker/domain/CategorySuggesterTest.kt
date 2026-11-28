package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CategorySuggesterTest {

    @Test
    fun `normalizes titles, spaces, punctuation, asterisks, and decomposed sara am`() {
        assertEquals("สมชายใจดี", CategorySuggester.normalizeKey("นาย สมชาย   ใจดี"))
        assertEquals("สมชายใจดี", CategorySuggester.normalizeKey("สมชาย ใจดี"))
        assertEquals("สมหญิงรักดี", CategorySuggester.normalizeKey("น.ส. สมหญิง รักดี"))
        assertEquals("สมหญิงรักดี", CategorySuggester.normalizeKey("นางสาวสมหญิง รักดี"))
        assertEquals("somchaijaidee", CategorySuggester.normalizeKey("Mr. Somchai Jaidee"))
        assertEquals("ร้านส้มตำ", CategorySuggester.normalizeKey("ร้าน ส้มต\u0E4D\u0E32"))
        assertEquals("ชยากรใ", CategorySuggester.normalizeKey("นาย ชยากร ใ***"))
    }

    @Test
    fun `matches previous slip category ignoring spacing and title differences`() {
        val history = listOf(
            // เรียงจากล่าสุดไปเก่าสุด: ครั้งล่าสุดเลือก "เดินทาง"
            ReceiverCategory("นาย สมศักดิ์ ใจดี", "เดินทาง"),
            ReceiverCategory("สมศักดิ์ ใจดี", "อาหาร"),
        )
        val suggestion = CategorySuggester.suggest(
            receiver = "สมศักดิ์   ใจดี",
            ownAccountNames = emptyList(),
            history = history,
        )
        assertEquals(CategorySuggestion("เดินทาง", CategorySource.PREVIOUS_SLIP), suggestion)
    }

    @Test
    fun `skips uncategorized entries in history`() {
        val history = listOf(
            ReceiverCategory("ร้านป้าแดง", UNCATEGORIZED),
            ReceiverCategory("ร้านป้าแดง", "อาหาร"),
        )
        val suggestion = CategorySuggester.suggest(
            receiver = "ร้าน ป้าแดง",
            ownAccountNames = emptyList(),
            history = history,
        )
        assertEquals(CategorySuggestion("อาหาร", CategorySource.PREVIOUS_SLIP), suggestion)
    }

    @Test
    fun `returns null for unknown, blank, or single-char receiver`() {
        val history = listOf(ReceiverCategory("ร้านป้าแดง", "อาหาร"))
        assertNull(CategorySuggester.suggest("ร้านใหม่", emptyList(), history))
        assertNull(CategorySuggester.suggest("   ", emptyList(), history))
        assertNull(CategorySuggester.suggest(null, emptyList(), history))
        assertNull(CategorySuggester.suggest("ก", emptyList(), history))
    }

    @Test
    fun `matches own account name and prioritizes it over history`() {
        val history = listOf(ReceiverCategory("นาย ชยากร ตัวอย่าง", "อาหาร"))

        // 1. ชื่อตรงกัน (ต่างแค่คำนำหน้า)
        assertEquals(
            CategorySuggestion(OWN_TRANSFER, CategorySource.OWN_ACCOUNT),
            CategorySuggester.suggest("นาย ชยากร ตัวอย่าง", listOf("ชยากร ตัวอย่าง"), history),
        )
        // 2. ตั้งแค่ชื่อจริง สลิปมีชื่อ+นามสกุล
        assertEquals(
            CategorySuggestion(OWN_TRANSFER, CategorySource.OWN_ACCOUNT),
            CategorySuggester.suggest("นาย ชยากร ตัวอย่าง", listOf("ชยากร"), emptyList()),
        )
        // 3. ตั้งชื่อเต็ม สลิปบังนามสกุลด้วย *** (รูปแบบกรุงไทย)
        assertEquals(
            CategorySuggestion(OWN_TRANSFER, CategorySource.OWN_ACCOUNT),
            CategorySuggester.suggest("นาย ชยากร ต***", listOf("ชยากร ตัวอย่าง"), emptyList()),
        )
    }

    @Test
    fun `unmasked short receiver does not falsely prefix-match longer own name`() {
        // ชื่อผู้รับปกติที่ไม่มี * ต้องไม่จับแค่เพราะเป็นส่วนต้นของชื่อเรา
        assertNull(
            CategorySuggester.suggest(
                receiver = "ชยา",
                ownAccountNames = listOf("ชยากร ตัวอย่าง"),
                history = emptyList(),
            ),
        )
    }

    @Test
    fun `parses comma and newline separated own account names`() {
        val names = CategorySuggester.parseOwnAccountNames("ชยากร ตัวอย่าง,\n Chayakorn Example \n , ชยากร ตัวอย่าง ")
        assertEquals(listOf("ชยากร ตัวอย่าง", "Chayakorn Example"), names)
    }

    @Test
    fun `suggests learned owner transfer before receiver history and keeps typed names working`() {
        val history = listOf(ReceiverCategory("นาย สมชาย ใจดี", "อาหาร"))

        // เรียนรู้จากผู้โอน: ต้องชนะประวัติผู้รับเดิมและแสดงที่มา LEARNED_OWNER
        assertEquals(
            CategorySuggestion(OWN_TRANSFER, CategorySource.LEARNED_OWNER),
            CategorySuggester.suggest(
                receiver = "นาย สมชาย ใ***",
                ownAccountNames = emptyList(),
                history = history,
                learnedOwnerKeys = setOf("สมชาย"),
            ),
        )

        // รายชื่อที่ผู้ใช้พิมพ์เองยังคงทำงานตามเดิม
        assertEquals(
            CategorySuggestion(OWN_TRANSFER, CategorySource.OWN_ACCOUNT),
            CategorySuggester.suggest(
                receiver = "นาย สมชาย ใจดี",
                ownAccountNames = listOf("สมชาย ใจดี"),
                history = history,
                learnedOwnerKeys = emptySet(),
            ),
        )
    }
}
