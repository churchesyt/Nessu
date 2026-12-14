package eu.kanade.domain.extension.interactor

import eu.kanade.domain.extension.model.Extensions
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.model.Extension
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class GetExtensionsByType(
    private val preferences: SourcePreferences,
    private val extensionManager: ExtensionManager,
) {

    fun subscribe(): Flow<Extensions> {
        val showNsfwSources = preferences.showNsfwSource.get()

        return combine(
            preferences.enabledLanguages.changes(),
            extensionManager.installedExtensionsFlow,
            extensionManager.untrustedExtensionsFlow,
            extensionManager.availableExtensionsFlow,
            // KMK -->
            preferences.hiddenExtensionPackages.changes(),
            // KMK <--
        ) { enabledLanguages, _installed, _untrusted, _available, hiddenPackages ->
            // KMK -->
            val extensionsByPackage = (_available + _untrusted + _installed).associateBy { it.pkgName }
            val hidden = hiddenPackages.associateWith { extensionsByPackage[it]?.name ?: it }
            // KMK <--
            val (updates, installed) = _installed
                // KMK -->
                .filterNot { it.pkgName in hiddenPackages }
                // KMK <--
                .filter { (showNsfwSources || !it.isNsfw) }
                .sortedWith(
                    compareBy<Extension.Installed> {
                        !it.isObsolete /* SY --> */ && !it.isRedundant /* SY <-- */
                    }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
                )
                .partition { it.hasUpdate }

            val untrusted = _untrusted
                // KMK -->
                .filterNot { it.pkgName in hiddenPackages }
                // KMK <--
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

            val available = _available
                // KMK -->
                .filterNot { it.packageName in hiddenPackages }
                // KMK <--
                .filter { extension ->
                    _installed.none {
                        // KMK -->
                        it.signatureHash == extension.signatureHash &&
                            // KMK <--
                            it.pkgName == extension.pkgName
                    } &&
                        _untrusted.none {
                            // KMK -->
                            it.signatureHash == extension.signatureHash &&
                                // KMK <--
                                it.pkgName == extension.pkgName
                        } &&
                        (showNsfwSources || !extension.isNsfw)
                }
                .flatMap { ext ->
                    ext.sources.filter { it.lang in enabledLanguages }
                        .map {
                            ext.copy(
                                name = it.name,
                                lang = it.lang,
                                pkgName = "${ext.pkgName}-${it.id}",
                                sources = listOf(it),
                            )
                        }
                }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

            // KMK -->
            Extensions(updates, installed, available, untrusted, hidden)
            // KMK <--
        }
    }
}
