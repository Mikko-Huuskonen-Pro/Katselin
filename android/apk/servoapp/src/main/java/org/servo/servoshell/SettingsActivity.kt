/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.servo.servoshell

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.preference.PreferenceManager

class SettingsActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val preferences = PreferenceManager.getDefaultSharedPreferences(this)
        setContent {
            Scaffold(
                topBar = {
                    @OptIn(ExperimentalMaterial3Api::class)
                    TopAppBar(
                        title = { Text(stringResource(R.string.settings_title)) },
                        navigationIcon = {
                            IconButton(onClick = { finish() }) {
                                Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.back))
                            }
                        },
                    )
                },
            ) { innerPadding ->
                Column(modifier = Modifier.padding(innerPadding)) {
                    SettingsItem(
                        title = stringResource(R.string.settings_experimental_title),
                        summary = stringResource(R.string.settings_experimental_summary),
                        preferences = preferences,
                        preferenceKey = "experimental",
                    )
                    HorizontalDivider()
                    ConsentModeSection(preferences = preferences)
                }
            }
        }
    }

    @Composable
    private fun SettingsItem(title: String, summary: String, preferences: SharedPreferences, preferenceKey: String) {
        ListItem(
            headlineContent = {
                Text(title)
            },
            supportingContent = {
                Text(summary)
            },
            trailingContent = {
                // KOTISATAMA-PATCH: kokeelliset prefs oletuksena päällä
                var checked by remember { mutableStateOf(preferences.getBoolean(preferenceKey, true)) }
                Switch(
                    checked = checked,
                    onCheckedChange = {
                        checked = it
                        preferences.edit { putBoolean(preferenceKey, it) }
                    },
                )
            },
        )
    }

    @Composable
    private fun ConsentModeSection(preferences: SharedPreferences) {
        val options = listOf(
            KotisatamaAssets.CONSENT_MODE_REQUIRED to R.string.settings_consent_required,
            KotisatamaAssets.CONSENT_MODE_ALL to R.string.settings_consent_all,
            KotisatamaAssets.CONSENT_MODE_OFF to R.string.settings_consent_off,
        )
        var selected by remember {
            mutableStateOf(
                KotisatamaAssets.normalizeConsentMode(
                    preferences.getString(
                        KotisatamaAssets.PREF_CONSENT_MODE,
                        KotisatamaAssets.CONSENT_MODE_REQUIRED,
                    ),
                ),
            )
        }

        Text(
            text = stringResource(R.string.settings_consent_title),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
        )
        Text(
            text = stringResource(R.string.settings_consent_summary),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        options.forEach { (value, labelRes) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        selected = value
                        preferences.edit { putString(KotisatamaAssets.PREF_CONSENT_MODE, value) }
                    }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = selected == value,
                    onClick = {
                        selected = value
                        preferences.edit { putString(KotisatamaAssets.PREF_CONSENT_MODE, value) }
                    },
                )
                Text(text = stringResource(labelRes))
            }
        }
    }
}
