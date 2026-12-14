package com.example.ui.components

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.example.ui.theme.FavoriteRed
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.model.Track
import java.io.File

@Composable
fun TrackListItem(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
    isFavorite: Boolean = track.isFavorite,
    isDragging: Boolean = false,
    isHighlighted: Boolean = false,
    showReorderHandle: Boolean = false,
    reorderModifier: Modifier = Modifier,
    onEditTrackInfo: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onRemoveFromQueue: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current

    // The "open location" item is only offered when a containing folder can
    // actually be derived for this track (SAF document parent or file path).
    val canOpenLocation = remember(track.uriString, track.path) {
        trackFolderIntents(context, track).isNotEmpty()
    }

    // Keep duration separate from the artist so long artist names cannot
    // truncate the track length.
    val formattedDuration = remember(track.duration) {
        track.formattedDuration()
    }

    val targetBgColor = when {
        isDragging -> MaterialTheme.colorScheme.surfaceVariant
        isHighlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.085f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.22f)
    }

    val itemBgColor by animateColorAsState(
        targetValue = targetBgColor,
        animationSpec = tween(durationMillis = 350),
        label = "track_item_bg_${track.id}"
    )

    val itemShape = RoundedCornerShape(if (isDragging) 18.dp else 14.dp)
    val itemBorderColor = when {
        isDragging -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.70f)
        isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
        isHighlighted -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.16f)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .clip(itemShape)
            .clickable { onClick() }
            .background(itemBgColor)
            .border(
                width = 1.dp,
                color = itemBorderColor,
                shape = itemShape
            )
            .padding(start = 9.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
            .testTag("track_item_${track.id}")
    ) {
        // Thumbnail with playing overlay
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            val thumbnailRequest = remember(track.albumArtUri) {
                ImageRequest.Builder(context)
                    .data(track.albumArtUri ?: R.drawable.ic_default_art)
                    .size(150, 150)
                    .crossfade(false)
                    .error(R.drawable.ic_default_art)
                    .build()
            }

            AsyncImage(
                model = thumbnailRequest,
                contentDescription = "Обложка ${track.title}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(54.dp)
            )

            if (isCurrent) {
                val playingOverlayAlpha by animateFloatAsState(
                    targetValue = if (isPlaying) 0.46f else 0.28f,
                    animationSpec = tween(durationMillis = 260),
                    label = "playing_overlay_alpha_${track.id}"
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = playingOverlayAlpha)),
                    contentAlignment = Alignment.Center
                ) {
                    val eqScale by animateFloatAsState(
                        targetValue = if (isPlaying) 1.05f else 0.95f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
                        label = "eq_scale_${track.id}"
                    )
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = "Сейчас играет",
                        tint = Color.White,
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer {
                                scaleX = eqScale
                                scaleY = eqScale
                            }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        // Titles
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Action buttons grouped closely together near the right edge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier.padding(end = 0.dp)
        ) {
            // Duration is shown in the same position in every track list.
            Text(
                text = formattedDuration,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            // More options dropdown
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { menuExpanded = true }
                        .testTag("more_button_${track.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Опции трека",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    shape = RoundedCornerShape(26.dp),
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                    shadowElevation = 8.dp
                ) {
                    if (onEditTrackInfo != null) {
                        DropdownMenuItem(
                            text = { Text("Редактировать инфо") },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEditTrackInfo()
                            },
                            modifier = Modifier.testTag("menu_edit_info_${track.id}")
                        )
                    }
                    if (onPlayNext != null) {
                        DropdownMenuItem(
                            text = { Text("Играть следующей") },
                            leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onPlayNext()
                            }
                        )
                    }
                    if (onAddToQueue != null) {
                        DropdownMenuItem(
                            text = { Text("Добавить в очередь") },
                            leadingIcon = { Icon(Icons.Default.QueueMusic, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onAddToQueue()
                            }
                        )
                    }
                    if (onRemoveFromQueue != null) {
                        DropdownMenuItem(
                            text = { Text("Удалить из очереди") },
                            leadingIcon = { Icon(Icons.Default.QueueMusic, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRemoveFromQueue()
                            }
                        )
                    }
                    if (onRemoveFromPlaylist != null) {
                        DropdownMenuItem(
                            text = { Text("Удалить из плейлиста") },
                            leadingIcon = { Icon(Icons.Default.QueueMusic, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRemoveFromPlaylist()
                            },
                            modifier = Modifier.testTag("menu_remove_from_playlist_${track.id}")
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Добавить в плейлист") },
                        leadingIcon = { Icon(Icons.Default.PlaylistAdd, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onAddToPlaylist()
                        }
                    )
                    if (canOpenLocation) {
                        DropdownMenuItem(
                            text = { Text("Открыть расположение") },
                            leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                openTrackLocation(context, track)
                            },
                            modifier = Modifier.testTag("menu_open_location_${track.id}")
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (isFavorite) "Удалить из избранного" else "В избранное") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = null,
                                tint = if (isFavorite) FavoriteRed else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleFavorite()
                        }
                    )
                }
            }

            // Drag Handle for moving track
            if (showReorderHandle) {
                Box(
                    modifier = reorderModifier
                        .size(32.dp)
                        .testTag("reorder_handle_${track.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = "Переместить трек",
                        tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Candidate intents that open the folder containing [track], most reliable
 * first: the parent SAF document inside the granted tree, the parent as a
 * tree URI, the same folder addressed through the ExternalStorageProvider
 * from the plain file path (MediaStore tracks), and finally an explicit
 * DocumentsUI intent. Empty when no containing folder can be derived.
 * Plain file:// URIs are never used: starting another app with one throws
 * FileUriExposedException on API 24+.
 */
private fun trackFolderIntents(context: Context, track: Track): List<Intent> {
    val folderUris = mutableListOf<Uri>()
    val uri = track.uri

    // SAF: parent folder of the track's document, addressed first as a
    // document inside the original granted tree, then as a tree URI.
    // getTreeDocumentId throws for non-tree URIs (e.g. MediaStore file
    // URIs), which runCatching turns into "no SAF candidate".
    val documentId = when {
        DocumentsContract.isDocumentUri(context, uri) ->
            runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
        else -> runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
    }
    val authority = uri.authority
    if (documentId != null && authority != null) {
        val parentId = documentId.substringBeforeLast('/', missingDelimiterValue = "")
        if (parentId.isNotEmpty()) {
            val segments = uri.pathSegments
            if (segments.size >= 2 && segments[0] == "tree") {
                val treeUri = DocumentsContract.buildTreeDocumentUri(authority, segments[1])
                runCatching {
                    DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
                }.getOrNull()?.let { folderUris += it }
            }
            folderUris += DocumentsContract.buildTreeDocumentUri(authority, parentId)
        }
    }

    // ExternalStorageProvider: parent folder derived from the plain path.
    parentDocumentIdFromPath(track.path)?.let { parentDocId ->
        val externalAuthority = "com.android.externalstorage.documents"
        val volumeRootId = parentDocId.substringBefore(':') + ":"
        val rootTreeUri = DocumentsContract.buildTreeDocumentUri(externalAuthority, volumeRootId)
        runCatching {
            DocumentsContract.buildDocumentUriUsingTree(rootTreeUri, parentDocId)
        }.getOrNull()?.let { folderUris += it }
        folderUris += DocumentsContract.buildTreeDocumentUri(externalAuthority, parentDocId)
    }

    val uniqueFolderUris = folderUris.distinct()
    if (uniqueFolderUris.isEmpty()) return emptyList()

    val intents = uniqueFolderUris.map { folderUri ->
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(folderUri, DocumentsContract.Document.MIME_TYPE_DIR)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_ACTIVITY_NEW_TASK
            )
        }
    }.toMutableList()

    // Deterministic fallback: the system DocumentsUI file browser.
    intents += Intent(Intent.ACTION_VIEW).apply {
        setComponent(
            ComponentName(
                "com.android.documentsui",
                "com.android.documentsui.FilesActivity"
            )
        )
        setDataAndType(uniqueFolderUris.first(), DocumentsContract.Document.MIME_TYPE_DIR)
        addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_ACTIVITY_NEW_TASK
        )
    }
    return intents
}

/**
 * Maps a file path's parent directory to an ExternalStorageProvider
 * document id ("primary:Music/Album", "primary:", "ABCD-EFGH:Music", ...).
 * Returns null for paths outside /storage, which cannot be addressed that way.
 */
private fun parentDocumentIdFromPath(path: String): String? {
    if (path.isBlank()) return null
    val parentPath = File(path).parent?.replace('\\', '/') ?: return null
    val prefix = "/storage/"
    if (!parentPath.startsWith(prefix)) return null
    val rest = parentPath.removePrefix(prefix).trim('/')
    if (rest.isEmpty()) return null
    val (volume, relative) = when {
        rest == "emulated/0" || rest.startsWith("emulated/0/") ->
            "primary" to rest.removePrefix("emulated/0").trim('/')
        rest == "self/primary" || rest.startsWith("self/primary/") ->
            "primary" to rest.removePrefix("self/primary").trim('/')
        else -> {
            val slash = rest.indexOf('/')
            if (slash < 0) rest to ""
            else rest.substring(0, slash) to rest.substring(slash + 1)
        }
    }
    return if (relative.isEmpty()) "$volume:" else "$volume:$relative"
}

private fun openTrackLocation(context: Context, track: Track) {
    val candidates = trackFolderIntents(context, track)
    for (intent in candidates) {
        try {
            context.startActivity(intent)
            return
        } catch (_: Exception) {
            // No handler, access refused, malformed URI — try the next candidate.
        }
    }
    // Last resort: let the user pick an app that can open the folder.
    candidates.firstOrNull()?.let { first ->
        try {
            context.startActivity(
                Intent.createChooser(Intent(first), "Открыть папку трека")
            )
            return
        } catch (_: Exception) {
            // Fall through to the toast below.
        }
    }
    Toast.makeText(
        context,
        "Не удалось открыть расположение файла",
        Toast.LENGTH_SHORT
    ).show()
}
