package de.reuschlerit.familyplaner.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.emoji2.emojipicker.EmojiPickerView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import de.reuschlerit.familyplaner.data.Item
import de.reuschlerit.familyplaner.shared.*
import de.reuschlerit.familyplaner.ui.FamilyViewModel
import de.reuschlerit.familyplaner.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val ChatBackground = Color(0xFFE8F1EE)
private val OwnBubble = Color(0xFFD5ECE6)
private val QuickReactions = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

private fun previewText(m: ChatMessageData): String = when {
    m.deletedForAll -> "🚫 Nachricht gelöscht"
    m.poll != null -> "📊 ${m.poll!!.question}"
    m.mediaKind == MediaKind.IMAGE -> "📷 " + m.text.ifBlank { "Foto" }
    m.mediaKind == MediaKind.AUDIO -> "🎤 Sprachnachricht (${formatDuration(m.durationMs ?: 0)})"
    m.mediaKind != null -> "📎 " + (m.mediaName ?: "Datei")
    else -> m.text
}

// ====================== Chatliste ======================

@Composable
fun ChatListScreen(vm: FamilyViewModel, nav: NavHostController) {
    val chats by vm.chats.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    var newChat by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    SubScaffold("Chats", nav, fab = {
        if (vm.canWrite(Module.CHAT)) FloatingActionButton(onClick = { newChat = true }) { Icon(Icons.Default.AddComment, "Neuer Chat") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize()) {
            items(chats, key = { it.id }) { c ->
                ListItem(
                    modifier = Modifier.clickable { nav.navigate("chat/${c.id}") },
                    leadingContent = {
                        when {
                            c.partner != null -> MemberAvatar(c.partner, 52.dp)
                            else -> Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                                Icon(if (c.isFamily) Icons.Default.Home else Icons.Default.Groups, null, tint = Color.White)
                            }
                        }
                    },
                    headlineContent = { Text(c.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        val last = c.last
                        val text = when {
                            last == null -> "Noch keine Nachrichten"
                            last.ownerId == vm.myId -> "Du: " + previewText(last.data)
                            !c.isFamily && c.partner != null -> previewText(last.data)
                            else -> (vm.member(last.ownerId)?.name ?: "") + ": " + previewText(last.data)
                        }
                        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            c.last?.let { last ->
                                val t = vm.messageTime(last).toLocalDateTime()
                                Text(
                                    if (t.toLocalDate() == today) t.format(timeFmt) else t.format(DateTimeFormatter.ofPattern("d.M.", DE)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (c.unread > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (c.unread > 0) Badge(containerColor = MaterialTheme.colorScheme.primary) { Text("${c.unread}") }
                        }
                    },
                )
            }
        }
    }

    if (newChat) NewChatDialog(
        members = members.filter { it.id != vm.myId },
        onDismiss = { newChat = false },
        onDirect = { id -> newChat = false; vm.openDirectChat(id) { nav.navigate("chat/$it") } },
        onGroup = { name, ids -> newChat = false; vm.createGroup(name, ids) { nav.navigate("chat/$it") } },
    )
}

@Composable
private fun NewChatDialog(members: List<MemberDto>, onDismiss: () -> Unit, onDirect: (String) -> Unit, onGroup: (String, List<String>) -> Unit) {
    var selected by remember { mutableStateOf(setOf<String>()) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Neuer Chat") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Eine Person = Einzelchat, mehrere = Gruppe", style = MaterialTheme.typography.bodySmall)
                members.forEach { m ->
                    Row(Modifier.fillMaxWidth().clickable { selected = if (m.id in selected) selected - m.id else selected + m.id }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(m.id in selected, null)
                        MemberAvatar(m, 36.dp)
                        Text(m.name, Modifier.padding(start = 8.dp))
                    }
                }
                if (selected.size > 1) OutlinedTextField(name, { name = it.take(60) }, label = { Text("Gruppenname (z. B. Nur Eltern)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = selected.isNotEmpty(), onClick = {
                if (selected.size == 1) onDirect(selected.first()) else onGroup(name, selected.toList())
            }) { Text("Starten") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

// ====================== Chatverlauf ======================

private sealed interface Row_ {
    data class Day(val date: LocalDate) : Row_
    data class Msg(val item: Item<ChatMessageData>, val showSender: Boolean) : Row_
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: FamilyViewModel, nav: NavHostController, chatId: String) {
    val chats by vm.chats.collectAsStateWithLifecycle()
    val chat = chats.firstOrNull { it.id == chatId }
    val messages by remember(chatId) { vm.chatMessages(chatId) }.collectAsStateWithLifecycle(emptyList())
    val reads by remember(chatId) { vm.chatReads(chatId) }.collectAsStateWithLifecycle(emptyMap())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current

    var text by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<Item<ChatMessageData>?>(null) }
    var editing by remember { mutableStateOf<Item<ChatMessageData>?>(null) }
    var menuFor by remember { mutableStateOf<Item<ChatMessageData>?>(null) }
    var infoFor by remember { mutableStateOf<Item<ChatMessageData>?>(null) }
    var showEmoji by remember { mutableStateOf(false) }
    var attachMenu by remember { mutableStateOf(false) }
    var pollDialog by remember { mutableStateOf(false) }
    var imagePreview by remember { mutableStateOf<ByteArray?>(null) }
    var fullImage by remember { mutableStateOf<String?>(null) }
    val canWrite = vm.canWrite(Module.CHAT)

    DisposableEffect(chatId) {
        vm.setOpenChat(chatId)
        onDispose { vm.setOpenChat(null) }
    }
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) vm.markRead(chatId) }
    // Automatisch mitscrollen: Neue Nachricht (eigene immer, fremde wenn man ohnehin unten ist) → ganz nach unten.
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val newestId = messages.maxByOrNull { vm.messageTime(it) }?.id
    var lastNewest by remember(chatId) { mutableStateOf<String?>(null) }
    LaunchedEffect(newestId) {
        if (newestId == null) return@LaunchedEffect
        val first = lastNewest == null
        lastNewest = newestId
        val mine = messages.firstOrNull { it.id == newestId }?.ownerId == vm.myId
        if (first || mine || listState.firstVisibleItemIndex <= 3) {
            if (first) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        }
    }

    fun toast(msg: String) { scope.launch { snackbar.showSnackbar(msg) } }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bytes = withContext(Dispatchers.IO) { loadBitmap(context, uri, 2048)?.toJpeg(85) }
            if (bytes == null) toast("Bild konnte nicht geladen werden.") else imagePreview = bytes
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val (bytes, name) = withContext(Dispatchers.IO) {
                val n = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
                }
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() } to n
            }
            if (bytes == null) toast("Datei konnte nicht gelesen werden.")
            else vm.sendMedia(chatId, bytes, "application/pdf", MediaKind.FILE, name, null, "") { toast(it) }
        }
    }

    // Zeilen mit Datumstrennern
    val rows = remember(messages) {
        val out = mutableListOf<Row_>()
        var lastDay: LocalDate? = null
        var lastSender: String? = null
        messages.forEach { m ->
            val day = vm.messageTime(m).toLocalDateTime().toLocalDate()
            if (day != lastDay) { out += Row_.Day(day); lastDay = day; lastSender = null }
            out += Row_.Msg(m, m.ownerId != lastSender)
            lastSender = m.ownerId
        }
        out.reversed()
    }
    val othersInChat = (chat?.memberIds ?: emptyList()).filter { it != vm.myId }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (chat?.partner != null) MemberAvatar(chat.partner, 38.dp)
                        else Box(Modifier.size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                            Icon(if (chat?.isFamily == true) Icons.Default.Home else Icons.Default.Groups, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(chat?.title ?: "Chat", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (chat?.partner == null) Text(
                                (chat?.memberIds ?: emptyList()).mapNotNull { vm.member(it)?.name }.joinToString(", "),
                                style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    // App-Anruf (über WLAN/mobile Daten, ohne Telefonnummer)
                    var callMenu by remember { mutableStateOf(false) }
                    val callable = if (!vm.canCall()) emptyList() else (chat?.memberIds ?: emptyList()).filter { it != vm.myId }.mapNotNull { vm.member(it) }
                    if (callable.isNotEmpty()) {
                        IconButton(onClick = {
                            if (callable.size == 1) de.reuschlerit.familyplaner.call.CallActivity.call(context, callable.first().id) else callMenu = true
                        }) { Icon(Icons.Default.Call, "App-Anruf") }
                        DropdownMenu(callMenu, { callMenu = false }) {
                            Text("Wen anrufen? (App-Anruf)", Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                            callable.forEach { m ->
                                DropdownMenuItem(leadingIcon = { MemberAvatar(m, 28.dp) }, text = { Text(m.name) },
                                    onClick = { callMenu = false; de.reuschlerit.familyplaner.call.CallActivity.call(context, m.id) })
                            }
                        }
                    }
                    var muteMenu by remember { mutableStateOf(false) }
                    var mutedUntil by remember { mutableStateOf<Long?>(null) }
                    LaunchedEffect(chatId) { mutedUntil = vm.chatMutedUntil(chatId) }
                    fun mute(until: Long?) {
                        muteMenu = false
                        mutedUntil = until
                        vm.muteChat(chatId, until) { msg -> scope.launch { snackbar.showSnackbar(msg) } }
                    }
                    IconButton(onClick = { muteMenu = true }) {
                        Icon(if (mutedUntil != null) Icons.Default.NotificationsOff else Icons.Default.MoreVert, "Chat-Optionen")
                    }
                    DropdownMenu(muteMenu, { muteMenu = false }) {
                        if (mutedUntil != null) DropdownMenuItem(text = { Text("Stummschaltung aufheben") }, onClick = { mute(null) })
                        DropdownMenuItem(text = { Text("8 Stunden stumm") }, onClick = { mute(System.currentTimeMillis() + 8 * 3_600_000L) })
                        DropdownMenuItem(text = { Text("1 Woche stumm") }, onClick = { mute(System.currentTimeMillis() + 7 * 86_400_000L) })
                        DropdownMenuItem(text = { Text("Immer stumm") }, onClick = { mute(Long.MAX_VALUE) })
                    }
                },
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().background(ChatBackground).imePadding()) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, reverseLayout = true, contentPadding = PaddingValues(8.dp)) {
                items(rows, key = { r -> when (r) { is Row_.Day -> "d" + r.date; is Row_.Msg -> r.item.id } }) { r ->
                    when (r) {
                        is Row_.Day -> DaySeparator(r.date)
                        is Row_.Msg -> MessageBubble(
                            vm = vm,
                            item = r.item,
                            showSender = r.showSender && chat?.partner == null,
                            avatarSpace = chat?.partner == null,
                            replied = r.item.data.replyToId?.let { id -> messages.firstOrNull { it.id == id } },
                            readByAll = othersInChat.isNotEmpty() && othersInChat.all { (reads[it] ?: 0) >= vm.messageTime(r.item) },
                            readBySome = othersInChat.any { (reads[it] ?: 0) >= vm.messageTime(r.item) },
                            onLongPress = { menuFor = r.item },
                            onSwipeReply = { if (canWrite) replyTo = r.item },
                            onImage = { fullImage = it },
                            onFile = { id, name -> openMediaFile(context, vm, id, name) { toast(it) } },
                        )
                    }
                }
            }

            if (!canWrite) {
                Text("Du kannst hier nur lesen.", Modifier.fillMaxWidth().padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }

            // Antwort-/Bearbeiten-Leiste
            val bar = editing ?: replyTo
            if (bar != null) {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).height(36.dp).background(MaterialTheme.colorScheme.primary))
                    Column(Modifier.padding(start = 8.dp).weight(1f)) {
                        Text(if (editing != null) "Nachricht bearbeiten" else "Antwort an ${vm.member(bar.ownerId)?.name ?: ""}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(previewText(bar.data), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { replyTo = null; if (editing != null) { editing = null; text = "" } }) { Icon(Icons.Default.Close, "Schließen") }
                }
            }

            ChatInputBar(
                text = text,
                onText = { text = it },
                showEmoji = showEmoji,
                onToggleEmoji = { showEmoji = !showEmoji },
                onAttach = { attachMenu = true },
                attachMenu = attachMenu,
                onDismissAttach = { attachMenu = false },
                onPickImage = { attachMenu = false; pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onPickFile = { attachMenu = false; pickFile.launch(arrayOf("application/pdf")) },
                onPoll = { attachMenu = false; pollDialog = true },
                onSend = {
                    val e = editing
                    if (e != null) { vm.editMessage(e, text); editing = null } else { vm.sendText(chatId, text, replyTo?.id); replyTo = null }
                    text = ""
                },
                onVoice = { bytes, duration -> vm.sendMedia(chatId, bytes, "audio/mp4", MediaKind.AUDIO, null, duration, "") { toast(it) } },
                bigMic = vm.me.value?.member?.kidMode == true,
                onError = { toast(it) },
            )
            if (showEmoji) {
                AndroidView(
                    factory = { ctx -> EmojiPickerView(ctx).apply { setOnEmojiPickedListener { text += it.emoji } } },
                    modifier = Modifier.fillMaxWidth().height(280.dp).background(MaterialTheme.colorScheme.surface),
                )
            }
        }
    }

    // ---------- Aktionen auf einer Nachricht ----------
    menuFor?.let { item ->
        ModalBottomSheet(onDismissRequest = { menuFor = null }) {
            Column(Modifier.padding(bottom = 24.dp)) {
                if (!item.data.deletedForAll && canWrite) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    QuickReactions.forEach { e ->
                        Text(e, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable { vm.react(item, e); menuFor = null }.padding(8.dp))
                    }
                }
                fun action(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) =
                    @Composable { ListItem(leadingContent = { Icon(icon, null) }, headlineContent = { Text(label) }, modifier = Modifier.clickable { menuFor = null; onClick() }) }
                if (!item.data.deletedForAll) {
                    if (canWrite) action(Icons.AutoMirrored.Filled.Reply, "Antworten") { replyTo = item }()
                    if (item.data.text.isNotBlank()) action(Icons.Default.ContentCopy, "Kopieren") { clipboard.setText(AnnotatedString(item.data.text)) }()
                    if (vm.canEditMessage(item)) action(Icons.Default.Edit, "Bearbeiten") { editing = item; text = item.data.text }()
                    if (item.data.text.isNotBlank() && vm.canWrite(Module.CALENDAR)) action(Icons.Default.Event, "Zum Kalender hinzufügen") {
                        val hint = DateHints.parse(item.data.text, LocalDateTime.now())
                        val start = hint?.start?.toMillis() ?: -1L
                        nav.navigate("event/new?title=${Uri.encode(item.data.text.take(80))}&start=$start&allDay=${hint != null && !hint.hasTime}")
                    }()
                    if (item.data.text.isNotBlank() && vm.canWrite(Module.TASKS)) action(Icons.Default.TaskAlt, "Als Aufgabe anlegen") {
                        vm.saveTask(null, TaskData(item.data.text.take(120))); toast("Aufgabe angelegt")
                    }()
                    if (item.data.text.isNotBlank() && vm.canWrite(Module.SHOPPING)) action(Icons.Default.ShoppingCart, "Auf die Einkaufsliste") {
                        val names = item.data.text.split(Regex("[,\\n;]| und ")).map { it.trim() }.filter { it.isNotEmpty() }
                        vm.addShoppingItems(names); toast("${names.size} Artikel hinzugefügt")
                    }()
                    if (item.data.text.isNotBlank() && vm.canWrite(Module.PINBOARD)) action(Icons.Default.PushPin, "An die Pinnwand heften") {
                        vm.addPinText(item.data.text); toast("An die Pinnwand geheftet")
                    }()
                    if (item.ownerId == vm.myId) action(Icons.Default.Info, "Info: gelesen von") { infoFor = item }()
                    if (vm.canDeleteForAll(item)) action(Icons.Default.Delete, "Für alle löschen") { vm.deleteForAll(item) }()
                }
            }
        }
    }

    infoFor?.let { item ->
        AlertDialog(
            onDismissRequest = { infoFor = null },
            title = { Text("Gelesen von") },
            text = {
                Column {
                    othersInChat.forEach { id ->
                        val read = (reads[id] ?: 0) >= vm.messageTime(item)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                            MemberAvatar(vm.member(id), 32.dp)
                            Text(vm.member(id)?.name ?: "", Modifier.padding(start = 8.dp).weight(1f))
                            Text(if (read) "✓✓ gelesen" else "noch nicht", color = if (read) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { infoFor = null }) { Text("OK") } },
        )
    }

    if (pollDialog) PollDialog(onDismiss = { pollDialog = false }) { poll -> pollDialog = false; vm.sendPoll(chatId, poll) }

    imagePreview?.let { bytes ->
        var caption by remember { mutableStateOf("") }
        val bmp = remember(bytes) { android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
        AlertDialog(
            onDismissRequest = { imagePreview = null },
            title = { Text("Foto senden") },
            text = {
                Column {
                    bmp?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxWidth().heightIn(max = 320.dp), contentScale = ContentScale.Fit) }
                    OutlinedTextField(caption, { caption = it }, placeholder = { Text("Bildunterschrift …") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.sendMedia(chatId, bytes, "image/jpeg", MediaKind.IMAGE, null, null, caption) { toast(it) }; imagePreview = null }) { Text("Senden") }
            },
            dismissButton = { TextButton(onClick = { imagePreview = null }) { Text("Abbrechen") } },
        )
    }

    fullImage?.let { id ->
        Dialog(onDismissRequest = { fullImage = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { fullImage = null }, contentAlignment = Alignment.Center) {
                ServerImage(id, thumb = false, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit, keep = true)
                Box(Modifier.align(Alignment.BottomCenter).padding(24.dp)) { de.reuschlerit.familyplaner.ui.phase3.AddToAlbumButton(id) }
            }
        }
    }
}

@Composable
private fun DaySeparator(date: LocalDate) {
    val today = LocalDate.now()
    val label = when (date) {
        today -> "Heute"
        today.minusDays(1) -> "Gestern"
        else -> if (date.isAfter(today.minusDays(7))) date.format(DateTimeFormatter.ofPattern("EEEE", DE)) else date.format(dayFmt)
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.9f)).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    vm: FamilyViewModel,
    item: Item<ChatMessageData>,
    showSender: Boolean,
    /** Platz für das Profilbild links (nur Gruppen). Im privaten Chat stehen Nachrichten ganz links (0.19.7). */
    avatarSpace: Boolean,
    replied: Item<ChatMessageData>?,
    readByAll: Boolean,
    readBySome: Boolean,
    onLongPress: () -> Unit,
    onSwipeReply: () -> Unit,
    onImage: (String) -> Unit,
    onFile: (String, String?) -> Unit,
) {
    val own = item.ownerId == vm.myId
    val m = item.data
    val sender = vm.member(item.ownerId)
    var drag by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = if (showSender) 6.dp else 2.dp)
            .offset { IntOffset(drag.roundToInt(), 0) }
            .pointerInput(item.id) {
                // Nach rechts wischen = antworten
                detectHorizontalDragGestures(
                    onDragEnd = { if (drag > threshold) onSwipeReply(); drag = 0f },
                    onDragCancel = { drag = 0f },
                ) { _, amount -> drag = (drag + amount).coerceIn(0f, threshold * 1.3f) }
            },
        horizontalArrangement = if (own) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!own && avatarSpace) {
            Box(Modifier.width(40.dp)) { if (showSender && sender != null) MemberAvatar(sender, 34.dp) }
        }
        Column(horizontalAlignment = if (own) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = 300.dp)) {
            val shape = when {
                own && showSender -> RoundedCornerShape(12.dp, 2.dp, 12.dp, 12.dp)
                !own && showSender -> RoundedCornerShape(2.dp, 12.dp, 12.dp, 12.dp)
                else -> RoundedCornerShape(12.dp)
            }
            Column(
                Modifier
                    .clip(shape)
                    .background(if (own) OwnBubble else Color.White)
                    .combinedClickable(onClick = {}, onLongClick = onLongPress)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                if (showSender && !own && sender == null) {
                    Text("Ehemaliges Mitglied", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
                if (showSender && !own && sender != null) {
                    Text(sender.name, color = de.reuschlerit.familyplaner.ui.theme.parseColor(sender.color), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
                if (replied != null && !m.deletedForAll) {
                    Row(Modifier.padding(vertical = 4.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.05f)).height(IntrinsicSize.Min)) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                        Column(Modifier.padding(6.dp)) {
                            Text(vm.member(replied.ownerId)?.name ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(previewText(replied.data), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                when {
                    m.deletedForAll -> Text("🚫 Diese Nachricht wurde gelöscht", fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    m.poll != null -> PollView(vm, item)
                    m.mediaKind == MediaKind.IMAGE && m.mediaId != null -> {
                        ServerImage(m.mediaId!!, thumb = true, modifier = Modifier.size(220.dp).clip(RoundedCornerShape(8.dp)).clickable { onImage(m.mediaId!!) }, keep = true)
                        if (m.text.isNotBlank()) Text(m.text, Modifier.padding(top = 4.dp))
                    }
                    m.mediaKind == MediaKind.AUDIO && m.mediaId != null -> VoicePlayer(vm, m.mediaId!!, m.durationMs, MaterialTheme.colorScheme.primary)
                    m.mediaId != null -> Row(Modifier.clickable { onFile(m.mediaId!!, m.mediaName) }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Description, null, tint = MaterialTheme.colorScheme.primary)
                        Text(m.mediaName ?: "Dokument", Modifier.padding(start = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    else -> Text(m.text)
                }
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    if (m.editedAt != null && !m.deletedForAll) Text("bearbeitet ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(vm.messageTime(item).toLocalDateTime().format(timeFmt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (own) {
                        Spacer(Modifier.width(3.dp))
                        when {
                            item.pending -> Icon(Icons.Default.Schedule, "Wird gesendet", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            readByAll -> Icon(Icons.Default.DoneAll, "Gelesen", Modifier.size(16.dp), tint = Color(0xFF1E88E5))
                            readBySome -> Icon(Icons.Default.DoneAll, "Teilweise gelesen", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            else -> Icon(Icons.Default.Done, "Gesendet", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (m.reactions.isNotEmpty()) {
                Row(
                    Modifier.offset(y = (-4).dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    m.reactions.values.groupingBy { it }.eachCount().forEach { (e, n) -> Text(if (n > 1) "$e$n " else "$e ", style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
    }
}

@Composable
private fun PollView(vm: FamilyViewModel, item: Item<ChatMessageData>) {
    val poll = item.data.poll ?: return
    val votes = item.data.votes
    val total = votes.values.sumOf { it.size }.coerceAtLeast(1)
    Column(Modifier.widthIn(min = 230.dp)) {
        Text("📊 " + poll.question, fontWeight = FontWeight.SemiBold)
        Text(if (poll.multiple) "Mehrfachauswahl" else "Eine Antwort", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        poll.options.forEachIndexed { i, option ->
            val voters = votes.filterValues { i in it }.keys
            val mine = vm.myId in voters
            Column(Modifier.fillMaxWidth().clickable(enabled = vm.canWrite(Module.CHAT)) { vm.vote(item, i) }.padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (poll.multiple) Checkbox(mine, null, Modifier.size(24.dp)) else RadioButton(mine, null, Modifier.size(24.dp))
                    Text(option, Modifier.padding(start = 6.dp).weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) { voters.take(4).forEach { MemberAvatar(vm.member(it), 20.dp) } }
                    Text(" ${voters.size}", style = MaterialTheme.typography.labelMedium)
                }
                LinearProgressIndicator(progress = { voters.size.toFloat() / total }, modifier = Modifier.fillMaxWidth().padding(start = 30.dp, top = 2.dp))
            }
        }
    }
}

@Composable
private fun PollDialog(onDismiss: () -> Unit, onCreate: (PollData) -> Unit) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }
    var multiple by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Umfrage") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(question, { question = it }, label = { Text("Frage, z. B. Was essen wir Samstag?") })
                options.forEachIndexed { i, o ->
                    OutlinedTextField(o, { options[i] = it }, label = { Text("Antwort ${i + 1}") }, singleLine = true)
                }
                if (options.size < 12) TextButton(onClick = { options.add("") }) { Text("+ Antwort hinzufügen") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mehrere Antworten erlauben", Modifier.weight(1f))
                    Switch(multiple, { multiple = it })
                }
            }
        },
        confirmButton = {
            val valid = options.filter { it.isNotBlank() }
            TextButton(enabled = question.isNotBlank() && valid.size >= 2, onClick = { onCreate(PollData(question.trim(), valid.map { it.trim() }, multiple)) }) { Text("Senden") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Eingabezeile: Emoji, Text, Anhang, Senden bzw. Mikrofon (gedrückt halten, nach links wischen = abbrechen). */
@Composable
private fun ChatInputBar(
    text: String,
    onText: (String) -> Unit,
    showEmoji: Boolean,
    onToggleEmoji: () -> Unit,
    onAttach: () -> Unit,
    attachMenu: Boolean,
    onDismissAttach: () -> Unit,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onPoll: () -> Unit,
    onSend: () -> Unit,
    onVoice: (ByteArray, Long) -> Unit,
    onError: (String) -> Unit,
    bigMic: Boolean = false,
) {
    val context = LocalContext.current
    val recorder = remember { VoiceRecorder(context) }
    var recording by remember { mutableStateOf(false) }
    var recordStart by remember { mutableLongStateOf(0L) }
    var cancelDrag by remember { mutableFloatStateOf(0f) }
    var elapsed by remember { mutableLongStateOf(0L) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) onError("Ohne Mikrofon-Berechtigung keine Sprachnachrichten.") else onError("Jetzt das Mikrofon gedrückt halten zum Aufnehmen.")
    }
    val cancelThreshold = with(LocalDensity.current) { 120.dp.toPx() }
    LaunchedEffect(recording) {
        while (recording) { elapsed = System.currentTimeMillis() - recordStart; kotlinx.coroutines.delay(200) }
    }

    Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.Bottom) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(Color.White),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (recording) {
                Icon(Icons.Default.Mic, null, tint = Color.Red, modifier = Modifier.padding(12.dp))
                Text(formatDuration(elapsed), Modifier.padding(end = 12.dp))
                Text(
                    if (cancelDrag < -cancelThreshold) "Loslassen zum Abbrechen" else "◀ Zum Abbrechen wischen",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                )
            } else {
                IconButton(onClick = onToggleEmoji) { Icon(if (showEmoji) Icons.Default.Keyboard else Icons.Default.EmojiEmotions, "Emojis") }
                TextField(
                    text, onText,
                    placeholder = { Text("Nachricht") },
                    modifier = Modifier.weight(1f),
                    maxLines = 5,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                Box {
                    IconButton(onClick = onAttach) { Icon(Icons.Default.AttachFile, "Anhang") }
                    DropdownMenu(attachMenu, onDismissAttach) {
                        DropdownMenuItem(text = { Text("Foto") }, leadingIcon = { Icon(Icons.Default.Image, null) }, onClick = onPickImage)
                        DropdownMenuItem(text = { Text("Dokument (PDF)") }, leadingIcon = { Icon(Icons.Default.Description, null) }, onClick = onPickFile)
                        DropdownMenuItem(text = { Text("Umfrage") }, leadingIcon = { Icon(Icons.Default.Poll, null) }, onClick = onPoll)
                    }
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        val micModifier = Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    return@awaitEachGesture
                }
                if (!recorder.start()) { onError("Aufnahme nicht möglich."); return@awaitEachGesture }
                recording = true
                recordStart = System.currentTimeMillis()
                cancelDrag = 0f
                var cancelled = false
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    cancelDrag = change.position.x - down.position.x
                    if (!change.pressed) break
                }
                if (cancelDrag < -cancelThreshold) cancelled = true
                recording = false
                val result = recorder.stop(cancelled)
                if (result != null) {
                    val (file, duration) = result
                    onVoice(file.readBytes(), duration)
                    file.delete()
                } else if (!cancelled) onError("Zum Aufnehmen gedrückt halten.")
            }
        }
        Box(
            Modifier
                .size(if (bigMic && text.isBlank()) 72.dp else 48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .then(if (text.isBlank()) micModifier else Modifier.clickable { onSend() }),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (text.isNotBlank()) Icons.AutoMirrored.Filled.Send else Icons.Default.Mic, if (text.isNotBlank()) "Senden" else "Sprachnachricht (gedrückt halten)", tint = Color.White)
        }
    }
}
