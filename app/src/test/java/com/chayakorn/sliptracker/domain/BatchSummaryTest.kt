package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class BatchSummaryTest {

    @Test
    fun `nothing happened`() {
        assertEquals("ไม่ได้บันทึกสลิป", BatchSummary().toMessage())
    }

    @Test
    fun `saved amounts are added up`() {
        val summary = BatchSummary().withSaved(4500L).withSaved(125000L)
        assertEquals(2, summary.saved)
        assertEquals("บันทึก 2 ใบ (รวม 1,295.00 บาท)", summary.toMessage())
    }

    @Test
    fun `mixed results show only non-zero parts in order`() {
        val summary = BatchSummary().withDuplicate().withSaved(5000L).withSkipped()
        assertEquals("บันทึก 1 ใบ (รวม 50.00 บาท) · ข้าม 1 · ซ้ำ 1 (บันทึกไว้แล้ว)", summary.toMessage())
    }

    @Test
    fun `only skipped`() {
        assertEquals("ข้าม 2", BatchSummary().withSkipped().withSkipped().toMessage())
    }

    @Test
    fun `original is not changed`() {
        val original = BatchSummary()
        original.withSaved(1000L)
        assertEquals(0, original.saved)  // data class แก้ไม่ได้: withSaved คืนก้อนใหม่
    }
}
