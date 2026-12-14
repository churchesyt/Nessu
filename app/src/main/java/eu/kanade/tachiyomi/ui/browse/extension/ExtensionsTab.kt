package eu.kanade.tachiyomi.ui.browse.extension

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined._18UpRating
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.browse.ExtensionScreen
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabContent
import eu.kanade.presentation.more.settings.screen.browse.ExtensionStoresScreen
import eu.kanade.tachiyomi.extension.model.Extension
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
                onClick = { extensionsScreenModel.showHidden(!state.showHidden) },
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
            BackHandler(enabled = state.showHidden || state.searchQuery != null) {
                if (state.showHidden) extensionsScreenModel.showHidden(false) else extensionsScreenModel.search(null)
            }
            if (state.showHidden) {
                HiddenExtensions(state.hidden, contentPadding, extensionsScreenModel::restoreHidden)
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
private fun HiddenExtensions(extensions: Map<String, String>, padding: PaddingValues, onRestore: (String) -> Unit) {
    LazyColumn(contentPadding = padding) {
        item {
            Text(
                text = stringResource(KMR.strings.ext_hidden),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(16.dp),
            )
        }
        if (extensions.isEmpty()) {
            item { Text(stringResource(KMR.strings.ext_hidden_empty), Modifier.padding(horizontal = 16.dp)) }
        }
        items(extensions.entries.sortedBy { it.value.lowercase() }, key = { it.key }) { (packageName, name) ->
            ListItem(
                headlineContent = { Text(name) },
                supportingContent = { if (name != packageName) Text(packageName) },
                trailingContent = {
                    TextButton(onClick = { onRestore(packageName) }) { Text(stringResource(KMR.strings.ext_unhide)) }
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
