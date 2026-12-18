package app.opengrab.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.opengrab.data.DlProgress
import app.opengrab.data.DownloadItem
import app.opengrab.data.PlayRequest
import app.opengrab.ui.AppIcons
import app.opengrab.ui.EmptyState
import app.opengrab.ui.MainViewModel
import app.opengrab.util.formatBytes
import app.opengrab.util.formatDate
import app.opengrab.util.resolvePlayerUri
import app.opengrab.util.shareDownload
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(vm: MainViewModel, onPlay: () -> Unit) {
    val context = LocalContext.current
    var filter by rememberSaveable { mutableStateOf("all") }
    var deleting by rememberSaveable { mutableStateOf<Long>(-1L) }

    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshDownloads()
            delay(800)
        }
    }

    val all = vm.downloads
    val activeCount = all.count { it.status == "running" || it.status == "paused" }
    val doneCount = all.count { it.status == "done" }
    val failedCount = all.count { it.status == "failed" }
    val list = when (filter) {
        "active" -> all.filter { it.status == "running" || it.status == "paused" }
        "done" -> all.filter { it.status == "done" }
        "failed" -> all.filter { it.status == "failed" }
        else -> all
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Téléchargements") },
                actions = {
                    IconButton(onClick = { vm.refreshDownloads() }) {
                        Icon(AppIcons.Refresh, contentDescription = "Actualiser")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = filter == "all", onClick = { filter = "all" }, label = { Text("Tous (${all.size})") })
                FilterChip(selected = filter == "active", onClick = { filter = "active" }, label = { Text("En cours ($activeCount)") })
                FilterChip(selected = filter == "done", onClick = { filter = "done" }, label = { Text("Terminés ($doneCount)") })
                if (failedCount > 0) {
                    FilterChip(selected = filter == "failed", onClick = { filter = "failed" }, label = { Text("Échecs ($failedCount)") })
                }
            }
            if (list.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = AppIcons.Download,
                        title = if (all.isEmpty()) "Aucun téléchargement" else "Rien dans cette vue",
                        subtitle = if (all.isEmpty()) {
                            "Collez un lien dans l'onglet Accueil, choisissez un format et lancez le téléchargement : il apparaîtra ici."
                        } else {
                            "Changez de filtre pour voir les autres téléchargements."
                        },
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.id }) { item ->
                        DownloadCard(
                            item = item,
                            progress = vm.progress[item.id],
                            confirmingDelete = deleting == item.id,
                            onPlay = {
                                val uri = resolvePlayerUri(context, item)
                                if (uri == null) {
                                    Toast.makeText(context, "Fichier introuvable sur le stockage.", Toast.LENGTH_SHORT).show()
                                } else {
                                    vm.playing = PlayRequest(uri.toString(), item.title, item.isAudio)
                                    onPlay()
                                }
                            },
                            onShare = { shareDownload(context, item) },
                            onDeleteClick = {
                                if (item.status == "done" && deleting != item.id) {
                                    deleting = item.id
                                } else {
                                    deleting = -1L
                                    vm.deleteDownload(item)
                                }
                            },
                            onCancelDelete = { deleting = -1L },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadCard(
    item: DownloadItem,
    progress: DlProgress?,
    confirmingDelete: Boolean,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDeleteClick: () -> Unit,
    onCancelDelete: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(84.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!item.thumbnail.isNullOrBlank()) {
                        AsyncImage(
                            model = item.thumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = if (item.isAudio) AppIcons.Music else AppIcons.Movie,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(if (item.isAudio) "Audio" else "Vidéo")
                            if (item.formatLabel.isNotBlank()) append(" • ${item.formatLabel}")
                            append(" • ${item.ext.uppercase()}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when (item.status) {
                "running", "paused" -> {
                    val total = progress?.total ?: -1L
                    val bytes = progress?.bytes ?: 0L
                    val fraction: Float? = if (total > 0) (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                    if (fraction != null) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        )
                    }
                    val detail = when {
                        total > 0 && fraction != null -> "${(fraction * 100).roundToInt()} % • ${formatBytes(bytes)} / ${formatBytes(total)}"
                        bytes > 0 -> formatBytes(bytes)
                        else -> "Préparation…"
                    }
                    Text(
                        text = if (item.status == "paused") "En pause • $detail" else "Téléchargement… $detail",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                "done" -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            AppIcons.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            "Terminé • ${formatDate(item.completedAt ?: item.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            AppIcons.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            "Échec • ${item.error ?: "erreur inconnue"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (confirmingDelete) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Supprimer le fichier du stockage ?",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onCancelDelete) { Text("Annuler") }
                        TextButton(onClick = onDeleteClick) { Text("Supprimer") }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (item.status) {
                        "done" -> {
                            TextButton(onClick = onPlay) {
                                Icon(AppIcons.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Lire")
                            }
                            TextButton(onClick = onShare) {
                                Icon(AppIcons.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Partager")
                            }
                            TextButton(onClick = onDeleteClick) {
                                Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Supprimer")
                            }
                        }
                        "failed" -> {
                            TextButton(onClick = onDeleteClick) {
                                Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retirer")
                            }
                        }
                        else -> {
                            TextButton(onClick = onDeleteClick) {
                                Icon(AppIcons.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Annuler")
                            }
                        }
                    }
                }
            }
        }
    }
}
