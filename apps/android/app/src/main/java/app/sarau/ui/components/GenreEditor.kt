package app.sarau.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.Sync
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
    unfocusedBorderColor = LocalSarauColors.current.border.copy(alpha = 0.6f),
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
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var expandAncestors by remember { mutableStateOf(true) }
    var artistMode by remember { mutableStateOf("replace") } // "replace" | "add"
    var searchQuery by remember { mutableStateOf("") }
    var newGenreParent by remember { mutableStateOf<String?>(null) }
    var parentMenuOpen by remember { mutableStateOf(false) }
    var creatingGenre by remember { mutableStateOf(false) }

    val selectedLeaves = remember { mutableStateListOf<String>() }
    val expandedNodes = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(target) {
        loading = true
        errorMsg = null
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
                // Auto-expand roots that contain any selected genre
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

    val title = when (target) {
        is GenreEditorTarget.AlbumTarget -> target.album.name
        is GenreEditorTarget.TrackTarget -> target.track.title
        is GenreEditorTarget.ArtistTarget -> target.artist.name
    }
    val subtitle = when (target) {
        is GenreEditorTarget.AlbumTarget -> "${target.album.artist} · ${target.trackCount} faixas"
        is GenreEditorTarget.TrackTarget -> "${target.track.artist} · ${target.track.album}"
        is GenreEditorTarget.ArtistTarget -> "${target.albumCount} álbuns · edição em lote"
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
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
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
                        .size(48.dp)
                        .clip(if (target is GenreEditorTarget.ArtistTarget) CircleShape else RoundedCornerShape(10.dp))
                        .background(colors.surfaceElevated),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Editar gêneros",
                            color = colors.ink,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            scopeBadge,
                            color = colors.accentStrong,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.accent.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Text(title, color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, color = colors.inkMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (tree != null && !tree!!.tagEditingEnabled) {
                Text(
                    "O Hub ainda não está com SARAU_MUSIC_DIR montado para gravar tags diretamente nos arquivos.",
                    color = colors.accentStrong,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.accent.copy(alpha = 0.14f))
                        .padding(12.dp),
                )
            }

            // Artist mode selector
            if (target is GenreEditorTarget.ArtistTarget) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceElevated)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("replace" to "Substituir tags", "add" to "Adicionar às atuais").forEach { (mode, label) ->
                        val active = artistMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) colors.accent.copy(alpha = 0.18f) else colors.surfaceElevated)
                                .clickable { artistMode = mode }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                color = if (active) colors.accentStrong else colors.inkMuted,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // Active selection + auto-expanded ancestors preview
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceElevated)
                    .padding(12.dp),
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
                            modifier = Modifier.height(24.dp),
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
                                    .clip(CircleShape)
                                    .background(colors.accent.copy(alpha = 0.18f))
                                    .clickable { selectedLeaves.removeAll { it.equals(g, ignoreCase = true) } }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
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
                                    .clip(CircleShape)
                                    .background(colors.surface)
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                            ) {
                                Icon(Icons.Rounded.SubdirectoryArrowRight, contentDescription = null, tint = colors.inkSubtle, modifier = Modifier.size(12.dp))
                                Text(anc, color = colors.inkMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Search / Inline Create
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Buscar ou criar gênero...", fontSize = 13.sp, color = colors.inkSubtle) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Limpar", tint = colors.inkMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = sarauTextFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            AnimatedVisibility(visible = searchQuery.trim().length >= 2 && !exactExists && tree != null) {
                val candidateName = searchQuery.trim()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.accent.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Criar \"$candidateName\"", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box {
                            Text(
                                "Pai: ${newGenreParent ?: "Raiz (principal)"} ▾",
                                color = colors.accentStrong,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { parentMenuOpen = true }
                                    .padding(vertical = 2.dp),
                            )
                            DropdownMenu(expanded = parentMenuOpen, onDismissRequest = { parentMenuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Raiz (principal)") },
                                    onClick = {
                                        newGenreParent = null
                                        parentMenuOpen = false
                                    },
                                )
                                tree?.flat?.forEach { item ->
                                    DropdownMenuItem(
                                        text = { Text(item.name) },
                                        onClick = {
                                            newGenreParent = item.name
                                            parentMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                    Button(
                        enabled = !creatingGenre,
                        onClick = {
                            creatingGenre = true
                            errorMsg = null
                            scope.launch {
                                runCatching {
                                    container.api.setGenreParent(
                                        config,
                                        SetGenreParentRequest(
                                            genre = candidateName,
                                            parent = newGenreParent,
                                            propagateToFiles = false,
                                        ),
                                    )
                                }.onSuccess { resp ->
                                    tree = resp.tree
                                    if (selectedLeaves.none { it.equals(candidateName, ignoreCase = true) }) {
                                        selectedLeaves.add(candidateName)
                                    }
                                    newGenreParent?.let { expandedNodes[it.lowercase()] = true }
                                    searchQuery = ""
                                }.onFailure { err ->
                                    errorMsg = err.message ?: "Erro ao criar gênero."
                                }
                                creatingGenre = false
                            }
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        if (creatingGenre) {
                            CircularProgressIndicator(color = colors.accentInk, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                        } else {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Criar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Tree Picker
            if (loading) {
                Box(modifier = Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp)
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 320.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceElevated),
                    contentPadding = PaddingValues(vertical = 6.dp),
                ) {
                    items(filteredRoots, key = { it.name }) { root ->
                        PickerTreeNodeRow(
                            node = root,
                            depth = 0,
                            searchActive = searchQuery.trim().isNotEmpty(),
                            selectedLeaves = selectedLeaves,
                            autoAncestors = autoAncestors,
                            expandedNodes = expandedNodes,
                            onToggleSelect = { name ->
                                val existingIdx = selectedLeaves.indexOfFirst { it.equals(name, ignoreCase = true) }
                                if (existingIdx >= 0) {
                                    selectedLeaves.removeAt(existingIdx)
                                } else {
                                    selectedLeaves.add(name)
                                }
                            },
                            onToggleExpand = { name ->
                                val key = name.lowercase()
                                expandedNodes[key] = !(expandedNodes[key] ?: false)
                            },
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
                TextButton(enabled = !saving, onClick = onDismiss) {
                    Text("Cancelar", color = colors.inkMuted)
                }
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
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.accentInk),
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    if (saving) {
                        CircularProgressIndicator(color = colors.accentInk, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Gravando nos arquivos...", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Salvar nas tags", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerTreeNodeRow(
    node: GenreTreeNode,
    depth: Int,
    searchActive: Boolean,
    selectedLeaves: List<String>,
    autoAncestors: List<String>,
    expandedNodes: Map<String, Boolean>,
    onToggleSelect: (String) -> Unit,
    onToggleExpand: (String) -> Unit,
) {
    val colors = LocalSarauColors.current
    val isSelected = selectedLeaves.any { it.equals(node.name, ignoreCase = true) }
    val isAuto = !isSelected && autoAncestors.any { it.equals(node.name, ignoreCase = true) }
    val hasChildren = node.children.isNotEmpty()
    val isExpanded = searchActive || (expandedNodes[node.name.lowercase()] ?: false)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleSelect(node.name) }
                .padding(start = (12 + depth * 18).dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (hasChildren) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable { onToggleExpand(node.name) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (isExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.inkMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                Spacer(Modifier.width(24.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    node.name,
                    color = when {
                        isSelected -> colors.accentStrong
                        isAuto -> colors.inkMuted
                        else -> colors.ink
                    },
                    fontSize = if (depth == 0) 14.sp else 13.sp,
                    fontWeight = if (isSelected || depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (node.albumCount > 0) {
                Text(
                    "${node.albumCount}",
                    color = colors.inkSubtle,
                    fontSize = 11.sp,
                )
            }

            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isSelected -> colors.accent
                            isAuto -> colors.accent.copy(alpha = 0.22f)
                            else -> colors.surface
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected || isAuto) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (isSelected) colors.accentInk else colors.accentStrong,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        if (hasChildren && isExpanded) {
            node.children.forEach { child ->
                PickerTreeNodeRow(
                    node = child,
                    depth = depth + 1,
                    searchActive = searchActive,
                    selectedLeaves = selectedLeaves,
                    autoAncestors = autoAncestors,
                    expandedNodes = expandedNodes,
                    onToggleSelect = onToggleSelect,
                    onToggleExpand = onToggleExpand,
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

    // Create new genre
    var newName by remember { mutableStateOf("") }
    var newParent by remember { mutableStateOf<String?>(initialGenre) }
    var newParentMenu by remember { mutableStateOf(false) }

    // Manage selected genre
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = colors.accent, modifier = Modifier.size(22.dp))
                Text("Organizar árvore de gêneros", color = colors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }

            // 1. Create new genre
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceElevated)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Novo gênero / subgênero", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Ex: Shoegaze, Bossa Nova...", fontSize = 13.sp, color = colors.inkSubtle) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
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
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface)
                                .clickable { newParentMenu = true }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                        shape = CircleShape,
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
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceElevated)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Editar gênero existente", color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

                    Box {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surface)
                                .clickable { genreMenu = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(selectedGenre, color = colors.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                selectedMeta?.let {
                                    val pathStr = if (it.ancestors.isEmpty()) "Raiz" else it.ancestors.joinToString(" › ")
                                    Text("$pathStr · ${it.albumCount} álbuns", color = colors.inkMuted, fontSize = 11.sp)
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

                    // Move parent
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surface)
                                    .clickable { moveMenu = true }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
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
                            shape = CircleShape,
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

                    // Rename / Merge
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
                            shape = RoundedCornerShape(12.dp),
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
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.surface, contentColor = colors.ink),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }

                    // Remove genre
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

            // 3. Sync hierarchy to disk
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
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.ink),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Rounded.Sync, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Propagar gêneros pais nos arquivos", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
    var search by remember { mutableStateOf("") }
    var busyMixKey by remember { mutableStateOf<String?>(null) }
    var managerOpen by remember { mutableStateOf(false) }
    var managerInitialGenre by remember { mutableStateOf<String?>(null) }
    var bannerMsg by remember { mutableStateOf<String?>(null) }
    val expandedRoots = remember { mutableStateMapOf<String, Boolean>() }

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
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surfaceElevated)
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (active) colors.accent.copy(alpha = 0.18f) else colors.surfaceElevated)
                                            .clickable { mode = id }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Icon(icon, contentDescription = null, tint = if (active) colors.accentStrong else colors.inkMuted, modifier = Modifier.size(14.dp))
                                        Text(
                                            label,
                                            color = if (active) colors.accentStrong else colors.inkMuted,
                                            fontSize = 12.sp,
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceElevated)
                                    .bounceClickable(pressedScale = 0.94f) {
                                        managerInitialGenre = null
                                        managerOpen = true
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
                                Text("Organizar", color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            placeholder = { Text("Filtrar gêneros...", fontSize = 13.sp, color = colors.inkSubtle) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (search.isNotEmpty()) {
                                    IconButton(onClick = { search = "" }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Limpar", tint = colors.inkMuted, modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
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
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.ok.copy(alpha = 0.12f))
                                    .clickable { bannerMsg = null }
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
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.surfaceElevated),
                        ) {
                            GenreTreeRow(
                                node = root,
                                depth = 0,
                                isExpanded = isExpanded,
                                busyMixKey = busyMixKey,
                                onToggleExpand = {
                                    val k = root.name.lowercase()
                                    expandedRoots[k] = !(expandedRoots[k] ?: false)
                                },
                                onOpen = { onOpenGenre(root.name) },
                                onMixAlbums = { playGenreMix(root.name, "albums") },
                                onMixTracks = { playGenreMix(root.name, "tracks") },
                                onOrganize = {
                                    managerInitialGenre = root.name
                                    managerOpen = true
                                },
                            )
                            AnimatedVisibility(
                                visible = isExpanded && root.children.isNotEmpty(),
                                enter = expandVertically(),
                                exit = shrinkVertically(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                ) {
                                    root.children.forEach { child ->
                                        RecursiveGenreBranch(
                                            node = child,
                                            depth = 1,
                                            searchActive = search.trim().isNotEmpty(),
                                            expandedMap = expandedRoots,
                                            busyMixKey = busyMixKey,
                                            onOpenGenre = onOpenGenre,
                                            onMixAlbums = { playGenreMix(it, "albums") },
                                            onMixTracks = { playGenreMix(it, "tracks") },
                                            onOrganize = {
                                                managerInitialGenre = it
                                                managerOpen = true
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(filteredFlat, key = { it.name }) { item ->
                        GenreFlatRow(
                            item = item,
                            busyMixKey = busyMixKey,
                            onOpen = { onOpenGenre(item.name) },
                            onMixAlbums = { playGenreMix(item.name, "albums") },
                            onMixTracks = { playGenreMix(item.name, "tracks") },
                            onOrganize = {
                                managerInitialGenre = item.name
                                managerOpen = true
                            },
                        )
                    }
                }
            }
        }
    }

    if (managerOpen && tree != null) {
        GenreHierarchyManagerSheet(
            container = container,
            config = config,
            tree = tree!!,
            initialGenre = managerInitialGenre,
            onDismiss = { managerOpen = false },
            onUpdated = { updatedTree, msg ->
                tree = updatedTree
                if (!msg.isNullOrBlank()) bannerMsg = msg
            },
        )
    }
}

@Composable
private fun RecursiveGenreBranch(
    node: GenreTreeNode,
    depth: Int,
    searchActive: Boolean,
    expandedMap: MutableMap<String, Boolean>,
    busyMixKey: String?,
    onOpenGenre: (String) -> Unit,
    onMixAlbums: (String) -> Unit,
    onMixTracks: (String) -> Unit,
    onOrganize: (String) -> Unit,
) {
    val isExpanded = searchActive || (expandedMap[node.name.lowercase()] ?: false)
    Column(modifier = Modifier.fillMaxWidth()) {
        GenreTreeRow(
            node = node,
            depth = depth,
            isExpanded = isExpanded,
            busyMixKey = busyMixKey,
            onToggleExpand = {
                val k = node.name.lowercase()
                expandedMap[k] = !(expandedMap[k] ?: false)
            },
            onOpen = { onOpenGenre(node.name) },
            onMixAlbums = { onMixAlbums(node.name) },
            onMixTracks = { onMixTracks(node.name) },
            onOrganize = { onOrganize(node.name) },
        )
        if (isExpanded && node.children.isNotEmpty()) {
            node.children.forEach { grand ->
                RecursiveGenreBranch(
                    node = grand,
                    depth = depth + 1,
                    searchActive = searchActive,
                    expandedMap = expandedMap,
                    busyMixKey = busyMixKey,
                    onOpenGenre = onOpenGenre,
                    onMixAlbums = onMixAlbums,
                    onMixTracks = onMixTracks,
                    onOrganize = onOrganize,
                )
            }
        }
    }
}

@Composable
private fun GenreTreeRow(
    node: GenreTreeNode,
    depth: Int,
    isExpanded: Boolean,
    busyMixKey: String?,
    onToggleExpand: () -> Unit,
    onOpen: () -> Unit,
    onMixAlbums: () -> Unit,
    onMixTracks: () -> Unit,
    onOrganize: () -> Unit,
) {
    val colors = LocalSarauColors.current
    val hasChildren = node.children.isNotEmpty()
    val startPad = if (depth == 0) 12.dp else (14 + depth * 18).dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = startPad, end = 8.dp, top = if (depth == 0) 12.dp else 7.dp, bottom = if (depth == 0) 12.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (depth > 0) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(22.dp)
                    .clip(CircleShape)
                    .background(colors.border.copy(alpha = 0.7f)),
            )
        }
        if (hasChildren) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (depth == 0) colors.surface else colors.surface.copy(alpha = 0.7f))
                    .clickable(onClick = onToggleExpand),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.inkMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    node.name,
                    color = colors.ink,
                    fontSize = if (depth == 0) 16.sp else 14.sp,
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
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                "${node.albumCount} álbuns · ${node.songCount} faixas",
                color = colors.inkMuted,
                fontSize = 11.sp,
                maxLines = 1,
            )
        }

        val albumsBusy = busyMixKey == "${node.name}:albums"
        val tracksBusy = busyMixKey == "${node.name}:tracks"
        if (node.albumCount > 0) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.16f))
                    .clickable(onClick = onMixAlbums),
                contentAlignment = Alignment.Center,
            ) {
                if (albumsBusy || tracksBusy) {
                    CircularProgressIndicator(color = colors.accentStrong, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                } else {
                    Icon(Icons.Rounded.Shuffle, contentDescription = "Mix do gênero", tint = colors.accentStrong, modifier = Modifier.size(15.dp))
                }
            }
        }
        IconButton(onClick = onOrganize, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Rounded.Edit, contentDescription = "Organizar gênero", tint = colors.inkSubtle, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun GenreFlatRow(
    item: GenreFlatItem,
    busyMixKey: String?,
    onOpen: () -> Unit,
    onMixAlbums: () -> Unit,
    onMixTracks: () -> Unit,
    onOrganize: () -> Unit,
) {
    val colors = LocalSarauColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceElevated)
            .clickable(onClick = onOpen)
            .padding(start = 14.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.name, color = colors.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = buildString {
                if (item.ancestors.isNotEmpty()) {
                    append(item.ancestors.joinToString(" › "))
                    append(" · ")
                }
                append("${item.albumCount} álbuns · ${item.songCount} faixas")
            }
            Text(meta, color = colors.inkMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item.albumCount > 0) {
            val isBusy = busyMixKey == "${item.name}:albums" || busyMixKey == "${item.name}:tracks"
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(colors.accent.copy(alpha = 0.16f))
                    .clickable(onClick = onMixAlbums),
                contentAlignment = Alignment.Center,
            ) {
                if (isBusy) CircularProgressIndicator(color = colors.accentStrong, strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                else Icon(Icons.Rounded.Shuffle, contentDescription = "Mix", tint = colors.accentStrong, modifier = Modifier.size(15.dp))
            }
        }
        IconButton(onClick = onOrganize, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Rounded.Edit, contentDescription = "Organizar", tint = colors.inkSubtle, modifier = Modifier.size(15.dp))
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
                                .clip(RoundedCornerShape(6.dp))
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
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.surfaceElevated)
                                .bounceClickable(pressedScale = 0.94f) { onOpenGenre(child.name) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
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
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
                    .clickable(onClick = onOpenOrganizer)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = colors.accent, modifier = Modifier.size(13.dp))
                Text("Organizar", color = colors.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
