package com.preppilot.app.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * A small offline PDF viewer built on android.graphics.pdf.PdfRenderer.
 * It renders one page at a time at a memory-safe resolution and never uploads
 * the file anywhere.
 */
@Composable
fun PdfReaderDialog(
    uri: String,
    title: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val pfdResult = remember(uri) {
        runCatching {
            context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")
        }
    }
    val pfd = pfdResult.getOrNull()
    val rendererResult = remember(pfd) {
        pfd?.let { runCatching { PdfRenderer(it) } }
    }
    val renderer = rendererResult?.getOrNull()
    val pageCount = renderer?.pageCount ?: 0

    var page by remember { mutableIntStateOf(0) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var rendering by remember { mutableStateOf(true) }

    LaunchedEffect(renderer, page) {
        val r = renderer
        if (r == null || r.pageCount == 0) {
            rendering = false
            return@LaunchedEffect
        }
        rendering = true
        val safePage = page.coerceIn(0, r.pageCount - 1)
        if (safePage != page) {
            page = safePage
            return@LaunchedEffect
        }
        runCatching {
            r.openPage(page).use { pdfPage ->
                val maxWidth = 1400f
                val scale = (maxWidth / pdfPage.width).coerceIn(0.5f, 2.5f)
                val width = (pdfPage.width * scale).toInt().coerceAtLeast(1)
                val height = (pdfPage.height * scale).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                pdfPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        }.onSuccess { newBitmap ->
            bitmap?.takeIf { it !== newBitmap }?.recycle()
            bitmap = newBitmap
            error = null
        }.onFailure {
            error = it.message ?: "This PDF could not be rendered on this device."
        }
        rendering = false
    }

    DisposableEffect(renderer, pfd) {
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            bitmap?.recycle()
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = "Close PDF")
                    }
                    Icon(
                        Icons.Filled.PictureAsPdf,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when {
                        pfd == null -> PdfMessage("The file could not be opened. It may have been moved or permission may have expired.", onClose)
                        renderer == null || pageCount == 0 -> PdfMessage("This file does not contain readable PDF pages.", onClose)
                        error != null -> PdfMessage(error!!, onClose)
                        bitmap == null || rendering -> CircularProgressIndicator()
                        else -> {
                            Image(
                                bitmap = bitmap!!.asImageBitmap(),
                                contentDescription = "PDF page ${page + 1} of $pageCount",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { if (page > 0) page-- },
                        enabled = page > 0,
                    ) { Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous page") }
                    Text(
                        if (pageCount > 0) "Page ${page + 1} of $pageCount" else "No pages",
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                    )
                    IconButton(
                        onClick = { if (page < pageCount - 1) page++ },
                        enabled = page < pageCount - 1,
                    ) { Icon(Icons.Filled.ChevronRight, contentDescription = "Next page") }
                }
            }
        }
    }
}

@Composable
private fun PdfMessage(message: String, onClose: () -> Unit) {
    Column(
        Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            Icons.Filled.PictureAsPdf,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = onClose) { Text("Close") }
    }
}
