package de.reuschlerit.familyplaner.ui.phase3

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.components.*
import de.reuschlerit.familyplaner.ui.screens.*
import kotlinx.coroutines.launch

private val reactionEmojis = listOf("❤️", "😂", "😍", "👍", "😮")

@Composable
fun GalleryScreen(nav: NavHostController, vm: Phase3ViewModel = hiltViewModel()) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val photos by vm.photos.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var folders by remember { mutableStateOf(false) }
    SubScaffold("Galerie", nav, actions = {
        if (vm.canWrite(Module.GALLERY)) IconButton(onClick = { folders = true }) { Icon(Icons.Default.Folder, "Ordner vom Handy freigeben") }
    }, fab = { if (vm.canWrite(Module.GALLERY)) FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Default.Add, "Neues Album") } }) { pad ->
        if (albums.isEmpty()) Box(Modifier.padding(pad)) { EmptyHint("Noch keine Alben. Lege eins an – z. B. „Sommerurlaub 2027“.") }
        LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.padding(pad), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(albums.sortedByDescending { it.updatedAt }, key = { it.id }) { a ->
                val inAlbum = photos.filter { it.data.albumId == a.id }
                val cover = a.data.coverMediaId ?: inAlbum.maxByOrNull { it.data.takenAt ?: 0 }?.data?.mediaId
                // 0.16.4: nur das Bild runden – vorher schnitt die runde Ecke die Anzahl unten links ab
                Column(Modifier.clip(RoundedCornerShape(14.dp)).clickable { nav.navigate("gallery/${a.id}") }.padding(bottom = 6.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                        if (cover != null) ServerImage(cover, thumb = true, modifier = Modifier.fillMaxSize()) else Text("🖼️", fontSize = 40.sp)
                        if (a.data.visibleTo != null) Icon(Icons.Default.Lock, "Nur für ausgewählte", Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp), tint = Color.White)
                    }
                    Text(a.data.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp))
                    Text("${inAlbum.size} ${if (inAlbum.size == 1) "Eintrag" else "Einträge"}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp))
                }
            }
        }
    }
    if (creating) AlbumDialog(vm, null, onDismiss = { creating = false }) { d -> vm.save(RecordTypes.ALBUM, AlbumData.serializer(), d) { nav.navigate("gallery/$it") }; creating = false }
    if (folders) FolderShareDialog(vm, albums.associate { it.id to it.data.title }) { folders = false }
}

/** 0.16.0: Ordner vom Handy als Album freigeben (z. B. für den Bilderrahmen). */
@Composable
private fun FolderShareDialog(vm: Phase3ViewModel, albumTitles: Map<String, String>, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var links by remember { mutableStateOf(de.reuschlerit.familyplaner.data.FolderShare.links(context)) }
    var videos by remember { mutableStateOf(true) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            val name = de.reuschlerit.familyplaner.data.FolderShare.folderName(context, tree)
            vm.save(RecordTypes.ALBUM, AlbumData.serializer(), AlbumData("📱 $name", description = "Ordner vom Handy – wird automatisch abgeglichen")) { albumId ->
                de.reuschlerit.familyplaner.data.FolderShare.add(context, tree, albumId, name, videos)
                links = de.reuschlerit.familyplaner.data.FolderShare.links(context)
                Feedback.show("„$name“ wird hochgeladen …")
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ordner vom Handy") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ein Ordner dieses Handys (z. B. Kamera oder ein eigener Ordner „Bilderrahmen“) wird als Album geteilt. Neue Fotos und Videos " +
                    "kommen alle 6 Stunden im WLAN dazu, gelöschte verschwinden. Ideal für den Bilderrahmen.", style = MaterialTheme.typography.bodySmall)
                links.forEach { l ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text("📁 ${l.name} → ${albumTitles[l.albumId] ?: "Album"}", fontWeight = FontWeight.SemiBold)
                            Text("${l.uploaded.size} Dateien · " + (if (l.lastRun > 0) "zuletzt " + java.time.Instant.ofEpochMilli(l.lastRun).atZone(java.time.ZoneId.systemDefault())
                                .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM. HH:mm")) else "noch nicht abgeglichen"), style = MaterialTheme.typography.bodySmall)
                            l.lastError?.let { Text("⚠️ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                            Row {
                                TextButton({ de.reuschlerit.familyplaner.data.FolderShare.runNow(context); Feedback.show("Abgleich gestartet") }) { Text("Jetzt abgleichen") }
                                TextButton({ de.reuschlerit.familyplaner.data.FolderShare.remove(context, l.treeUri); links = de.reuschlerit.familyplaner.data.FolderShare.links(context) }) {
                                    Text("Freigabe beenden")
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(videos, { videos = it }); Text("Videos mitnehmen (bis 100 MB)")
                }
                Button({ pick.launch(null) }, Modifier.fillMaxWidth()) { Icon(Icons.Default.CreateNewFolder, null); Spacer(Modifier.width(6.dp)); Text("Ordner wählen …") }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Fertig") } },
    )
}

@Composable
private fun AlbumDialog(vm: Phase3ViewModel, d: AlbumData?, onDismiss: () -> Unit, onDelete: (() -> Unit)? = null, onSave: (AlbumData) -> Unit) {
    val members by vm.members.collectAsStateWithLifecycle()
    var title by remember { mutableStateOf(d?.title ?: "") }
    var desc by remember { mutableStateOf(d?.description ?: "") }
    var restricted by remember { mutableStateOf(d?.visibleTo != null) }
    var visible by remember { mutableStateOf(d?.visibleTo?.toSet() ?: emptySet()) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (d == null) "Neues Album" else "Album bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(80) }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(desc, { desc = it.take(300) }, label = { Text("Beschreibung (optional)") })
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Nur für ausgewählte Mitglieder", Modifier.weight(1f)); Switch(restricted, { restricted = it }) }
                if (restricted) {
                    Text("Eltern und du sehen es immer.", style = MaterialTheme.typography.labelSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        members.filter { it.id != vm.myId && it.role != Role.PARENT }.forEach { m ->
                            FilterChip(m.id in visible, { visible = if (m.id in visible) visible - m.id else visible + m.id }, label = { Text(m.name) }, leadingIcon = { MemberAvatar(m, 20.dp) })
                        }
                    }
                }
                if (confirmDelete) Text("Album samt allen Einträgen löschen? Nochmal tippen zum Bestätigen.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                onSave((d ?: AlbumData(title)).copy(title = title.trim(), description = desc.trim().ifBlank { null }, visibleTo = if (restricted) visible.toList() else null))
            }) { Text("Speichern") }
        },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = { if (confirmDelete) it() else confirmDelete = true }) { Text("Löschen", color = MaterialTheme.colorScheme.error) } }
                TextButton(onClick = onDismiss) { Text("Abbrechen") }
            }
        },
    )
}

/** Dateiauswahl, die gleich bei den Bilder-Ordnern des Handys beginnt (statt bei „Zuletzt verwendet“). */
private class PickAnyMedia : ActivityResultContracts.OpenMultipleDocuments() {
    override fun createIntent(context: android.content.Context, input: Array<String>) = super.createIntent(context, input)
        .putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
            android.provider.DocumentsContract.buildRootUri("com.android.providers.media.documents", "images_root"))
}

/** Fortschritt des Hochladens; bleibt nach dem Ende nur stehen, wenn etwas nicht geklappt hat. */
@Composable
private fun UploadStatus(s: de.reuschlerit.familyplaner.data.AlbumUpload.State, onCancel: () -> Unit, onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when {
                !s.running -> "${s.total - s.failed} von ${s.total} hochgeladen"
                s.waiting -> "${s.done} von ${s.total} hochgeladen – wartet auf Verbindung"
                else -> "${s.done} von ${s.total} hochgeladen"
            }, Modifier.weight(1f))
            if (s.running) TextButton(onClick = onCancel) { Text("Abbrechen") } else TextButton(onClick = onDismiss) { Text("OK") }
        }
        if (s.running) LinearProgressIndicator({ s.done.toFloat() / s.total }, Modifier.fillMaxWidth().padding(vertical = 4.dp))
        if (s.failed > 0) ErrorText("${s.failed} nicht hochgeladen. ${s.error ?: ""}")
    }
}

@Composable
fun AlbumScreen(nav: NavHostController, albumId: String, vm: Phase3ViewModel = hiltViewModel()) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val photos by vm.photos.collectAsStateWithLifecycle()
    val album = albums.firstOrNull { it.id == albumId }
    val up by vm.upload.collectAsStateWithLifecycle()
    var viewing by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    // Die Foto-Auswahl von Android nimmt höchstens 100 auf einmal, die Dateiauswahl beliebig viele (mit „Alle auswählen“)
    val picker = rememberLauncherForActivityResult(PickAnyMedia()) { uris -> vm.addToAlbum(albumId, uris) }
    if (album == null) { SubScaffold("Album", nav) { pad -> Box(Modifier.padding(pad)) { EmptyHint("Album nicht (mehr) sichtbar.") } }; return }
    val list = photos.filter { it.data.albumId == albumId }.sortedByDescending { it.data.takenAt ?: it.updatedAt }
    val canManage = album.ownerId == vm.myId || vm.isParent
    SubScaffold(album.data.title, nav, actions = {
        if (canManage) IconButton(onClick = { editing = true }) { Icon(Icons.Default.Edit, "Album bearbeiten") }
    }, fab = {
        if (vm.canWrite(Module.GALLERY)) FloatingActionButton(onClick = {
            runCatching { picker.launch(arrayOf("image/*", "video/*")) }
        }) { Icon(Icons.Default.AddPhotoAlternate, "Fotos oder Videos hinzufügen") }
    }) { pad ->
        Column(Modifier.padding(pad)) {
            album.data.description?.let { Text(it, Modifier.padding(12.dp, 8.dp), style = MaterialTheme.typography.bodySmall) }
            if (albumId in up.albums) UploadStatus(up, { vm.cancelUpload() }) { vm.dismissUpload() }
            if (list.isEmpty()) EmptyHint("Noch leer. Tippe auf + oder übernimm Bilder aus Chat und Pinnwand.")
            LazyVerticalGrid(GridCells.Adaptive(110.dp), contentPadding = PaddingValues(4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(list, key = { it.id }) { p ->
                    Box(Modifier.aspectRatio(1f).clickable { viewing = p.id }) {
                        ServerImage(p.data.mediaId, thumb = true, modifier = Modifier.fillMaxSize())
                        if (p.data.kind == PhotoKind.VIDEO) Icon(Icons.Default.PlayCircle, "Video", Modifier.align(Alignment.Center).size(36.dp), tint = Color.White)
                        if (p.data.reactions.isNotEmpty()) Text(p.data.reactions.values.distinct().take(3).joinToString("") + " ${p.data.reactions.size}",
                            Modifier.align(Alignment.BottomStart).background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(topEnd = 6.dp)).padding(3.dp), fontSize = 11.sp, color = Color.White)
                    }
                }
            }
        }
    }
    viewing?.let { id -> list.firstOrNull { it.id == id }?.let { PhotoViewer(vm, it, canDelete = it.ownerId == vm.myId || canManage, onCover = if (canManage) ({
        vm.save(RecordTypes.ALBUM, AlbumData.serializer(), album.data.copy(coverMediaId = it.data.mediaId), album.id)
    }) else null) { viewing = null } } }
    if (editing) AlbumDialog(vm, album.data, onDismiss = { editing = false }, onDelete = {
        list.forEach { vm.delete(it.id) }; vm.delete(albumId); editing = false; nav.popBackStack()
    }) { d -> vm.save(RecordTypes.ALBUM, AlbumData.serializer(), d, albumId); editing = false }
}

@Composable
private fun PhotoViewer(vm: Phase3ViewModel, p: Item<PhotoData>, canDelete: Boolean, onCover: (() -> Unit)?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val comments by vm.comments.collectAsStateWithLifecycle()
    val mine = comments.filter { it.data.photoId == p.id }.sortedBy { it.data.at }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var caption by remember(p.id) { mutableStateOf(p.data.caption ?: "") }
    val canWrite = vm.canWrite(Module.GALLERY)
    // 0.16.4: Inhalt nicht mehr hinter Statusleiste, Navigationsleiste und Tastatur
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Schließen", tint = Color.White) }
                    Text(vm.member(p.ownerId)?.name ?: "", color = Color.White, modifier = Modifier.weight(1f))
                    onCover?.let { IconButton(onClick = it) { Icon(Icons.Default.Wallpaper, "Als Titelbild", tint = Color.White) } }
                    if (canDelete) IconButton(onClick = { vm.delete(p.id); onDismiss() }) { Icon(Icons.Default.Delete, "Löschen", tint = Color.White) }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ServerImage(p.data.mediaId, thumb = p.data.kind == PhotoKind.VIDEO, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    if (p.data.kind == PhotoKind.VIDEO) {
                        if (busy) CircularProgressIndicator()
                        else IconButton(onClick = { vm.playVideo(context, p.data.mediaId, { error = it }, { busy = it }) }, Modifier.size(80.dp)) {
                            Icon(Icons.Default.PlayCircle, "Abspielen", Modifier.size(80.dp), tint = Color.White)
                        }
                    }
                }
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.padding(10.dp).heightIn(max = 300.dp)) {
                        ErrorText(error)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            reactionEmojis.forEach { e ->
                                val count = p.data.reactions.values.count { it == e }
                                FilterChip(p.data.reactions[vm.myId] == e, { vm.react(p, e) }, label = { Text(if (count > 0) "$e $count" else e) })
                            }
                        }
                        if (p.ownerId == vm.myId || vm.isParent) OutlinedTextField(caption, { caption = it.take(300) }, placeholder = { Text("Bildunterschrift") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            trailingIcon = { if (caption != (p.data.caption ?: "")) IconButton(onClick = { vm.save(RecordTypes.PHOTO, PhotoData.serializer(), p.data.copy(caption = caption.trim().ifBlank { null }), p.id) }) { Icon(Icons.Default.Check, "Speichern") } })
                        else p.data.caption?.let { Text(it, fontWeight = FontWeight.Medium) }
                        LazyColumn(Modifier.weight(1f, fill = false)) {
                            items(mine, key = { it.id }) { c ->
                                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                    MemberAvatar(vm.member(c.ownerId), 22.dp)
                                    Text("${vm.member(c.ownerId)?.name ?: "?"}: ${c.data.text}", Modifier.padding(start = 6.dp).weight(1f), style = MaterialTheme.typography.bodySmall)
                                    if (c.ownerId == vm.myId || vm.isParent) IconButton(onClick = { vm.delete(c.id) }, Modifier.size(28.dp)) { Icon(Icons.Default.Close, "Kommentar löschen", Modifier.size(16.dp)) }
                                }
                            }
                        }
                        if (canWrite) Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(text, { text = it.take(500) }, placeholder = { Text("Kommentar …") }, singleLine = true, modifier = Modifier.weight(1f))
                            IconButton(onClick = {
                                if (text.isNotBlank()) { vm.save(RecordTypes.PHOTO_COMMENT, PhotoCommentData.serializer(), PhotoCommentData(p.id, p.data.albumId, text.trim(), System.currentTimeMillis())); text = "" }
                            }) { Icon(Icons.AutoMirrored.Filled.Send, "Senden") }
                        }
                    }
                }
            }
        }
    }
}

/** „Ins Album“ – Album wählen (oder neu anlegen) und ein vorhandenes Bild übernehmen. Für Chat und Pinnwand. */
@Composable
fun AddToAlbumButton(mediaId: String, tint: Color = Color.White, vm: Phase3ViewModel = hiltViewModel()) {
    if (!vm.canWrite(Module.GALLERY)) return
    var open by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf<String?>(null) }
    TextButton(onClick = { open = true }) { Icon(Icons.Default.PhotoLibrary, null, tint = tint); Text(done ?: " Ins Album", color = tint) }
    if (open) {
        val albums by vm.albums.collectAsStateWithLifecycle()
        var newName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("In welches Album?") },
            text = {
                Column {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(albums.sortedByDescending { it.updatedAt }, key = { it.id }) { a ->
                            Text(a.data.title, Modifier.fillMaxWidth().clickable { vm.copyToAlbum(a.id, mediaId); done = " ✓ ${a.data.title}"; open = false }.padding(12.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(newName, { newName = it.take(80) }, placeholder = { Text("Neues Album …") }, singleLine = true, modifier = Modifier.weight(1f))
                        IconButton(enabled = newName.isNotBlank(), onClick = {
                            val name = newName.trim()
                            vm.save(RecordTypes.ALBUM, AlbumData.serializer(), AlbumData(name)) { id -> vm.copyToAlbum(id, mediaId) }
                            done = " ✓ $name"; open = false
                        }) { Icon(Icons.Default.Add, "Anlegen") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Abbrechen") } },
        )
    }
}
