package com.bairwamatrimony.app.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import com.bairwamatrimony.app.R

/** English <-> Hindi switch. Uses per-app locales; the choice is remembered by Android. */
@Composable
fun LanguageToggle(modifier: Modifier = Modifier) {
    val isHindi = LocalConfiguration.current.locales[0].language == "hi"
    TextButton(
        modifier = modifier,
        onClick = {
            val tag = if (isHindi) "en" else "hi"
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
        }
    ) {
        Text(
            stringResource(
                if (isHindi) R.string.lang_switch_to_english else R.string.lang_switch_to_hindi
            )
        )
    }
}
