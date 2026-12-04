package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryRulesTest {

    private val existing = listOf("อาหาร", "เดินทาง", "กาแฟ สด", OWN_TRANSFER, UNCATEGORIZED)

    @Test
    fun `empty and whitespace-only names are rejected`() {
        assertNotNull(CategoryRules.validateName("", existing))
        assertNotNull(CategoryRules.validateName("   \t \n ", existing))
    }

    @Test
    fun `tab and newline characters are rejected`() {
        assertNotNull(CategoryRules.validateName("อาหาร\tพิเศษ", existing))
        assertNotNull(CategoryRules.validateName("อาหาร\nพิเศษ", existing))
        assertNotNull(CategoryRules.validateName("อาหาร\rพิเศษ", existing))
        assertNotNull(CategoryRules.validateName("อาหาร\r\n", existing))
    }

    @Test
    fun `name longer than 30 chars is rejected while 30 chars is allowed`() {
        val thirty = "ก".repeat(CategoryRules.MAX_NAME_LENGTH)
        assertNull(CategoryRules.validateName("  $thirty  ", existing))

        val thirtyOne = "ก".repeat(CategoryRules.MAX_NAME_LENGTH + 1)
        assertNotNull(CategoryRules.validateName(thirtyOne, existing))
    }

    @Test
    fun `duplicate name and duplicate with extra spaces are rejected`() {
        assertNotNull(CategoryRules.validateName("อาหาร", existing))
        assertNotNull(CategoryRules.validateName("  อาหาร  ", existing))
        assertNotNull(CategoryRules.validateName("กาแฟ   สด", existing))
    }

    @Test
    fun `system category names are rejected`() {
        assertNotNull(CategoryRules.validateName(UNCATEGORIZED, emptyList()))
        assertNotNull(CategoryRules.validateName("  $UNCATEGORIZED  ", emptyList()))
        assertNotNull(CategoryRules.validateName(OWN_TRANSFER, emptyList()))
        assertNotNull(CategoryRules.validateName("  $OWN_TRANSFER  ", emptyList()))
    }

    @Test
    fun `renaming to the same name is allowed while renaming to another existing name is rejected`() {
        assertNull(CategoryRules.validateName("อาหาร", existing, renamingFrom = "อาหาร"))
        assertNull(CategoryRules.validateName("  อาหาร  ", existing, renamingFrom = "อาหาร"))
        assertNull(CategoryRules.validateName("กาแฟ  สด", existing, renamingFrom = "กาแฟ สด"))

        assertNotNull(CategoryRules.validateName("เดินทาง", existing, renamingFrom = "อาหาร"))
    }

    @Test
    fun `valid new name passes`() {
        assertNull(CategoryRules.validateName("ของขวัญ", existing))
        assertNull(CategoryRules.validateName("  ชา   ไข่มุก  ", existing))
        assertNull(CategoryRules.validateName("สัตว์เลี้ยง", existing, renamingFrom = "อาหาร"))
    }

    @Test
    fun `normalizeName trims, collapses inner spaces, and normalizes decomposed sara am`() {
        assertEquals("กาแฟ สด", CategoryRules.normalizeName("  กาแฟ   สด \n "))
        assertEquals("ส้มตำ", CategoryRules.normalizeName("  ส้มต\u0E4D\u0E32  "))
        assertEquals("", CategoryRules.normalizeName("   "))
    }

    @Test
    fun `canEdit returns false only for system categories`() {
        assertFalse(CategoryRules.canEdit(OWN_TRANSFER))
        assertFalse(CategoryRules.canEdit(UNCATEGORIZED))
        assertFalse(CategoryRules.canEdit("  $UNCATEGORIZED  "))

        assertTrue(CategoryRules.canEdit("อาหาร"))
        assertTrue(CategoryRules.canEdit("กาแฟ"))
    }

    @Test
    fun `DefaultCategories has 8 seeded items with UNCATEGORIZED last and system flags set`() {
        assertEquals(8, DefaultCategories.SEEDS.size)
        assertEquals(DEFAULT_CATEGORIES + UNCATEGORIZED, DefaultCategories.SEEDS.map { it.name })
        assertEquals(UNCATEGORIZED, DefaultCategories.SEEDS.last().name)
        assertTrue(DefaultCategories.SEEDS.first { it.name == OWN_TRANSFER }.isSystem)
        assertTrue(DefaultCategories.SEEDS.first { it.name == UNCATEGORIZED }.isSystem)
        assertFalse(DefaultCategories.SEEDS.first { it.name == "อาหาร" }.isSystem)
    }
}
