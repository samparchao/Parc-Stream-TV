package com.parcstream.tv.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguagesTest {
    @Test fun flagsAndNamesAreDetected() {
        assertEquals(setOf("fra"), Languages.detect("Movie 1080p 🇫🇷 VFF"))
        assertEquals(setOf("multi"), Languages.detect("Movie 1080p MULTi"))
    }

    @Test fun onlyOtherLanguagesMismatch() {
        assertEquals(1, Languages.mismatch("Movie 1080p 🇫🇷", "eng"))
        assertEquals(0, Languages.mismatch("Movie 1080p WEB-DL", "eng"))
        assertEquals(0, Languages.mismatch("Movie 🇬🇧 🇫🇷", "eng"))
        assertEquals(0, Languages.mismatch("Movie MULTi", "eng"))
    }
}
