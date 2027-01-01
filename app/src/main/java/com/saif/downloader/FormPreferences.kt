package com.saif.downloader

import org.mozilla.geckoview.Autofill

internal enum class FormKind { LOGIN, ADDRESS, PAYMENT, UNKNOWN }

internal fun formKind(type: String?, autocomplete: String?, loginHint: Boolean): FormKind {
    val field = autocomplete.orEmpty().trim().lowercase().split(Regex("\\s+"))
        .lastOrNull { it != "webauthn" }.orEmpty()
    return when {
        loginHint || type.equals("password", true) ||
            field in setOf("username", "current-password", "new-password") -> FormKind.LOGIN
        field.startsWith("cc-") || field.startsWith("transaction-") -> FormKind.PAYMENT
        field.startsWith("address-") || field.startsWith("tel") ||
            field in setOf("name", "given-name", "additional-name", "family-name", "organization",
                "street-address", "country", "country-name", "postal-code", "email") -> FormKind.ADDRESS
        else -> FormKind.UNKNOWN
    }
}

// Gecko provides a virtual structure for the entire form. Withhold the whole structure if
// any disabled or unclassified field could otherwise reach the Android Autofill provider.
internal data class FormPreferences(
    val passwords: Boolean = true,
    val addresses: Boolean = true,
    val cards: Boolean = true
) {
    fun allows(kind: FormKind): Boolean = when (kind) {
        FormKind.LOGIN -> passwords
        FormKind.ADDRESS -> addresses
        FormKind.PAYMENT -> cards
        FormKind.UNKNOWN -> passwords && addresses && cards
    }

    fun allows(root: Autofill.Node): Boolean {
        if (passwords && addresses && cards) return true
        val stack = ArrayDeque<Autofill.Node>()
        stack.add(root)
        var count = 0
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            if (++count > 500 || node.children.size > 500 - stack.size) return false
            stack.addAll(node.children)
            if (node.tag !in setOf("input", "textarea", "select")) continue
            val login = node.hint == Autofill.Hint.PASSWORD || node.hint == Autofill.Hint.USERNAME
            if (!allows(formKind(node.getAttribute("type"), node.getAttribute("autocomplete"), login)))
                return false
        }
        return true
    }
}
