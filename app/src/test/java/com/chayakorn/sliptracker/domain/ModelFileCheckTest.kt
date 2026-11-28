package com.chayakorn.sliptracker.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelFileCheckTest {

    @Test
    fun `missing existing file needs copy`() {
        assertTrue(ModelFileCheck.needsCopy(existingSize = null, assetSize = 7_500_000L))
    }

    @Test
    fun `empty or negative existing file needs copy`() {
        assertTrue(ModelFileCheck.needsCopy(existingSize = 0L, assetSize = 7_500_000L))
        assertTrue(ModelFileCheck.needsCopy(existingSize = -1L, assetSize = 7_500_000L))
    }

    @Test
    fun `size mismatch between old and new model needs copy`() {
        // เช่น เครื่องเคยคัดลอก tessdata_fast (~1.02 MB) ไว้ แล้วอัปเดตเป็น tessdata_best (~7.5 MB)
        assertTrue(ModelFileCheck.needsCopy(existingSize = 1_069_000L, assetSize = 7_500_000L))
    }

    @Test
    fun `matching positive size does not need copy`() {
        assertFalse(ModelFileCheck.needsCopy(existingSize = 7_500_000L, assetSize = 7_500_000L))
    }
}
