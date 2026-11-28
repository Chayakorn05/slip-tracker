package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerNameLearnerTest {

    @Test
    fun `nameKey normalizes Thai and English honorifics, asterisks, dots, spaces, and sara am`() {
        assertEquals("สมชาย", OwnerNameLearner.nameKey("นาย สมชาย ใจดี"))
        assertEquals("สมหญิง", OwnerNameLearner.nameKey("นางสาวสมหญิง   รักดี"))
        assertEquals("สุดา", OwnerNameLearner.nameKey("น.ส. สุดา มีสุข"))
        assertEquals("กิตติ", OwnerNameLearner.nameKey("ด.ช. กิตติ เรียนดี"))
        assertEquals("มานี", OwnerNameLearner.nameKey("ด.ญ. มานี ใจดี"))
        assertEquals("สมชาย", OwnerNameLearner.nameKey("คุณ สมชาย ใ***"))
        assertEquals("สำเร็จ", OwnerNameLearner.nameKey("นาย ส\u0E4D\u0E32เร็จ ใจดี"))
        assertEquals("somchai", OwnerNameLearner.nameKey("MR. SOMCHAI JAIDEE"))
        assertEquals("anna", OwnerNameLearner.nameKey("Miss Anna Lee"))
        assertEquals("suda", OwnerNameLearner.nameKey("Ms.Suda M."))
        assertEquals("somnuk", OwnerNameLearner.nameKey("Mrs Somnuk J***"))
    }

    @Test
    fun `learns owner cluster including OCR variants and excludes other senders`() {
        val counts = mapOf(
            "สมชาย" to 20,
            "สมซาย" to 3,
            "สุดา" to 2,
        )
        val ownerKeys = OwnerNameLearner.learnOwner(counts)
        assertTrue("สมชาย" in ownerKeys)
        assertTrue("สมซาย" in ownerKeys)
        assertFalse("สุดา" in ownerKeys)
        assertEquals("สมชาย", OwnerNameLearner.primaryOwnerName(counts))
    }

    @Test
    fun `returns empty when counts are below minimum count or share threshold`() {
        // น้อยกว่า 3 ใบ
        assertEquals(emptySet<String>(), OwnerNameLearner.learnOwner(mapOf("สมชาย" to 2)))
        assertNull(OwnerNameLearner.primaryOwnerName(mapOf("สมชาย" to 2)))

        // กลุ่มใหญ่ที่สุด >= 3 ใบ แต่น้อยกว่า 30% ของทั้งหมด (3 จาก 11 = 27.3%)
        val diluted = mapOf(
            "สมชาย" to 3,
            "สุดา" to 2,
            "สมศักดิ์" to 2,
            "กานดา" to 2,
            "มานี" to 2,
        )
        assertEquals(emptySet<String>(), OwnerNameLearner.learnOwner(diluted))
    }

    @Test
    fun `isOwner matches honorific and masked surname and rejects different person`() {
        val ownerKeys = setOf("สมชาย", "สมซาย")
        assertTrue(OwnerNameLearner.isOwner("นาย สมชาย ใ***", ownerKeys))
        assertTrue(OwnerNameLearner.isOwner("สมซาย ใจดี", ownerKeys))
        assertFalse(OwnerNameLearner.isOwner("นาย สมศักดิ์ ใจดี", ownerKeys))
        assertFalse(OwnerNameLearner.isOwner(null, ownerKeys))
        assertFalse(OwnerNameLearner.isOwner("   ", ownerKeys))
    }

    @Test
    fun `handles English names for learning and matching`() {
        val counts = mapOf(
            OwnerNameLearner.nameKey("MR. SOMCHAI JAIDEE") to 4,
            OwnerNameLearner.nameKey("MR. SOMCHA1 JAIDEE") to 1,
            OwnerNameLearner.nameKey("MS. SUDA M") to 1,
        )
        val ownerKeys = OwnerNameLearner.learnOwner(counts)
        assertEquals(setOf("somchai", "somcha1"), ownerKeys)
        assertTrue(OwnerNameLearner.isOwner("SOMCHAI J.", ownerKeys))
        assertTrue(OwnerNameLearner.isOwner("MR SOMCHA1", ownerKeys))
        assertFalse(OwnerNameLearner.isOwner("MS. SUDA M", ownerKeys))
    }

    @Test
    fun `encodes and parses sender counts cleanly`() {
        val counts = mapOf("สมชาย" to 5, "สุดา" to 2)
        val encoded = OwnerNameLearner.encodeSenderCounts(counts)
        assertEquals(counts, OwnerNameLearner.parseSenderCounts(encoded))
        assertEquals(emptyMap<String, Int>(), OwnerNameLearner.parseSenderCounts(""))
    }
}
