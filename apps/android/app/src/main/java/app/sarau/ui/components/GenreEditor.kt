package app.sarau.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sarau.data.SarauConfig
import app.sarau.model.Album
import app.sarau.model.Artist
import app.sarau.model.ClientCommand
import app.sarau.model.EditGenresRequest
import app.sarau.model.GenreFlatItem
import app.sarau.model.GenreHierarchyResponse
import app.sarau.model.GenreTreeNode
import app.sarau.model.GenreWriteResult
import app.sarau.model.RemoveGenreRequest
import app.sarau.model.RenameGenreRequest
import app.sarau.model.SetGenreParentRequest
import app.sarau.model.Track
import app.sarau.playback.SarauAppContainer
import app.sarau.ui.phone.bounceClickable
import app.sarau.ui.theme.LocalSarauColors
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

sealed interface GenreEditorTarget {
    data class AlbumTarget(val album: Album, val trackCount: Int) : GenreEditorTarget
    data class TrackTarget(val track: Track) : GenreEditorTarget
    data class ArtistTarget(val artist: Artist, val albumCount: Int) : GenreEditorTarget
}

private fun ancestorsFor(genre: String, parentMap: Map<String, String>): List<String> {
    val chain = mutableListOf<String>()
    val visited = mutableSetOf(genre.lowercase())
    var cur = parentMap.entries.firstOrNull { it.key.equals(genre, ignoreCase = true) }?.value
    while (cur != null) {
        val key = cur.lowercase()
        if (!visited.add(key)) break
        chain.add(cur)
        cur = parentMap.entries.firstOrNull { it.key.equals(cur, ignoreCase = true) }?.value
    }
    return chain.reversed()
}

private fun expandAncestorsLocal(leaves: List<String>, parentMap: Map<String, String>): List<String> {
    val seen = mutableSetOf<String>()
    val out = mutableListOf<String>()
    for (leaf in leaves) {
        for (anc in ancestorsFor(leaf, parentMap)) {
            if (seen.add(anc.lowercase())) out.add(anc)
        }
        if (seen.add(leaf.lowercase())) out.add(leaf)
    }
    return out
}

private fun extractLeavesLocal(all: List<String>, parentMap: Map<String, String>): List<String> {
    val implied = mutableSetOf<String>()
    for (g in all) {
        for (anc in ancestorsFor(g, parentMap)) {
            implied.add(anc.lowercase())
        }
    }
    val leaves = all.filter { !implied.contains(it.lowercase()) }
    return if (leaves.isEmpty()) all else leaves
}

private fun findNodeByName(nodes: List<GenreTreeNode>, name: String): GenreTreeNode? {
    for (node in nodes) {
        if (node.name.equals(name, ignoreCase = true)) return node
        findNodeByName(node.children, name)?.let { return it }
    }
    return null
}

private fun collectSubtreeLower(node: GenreTreeNode?): Set<String> {
    val out = mutableSetOf<String>()
    if (node == null) return out
    fun walk(cur: GenreTreeNode) {
        out.add(cur.name.lowercase())
        cur.children.forEach { walk(it) }
    }
    walk(node)
    return out
}

private fun filterTree(nodes: List<GenreTreeNode>, query: String): List<GenreTreeNode> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return nodes
    val out = mutableListOf<GenreTreeNode>()
    for (node in nodes) {
        val matchingChildren = filterTree(node.children, q)
        if (node.name.lowercase().contains(q) || matchingChildren.isNotEmpty()) {
            out.add(node.copy(children = matchingChildren))
        }
    }
    return out
}

@Composable
private fun sarauTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = LocalSarauColors.current.accent,
    unfocusedBorderColor = LocalSarauColors.current.border.copy(alpha = 0.7f),
    focusedTextColor = LocalSarauColors.current.ink,
    unfocusedTextColor = LocalSarauColors.current.ink,
    cursorColor = LocalSarauColors.current.accent,
    focusedLabelColor = LocalSarauColors.current.accentStrong,
    unfocusedLabelColor = LocalSarauColors.current.inkMuted,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GenreEditorSheet(
    container: SarauAppContainer,
    config: SarauConfig,
    target: GenreEditorTarget,
    onDismiss: () -> Unit,
    onSaved: (GenreWriteResult) -> Unit,
) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var tree by remember { mutableStateOf<GenreHierarchyResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var treeBusy by remember { mutableStateOf(false) }
    var sheetTab by remember { mutableStateOf("select") } // "select" | "organize"
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var noticeMsg by remember { mutableStateOf<String?>(null) }
    var expandAncestors by remember { mutableStateOf(true) }
    var artistMode by remember { mutableStateOf("replace") } // "replace" | "add"
    var searchQuery by remember { mutableStateOf("") }

    // Direct visual tree editing state inside sheet
    var movingGenre by remember { mutableStateOf<String?>(null) }
    var propagateMove by remember { mutableStateOf(true) }
    var addingUnder by remember { mutableStateOf<String?>(null) } // "__ROOT__" or parent name
    var addInput by remember { mutableStateOf("") }
    var renamingGenre by remember { mutableStateOf<String?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deletingGenre by remember { mutableStateOf<String?>(null) }
    var removeFromFiles by remember { mutableStateOf(true) }

    val selectedLeaves = remember { mutableStateListOf<String>() }
    val expandedNodes = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(target) {
        loading = true
        errorMsg = null
        noticeMsg = null
        runCatching { container.api.getGenreTree(config) }
            .onSuccess { resp ->
                tree = resp
                val initialRaw = when (target) {
                    is GenreEditorTarget.AlbumTarget -> target.album.genres.ifEmpty {
                        listOfNotNull(target.album.genre?.takeIf { it.isNotBlank() })
                    }
                    is GenreEditorTarget.TrackTarget -> target.track.genres.ifEmpty {
                        listOfNotNull(target.track.genre?.takeIf { it.isNotBlank() })
                    }
                    is GenreEditorTarget.ArtistTarget -> emptyList()
                }
                selectedLeaves.clear()
                selectedLeaves.addAll(extractLeavesLocal(initialRaw, resp.parentMap))
                val neededParents = mutableSetOf<String>()
                for (sel in selectedLeaves) {
                    ancestorsFor(sel, resp.parentMap).forEach { neededParents.add(it.lowercase()) }
                }
                resp.flat.forEach { item ->
                    if (neededParents.contains(item.name.lowercase())) {
                        expandedNodes[item.name.lowercase()] = true
                    }
                }
                if (expandedNodes.isEmpty()) {
                    resp.roots.take(2).forEach { expandedNodes[it.name.lowercase()] = true }
                }
            }
            .onFailure { errorMsg = it.message ?: "Não foi possível carregar a árvore de gêneros." }
        loading = false
    }

    val parentMap = tree?.parentMap ?: emptyMap()
    val expandedPreview = remember(selectedLeaves.toList(), parentMap, expandAncestors) {
        if (expandAncestors) expandAncestorsLocal(selectedLeaves.toList(), parentMap)
        else selectedLeaves.toList()
    }
    val autoAncestors = remember(expandedPreview, selectedLeaves.toList()) {
        val leafSet = selectedLeaves.map { it.lowercase() }.toSet()
        expandedPreview.filter { !leafSet.contains(it.lowercase()) }
    }
    val filteredRoots = remember(tree, searchQuery) {
        filterTree(tree?.roots.orEmpty(), searchQuery)
    }
    val exactExists = remember(tree, searchQuery) {
        val q = searchQuery.trim()
        q.isNotEmpty() && tree?.flat?.any { it.name.equals(q, ignoreCase = true) } == true
    }
    val blockedMoveTargets = remember(tree, movingGenre) {
        val src = movingGenre ?: return@remember emptySet<String>()
        collectSubtreeLower(findNodeByName(tree?.roots.orEmpty(), src))
    }

    fun createGenreInline(nameRaw: String, parent: String?, autoSelect: Boolean) {
        val candidate = nameRaw.trim()
        if (candidate.isEmpty() || treeBusy) return
        treeBusy = true
        errorMsg = null
        scope.launch {
            runCatching {
                container.api.setGenreParent(
                    config,
                    SetGenreParentRequest(genre = candidate, parent = parent, propagateToFiles = false),
                )
            }.onSuccess { resp ->
                tree = resp.tree
                if (autoSelect && selectedLeaves.none { it.equals(candidate, ignoreCase = true) }) {
                    selectedLeaves.add(candidate)
                }
                parent?.let { expandedNodes[it.lowercase()] = true }
                addInput = ""
                addingUnder = null
                if (nameRaw == searchQuery) searchQuery = ""
                noticeMsg = if (parent != null) "\"$candidate\" criado em \"$parent\"." else "\"$candidate\" criado na raiz."
            }.onFailure { err ->
                errorMsg = err.message ?: "Erro ao criar gênero."
            }
            treeBusy = false
        }
    }

    fun moveGenreInline(genre: String, newParent: String?) {
        val curTree = tree ?: return
        if (treeBusy) return
        if (newParent != null && blockedMoveTargets.contains(newParent.lowercase())) return
        treeBusy = true
        errorMsg = null
        scope.launch {
            runCatching {
                container.api.setGenreParent(
                    config,
                    SetGenreParentRequest(
                        genre = genre,
                        parent = newParent,
                        propagateToFiles = propagateMove && curTree.tagEditingEnabled,
                    ),
                )
            }.onSuccess { resp ->
                tree = resp.tree
                movingGenre = null
                newParent?.let { expandedNodes[it.lowercase()] = true }
                val count = resp.result?.updatedFiles ?: 0
                noticeMsg = if (count > 0) "\"$genre\" movido ($count faixas atualizadas)." else "\"$genre\" movido na árvore."
            }.onFailure { err ->
                errorMsg = err.message ?: "Erro ao mover gênero."
            }
            treeBusy = false
        }
    }

    fun renameGenreInline(from: String) {
        val dest = renameInput.trim()
        if (dest.isEmpty() || dest == from || treeBusy) return
        treeBusy = true
        errorMsg = null
        scope.launch {
            runCatching {
                container.api.renameGenre(config, RenameGenreRequest(from = from, to = dest, expandAncestors = true))
            }.onSuccess { resp ->
                tree = resp.tree
                val idx = selectedLeaves.indexOfFirst { it.equals(from, ignoreCase = true) }
                if (idx >= 0) selectedLeaves[idx] = dest
                renamingGenre = null
                renameInput = ""
                noticeMsg = "Renomeado para \"$dest\"."
            }.onFailure { err ->
                errorMsg = err.message ?: "Erro ao renomear."
            }
            treeBusy = false
        }
    }

    fun removeGenreInline(genre: String) {
        val curTree = tree ?: return
        if (treeBusy) return
        treeBusy = true
        errorMsg = null
        scope.launch {
            runCatching {
                container.api.removeGenre(
                    config,
                    RemoveGenreRequest(genre = genre, removeFromFiles = removeFromFiles && curTree.tagEditingEnabled),
                )
            }.onSuccess { resp ->
                tree = resp.tree
                selectedLeaves.removeAll { it.equals(genre, ignoreCase = true) }
                deletingGenre = null
                noticeMsg = "\"$genre\" removido da árvore."
            }.onFailure { err ->
                errorMsg = err.message ?: "Erro ao remover gênero."
            }
            treeBusy = false
        }
    }

    val title = when (target) {
        is GenreEditorTarget.AlbumTarget -> target.album.name
        is GenreEditorTarget.TrackTarget -> target.track.title
        is GenreEditorTarget.ArtistTarget -> target.artist.name
    }
    val subtitleLeft = when (target) {
        is GenreEditorTarget.AlbumTarget -> target.album.artist
        is GenreEditorTarget.TrackTarget -> target.track.artist
        is GenreEditorTarget.ArtistTarget -> "${target.albumCount} álbuns"
    }
    val subtitleRight = when (target) {
        is GenreEditorTarget.AlbumTarget -> "${target.trackCount} faixas"
        is GenreEditorTarget.TrackTarget -> target.track.album
        is GenreEditorTarget.ArtistTarget -> "Edição em lote"
    }
    val coverId = when (target) {
        is GenreEditorTarget.AlbumTarget -> target.album.coverArtId
        is GenreEditorTarget.TrackTarget -> target.track.coverArtId
        is GenreEditorTarget.ArtistTarget -> target.artist.coverArtId
    }
    val scopeBadge = when (target) {
        is GenreEditorTarget.AlbumTarget -> "Álbum"
        is GenreEditorTarget.TrackTarget -> "Faixa"
        is GenreEditorTarget.ArtistTarget -> "Artista"
    }

    ModalBottomSheet(
        onDismissRequest = { if (!saving && !treeBusy) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                AsyncImage(
                    model = container.api.coverUrl(config, coverId, 160),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surfaceElevated),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Gêneros e árvore",
                            color = colors.ink,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            scopeBadge,
                            color = colors.accentStrong,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(colors.accent.copy(alpha = 0.16f))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    Text(title, color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(subtitleLeft, color = colors.inkMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(modifier = Modifier.width(1.dp).height(9.dp).background(colors.border))
                        Text(subtitleRight, color = colors.inkSubtle, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // 2-tab architectural switch: Select tags vs Organize hierarchy directly
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("select" to "Selecionar tags", "organize" to "Organizar árvore").forEach { (id, label) ->
                    val active = sheetTab == id
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (active) colors.accent else colors.surfaceElevated)
                            .clickable {
                                sheetTab = id
                                movingGenre = null
                                renamingGenre = null
                                deletingGenre = null
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            color = if (active) colors.accentInk else colors.inkMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            if (tree != null && !tree!!.tagEditingEnabled) {
                Text(
                    "O Hub ainda não está com SARAU_MUSIC_DIR montado para gravar tags diretamente nos arquivos.",
                    color = colors.accentStrong,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.accent.copy(alpha = 0.14f))
                        .padding(10.dp),
                )
            }

            if (sheetTab == "select" && target is GenreEditorTarget.ArtistTarget) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surfaceElevated)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("replace" to "Substituir tags", "add" to "Adicionar às atuais").forEach { (mode, label) ->
                        val active = artistMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (active) colors.surfaceActive else colors.surfaceElevated)
                                .clickable { artistMode = mode }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                color = if (active) colors.ink else colors.inkMuted,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            if (sheetTab == "select") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.border.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (selectedLeaves.isEmpty()) "Nenhum gênero selecionado"
                            else "Tags que serão gravadas (${expandedPreview.size})",
                            color = colors.inkMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Expandir pais", color = colors.inkMuted, fontSize = 11.sp)
                            Switch(
                                checked = expandAncestors,
                                onCheckedChange = { expandAncestors = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = colors.accentInk,
                                    checkedTrackColor = colors.accent,
                                ),
                                modifier = Modifier.height(22.dp),
                            )
                        }
                    }
                    if (selectedLeaves.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            selectedLeaves.toList().forEach { g ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(colors.accent.copy(alpha = 0.18f))
                                        .clickable { selectedLeaves.removeAll { it.equals(g, ignoreCase = true) } }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(g, color = colors.accentStrong, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Icon(Icons.Rounded.Close, contentDescription = "Remover", tint = colors.accentStrong, modifier = Modifier.size(12.dp))
                                }
                            }
                            autoAncestors.forEach { anc ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(colors.surface)
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Icon(Icons.Rounded.SubdirectoryArrowRight, contentDescription = null, tint = colors.inkSubtle, modifier = Modifier.size(12.dp))
                                    Text(anc, color = colors.inkMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            if (sheetTab == "organize" && movingGenre != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.accent.copy(alpha = 0.14f))
                        .border(1.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(modifier = Modifier.size(5.dp).background(colors.accent))
                            Text(
                                "Movendo \"$movingGenre\"",
                                color = colors.accentStrong,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            "Cancelar",
                            color = colors.inkMuted,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { movingGenre = null },
                        )
                    }
                    Text(
                        "Toque no novo gênero pai na árvore abaixo ou promova para raiz.",
                        color = colors.inkMuted,
                        fontSize = 11.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(colors.accent)
                                .clickable(enabled = !treeBusy) { movingGenre?.let { moveGenreInline(it, null) } }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.VerticalAlignTop, contentDescription = null, tint = colors.accentInk, modifier = Modifier.size(13.dp))
                            Text("Tornar raiz", color = colors.accentInk, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (tree?.tagEditingEnabled == true) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Gravar tags", color = colors.inkMuted, fontSize = 11.sp)
                                Switch(
                                    checked = propagateMove,
                                    onCheckedChange = { propagateMove = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = colors.accentInk, checkedTrackColor = colors.accent),
                                    modifier = Modifier.height(22.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Search + root add row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            if (sheetTab == "organize") "Filtrar árvore…" else "Buscar ou criar gênero…",
                            fontSize = 13.sp,
                            color = colors.inkSubtle,
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Limpar", tint = colors.inkMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    colors = sarauTextFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                if (sheetTab == "organize") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceElevated)
                            .border(1.dp, colors.border.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                            .clickable {
                                addingUnder = if (addingUnder == "__ROOT__") null else "__ROOT__"
                                addInput = ""
                            }
                            .padding(horizontal = 10.dp, vertical = 14.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                        Text("Raiz", color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (addingUnder == "__ROOT__") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = addInput,
                        onValueChange = { addInput = it },
                        placeholder = { Text("Novo gênero principal…", fontSize = 12.sp, color = colors.inkSubtle) },
                        singleLine = true,
                        shape = RoundedCornerShape(6.dp),
                        colors = sarauTextFieldColors(),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        enabled = !treeBusy && addInput.trim().isNotEmpty(),
                        onClick = { createGenreInline(addInput, null, sheetTab == "select") },
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text("Criar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            AnimatedVisibility(visible = sheetTab == "select" && searchQuery.trim().length >= 2 && !exactExists && tree != null) {
                val candidateName = searchQuery.trim()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.accent.copy(alpha = 0.12f))
                        .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Criar \"$candidateName\" na raiz",
                        color = colors.ink,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        enabled = !treeBusy,
                        onClick = { createGenreInline(candidateName, null, true) },
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("Criar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            noticeMsg?.let { msg ->
                Text(
                    msg,
                    color = colors.ok,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.ok.copy(alpha = 0.12f))
                        .clickable { noticeMsg = null }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }

            // Tree Picker / Direct Organizer
            if (loading) {
                Box(modifier = Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 330.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.border.copy(alpha = 0.45f), RoundedCornerShape(8.dp)),
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) {
                    items(filteredRoots, key = { it.name }) { root ->
                        SheetTreeNodeRow(
                            node = root,
                            depth = 0,
                            organizeMode = sheetTab == "organize",
                            searchActive = searchQuery.trim().isNotEmpty(),
                            selectedLeaves = selectedLeaves,
                            autoAncestors = autoAncestors,
                            expandedNodes = expandedNodes,
                            movingGenre = movingGenre,
                            blockedTargets = blockedMoveTargets,
                            addingUnder = addingUnder,
                            addInput = addInput,
                            renamingGenre = renamingGenre,
                            renameInput = renameInput,
                            deletingGenre = deletingGenre,
                            removeFromFiles = removeFromFiles,
                            tagEditingEnabled = tree?.tagEditingEnabled == true,
                            busy = treeBusy,
                            onAddInputChange = { addInput = it },
                            onRenameInputChange = { renameInput = it },
                            onRemoveFromFilesChange = { removeFromFiles = it },
                            onToggleSelect = { name ->
                                val existingIdx = selectedLeaves.indexOfFirst { it.equals(name, ignoreCase = true) }
                                if (existingIdx >= 0) selectedLeaves.removeAt(existingIdx) else selectedLeaves.add(name)
                            },
                            onToggleExpand = { name ->
                                val key = name.lowercase()
                                expandedNodes[key] = !(expandedNodes[key] ?: false)
                            },
                            onStartAddChild = { parent ->
                                expandedNodes[parent.lowercase()] = true
                                addingUnder = parent
                                addInput = ""
                                renamingGenre = null
                                deletingGenre = null
                            },
                            onCancelAdd = { addingUnder = null },
                            onConfirmAdd = { parent -> createGenreInline(addInput, parent, sheetTab == "select") },
                            onStartMove = { genre ->
                                movingGenre = genre
                                addingUnder = null
                                renamingGenre = null
                                deletingGenre = null
                            },
                            onMoveTo = { targetParent -> movingGenre?.let { moveGenreInline(it, targetParent) } },
                            onPromoteRoot = { genre -> moveGenreInline(genre, null) },
                            onStartRename = { genre ->
                                renamingGenre = genre
                                renameInput = genre
                                addingUnder = null
                                deletingGenre = null
                            },
                            onCancelRename = { renamingGenre = null },
                            onConfirmRename = { from -> renameGenreInline(from) },
                            onStartDelete = { genre ->
                                deletingGenre = if (deletingGenre.equals(genre, ignoreCase = true)) null else genre
                                addingUnder = null
                                renamingGenre = null
                            },
                            onCancelDelete = { deletingGenre = null },
                            onConfirmDelete = { genre -> removeGenreInline(genre) },
                        )
                    }
                }
            }

            errorMsg?.let { msg ->
                Text(msg, color = colors.danger, fontSize = 12.sp)
            }

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(enabled = !saving && !treeBusy, onClick = onDismiss) {
                    Text(if (sheetTab == "organize") "Fechar" else "Cancelar", color = colors.inkMuted)
                }
                if (sheetTab == "select") {
                    Button(
                        enabled = !saving && !loading && (tree?.tagEditingEnabled == true),
                        onClick = {
                            saving = true
                            errorMsg = null
                            val req = EditGenresRequest(
                                genres = selectedLeaves.toList(),
                                expandAncestors = expandAncestors,
                                mode = if (target is GenreEditorTarget.ArtistTarget) artistMode else null,
                            )
                            scope.launch {
                                runCatching {
                                    when (target) {
                                        is GenreEditorTarget.AlbumTarget -> container.api.updateAlbumGenres(config, target.album.id, req)
                                        is GenreEditorTarget.TrackTarget -> container.api.updateTrackGenres(config, target.track.id, req)
                                        is GenreEditorTarget.ArtistTarget -> container.api.updateArtistGenres(config, target.artist.id, req)
                                    }
                                }.onSuccess { result ->
                                    onSaved(result)
                                }.onFailure { err ->
                                    errorMsg = err.message ?: "Falha ao gravar tags."
                                }
                                saving = false
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) {
                        if (saving) {
                            CircularProgressIndicator(color = colors.accentInk, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Gravando…", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Salvar nas tags", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Button(
                        enabled = !treeBusy,
                        onClick = {
                            sheetTab = "select"
                            movingGenre = null
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                        modifier = Modifier.weight(1f).height(44.dp),
                    ) {
                        Text("Voltar para tags", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetTreeNodeRow(
    node: GenreTreeNode,
    depth: Int,
    organizeMode: Boolean,
    searchActive: Boolean,
    selectedLeaves: List<String>,
    autoAncestors: List<String>,
    expandedNodes: Map<String, Boolean>,
    movingGenre: String?,
    blockedTargets: Set<String>,
    addingUnder: String?,
    addInput: String,
    renamingGenre: String?,
    renameInput: String,
    deletingGenre: String?,
    removeFromFiles: Boolean,
    tagEditingEnabled: Boolean,
    busy: Boolean,
    onAddInputChange: (String) -> Unit,
    onRenameInputChange: (String) -> Unit,
    onRemoveFromFilesChange: (Boolean) -> Unit,
    onToggleSelect: (String) -> Unit,
    onToggleExpand: (String) -> Unit,
    onStartAddChild: (String) -> Unit,
    onCancelAdd: () -> Unit,
    onConfirmAdd: (String) -> Unit,
    onStartMove: (String) -> Unit,
    onMoveTo: (String) -> Unit,
    onPromoteRoot: (String) -> Unit,
    onStartRename: (String) -> Unit,
    onCancelRename: () -> Unit,
    onConfirmRename: (String) -> Unit,
    onStartDelete: (String) -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val isSelected = selectedLeaves.any { it.equals(node.name, ignoreCase = true) }
    val isAuto = !isSelected && autoAncestors.any { it.equals(node.name, ignoreCase = true) }
    val hasChildren = node.children.isNotEmpty()
    val isExpanded = searchActive || (expandedNodes[node.name.lowercase()] ?: false)
    val isMovingThis = organizeMode && movingGenre.equals(node.name, ignoreCase = true)
    val isBlocked = organizeMode && blockedTargets.contains(node.name.lowercase())
    val isMoveTarget = organizeMode && movingGenre != null && !isBlocked
    val isAddingHere = addingUnder.equals(node.name, ignoreCase = true)
    val isRenamingHere = organizeMode && renamingGenre.equals(node.name, ignoreCase = true)
    val isDeletingHere = organizeMode && deletingGenre.equals(node.name, ignoreCase = true)

    Column(modifier = Modifier.fillMaxWidth()) {
        if (isRenamingHere) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (10 + depth * 16).dp, end = 10.dp, top = 4.dp, bottom = 4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = onRenameInputChange,
                    singleLine = true,
                    shape = RoundedCornerShape(6.dp),
                    colors = sarauTextFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = !busy && renameInput.trim().isNotEmpty() && renameInput.trim() != node.name,
                    onClick = { onConfirmRename(node.name) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Salvar", tint = colors.accentStrong)
                }
                IconButton(onClick = onCancelRename, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancelar", tint = colors.inkMuted)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (isBlocked && movingGenre != null && !isMovingThis) 0.38f else 1f)
                    .background(
                        when {
                            isMovingThis -> colors.accent.copy(alpha = 0.16f)
                            isMoveTarget -> colors.surfaceActive.copy(alpha = 0.35f)
                            else -> colors.surfaceElevated
                        },
                    )
                    .clickable(enabled = !busy && !(organizeMode && movingGenre != null && isBlocked)) {
                        when {
                            isMoveTarget -> onMoveTo(node.name)
                            !organizeMode -> onToggleSelect(node.name)
                            hasChildren -> onToggleExpand(node.name)
                        }
                    }
                    .padding(start = (10 + depth * 16).dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (hasChildren) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onToggleExpand(node.name) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (isExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.inkMuted,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                } else {
                    Spacer(Modifier.width(24.dp))
                }

                Text(
                    node.name,
                    color = when {
                        isMovingThis -> colors.accentStrong
                        !organizeMode && isSelected -> colors.accentStrong
                        !organizeMode && isAuto -> colors.inkMuted
                        else -> colors.ink
                    },
                    fontSize = if (depth == 0) 14.sp else 13.sp,
                    fontWeight = if ((!organizeMode && isSelected) || depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                if (isMoveTarget) {
                    Text(
                        "Colocar aqui",
                        color = colors.accentStrong,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(colors.accent.copy(alpha = 0.18f))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                } else if (organizeMode) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(onClick = { onStartAddChild(node.name) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = "Subgênero", tint = colors.accent, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { onStartMove(node.name) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.OpenWith, contentDescription = "Mover", tint = colors.inkMuted, modifier = Modifier.size(15.dp))
                        }
                        if (depth > 0) {
                            IconButton(enabled = !busy, onClick = { onPromoteRoot(node.name) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.VerticalAlignTop, contentDescription = "Tornar raiz", tint = colors.inkMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                        IconButton(onClick = { onStartRename(node.name) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Renomear", tint = colors.inkMuted, modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = { onStartDelete(node.name) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remover", tint = colors.danger.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
                        }
                    }
                } else {
                    if (node.albumCount > 0) {
                        Text("${node.albumCount}", color = colors.inkSubtle, fontSize = 11.sp)
                    }
                    IconButton(onClick = { onStartAddChild(node.name) }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = "Novo subgênero", tint = colors.inkSubtle, modifier = Modifier.size(15.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                when {
                                    isSelected -> colors.accent
                                    isAuto -> colors.accent.copy(alpha = 0.22f)
                                    else -> colors.surface
                                },
                            )
                            .border(
                                1.dp,
                                if (isSelected || isAuto) colors.accent else colors.border,
                                RoundedCornerShape(4.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected || isAuto) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = if (isSelected) colors.accentInk else colors.accentStrong,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
        }

        if (isDeletingHere) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (16 + depth * 16).dp, end = 10.dp, top = 2.dp, bottom = 4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.danger.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (tagEditingEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Switch(
                            checked = removeFromFiles,
                            onCheckedChange = onRemoveFromFilesChange,
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.ink, checkedTrackColor = colors.danger),
                            modifier = Modifier.height(20.dp),
                        )
                        Text("Apagar tags", color = colors.ink, fontSize = 11.sp)
                    }
                } else {
                    Text("Remover?", color = colors.ink, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Cancelar",
                        color = colors.inkMuted,
                        fontSize = 11.sp,
                        modifier = Modifier.clickable(onClick = onCancelDelete).padding(4.dp),
                    )
                    Text(
                        "Remover",
                        color = colors.danger,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(enabled = !busy) { onConfirmDelete(node.name) }.padding(4.dp),
                    )
                }
            }
        }

        if (isAddingHere) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (16 + depth * 16).dp, end = 10.dp, top = 2.dp, bottom = 4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = addInput,
                    onValueChange = onAddInputChange,
                    placeholder = { Text("Subgênero em ${node.name}…", fontSize = 12.sp, color = colors.inkSubtle) },
                    singleLine = true,
                    shape = RoundedCornerShape(6.dp),
                    colors = sarauTextFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = !busy && addInput.trim().isNotEmpty(),
                    onClick = { onConfirmAdd(node.name) },
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text("Criar", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = onCancelAdd, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancelar", tint = colors.inkMuted, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (hasChildren && isExpanded) {
            node.children.forEach { child ->
                SheetTreeNodeRow(
                    node = child,
                    depth = depth + 1,
                    organizeMode = organizeMode,
                    searchActive = searchActive,
                    selectedLeaves = selectedLeaves,
                    autoAncestors = autoAncestors,
                    expandedNodes = expandedNodes,
                    movingGenre = movingGenre,
                    blockedTargets = blockedTargets,
                    addingUnder = addingUnder,
                    addInput = addInput,
                    renamingGenre = renamingGenre,
                    renameInput = renameInput,
                    deletingGenre = deletingGenre,
                    removeFromFiles = removeFromFiles,
                    tagEditingEnabled = tagEditingEnabled,
                    busy = busy,
                    onAddInputChange = onAddInputChange,
                    onRenameInputChange = onRenameInputChange,
                    onRemoveFromFilesChange = onRemoveFromFilesChange,
                    onToggleSelect = onToggleSelect,
                    onToggleExpand = onToggleExpand,
                    onStartAddChild = onStartAddChild,
                    onCancelAdd = onCancelAdd,
                    onConfirmAdd = onConfirmAdd,
                    onStartMove = onStartMove,
                    onMoveTo = onMoveTo,
                    onPromoteRoot = onPromoteRoot,
                    onStartRename = onStartRename,
                    onCancelRename = onCancelRename,
                    onConfirmRename = onConfirmRename,
                    onStartDelete = onStartDelete,
                    onCancelDelete = onCancelDelete,
                    onConfirmDelete = onConfirmDelete,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenreHierarchyManagerSheet(
    container: SarauAppContainer,
    config: SarauConfig,
    tree: GenreHierarchyResponse,
    initialGenre: String? = null,
    onDismiss: () -> Unit,
    onUpdated: (GenreHierarchyResponse, String?) -> Unit,
) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var busy by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var newName by remember { mutableStateOf("") }
    var newParent by remember { mutableStateOf<String?>(initialGenre) }
    var newParentMenu by remember { mutableStateOf(false) }

    var selectedGenre by remember { mutableStateOf(initialGenre ?: tree.flat.firstOrNull()?.name.orEmpty()) }
    var genreMenu by remember { mutableStateOf(false) }
    val selectedMeta = remember(tree, selectedGenre) {
        tree.flat.firstOrNull { it.name.equals(selectedGenre, ignoreCase = true) }
    }
    var targetParent by remember(selectedGenre, tree) { mutableStateOf(selectedMeta?.parent) }
    var moveMenu by remember { mutableStateOf(false) }
    var propagateMove by remember { mutableStateOf(true) }
    var renameTo by remember(selectedGenre) { mutableStateOf(selectedGenre) }
    var removeFromFiles by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(modifier = Modifier.size(6.dp).background(colors.accent))
                Text("Organizar árvore de gêneros", color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }

            // 1. Create new genre
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Novo gênero / subgênero", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Ex: Shoegaze, Bossa Nova…", fontSize = 13.sp, color = colors.inkSubtle) },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    colors = sarauTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                .clickable { newParentMenu = true }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text("Pai: ${newParent ?: "Raiz"}", color = colors.ink, fontSize = 12.sp)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = newParentMenu, onDismissRequest = { newParentMenu = false }) {
                            DropdownMenuItem(text = { Text("Raiz (principal)") }, onClick = { newParent = null; newParentMenu = false })
                            tree.flat.forEach { item ->
                                DropdownMenuItem(text = { Text(item.name) }, onClick = { newParent = item.name; newParentMenu = false })
                            }
                        }
                    }
                    Button(
                        enabled = !busy && newName.trim().isNotEmpty(),
                        onClick = {
                            busy = true
                            errorMsg = null
                            val created = newName.trim()
                            scope.launch {
                                runCatching {
                                    container.api.setGenreParent(
                                        config,
                                        SetGenreParentRequest(genre = created, parent = newParent, propagateToFiles = false),
                                    )
                                }.onSuccess { resp ->
                                    newName = ""
                                    selectedGenre = created
                                    statusMsg = "Gênero \"$created\" adicionado à árvore."
                                    onUpdated(resp.tree, statusMsg)
                                }.onFailure { errorMsg = it.message ?: "Erro ao criar gênero." }
                                busy = false
                            }
                        },
                        shape = RoundedCornerShape(6.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Criar", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // 2. Edit existing genre
            if (tree.flat.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Editar gênero existente", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

                    Box {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                .clickable { genreMenu = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(selectedGenre, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                selectedMeta?.let {
                                    val pathStr = if (it.ancestors.isEmpty()) "Raiz" else it.ancestors.joinToString(" › ")
                                    Text("$pathStr (${it.albumCount} álbuns)", color = colors.inkMuted, fontSize = 11.sp)
                                }
                            }
                            Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = colors.inkMuted)
                        }
                        DropdownMenu(expanded = genreMenu, onDismissRequest = { genreMenu = false }) {
                            tree.flat.forEach { item ->
                                DropdownMenuItem(
                                    text = { Text(item.name) },
                                    onClick = {
                                        selectedGenre = item.name
                                        genreMenu = false
                                    },
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                    .clickable { moveMenu = true }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text("Mover para: ${targetParent ?: "Raiz"}", color = colors.ink, fontSize = 12.sp)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(16.dp))
                            }
                            DropdownMenu(expanded = moveMenu, onDismissRequest = { moveMenu = false }) {
                                DropdownMenuItem(text = { Text("Raiz (principal)") }, onClick = { targetParent = null; moveMenu = false })
                                tree.flat
                                    .filter { !it.name.equals(selectedGenre, ignoreCase = true) }
                                    .forEach { item ->
                                        DropdownMenuItem(text = { Text(item.name) }, onClick = { targetParent = item.name; moveMenu = false })
                                    }
                            }
                        }
                        Button(
                            enabled = !busy && selectedGenre.isNotBlank(),
                            onClick = {
                                busy = true
                                errorMsg = null
                                scope.launch {
                                    runCatching {
                                        container.api.setGenreParent(
                                            config,
                                            SetGenreParentRequest(
                                                genre = selectedGenre,
                                                parent = targetParent,
                                                propagateToFiles = propagateMove && tree.tagEditingEnabled,
                                            ),
                                        )
                                    }.onSuccess { resp ->
                                        val count = resp.result?.updatedFiles ?: 0
                                        statusMsg = if (count > 0) "Movido! $count faixas atualizadas no disco." else "Hierarquia atualizada."
                                        onUpdated(resp.tree, statusMsg)
                                    }.onFailure { errorMsg = it.message ?: "Erro ao mover gênero." }
                                    busy = false
                                }
                            },
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent.copy(alpha = 0.20f), contentColor = colors.accentStrong),
                        ) {
                            Text("Aplicar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (tree.tagEditingEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Atualizar tags nos arquivos ao mover", color = colors.inkMuted, fontSize = 12.sp)
                            Switch(
                                checked = propagateMove,
                                onCheckedChange = { propagateMove = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = colors.accentInk, checkedTrackColor = colors.accent),
                                modifier = Modifier.height(24.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = renameTo,
                            onValueChange = { renameTo = it },
                            label = { Text("Renomear ou mesclar com", fontSize = 11.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            colors = sarauTextFieldColors(),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            enabled = !busy && renameTo.trim().isNotEmpty() && renameTo.trim() != selectedGenre,
                            onClick = {
                                busy = true
                                errorMsg = null
                                val dest = renameTo.trim()
                                scope.launch {
                                    runCatching {
                                        container.api.renameGenre(
                                            config,
                                            RenameGenreRequest(from = selectedGenre, to = dest, expandAncestors = true),
                                        )
                                    }.onSuccess { resp ->
                                        val count = resp.result?.updatedFiles ?: 0
                                        selectedGenre = dest
                                        statusMsg = "Renomeado para \"$dest\" ($count faixas)."
                                        onUpdated(resp.tree, statusMsg)
                                    }.onFailure { errorMsg = it.message ?: "Erro ao renomear." }
                                    busy = false
                                }
                            },
                            shape = RoundedCornerShape(6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.surface, contentColor = colors.ink),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Switch(
                                checked = removeFromFiles,
                                onCheckedChange = { removeFromFiles = it },
                                enabled = tree.tagEditingEnabled,
                                colors = SwitchDefaults.colors(checkedThumbColor = colors.accentInk, checkedTrackColor = colors.danger),
                                modifier = Modifier.height(24.dp),
                            )
                            Text("Apagar das tags dos arquivos", color = colors.inkMuted, fontSize = 11.sp)
                        }
                        TextButton(
                            enabled = !busy && selectedGenre.isNotBlank(),
                            onClick = {
                                busy = true
                                errorMsg = null
                                val removing = selectedGenre
                                scope.launch {
                                    runCatching {
                                        container.api.removeGenre(
                                            config,
                                            RemoveGenreRequest(genre = removing, removeFromFiles = removeFromFiles && tree.tagEditingEnabled),
                                        )
                                    }.onSuccess { resp ->
                                        val count = resp.result?.updatedFiles ?: 0
                                        selectedGenre = resp.tree.flat.firstOrNull()?.name.orEmpty()
                                        statusMsg = if (count > 0) "\"$removing\" removido de $count faixas." else "\"$removing\" removido da árvore."
                                        onUpdated(resp.tree, statusMsg)
                                    }.onFailure { errorMsg = it.message ?: "Erro ao remover gênero." }
                                    busy = false
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.danger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Remover", color = colors.danger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            if (tree.tagEditingEnabled) {
                Button(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        errorMsg = null
                        scope.launch {
                            runCatching { container.api.syncGenreHierarchy(config) }
                                .onSuccess { resp ->
                                    val count = resp.result?.updatedFiles ?: 0
                                    statusMsg = if (count > 0) "Árvore sincronizada em $count faixas." else "Todas as faixas já estão sincronizadas."
                                    onUpdated(resp.tree, statusMsg)
                                }
                                .onFailure { errorMsg = it.message ?: "Erro ao sincronizar árvore." }
                            busy = false
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.ink),
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Rounded.Sync, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Sincronizar pais nos arquivos", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            statusMsg?.let { Text(it, color = colors.ok, fontSize = 12.sp) }
            errorMsg?.let { Text(it, color = colors.danger, fontSize = 12.sp) }
        }
    }
}

@Composable
fun GenreTreeBrowser(
    container: SarauAppContainer,
    config: SarauConfig,
    topPadding: Dp,
    bottomPadding: Dp = 186.dp,
    onOpenGenre: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val scope = rememberCoroutineScope()
    var tree by remember { mutableStateOf<GenreHierarchyResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var mode by remember { mutableStateOf("tree") } // "tree" | "list"
    var editTreeMode by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var busyMixKey by remember { mutableStateOf<String?>(null) }
    var treeBusy by remember { mutableStateOf(false) }
    var bannerMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val expandedRoots = remember { mutableStateMapOf<String, Boolean>() }

    // Direct visual tree editing state
    var movingGenre by remember { mutableStateOf<String?>(null) }
    var propagateMove by remember { mutableStateOf(true) }
    var addingUnder by remember { mutableStateOf<String?>(null) }
    var addInput by remember { mutableStateOf("") }
    var renamingGenre by remember { mutableStateOf<String?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deletingGenre by remember { mutableStateOf<String?>(null) }
    var removeFromFiles by remember { mutableStateOf(true) }

    LaunchedEffect(config.hubUrl, config.authToken) {
        loading = true
        runCatching { container.api.getGenreTree(config) }
            .onSuccess {
                tree = it
                if (expandedRoots.isEmpty()) {
                    it.roots.take(2).forEach { root -> expandedRoots[root.name.lowercase()] = true }
                }
            }
        loading = false
    }

    val filteredRoots = remember(tree, search) {
        filterTree(tree?.roots.orEmpty(), search)
    }
    val filteredFlat = remember(tree, search) {
        val q = search.trim().lowercase()
        val all = tree?.flat.orEmpty()
        if (q.isEmpty()) all else all.filter { it.name.lowercase().contains(q) }
    }
    val blockedMoveTargets = remember(tree, movingGenre) {
        val src = movingGenre ?: return@remember emptySet<String>()
        collectSubtreeLower(findNodeByName(tree?.roots.orEmpty(), src))
    }

    fun playGenreMix(genreName: String, mixMode: String) {
        val key = "$genreName:$mixMode"
        if (busyMixKey != null) return
        busyMixKey = key
        scope.launch {
            runCatching {
                container.api.getMix(config, kind = "genre", mode = mixMode, genre = genreName, size = 40)
            }.onSuccess {
                if (it.tracks.isNotEmpty()) {
                    if (mixMode == "albums") container.sendCommand(ClientCommand.SetShuffle(false))
                    container.playTracks(it.tracks, 0)
                }
            }
            busyMixKey = null
        }
    }

    fun createGenre(parent: String?) {
        val candidate = addInput.trim()
        if (candidate.isEmpty() || treeBusy) return
        treeBusy = true
        errorMsg = null
        scope.launch {
            runCatching {
                container.api.setGenreParent(
                    config,
                    SetGenreParentRequest(genre = candidate, parent = parent, propagateToFiles = false),
                )
            }.onSuccess { resp ->
                tree = resp.tree
                parent?.let { expandedRoots[it.lowercase()] = true }
                addInput = ""
                addingUnder = null
                bannerMsg = if (parent != null) "Subgênero \"$candidate\" criado em \"$parent\"." else "Gênero \"$candidate\" criado na raiz."
            }.onFailure { errorMsg = it.message ?: "Erro ao criar gênero." }
            treeBusy = false
        }
    }

    fun moveGenre(genre: String, newParent: String?) {
        val curTree = tree ?: return
        if (treeBusy) return
        if (newParent != null && blockedMoveTargets.contains(newParent.lowercase())) return
        treeBusy = true
        errorMsg = null
        scope.launch {
            runCatching {
                container.api.setGenreParent(
                    config,
                    SetGenreParentRequest(
                        genre = genre,
                        parent = newParent,
                        propagateToFiles = propagateMove && curTree.tagEditingEnabled,
                    ),
                )
            }.onSuccess { resp ->
                tree = resp.tree
                movingGenre = null
                newParent?.let { expandedRoots[it.lowercase()] = true }
                val count = resp.result?.updatedFiles ?: 0
                val dest = newParent?.let { "para dentro de \"$it\"" } ?: "para o nível raiz"
                bannerMsg = if (count > 0) "\"$genre\" movido $dest ($count faixas atualizadas)." else "\"$genre\" movido $dest."
            }.onFailure { errorMsg = it.message ?: "Erro ao mover gênero." }
            treeBusy = false
        }
    }

    fun renameNode(from: String) {
        val dest = renameInput.trim()
        if (dest.isEmpty() || dest == from || treeBusy) return
        treeBusy = true
        errorMsg = null
        scope.launch {
            runCatching {
                container.api.renameGenre(config, RenameGenreRequest(from = from, to = dest, expandAncestors = true))
            }.onSuccess { resp ->
                tree = resp.tree
                renamingGenre = null
                renameInput = ""
                val count = resp.result?.updatedFiles ?: 0
                bannerMsg = if (count > 0) "Renomeado para \"$dest\" ($count faixas)." else "Renomeado para \"$dest\"."
            }.onFailure { errorMsg = it.message ?: "Erro ao renomear." }
            treeBusy = false
        }
    }

    fun removeNode(genre: String) {
        val curTree = tree ?: return
        if (treeBusy) return
        treeBusy = true
        errorMsg = null
        scope.launch {
            runCatching {
                container.api.removeGenre(
                    config,
                    RemoveGenreRequest(genre = genre, removeFromFiles = removeFromFiles && curTree.tagEditingEnabled),
                )
            }.onSuccess { resp ->
                tree = resp.tree
                deletingGenre = null
                val count = resp.result?.updatedFiles ?: 0
                bannerMsg = if (count > 0) "\"$genre\" removido de $count faixas." else "\"$genre\" removido da árvore."
            }.onFailure { errorMsg = it.message ?: "Erro ao remover gênero." }
            treeBusy = false
        }
    }

    fun syncTree() {
        if (treeBusy) return
        treeBusy = true
        errorMsg = null
        scope.launch {
            runCatching { container.api.syncGenreHierarchy(config) }
                .onSuccess { resp ->
                    tree = resp.tree
                    val count = resp.result?.updatedFiles ?: 0
                    bannerMsg = if (count > 0) "Árvore sincronizada em $count faixas." else "Todas as faixas já estão sincronizadas."
                }
                .onFailure { errorMsg = it.message ?: "Erro ao sincronizar árvore." }
            treeBusy = false
        }
    }

    when {
        loading -> Box(modifier = Modifier.fillMaxWidth().padding(top = topPadding + 40.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp)
        }
        tree == null || tree!!.flat.isEmpty() -> Box(modifier = Modifier.fillMaxWidth().padding(top = topPadding + 40.dp), contentAlignment = Alignment.Center) {
            Text("Nenhum gênero encontrado.", color = colors.inkMuted, fontSize = 14.sp)
        }
        else -> {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                listOf(
                                    Triple("tree", "Árvore", Icons.Rounded.AccountTree),
                                    Triple("list", "Lista", Icons.Rounded.FormatListBulleted),
                                ).forEach { (id, label, icon) ->
                                    val active = mode == id
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(if (active) colors.surfaceActive else colors.surface)
                                            .clickable { mode = id }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Icon(icon, contentDescription = null, tint = if (active) colors.accentStrong else colors.inkMuted, modifier = Modifier.size(14.dp))
                                        Text(
                                            label,
                                            color = if (active) colors.ink else colors.inkMuted,
                                            fontSize = 12.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                        )
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.surface)
                                        .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                        .bounceClickable(pressedScale = 0.94f) {
                                            mode = "tree"
                                            addingUnder = if (addingUnder == "__ROOT__") null else "__ROOT__"
                                            addInput = ""
                                        }
                                        .padding(horizontal = 9.dp, vertical = 7.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
                                    Text("Raiz", color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (editTreeMode) colors.accent else colors.surface)
                                        .border(
                                            1.dp,
                                            if (editTreeMode) colors.accent else colors.border.copy(alpha = 0.55f),
                                            RoundedCornerShape(6.dp),
                                        )
                                        .bounceClickable(pressedScale = 0.94f) {
                                            val next = !editTreeMode
                                            editTreeMode = next
                                            if (next) {
                                                mode = "tree"
                                            } else {
                                                movingGenre = null
                                                addingUnder = null
                                                renamingGenre = null
                                                deletingGenre = null
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.AccountTree,
                                        contentDescription = null,
                                        tint = if (editTreeMode) colors.accentInk else colors.accent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        if (editTreeMode) "Concluir" else "Editar árvore",
                                        color = if (editTreeMode) colors.accentInk else colors.ink,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        if (addingUnder == "__ROOT__") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = addInput,
                                    onValueChange = { addInput = it },
                                    placeholder = { Text("Novo gênero na raiz…", fontSize = 13.sp, color = colors.inkSubtle) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(6.dp),
                                    colors = sarauTextFieldColors(),
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    enabled = !treeBusy && addInput.trim().isNotEmpty(),
                                    onClick = { createGenre(null) },
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text("Criar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        // Pinned visual Move Banner
                        if (movingGenre != null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.accent.copy(alpha = 0.14f))
                                    .border(1.dp, colors.accent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Box(modifier = Modifier.size(5.dp).background(colors.accent))
                                        Text(
                                            "Movendo \"$movingGenre\"",
                                            color = colors.accentStrong,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    Text(
                                        "Cancelar",
                                        color = colors.inkMuted,
                                        fontSize = 12.sp,
                                        modifier = Modifier.clickable { movingGenre = null }.padding(4.dp),
                                    )
                                }
                                Text(
                                    "Toque em qualquer gênero abaixo para colocá-lo como filho, ou promova para raiz.",
                                    color = colors.inkMuted,
                                    fontSize = 11.sp,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(colors.accent)
                                            .clickable(enabled = !treeBusy) { movingGenre?.let { moveGenre(it, null) } }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Icon(Icons.Rounded.VerticalAlignTop, contentDescription = null, tint = colors.accentInk, modifier = Modifier.size(14.dp))
                                        Text("Tornar raiz", color = colors.accentInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    if (tree?.tagEditingEnabled == true) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Atualizar arquivos", color = colors.inkMuted, fontSize = 11.sp)
                                            Switch(
                                                checked = propagateMove,
                                                onCheckedChange = { propagateMove = it },
                                                colors = SwitchDefaults.colors(checkedThumbColor = colors.accentInk, checkedTrackColor = colors.accent),
                                                modifier = Modifier.height(22.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (editTreeMode && tree?.tagEditingEnabled == true) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Use +, mover, renomear ou remover em cada linha",
                                    color = colors.inkMuted,
                                    fontSize = 11.sp,
                                    modifier = Modifier.weight(1f),
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(colors.surfaceElevated)
                                        .clickable(enabled = !treeBusy) { syncTree() }
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                ) {
                                    if (treeBusy) {
                                        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(12.dp))
                                    } else {
                                        Icon(Icons.Rounded.Sync, contentDescription = null, tint = colors.accent, modifier = Modifier.size(13.dp))
                                    }
                                    Text("Sincronizar", color = colors.ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            placeholder = { Text("Filtrar gêneros…", fontSize = 13.sp, color = colors.inkSubtle) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (search.isNotEmpty()) {
                                    IconButton(onClick = { search = "" }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Limpar", tint = colors.inkMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(8.dp),
                            colors = sarauTextFieldColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        bannerMsg?.let { msg ->
                            Text(
                                msg,
                                color = colors.ok,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.ok.copy(alpha = 0.12f))
                                    .clickable { bannerMsg = null }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                        errorMsg?.let { msg ->
                            Text(
                                msg,
                                color = colors.danger,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.danger.copy(alpha = 0.12f))
                                    .clickable { errorMsg = null }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }

                if (mode == "tree") {
                    items(filteredRoots, key = { it.name }) { root ->
                        val isExpanded = search.trim().isNotEmpty() || (expandedRoots[root.name.lowercase()] ?: false)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                        ) {
                            RecursiveBrowserNode(
                                node = root,
                                depth = 0,
                                editMode = editTreeMode,
                                searchActive = search.trim().isNotEmpty(),
                                expandedMap = expandedRoots,
                                busyMixKey = busyMixKey,
                                treeBusy = treeBusy,
                                movingGenre = movingGenre,
                                blockedMoveTargets = blockedMoveTargets,
                                addingUnder = addingUnder,
                                addInput = addInput,
                                renamingGenre = renamingGenre,
                                renameInput = renameInput,
                                deletingGenre = deletingGenre,
                                removeFromFiles = removeFromFiles,
                                tagEditingEnabled = tree?.tagEditingEnabled == true,
                                onAddInputChange = { addInput = it },
                                onRenameInputChange = { renameInput = it },
                                onRemoveFromFilesChange = { removeFromFiles = it },
                                onOpenGenre = onOpenGenre,
                                onMixAlbums = { playGenreMix(it, "albums") },
                                onStartAddChild = { parent ->
                                    expandedRoots[parent.lowercase()] = true
                                    addingUnder = parent
                                    addInput = ""
                                    renamingGenre = null
                                    deletingGenre = null
                                },
                                onCancelAdd = { addingUnder = null },
                                onConfirmAdd = { parent -> createGenre(parent) },
                                onStartMove = { genre ->
                                    editTreeMode = true
                                    movingGenre = genre
                                    addingUnder = null
                                    renamingGenre = null
                                    deletingGenre = null
                                },
                                onMoveTo = { targetParent -> movingGenre?.let { moveGenre(it, targetParent) } },
                                onPromoteRoot = { genre -> moveGenre(genre, null) },
                                onStartRename = { genre ->
                                    renamingGenre = genre
                                    renameInput = genre
                                    addingUnder = null
                                    deletingGenre = null
                                },
                                onCancelRename = { renamingGenre = null },
                                onConfirmRename = { from -> renameNode(from) },
                                onStartDelete = { genre ->
                                    deletingGenre = if (deletingGenre.equals(genre, ignoreCase = true)) null else genre
                                    addingUnder = null
                                    renamingGenre = null
                                },
                                onCancelDelete = { deletingGenre = null },
                                onConfirmDelete = { genre -> removeNode(genre) },
                            )
                        }
                    }
                } else {
                    items(filteredFlat, key = { it.name }) { item ->
                        GenreFlatRow(
                            item = item,
                            busyMixKey = busyMixKey,
                            onOpen = { onOpenGenre(item.name) },
                            onMixAlbums = { playGenreMix(item.name, "albums") },
                            onOrganize = {
                                mode = "tree"
                                editTreeMode = true
                                movingGenre = item.name
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecursiveBrowserNode(
    node: GenreTreeNode,
    depth: Int,
    editMode: Boolean,
    searchActive: Boolean,
    expandedMap: MutableMap<String, Boolean>,
    busyMixKey: String?,
    treeBusy: Boolean,
    movingGenre: String?,
    blockedMoveTargets: Set<String>,
    addingUnder: String?,
    addInput: String,
    renamingGenre: String?,
    renameInput: String,
    deletingGenre: String?,
    removeFromFiles: Boolean,
    tagEditingEnabled: Boolean,
    onAddInputChange: (String) -> Unit,
    onRenameInputChange: (String) -> Unit,
    onRemoveFromFilesChange: (Boolean) -> Unit,
    onOpenGenre: (String) -> Unit,
    onMixAlbums: (String) -> Unit,
    onStartAddChild: (String) -> Unit,
    onCancelAdd: () -> Unit,
    onConfirmAdd: (String) -> Unit,
    onStartMove: (String) -> Unit,
    onMoveTo: (String) -> Unit,
    onPromoteRoot: (String) -> Unit,
    onStartRename: (String) -> Unit,
    onCancelRename: () -> Unit,
    onConfirmRename: (String) -> Unit,
    onStartDelete: (String) -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val hasChildren = node.children.isNotEmpty()
    val isExpanded = searchActive || (expandedMap[node.name.lowercase()] ?: false)
    val isMovingThis = movingGenre.equals(node.name, ignoreCase = true)
    val isBlocked = blockedMoveTargets.contains(node.name.lowercase())
    val isMoveTarget = movingGenre != null && !isBlocked
    val isAddingHere = addingUnder.equals(node.name, ignoreCase = true)
    val isRenamingHere = renamingGenre.equals(node.name, ignoreCase = true)
    val isDeletingHere = deletingGenre.equals(node.name, ignoreCase = true)
    val startPad = if (depth == 0) 12.dp else (14 + depth * 16).dp

    Column(modifier = Modifier.fillMaxWidth()) {
        if (depth > 0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startPad)
                    .height(1.dp)
                    .background(colors.border.copy(alpha = 0.25f)),
            )
        }

        if (isRenamingHere) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startPad, end = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = onRenameInputChange,
                    singleLine = true,
                    shape = RoundedCornerShape(6.dp),
                    colors = sarauTextFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = !treeBusy && renameInput.trim().isNotEmpty() && renameInput.trim() != node.name,
                    onClick = { onConfirmRename(node.name) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Salvar", tint = colors.accentStrong)
                }
                IconButton(onClick = onCancelRename, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancelar", tint = colors.inkMuted)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (movingGenre != null && isBlocked && !isMovingThis) 0.36f else 1f)
                    .background(
                        when {
                            isMovingThis -> colors.accent.copy(alpha = 0.16f)
                            isMoveTarget -> colors.surfaceElevated.copy(alpha = 0.45f)
                            else -> colors.surface
                        },
                    )
                    .clickable(enabled = !treeBusy && !(movingGenre != null && isBlocked)) {
                        when {
                            isMoveTarget -> onMoveTo(node.name)
                            else -> onOpenGenre(node.name)
                        }
                    }
                    .padding(
                        start = startPad,
                        end = 8.dp,
                        top = if (depth == 0) 11.dp else 8.dp,
                        bottom = if (depth == 0) 11.dp else 8.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (depth > 0) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(20.dp)
                            .background(colors.border.copy(alpha = 0.75f)),
                    )
                }
                if (hasChildren) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(colors.surfaceElevated)
                            .clickable {
                                val k = node.name.lowercase()
                                expandedMap[k] = !(expandedMap[k] ?: false)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (isExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.inkMuted,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            node.name,
                            color = if (isMovingThis) colors.accentStrong else colors.ink,
                            fontSize = if (depth == 0) 15.sp else 14.sp,
                            fontWeight = if (depth == 0) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (hasChildren) {
                            Text(
                                "${node.children.size}",
                                color = colors.accentStrong,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(colors.accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${node.albumCount} álbuns", color = colors.inkMuted, fontSize = 11.sp)
                        Box(modifier = Modifier.width(1.dp).height(9.dp).background(colors.border))
                        Text("${node.songCount} faixas", color = colors.inkSubtle, fontSize = 11.sp)
                    }
                }

                if (isMoveTarget) {
                    Text(
                        "Colocar aqui",
                        color = colors.accentStrong,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(colors.accent.copy(alpha = 0.18f))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                } else if (editMode) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        IconButton(onClick = { onStartAddChild(node.name) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = "Subgênero", tint = colors.accent, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { onStartMove(node.name) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.OpenWith, contentDescription = "Mover", tint = colors.inkMuted, modifier = Modifier.size(15.dp))
                        }
                        if (depth > 0) {
                            IconButton(enabled = !treeBusy, onClick = { onPromoteRoot(node.name) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.VerticalAlignTop, contentDescription = "Tornar raiz", tint = colors.inkMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                        IconButton(onClick = { onStartRename(node.name) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Renomear", tint = colors.inkMuted, modifier = Modifier.size(15.dp))
                        }
                        IconButton(onClick = { onStartDelete(node.name) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remover", tint = colors.danger.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
                        }
                    }
                } else {
                    val isBusy = busyMixKey == "${node.name}:albums" || busyMixKey == "${node.name}:tracks"
                    if (node.albumCount > 0) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.accent.copy(alpha = 0.16f))
                                .clickable { onMixAlbums(node.name) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(color = colors.accentStrong, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                            } else {
                                Icon(Icons.Rounded.Shuffle, contentDescription = "Mix do gênero", tint = colors.accentStrong, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                    IconButton(onClick = { onStartMove(node.name) }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.OpenWith, contentDescription = "Mover gênero", tint = colors.inkSubtle, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        if (isDeletingHere) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startPad, end = 10.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.danger.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (tagEditingEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Switch(
                            checked = removeFromFiles,
                            onCheckedChange = onRemoveFromFilesChange,
                            colors = SwitchDefaults.colors(checkedThumbColor = colors.ink, checkedTrackColor = colors.danger),
                            modifier = Modifier.height(20.dp),
                        )
                        Text("Apagar tags", color = colors.ink, fontSize = 11.sp)
                    }
                } else {
                    Text("Remover \"${node.name}\"?", color = colors.ink, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Cancelar", color = colors.inkMuted, fontSize = 11.sp, modifier = Modifier.clickable(onClick = onCancelDelete).padding(4.dp))
                    Text("Remover", color = colors.danger, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(enabled = !treeBusy) { onConfirmDelete(node.name) }.padding(4.dp))
                }
            }
        }

        if (isAddingHere) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startPad, end = 10.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = addInput,
                    onValueChange = onAddInputChange,
                    placeholder = { Text("Subgênero em ${node.name}…", fontSize = 12.sp, color = colors.inkSubtle) },
                    singleLine = true,
                    shape = RoundedCornerShape(6.dp),
                    colors = sarauTextFieldColors(),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    enabled = !treeBusy && addInput.trim().isNotEmpty(),
                    onClick = { onConfirmAdd(node.name) },
                    shape = RoundedCornerShape(6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text("Criar", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = onCancelAdd, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancelar", tint = colors.inkMuted, modifier = Modifier.size(16.dp))
                }
            }
        }

        AnimatedVisibility(
            visible = hasChildren && isExpanded,
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = if (depth == 0) 6.dp else 0.dp)) {
                node.children.forEach { child ->
                    RecursiveBrowserNode(
                        node = child,
                        depth = depth + 1,
                        editMode = editMode,
                        searchActive = searchActive,
                        expandedMap = expandedMap,
                        busyMixKey = busyMixKey,
                        treeBusy = treeBusy,
                        movingGenre = movingGenre,
                        blockedMoveTargets = blockedMoveTargets,
                        addingUnder = addingUnder,
                        addInput = addInput,
                        renamingGenre = renamingGenre,
                        renameInput = renameInput,
                        deletingGenre = deletingGenre,
                        removeFromFiles = removeFromFiles,
                        tagEditingEnabled = tagEditingEnabled,
                        onAddInputChange = onAddInputChange,
                        onRenameInputChange = onRenameInputChange,
                        onRemoveFromFilesChange = onRemoveFromFilesChange,
                        onOpenGenre = onOpenGenre,
                        onMixAlbums = onMixAlbums,
                        onStartAddChild = onStartAddChild,
                        onCancelAdd = onCancelAdd,
                        onConfirmAdd = onConfirmAdd,
                        onStartMove = onStartMove,
                        onMoveTo = onMoveTo,
                        onPromoteRoot = onPromoteRoot,
                        onStartRename = onStartRename,
                        onCancelRename = onCancelRename,
                        onConfirmRename = onConfirmRename,
                        onStartDelete = onStartDelete,
                        onCancelDelete = onCancelDelete,
                        onConfirmDelete = onConfirmDelete,
                    )
                }
            }
        }
    }
}

@Composable
private fun GenreFlatRow(
    item: GenreFlatItem,
    busyMixKey: String?,
    onOpen: () -> Unit,
    onMixAlbums: () -> Unit,
    onOrganize: () -> Unit,
) {
    val colors = LocalSarauColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surface)
            .border(1.dp, colors.border.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .clickable(onClick = onOpen)
            .padding(start = 14.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.name, color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.ancestors.isNotEmpty()) {
                    Text(
                        item.ancestors.joinToString(" › "),
                        color = colors.accentStrong,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Box(modifier = Modifier.width(1.dp).height(9.dp).background(colors.border))
                }
                Text("${item.albumCount} álbuns", color = colors.inkMuted, fontSize = 11.sp)
            }
        }
        if (item.albumCount > 0) {
            val isBusy = busyMixKey == "${item.name}:albums" || busyMixKey == "${item.name}:tracks"
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.accent.copy(alpha = 0.16f))
                    .clickable(onClick = onMixAlbums),
                contentAlignment = Alignment.Center,
            ) {
                if (isBusy) CircularProgressIndicator(color = colors.accentStrong, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                else Icon(Icons.Rounded.Shuffle, contentDescription = "Mix", tint = colors.accentStrong, modifier = Modifier.size(15.dp))
            }
        }
        IconButton(onClick = onOrganize, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Rounded.OpenWith, contentDescription = "Mover na árvore", tint = colors.inkSubtle, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
fun GenreDetailHeaderExtras(
    genreName: String,
    tree: GenreHierarchyResponse?,
    onOpenGenre: (String) -> Unit,
    onOpenOrganizer: () -> Unit,
) {
    val colors = LocalSarauColors.current
    if (tree == null) return
    val flatItem = remember(tree, genreName) {
        tree.flat.firstOrNull { it.name.equals(genreName, ignoreCase = true) }
    }
    val node = remember(tree, genreName) {
        findNodeByName(tree.roots, genreName)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (flatItem != null && flatItem.ancestors.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(flatItem.ancestors) { anc ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            anc,
                            color = colors.accentStrong,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { onOpenGenre(anc) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                        Text("›", color = colors.inkSubtle, fontSize = 12.sp)
                    }
                }
                item {
                    Text(genreName, color = colors.inkMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 2.dp))
                }
            }
        }

        val children = node?.children.orEmpty()
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (children.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(children, key = { it.name }) { child ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                .bounceClickable(pressedScale = 0.94f) { onOpenGenre(child.name) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(child.name, color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            if (child.albumCount > 0) {
                                Text("${child.albumCount}", color = colors.inkSubtle, fontSize = 11.sp)
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenOrganizer)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = colors.accent, modifier = Modifier.size(13.dp))
                Text("Organizar", color = colors.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
