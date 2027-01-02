package com.saif.downloader

import android.text.TextUtils
import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.Locale

internal val LocalLabels = staticCompositionLocalOf<Map<String, String>> { emptyMap() }

@Composable
internal fun uiLabel(key: String): String = LocalLabels.current[key] ?: key

@Composable
internal fun AppLanguage(settings: AppSettings, content: @Composable () -> Unit) {
    val system = LocalConfiguration.current.locales[0]
    val code = settings.appLanguage.let { if (it == "System") system.language else it }
    val labels = remember(code) { appLabels(code) }
    val rtl = labels.isNotEmpty() &&
        TextUtils.getLayoutDirectionFromLocale(Locale.forLanguageTag(code)) == View.LAYOUT_DIRECTION_RTL
    CompositionLocalProvider(
        LocalLabels provides labels,
        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        content = content
    )
}

internal fun appLanguageName(code: String): String {
    if (code == "System") return code
    val locale = Locale.forLanguageTag(code)
    return locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
}

@Composable
internal fun AppLanguagePicker(settings: AppSettings) {
    Text(uiLabel("App language"), Modifier.padding(18.dp), style = MaterialTheme.typography.titleMedium)
    for (code in appLanguages) {
        val active = settings.appLanguage == code
        Row(Modifier.settingsCapsule().selectable(active, role = Role.RadioButton) {
            settings.selectAppLanguage(code)
        }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(active, null)
            Text(uiLabel(appLanguageName(code)), Modifier.padding(start = 12.dp))
        }
    }
}
