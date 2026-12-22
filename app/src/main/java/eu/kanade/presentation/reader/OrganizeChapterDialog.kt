package eu.kanade.presentation.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.delay
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.roundToInt

// KMK -->
@Composable
fun OrganizeChapterDialog(
    split: Boolean,
    pages: List<ReaderPage>,
    currentPage: Int,
    chapterTitle: String,
    starts: String,
    onStartsChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSplit: (List<Int>, Int) -> Unit,
    onExtract: (String) -> Unit,
) {
    var first by rememberSaveable { mutableStateOf("1") }
    var title by rememberSaveable { mutableStateOf(chapterTitle) }
    val pageCount = pages.size
    var previewPage by rememberSaveable { mutableStateOf(currentPage.coerceIn(1, pageCount.coerceAtLeast(1))) }
    val cuts = starts.split(',', ' ', '\n').filter { it.isNotBlank() }.map { it.toIntOrNull() }
    val firstNumber = first.toIntOrNull()
    val validCuts = cuts.isNotEmpty() && cuts.all { it != null && it in 2..pageCount } &&
        cuts.filterNotNull().let { it == it.distinct().sorted() }
    val validSplit = validCuts && firstNumber != null && firstNumber in 0..Int.MAX_VALUE - cuts.size
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (split) KMR.strings.nessu_split_chapter else KMR.strings.nessu_extract_chapter))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (split) {
                    val boundaries = listOf(1) + cuts.filterNotNull().filter { it in 2..pageCount }.distinct().sorted()
                    if (pages.isNotEmpty()) {
                        SplitPreview(
                            pages = pages,
                            previewPage = previewPage,
                            boundaries = boundaries,
                            firstNumber = firstNumber?.takeIf { it in 0..Int.MAX_VALUE - boundaries.size + 1 } ?: 1,
                            onPageChange = { previewPage = it },
                            onToggleCut = {
                                val updated = if (previewPage in boundaries) {
                                    boundaries - previewPage
                                } else {
                                    boundaries + previewPage
                                }
                                onStartsChange(updated.dropWhile { it == 1 }.sorted().joinToString(", "))
                            },
                        )
                    }
                    Text(stringResource(KMR.strings.nessu_split_chapter_hint, pageCount))
                    OutlinedTextField(
                        value = starts,
                        onValueChange = onStartsChange,
                        label = { Text(stringResource(KMR.strings.nessu_split_start_pages)) },
                        isError = starts.isNotBlank() && !validCuts,
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = first,
                        onValueChange = { first = it },
                        label = { Text(stringResource(KMR.strings.nessu_split_first_number)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                } else {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(KMR.strings.nessu_extract_title)) },
                        singleLine = true,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (split) firstNumber?.let { onSplit(cuts.filterNotNull(), it) } else onExtract(title.trim())
                },
                enabled = if (split) validSplit else title.isNotBlank(),
            ) {
                Text(stringResource(MR.strings.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}

@Composable
private fun SplitPreview(
    pages: List<ReaderPage>,
    previewPage: Int,
    boundaries: List<Int>,
    firstNumber: Int,
    onPageChange: (Int) -> Unit,
    onToggleCut: () -> Unit,
) {
    val pageNumber = previewPage.coerceIn(1, pages.size)
    val ranges = (boundaries + (pages.size + 1)).zipWithNext { start, end -> start until end }
    val selectedIndex = ranges.indexOfFirst { pageNumber in it }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PagePreview(pages[pageNumber - 1], pageNumber)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onPageChange(pageNumber - 1) }, enabled = pageNumber > 1) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(KMR.strings.nessu_split_previous_page))
                }
                Text(
                    stringResource(KMR.strings.nessu_split_preview_page, pageNumber, pages.size),
                    style = MaterialTheme.typography.labelLarge,
                )
                IconButton(onClick = { onPageChange(pageNumber + 1) }, enabled = pageNumber < pages.size) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, stringResource(KMR.strings.nessu_split_next_page))
                }
            }
            if (pages.size > 1) {
                Slider(
                    value = pageNumber.toFloat(),
                    onValueChange = { onPageChange(it.roundToInt()) },
                    valueRange = 1f..pages.size.toFloat(),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                ranges.forEachIndexed { index, range ->
                    Box(
                        Modifier
                            .weight(range.count().toFloat())
                            .height(6.dp)
                            .background(
                                if (index == selectedIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(3.dp),
                            ),
                    )
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(ranges) { index, range ->
                    FilterChip(
                        selected = selectedIndex == index,
                        onClick = { onPageChange(range.first) },
                        label = {
                            Text(stringResource(KMR.strings.nessu_split_preview_part, firstNumber + index, range.first, range.last))
                        },
                    )
                }
            }
            TextButton(onClick = onToggleCut, enabled = pageNumber > 1) {
                val label = if (pageNumber in boundaries) {
                    KMR.strings.nessu_split_remove_page
                } else {
                    KMR.strings.nessu_split_use_page
                }
                Text(stringResource(label, pageNumber))
            }
        }
    }
}

@Composable
private fun PagePreview(page: ReaderPage, pageNumber: Int) {
    val status by page.statusFlow.collectAsState()
    LaunchedEffect(page) {
        delay(150)
        page.chapter.pageLoader?.takeUnless { it.isRecycled || it.isLocal }?.loadPage(page)
    }
    val decoded by produceState<Result<Bitmap>?>(null, page, status) {
        value = null
        if (status == Page.State.Ready) {
            value = withIOContext {
                runCatching {
                    val open = checkNotNull(page.stream)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    open().use { BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1200) sample *= 2
                    val options = BitmapFactory.Options().apply { inSampleSize = sample }
                    checkNotNull(open().use { BitmapFactory.decodeStream(it, null, options) })
                }
            }
        }
    }
    Box(
        modifier = Modifier.fillMaxWidth().height(190.dp),
        contentAlignment = Alignment.Center,
    ) {
        val image = decoded?.getOrNull()
        when {
            image != null -> Image(
                bitmap = image.asImageBitmap(),
                contentDescription = stringResource(KMR.strings.nessu_split_preview_image, pageNumber),
            )
            status is Page.State.Error -> TextButton(onClick = { page.chapter.pageLoader?.retryPage(page) }) {
                Text(stringResource(MR.strings.action_retry))
            }
            decoded?.isFailure == true -> Text(stringResource(KMR.strings.nessu_split_preview_unavailable))
            else -> CircularProgressIndicator()
        }
    }
}
// KMK <--
