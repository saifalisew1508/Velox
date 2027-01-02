package com.saif.downloader

import org.junit.Assert.*
import org.junit.Test

class AppLabelsTest {
    @Test fun everyPickerLanguageHasTheSameKeys() {
        val keys = appLabels("hi").keys
        assertTrue(keys.containsAll(listOf("Settings", "App language", "Homepage", "Downloads")))
        for (code in appLanguages.drop(2)) {
            val labels = appLabels(code)
            assertEquals(keys, labels.keys)
            assertTrue(labels.values.none { it.isBlank() })
            assertTrue(labels.getValue("Search %s or type URL").contains("%s"))
        }
        assertTrue(appLabels("en").isEmpty())
        assertTrue(appLabels("unknown").isEmpty())
    }
}
