package com.example.jarvis.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class UpdateRulesTest {
    private val apk = listOf("Jarvis.apk" to "https://example/Jarvis.apk")

    @Test
    fun tagParsesOnlyVersionTags() {
        assertEquals(12, parseTagVersion("v12"))
        assertNull(parseTagVersion("latest"))
        assertNull(parseTagVersion("v12-beta"))
    }

    @Test
    fun newerReleaseIsAvailable() {
        val result = decide("v13", apk, current = 12, notes = "исправления")
        assertEquals(UpdateCheck.Available(13, "https://example/Jarvis.apk", "исправления"), result)
    }

    @Test
    fun sameOrOlderReleaseIsNotOffered() {
        assertEquals(UpdateCheck.UpToDate, decide("v12", apk, current = 12, notes = ""))
        assertEquals(UpdateCheck.UpToDate, decide("v11", apk, current = 12, notes = ""))
    }

    @Test
    fun releaseWithoutApkFails() {
        assertIs<UpdateCheck.Failed>(decide("v13", listOf("notes.txt" to "x"), current = 12, notes = ""))
    }

    @Test
    fun unknownTagFails() {
        assertIs<UpdateCheck.Failed>(decide("release-x", apk, current = 12, notes = ""))
    }
}
