package org.runlove.oicq

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardColors
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton

private enum class LicenseItem(val title: String, val summary: String, vararg val documents: Int) {
    Hook(LicenseCopy.Hook标题, "CC0 1.0 Universal", R.raw.license_hook_cc0),
    HyperCeiler(LicenseCopy.HyperCeiler标题, "AGPL-3.0", R.raw.notice_hyperceiler, R.raw.license_hyperceiler),
    Miuix(LicenseCopy.Miuix标题, "Apache-2.0", R.raw.license_miuix),
}

@Composable
internal fun LicenseEntry(colors: CardColors) {
    var open by rememberSaveable { mutableStateOf(false) }
    var item by rememberSaveable { mutableStateOf<LicenseItem?>(null) }
    fun back() { if (item != null) item = null else open = false }

    Card(Modifier.fillMaxWidth(), colors = colors) {
        BasicComponent(title = LicenseCopy.标题, summary = LicenseCopy.入口说明, onClick = { open = true })
    }
    if (!open) return

    Dialog(onDismissRequest = ::back) {
        BackHandler { back() }
        Card(Modifier.fillMaxWidth()) {
            val selected = item
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(selected?.title ?: LicenseCopy.标题)
                if (selected == null) {
                    LicenseItem.entries.forEach { entry ->
                        BasicComponent(title = entry.title, summary = entry.summary, onClick = { item = entry })
                    }
                } else {
                    val resources = LocalContext.current.resources
                    val document = remember(resources, selected) {
                        selected.documents.joinToString("\n\n") { id ->
                            resources.openRawResource(id).bufferedReader().use { it.readText() }
                        }
                    }
                    val description = when (selected) {
                        LicenseItem.Hook -> LicenseCopy.Hook说明
                        LicenseItem.HyperCeiler -> LicenseCopy.HyperCeiler说明
                        LicenseItem.Miuix -> LicenseCopy.Miuix说明
                    }
                    Text(description)
                    Text(document, modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()))
                }
                TextButton(text = if (selected == null) LicenseCopy.关闭 else LicenseCopy.返回, onClick = ::back)
            }
        }
    }
}
