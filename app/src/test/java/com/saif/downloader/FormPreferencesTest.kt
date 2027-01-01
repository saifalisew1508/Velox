package com.saif.downloader

import org.junit.Assert.*
import org.junit.Test

class FormPreferencesTest {
    @Test fun respectLoginAndPaymentHints() {
        assertEquals(FormKind.LOGIN, formKind("password", "off", false))
        assertEquals(FormKind.LOGIN, formKind("text", "username webauthn", false))
        assertEquals(FormKind.LOGIN, formKind("text", null, true))
        assertEquals(FormKind.PAYMENT, formKind("text", "section-checkout billing cc-number", false))
        assertEquals(FormKind.ADDRESS, formKind("text", "shipping street-address", false))
    }

    @Test fun restrictivePolicyDoesNotPassUnclassifiedFields() {
        val policy = FormPreferences(cards = false)
        assertFalse(policy.allows(FormKind.PAYMENT))
        assertFalse(policy.allows(FormKind.UNKNOWN))
        assertTrue(policy.allows(FormKind.LOGIN))
        assertTrue(FormPreferences().allows(FormKind.UNKNOWN))
    }
}
