package app.opengrab.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.opengrab.data.FormatDto
import app.opengrab.data.MediaInfo
import app.opengrab.ui.AppIcons
import app.opengrab.ui.EmptyState
import app.opengrab.ui.MainViewModel
import app.opengrab.ui.Tag
import app.opengrab.util.formatBytes
import app.opengrab.util.formatBytesOrUnknown
import app.opengrab.util.formatDuration
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatScreen(vm: MainViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val info = vm.analysis
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var launching by remember { mutableStateOf(false) }

    if (info == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    var tab by rememberSaveable {
        mutableIntStateOf(if (info.videoFormats.isEmpty() && info.audioFormats.isNotEmpty()) 1 else 0)
    }
    var selectedVideo by rememberSaveable { mutableIntStateOf(-1) }
    var selectedAudio by rememberSaveable { mutableIntStateOf(-1) }

    LaunchedEffect(tab) {
        if (tab == 0 && selectedVideo < 0 && info.videoFormats.isNotEmpty()) {
            val preferred = info.videoFormats.indexOfFirst { it.hasAudio && it.height != null }
            selectedVideo = if (preferred >= 0) preferred else 0
        }
        if (tab == 1 && selectedAudio < 0 && info.audioFormats.isNotEmpty()) {
            selectedAudio = 0
        }
    }

    val formats = if (tab == 0) info.videoFormats else info.audioFormats
    val selectedIndex = if (tab == 0) selectedVideo else selectedAudio
    val selected = formats.getOrNull(selectedIndex)

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Choisir le format") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.ArrowBack, contentDescription = "Retour")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 10.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Button(
                        onClick = {
                            val fmt = selected ?: return@Button
                            if (launching) return@Button
                            launching = true
                            vm.startDownload(info, fmt) { error ->
                                launching = false
                                if (error == null) {
                                    onDone()
                                } else {
                                    scope.launch { snackbar.showSnackbar(error) }
                                }
                            }
                        },
                        enabled = selected != null && !launching,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                    ) {
                        if (launching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Lancement…")
                        } else {
                            Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = selected?.let { "Télécharger • ${it.quality}" } ?: "Choisissez un format",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { MediaHeader(info) }
            item {
                TabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                    Tab(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        text = { Text("Vidéo (${info.videoFormats.size})") },
                    )
                    Tab(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        text = { Text("Audio (${info.audioFormats.size})") },
                    )
                }
            }
            if (formats.isEmpty()) {
                item {
                    EmptyState(
                        icon = if (tab == 0) AppIcons.Movie else AppIcons.Music,
                        title = if (tab == 0) "Aucun format vidéo" else "Aucun format audio",
                        subtitle = if (tab == 0) "Cet élément ne propose pas de flux vidéo téléchargeable." else "Cet élément ne propose pas de flux audio séparé.",
                    )
                }
            } else {
                itemsIndexed(formats, key = { index, _ -> "${tab}_$index" }) { index, fmt ->
                    FormatRow(
                        fmt = fmt,
                        selected = index == selectedIndex,
                        onClick = {
                            if (tab == 0) selectedVideo = index else selectedAudio = index
                        },
                    )
                }
                item {
                    Text(
                        text = if (tab == 0) {
                            "Astuce : les formats « vidéo seule » n'incluent pas le son (haute résolution DASH). Choisissez un format « avec audio » ou téléchargez l'audio séparément."
                        } else {
                            "Astuce : l'audio se télécharge seul dans Music/OpenGrab, à écouter ou à fusionner avec une vidéo."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaHeader(info: MediaInfo) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (!info.thumbnail.isNullOrBlank()) {
                    AsyncImage(
                        model = info.thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        AppIcons.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                }
                val duration = formatDuration(info.duration)
                if (duration.isNotEmpty()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        contentColor = Color.White,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                    ) {
                        Text(
                            duration,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    info.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!info.uploader.isNullOrBlank()) {
                        Text(
                            info.uploader,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (info.extractor.isNotBlank()) {
                        Tag(info.extractor)
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatRow(fmt: FormatDto, selected: Boolean, onClick: () -> Unit) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = container),
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fmt.label.ifBlank { fmt.quality },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = formatSecondaryLine(fmt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatSecondaryLine(fmt: FormatDto): String {
    val parts = mutableListOf<String>()
    if (!fmt.isAudio) {
        if (fmt.width != null && fmt.height != null) parts += "${fmt.width}×${fmt.height}"
        val fps = fmt.fps
        if (fps != null && fps > 35) parts += "$fps fps"
    }
    val codecs = listOfNotNull(fmt.vcodec, fmt.acodec).distinct()
    if (codecs.isNotEmpty()) parts += codecs.joinToString(" / ")
    val size = fmt.sizeBytes
    parts += if (size != null && size > 0) {
        (if (fmt.filesize == null) "≈ " else "") + formatBytes(size)
    } else {
        "taille inconnue"
    }
    return parts.joinToString(" • ")
}
