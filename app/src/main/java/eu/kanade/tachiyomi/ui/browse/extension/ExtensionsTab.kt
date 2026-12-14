package eu.kanade.tachiyomi.ui.browse.extension

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined._18UpRating
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.browse.ExtensionItemContent
import eu.kanade.presentation.browse.ExtensionScreen
import eu.kanade.presentation.browse.components.ExtensionIcon
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabContent
import eu.kanade.presentation.more.settings.screen.browse.ExtensionStoresScreen
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.ui.browse.extension.details.ExtensionDetailsScreen
import eu.kanade.tachiyomi.ui.webview.WebViewScreen
import eu.kanade.tachiyomi.util.system.isPackageInstalled
import kotlinx.collections.immutable.persistentListOf
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun extensionsTab(
    extensionsScreenModel: ExtensionsScreenModel,
): TabContent {
    val navigator = LocalNavigator.currentOrThrow
    val context = LocalContext.current

    val state by extensionsScreenModel.state.collectAsState()
    var privateExtensionToUninstall by remember { mutableStateOf<Extension?>(null) }
    // KMK -->
    var extensionForActions by remember { mutableStateOf<Extension?>(null) }
    var selectingPackages by remember { mutableStateOf(false) }
    var selectedPackages by remember { mutableStateOf(emptySet<String>()) }
    fun finishSelection() {
        selectingPackages = false
        selectedPackages = emptySet()
    }
    // KMK <--

    return TabContent(
        titleRes = MR.strings.label_extensions,
        badgeNumber = state.updates.takeIf { it > 0 },
        // KMK -->
        searchEnabled = !state.showHidden,
        // KMK <--
        actions = persistentListOf(
            // KMK -->
            AppBar.Action(
                title = stringResource(KMR.strings.action_toggle_nsfw_only),
                icon = Icons.Outlined._18UpRating,
                iconTint = if (state.nsfwOnly) MaterialTheme.colorScheme.error else LocalContentColor.current,
                onClick = { extensionsScreenModel.toggleNsfwOnly() },
            ),
            AppBar.OverflowAction(
                title = stringResource(MR.strings.action_webview_refresh),
                onClick = extensionsScreenModel::findAvailableExtensions,
            ),
            AppBar.OverflowAction(
                title = stringResource(if (state.showHidden) KMR.strings.ext_show_list else KMR.strings.ext_hidden),
                onClick = {
                    finishSelection()
                    extensionsScreenModel.showHidden(!state.showHidden)
                },
            ),
            AppBar.OverflowAction(
                title = stringResource(if (state.showHidden) KMR.strings.ext_batch_show else KMR.strings.ext_batch_hide),
                onClick = { selectingPackages = true },
            ),
            // KMK <--
            AppBar.OverflowAction(
                title = stringResource(MR.strings.action_filter),
                onClick = { navigator.push(ExtensionFilterScreen()) },
            ),
            AppBar.OverflowAction(
                title = stringResource(MR.strings.extensionStores),
                onClick = { navigator.push(ExtensionStoresScreen()) },
            ),
        ),
        content = { contentPadding, _ ->
            // KMK -->
            BackHandler(enabled = selectingPackages || state.showHidden || state.searchQuery != null) {
                when {
                    selectingPackages -> finishSelection()
                    state.showHidden -> extensionsScreenModel.showHidden(false)
                    else -> extensionsScreenModel.search(null)
                }
            }
            if (state.showHidden || selectingPackages) {
                val entries = if (state.showHidden) {
                    state.hidden
                } else {
                    state.items.values.asSequence().flatten().map { it.extension }
                        .distinctBy { if (it is Extension.Available) it.packageName else it.pkgName }
                        .associateBy { if (it is Extension.Available) it.packageName else it.pkgName }
                }
                ExtensionVisibilityList(
                    extensions = entries,
                    padding = contentPadding,
                    hidden = state.showHidden,
                    selected = selectedPackages.takeIf { selectingPackages },
                    onToggle = { pkgName ->
                        selectedPackages = if (pkgName in selectedPackages) selectedPackages - pkgName else selectedPackages + pkgName
                    },
                    onRestore = { extensionsScreenModel.setHiddenPackages(setOf(it), false) },
                    onApply = {
                        extensionsScreenModel.setHiddenPackages(selectedPackages, !state.showHidden)
                        finishSelection()
                    },
                    onCancel = { finishSelection() },
                )
            } else {
                ExtensionScreen(
                    state = state,
                    contentPadding = contentPadding,
                    searchQuery = state.searchQuery,
                    onLongClickItem = { extensionForActions = it },
                    onClickItemCancel = extensionsScreenModel::cancelInstallUpdateExtension,
                    onClickUpdateAll = extensionsScreenModel::updateAllExtensions,
                    onOpenWebView = { extension ->
                        extension.sources.getOrNull(0)?.let {
                            navigator.push(
                                WebViewScreen(
                                    url = it.baseUrl,
                                    initialTitle = it.name,
                                    sourceId = it.id,
                                ),
                            )
                        }
                    },
                    onInstallExtension = extensionsScreenModel::installExtension,
                    onOpenExtension = { navigator.push(ExtensionDetailsScreen(it.pkgName)) },
                    onTrustExtension = { extensionsScreenModel.trustExtension(it) },
                    onUninstallExtension = { extensionsScreenModel.uninstallExtension(it) },
                    onUpdateExtension = extensionsScreenModel::updateExtension,
                    onRefresh = extensionsScreenModel::findAvailableExtensions,
                )
            }
            extensionForActions?.let { extension ->
                AlertDialog(
                    onDismissRequest = { extensionForActions = null },
                    title = { Text(extension.name) },
                    confirmButton = {
                        TextButton(onClick = {
                            extensionsScreenModel.setHidden(extension, true)
                            extensionForActions = null
                        }) { Text(stringResource(KMR.strings.ext_hide)) }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            extensionForActions = null
                            when {
                                extension is Extension.Available -> extensionsScreenModel.installExtension(extension)
                                context.isPackageInstalled(extension.pkgName) -> extensionsScreenModel.uninstallExtension(extension)
                                else -> privateExtensionToUninstall = extension
                            }
                        }) {
                            Text(stringResource(if (extension is Extension.Available) MR.strings.ext_install else MR.strings.ext_remove))
                        }
                    },
                )
            }
            // KMK <--

            privateExtensionToUninstall?.let { extension ->
                ExtensionUninstallConfirmation(
                    extensionName = extension.name,
                    onClickConfirm = {
                        extensionsScreenModel.uninstallExtension(extension)
                    },
                    onDismissRequest = {
                        privateExtensionToUninstall = null
                    },
                )
            }
        },
    )
}

// KMK -->
@Composable
private fun ExtensionVisibilityList(
    extensions: Map<String, Extension?>,
    padding: PaddingValues,
    hidden: Boolean,
    selected: Set<String>?,
    onToggle: (String) -> Unit,
    onRestore: (String) -> Unit,
    onApply: () -> Unit,
    onCancel: () -> Unit,
) {
    LazyColumn(contentPadding = padding) {
        item {
            val title = when {
                selected == null -> KMR.strings.ext_hidden
                hidden -> KMR.strings.ext_batch_show
                else -> KMR.strings.ext_batch_hide
            }
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(16.dp),
            )
        }
        if (selected != null) {
            item {
                Row(Modifier.padding(horizontal = 8.dp)) {
                    TextButton(onClick = onApply, enabled = selected.isNotEmpty()) {
                        Text(stringResource(if (hidden) KMR.strings.ext_batch_show_count else KMR.strings.ext_batch_hide_count, selected.size))
                    }
                    TextButton(onClick = onCancel) { Text(stringResource(MR.strings.action_cancel)) }
                }
            }
        }
        if (extensions.isEmpty()) {
            item {
                Text(
                    stringResource(if (hidden) KMR.strings.ext_hidden_empty else MR.strings.no_results_found),
                    Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        items(extensions.entries.sortedBy { (it.value?.name ?: it.key).lowercase() }, key = { it.key }) { (packageName, extension) ->
            val checked = selected?.contains(packageName) == true
            ListItem(
                modifier = if (selected == null) {
                    Modifier
                } else {
                    Modifier.toggleable(value = checked, role = Role.Checkbox) { onToggle(packageName) }
                },
                headlineContent = {
                    if (extension == null) {
                        Text(packageName)
                    } else {
                        ExtensionItemContent(extension, InstallStep.Idle)
                    }
                },
                leadingContent = extension?.let { { ExtensionIcon(it, Modifier.size(40.dp)) } },
                trailingContent = {
                    if (selected != null) {
                        Checkbox(checked = checked, onCheckedChange = null)
                    } else {
                        IconButton(onClick = { onRestore(packageName) }) {
                            Icon(Icons.Outlined.Visibility, contentDescription = stringResource(KMR.strings.ext_unhide))
                        }
                    }
                },
            )
        }
    }
}
// KMK <--

@Composable
private fun ExtensionUninstallConfirmation(
    extensionName: String,
    onClickConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    AlertDialog(
        title = {
            Text(text = stringResource(MR.strings.ext_confirm_remove))
        },
        text = {
            Text(text = stringResource(MR.strings.remove_private_extension_message, extensionName))
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onClickConfirm()
                    onDismissRequest()
                },
            ) {
                Text(text = stringResource(MR.strings.ext_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
        onDismissRequest = onDismissRequest,
    )
}
