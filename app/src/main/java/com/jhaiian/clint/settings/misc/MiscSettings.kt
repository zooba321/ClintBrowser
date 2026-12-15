package com.jhaiian.clint.settings.misc

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import com.jhaiian.clint.R
import com.jhaiian.clint.settings.common.SettingSpec
import com.jhaiian.clint.settings.common.SettingsGroupSpec

object MiscSettings {
    val DEFAULT_BROWSER = SettingSpec(R.string.default_browser_title, Icons.Filled.Language)
    val AUTO_RECOVERY = SettingSpec(R.string.network_auto_recovery_title, Icons.Filled.Autorenew, R.string.network_auto_recovery_summary)
    val RESTART_ENGINE = SettingSpec(R.string.network_restart_engine_title, Icons.Filled.RestartAlt, R.string.network_restart_engine_summary)
    val RERUN_SETUP = SettingSpec(R.string.pref_rerun_setup_title, Icons.Filled.Refresh, R.string.pref_rerun_setup_summary)
    val EXPORT_TABS = SettingSpec(R.string.misc_tabs_export_title, Icons.Filled.FileDownload, R.string.misc_tabs_export_summary)
    val IMPORT_TABS = SettingSpec(R.string.misc_tabs_import_title, Icons.Filled.FileUpload, R.string.misc_tabs_import_summary)

    val APP = SettingsGroupSpec(R.string.misc_section_app, DEFAULT_BROWSER)
    val NETWORK = SettingsGroupSpec(R.string.misc_section_network, AUTO_RECOVERY, RESTART_ENGINE)
    val SETUP = SettingsGroupSpec(R.string.misc_section_setup, RERUN_SETUP)
    val TABS = SettingsGroupSpec(R.string.misc_section_tabs, EXPORT_TABS, IMPORT_TABS)

    val groups = listOf(APP, NETWORK, SETUP, TABS)
}
