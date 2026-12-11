package com.example.jarvis.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class RamCheckTest {
    private val mb = 1024L * 1024L

    @Test
    fun enoughMemoryAllowsLoading() {
        assertIs<RamVerdict.Ok>(checkRam(500 * mb, 4000 * mb))
    }

    @Test
    fun notEnoughMemoryReportsNumbers() {
        val verdict = checkRam(1000 * mb, 800 * mb)
        assertIs<RamVerdict.NotEnough>(verdict)
        // 1000 + 200 (20 %) + 300 (контекст) = 1500 МБ
        assertEquals(1500L, verdict.needMb)
        assertEquals(800L, verdict.availMb)
    }

    @Test
    fun boundaryIsInclusive() {
        val file = 1000 * mb
        val need = file + file / 5 + 300 * mb
        assertIs<RamVerdict.Ok>(checkRam(file, need))
    }
}
