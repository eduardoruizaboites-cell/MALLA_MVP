package com.malla.mvp.ui.screen
import android.graphics.BitmapFactory

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.location.LocationManager
import android.location.Location
import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.InsertEmoticon
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material3.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.alpha
import com.malla.mvp.ui.settings.ChatSettings
import androidx.compose.ui.graphics.Brush
import com.malla.mvp.ui.components.BubbleShapes
import com.malla.mvp.ui.settings.AccessibilitySettings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.malla.mvp.core.data.MessageData
import com.malla.mvp.events.MallaEventBus
import com.malla.mvp.utils.LocationProvider
import com.malla.mvp.ui.components.GalleryPickerPanel
import com.malla.mvp.ui.components.ComposingBubble
import com.malla.mvp.identity.IdentityManager
import com.malla.mvp.network.ConnectivityMonitor
import com.malla.mvp.ui.components.ChatInputBar
import com.malla.mvp.viewmodel.MeshChatViewModel
import com.malla.mvp.data.entity.PollEntity
import com.malla.mvp.data.entity.PollOptionEntity
import com.malla.mvp.data.entity.ConversationEntity
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import com.malla.mvp.ui.components.AudioBubblePlayer
import com.malla.mvp.media.VoiceRecorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import com.malla.mvp.R
import android.media.MediaPlayer
import com.malla.mvp.network.NetworkService
import androidx.compose.foundation.border
import com.malla.mvp.ui.theme.LocalColorScheme
import com.malla.mvp.ui.theme.MallaColorScheme
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.malla.mvp.camera.contract.CameraContract
import android.app.Activity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Path
import com.malla.mvp.ui.settings.BubbleStyle
import com.malla.mvp.ui.settings.ConversationPreferences
import com.malla.mvp.ui.settings.ConversationPrefs
import androidx.compose.ui.graphics.toArgb
import com.malla.mvp.ui.components.ChatCustomizationDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    conversationId: String,
    contactName: String,
    isMeshMode: Boolean = false,
    onBack: () -> Unit = {},
    onProfileClicked: () -> Unit = {},
    onVoiceCallClick: (String, String) -> Unit = { _, _ -> },
    onVideoCallClick: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val vm: MeshChatViewModel = viewModel()
    val prefsRevision by ConversationPreferences.changes.collectAsState()
    val chatPrefs = remember(conversationId, prefsRevision) { ConversationPreferences.load(context, conversationId) }
    val messages by vm.messages.collectAsState()
    val polls by vm.polls.collectAsState()
    val optionsMap by vm.optionsMap.collectAsState()

    var text by remember { mutableStateOf("") }
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showGalleryPanel by remember { mutableStateOf(false) }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var showAttachmentPanel by remember { mutableStateOf(false) }
    var zumbidoCooldown by remember { mutableStateOf(false) }
    val pendingMediaUris = remember { mutableStateListOf<Uri>() }
    var captionText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        delay(300)
        keyboardController?.show()
    }
    val coroutineScope = rememberCoroutineScope()
    val colorScheme = LocalColorScheme.current
    val shakeOffset = remember { Animatable(0f) }
    var fullScreenImageUri by remember { mutableStateOf<Uri?>(null) }
    var fullScreenBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var expiringViewOnceUri by remember { mutableStateOf<Uri?>(null) }
    var currentViewOnceMessageId by remember { mutableStateOf<String?>(null) }
    var showZumbidoOverlay by remember { mutableStateOf(false) }
    var showChatMenu by remember { mutableStateOf(false) }
    var showPinnedMessagesSheet by remember { mutableStateOf(false) }
    var showReactionPicker by remember { mutableStateOf(false) }
    var showChatSettings by remember { mutableStateOf(false) }
    var showEphemeralDialog by remember { mutableStateOf(false) }
    var ephemeralDuration by remember { mutableStateOf<Long?>(null) }
    val viewOnceMap = remember { mutableStateMapOf<Uri, Boolean>() }
    val revealedOnceIds = remember { mutableStateListOf<String>() }
        var elapsedSeconds by remember { mutableIntStateOf(0) }
    val voiceRecorder = remember { VoiceRecorder(context) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uriString = result.data?.getStringExtra(CameraContract.EXTRA_RESULT_URI)
            if (uriString != null) {
                val uri = Uri.parse(uriString)
                pendingMediaUris.add(uri)
            }
        }
    }

    var typingText by remember { mutableStateOf("") }
    var replyingTo by remember { mutableStateOf<MessageData?>(null) }
    var editingMessage by remember { mutableStateOf<MessageData?>(null) }
    var editText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<MessageData?>(null) }
    var selectedMessage by remember { mutableStateOf<MessageData?>(null) }
    var selectedMessagePosition by remember { mutableStateOf(Offset.Zero) }
    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedMessageIds by remember { mutableStateOf(setOf<String>()) }
    var showForwardDialog by remember { mutableStateOf(false) }
    var showMultiDeleteDialog by remember { mutableStateOf(false) }
    val forwardConversations = remember { mutableStateListOf<ConversationEntity>() }
    var showCreatePollDialog by remember { mutableStateOf(false) }
    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var pollQuestion by remember { mutableStateOf("") }
    val pollOptions = remember { mutableStateListOf("", "") }
    var isFetchingLocation by remember { mutableStateOf(false) }
    var showLocationError by remember { mutableStateOf(false) }



    // Fix iter 61: el delay(2000) del LaunchedEffect se reiniciaba en cada keystroke,
    // impidiendo que se disparara el stop. El debounce real ya vive en el ViewModel
    // (typingStartJob 300ms + scheduleTypingStop 4s + auto-expiry 5s).
    LaunchedEffect(typingText) {
        vm.sendTyping(typingText.isNotEmpty())
    }

    LaunchedEffect(conversationId) {
        vm.loadConversation(conversationId)
    }

    // Iter 53: eliminado el collector paralelo sobre NetworkService.messages.
    // El zumbido ahora se maneja por MallaEventBus.zumbidoReceived desde
    // MessageReceiver (branch type=="zumbido"), que es el único pipeline oficial.

    // Receptor de zumbido
    LaunchedEffect(Unit) {
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        MallaEventBus.zumbidoReceived.collect { msg ->

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createWaveform(
                    longArrayOf(0, 100, 80, 100, 80, 100),
                    intArrayOf(0, 255, 0, 255, 0, 255),
                    -1
                ))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(longArrayOf(0, 100, 80, 100, 80, 100), -1)
            }
            try {
                val mp = MediaPlayer.create(context, R.raw.zumbido)
                mp?.start()
                mp?.setOnCompletionListener { mp2 -> mp2.release() }
            } catch (_: Exception) { }
            showZumbidoOverlay = true
            repeat(4) {
                shakeOffset.animateTo(20f, animationSpec = tween(60))
                shakeOffset.animateTo(-20f, animationSpec = tween(60))
            }
            shakeOffset.animateTo(0f, animationSpec = tween(80))
        }
    }

    LaunchedEffect(zumbidoCooldown) {
        if (zumbidoCooldown) {
            delay(5000)
            zumbidoCooldown = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationX = shakeOffset.value }
    ) {
        Scaffold(
            topBar = {
                if ((selectedMessage == null && !multiSelectMode) || showReactionPicker) {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(contactName, color = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                val isOnline = ConnectivityMonitor.isOnline.collectAsState().value
                                Canvas(modifier = Modifier.size(12.dp)) {
                                    drawCircle(
                                        color = if (isOnline) Color(0xFF2ECC71) else Color(0xFFF1C40F),
                                        radius = size.minDimension / 2
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Regresar", tint = Color.White)
                            }
                        },
                        actions = {
                            IconButton(onClick = { onVoiceCallClick(conversationId, contactName) }) {
                                Icon(Icons.Filled.Call, "Llamada de voz", tint = Color(0xFF4CE6FF))
                            }
                            IconButton(onClick = { onVideoCallClick(conversationId, contactName) }) {
                                Icon(Icons.Filled.Videocam, "Videollamada", tint = Color(0xFF4CE6FF))
                            }
                            Box {
                                IconButton(onClick = { showChatMenu = true }) {
                                    Surface(
                                        modifier = Modifier.size(64.dp),
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = contactName.take(1).uppercase(),
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 28.sp
                                            )
                                        }
                                    }
                                }
                                DropdownMenu(
                                    expanded = showChatMenu,
                                    onDismissRequest = { showChatMenu = false },
                                    modifier = Modifier.background(Color(0xFF15202B), RoundedCornerShape(8.dp))
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Ver perfil", color = Color.White) },
                                        onClick = {
                                            showChatMenu = false
                                            onProfileClicked()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Personalizar chat", color = Color.White) },
                                        onClick = {
                                            showChatMenu = false
                                            showChatSettings = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Mensaje temporal", color = Color.White) },
                                        onClick = {
                                            showChatMenu = false
                                            showEphemeralDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Mensajes fijados", color = Color.White) },
                                        onClick = {
                                            showChatMenu = false
                                            showPinnedMessagesSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Buscar mensajes", color = Color.White) },
                                        onClick = {
                                            showChatMenu = false
                                            isSearchActive = true
                                        }
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF0A1B2A))
                    )
                } else if (multiSelectMode) {
                    Surface(
                        color = Color(0xFF0A1B2A),
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { multiSelectMode = false; selectedMessageIds = emptySet() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Salir de selección", tint = Color.White)
                            }
                            Text(
                                text = "${selectedMessageIds.size}",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                coroutineScope.launch {
                                    forwardConversations.clear()
                                    forwardConversations.addAll(vm.getConversationsOnce())
                                }
                                showForwardDialog = true
                            }) {
                                Icon(Icons.AutoMirrored.Filled.Forward, "Reenviar", tint = Color(0xFF4CE6FF))
                            }
                            IconButton(onClick = {
                                val selected = messages.filter { it.id in selectedMessageIds }
                                val allPinned = selected.all { it.isPinned }
                                selected.forEach { vm.togglePinMessage(it.id, !allPinned) }
                            }) {
                                Icon(
                                    Icons.Filled.Star,
                                    "Favoritos",
                                    tint = if (selectedMessageIds.any { id -> messages.find { it.id == id }?.isPinned == true }) Color(0xFFFFD700) else Color(0xFF4CE6FF)
                                )
                            }
                            IconButton(onClick = { showMultiDeleteDialog = true }) {
                                Icon(Icons.Filled.Delete, "Eliminar", tint = Color(0xFFFF5252))
                            }
                        }
                    }
                } else {
                    Surface(
                        color = Color(0xFF0A1B2A),
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { selectedMessage = null }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cerrar selección", tint = Color.White)
                            }
                            Text(
                                text = "1",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { showReactionPicker = true }) {
                                Icon(Icons.Filled.InsertEmoticon, "Reaccionar", tint = Color(0xFF4CE6FF))
                            }
                            IconButton(onClick = { selectedMessage?.let { replyingTo = it }; selectedMessage = null }) {
                                Icon(Icons.AutoMirrored.Filled.Send, "Responder", tint = Color(0xFF4CE6FF))
                            }
                            IconButton(onClick = {
                                selectedMessage?.let { vm.togglePinMessage(it.id, !it.isPinned) }
                                selectedMessage = null
                            }) {
                                Icon(
                                    Icons.Filled.Star,
                                    "Fijar mensaje",
                                    tint = if (selectedMessage?.isPinned == true) Color(0xFFFFD700) else Color(0xFF4CE6FF)
                                )
                            }
                            if (selectedMessage?.isOwn == true) {
                                IconButton(onClick = { selectedMessage?.let { editingMessage = it; editText = it.content }; selectedMessage = null }) {
                                    Icon(Icons.Filled.Edit, "Editar", tint = Color(0xFF4CE6FF))
                                }
                                IconButton(onClick = { selectedMessage?.let { deleteTarget = it }; selectedMessage = null }) {
                                    Icon(Icons.Filled.Delete, "Eliminar", tint = Color(0xFFFF5252))
                                }
                            }
                        }
                    }
                }
            },
            containerColor = Color(0xFF0A1118)
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                val filteredMessages = remember(messages, searchQuery, isSearchActive) {
                    if (isSearchActive && searchQuery.isNotBlank()) {
                        messages.filter { it.content.contains(searchQuery, ignoreCase = true) }
                    } else {
                        messages
                    }
                }
                // Barra de búsqueda animada
                AnimatedVisibility(
                    visible = isSearchActive,
                    enter = expandVertically(tween(250, easing = FastOutSlowInEasing)) + fadeIn(tween(200)),
                    exit = shrinkVertically(tween(200)) + fadeOut(tween(150))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .shadow(4.dp, RoundedCornerShape(16.dp))
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF15202B))
                            .border(1.dp, Color(0xFF4CE6FF).copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "Buscar",
                                tint = Color(0xFF4CE6FF),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                                cursorBrush = SolidColor(Color(0xFF4CE6FF)),
                                decorationBox = { innerTextField ->
                                    Box {
                                        if (searchQuery.isEmpty()) {
                                            Text(
                                                "Buscar mensajes...",
                                                color = Color.Gray,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${filteredMessages.size}",
                                color = Color(0xFF4CE6FF),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    isSearchActive = false
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Filled.Close, "Cerrar búsqueda", tint = Color.White)
                            }
                        }
                    }
                }

                // Lista de mensajes filtrada (declarada antes de la barra)
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    state = listState
                ) {
                    items(filteredMessages) { msg ->
                        if (msg.pollId != null) {
                            PollMessageBubble(
                                pollId = msg.pollId!!,
                                onVote = { optionId -> vm.votePoll(optionId, msg.pollId!!) },
                                isOwn = msg.isOwn,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
                                vm = vm
                            )
                        } else if (msg.viewOnce && !msg.isDeleted) {
                            if (msg.id !in revealedOnceIds) {
                                ViewOnceMessageBubble(
                                    msg = msg,
                                    onReveal = {
                                        msg.mediaUri?.let { uriString ->
                                            fullScreenImageUri = Uri.parse(uriString)
                                            fullScreenBitmap = null
                                            expiringViewOnceUri = Uri.parse(uriString)
                                            currentViewOnceMessageId = msg.id
                                        }
                                        revealedOnceIds.add(msg.id)
                                        coroutineScope.launch {
                                            delay(5000)
                                            vm.deleteMessage(msg.id)
                                            if (fullScreenImageUri == expiringViewOnceUri) {
                                                fullScreenImageUri = null
                                                expiringViewOnceUri = null
                                                currentViewOnceMessageId = null
                                            }
                                        }
                                    }
                                )
                            } else {
                                Surface(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF1E2A38)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Filled.Lock, null, tint = Color(0xFF8B949E), modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Contenido efímero revelado", color = Color(0xFF8B949E), fontSize = 14.sp)
                                    }
                                }
                            }
                        } else if (msg.type == "system_security" || msg.type == "system_session_reset") {
                            SystemBanner(text = msg.content, timestamp = msg.timestamp)
                        } else {
                            MessageBubbleV2(
                                msg = msg,
                                animate = vm.isMessageNew(msg.timestamp),
                                isSelected = msg.id in selectedMessageIds,
                                onClick = { clicked ->
                                    if (multiSelectMode) {
                                        selectedMessageIds = if (clicked.id in selectedMessageIds) selectedMessageIds - clicked.id else selectedMessageIds + clicked.id
                                    }
                                },
                                onImageClick = { uri, bmp ->
                                    fullScreenImageUri = uri
                                    fullScreenBitmap = bmp
                                },
                                onLongClick = { selected ->
                                    if (!multiSelectMode && !selected.type.startsWith("system_")) {
                                        selectedMessage = selected
                                        showReactionPicker = true
                                    }
                                },
                                onSwipeToReply = { selected ->
                                    if (!multiSelectMode) replyingTo = selected
                                },
                                onPositioned = { pos -> selectedMessagePosition = pos },
                                ownBubbleColorParam = chatPrefs.ownBubbleColor?.let { Color(it) },
                                otherBubbleColorParam = chatPrefs.otherBubbleColor?.let { Color(it) },
                                fontSizeParam = chatPrefs.fontSize,
                                bubbleOpacityParam = chatPrefs.bubbleOpacity,
                                ownTextColorParam = chatPrefs.ownTextColor?.let { Color(it) },
                                otherTextColorParam = chatPrefs.otherTextColor?.let { Color(it) }
                            )
                        }
                    }
                }

                // Auto-scroll al último mensaje
                LaunchedEffect(filteredMessages.size) {
                    if (filteredMessages.isNotEmpty()) {
                        listState.scrollToItem(filteredMessages.size - 1)
                    }
                }

                // Barra inferior: cambia entre vista previa y composición normal
                                if (pendingMediaUris.isEmpty()) {
                    // Fix iter 60: mostrar typing DEL PEER, no el typing local del input.
                    // Antes: visible = typingText.isNotEmpty() → self-echo (aparecía
                    // en el celular del emisor). Ahora: lee vm.remoteTyping, que solo
                    // se activa cuando llega un mensaje type=typing del peer.
                    val isPeerTyping by vm.remoteTyping.collectAsState()
                    AnimatedVisibility(
                        visible = isPeerTyping,
                        enter = scaleIn(animationSpec = spring(dampingRatio = 0.5f, stiffness = 500f)) + fadeIn(tween(200)),
                        exit = scaleOut(tween(150)) + fadeOut(tween(150))
                    ) {
                        val avatarBitmap = IdentityManager.avatarBitmap.collectAsState().value
                        ComposingBubble(
                            isOwn = false,
                            avatarBitmap = avatarBitmap,
                            userName = contactName.take(1).uppercase(),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                    ChatInputBar(
                        voiceRecorder = voiceRecorder,
                        replyTo = replyingTo,
                        onCancelReply = { replyingTo = null },
                        onSendText = { msg ->
                            vm.sendMessage(
                                msg,
                                quotedMessageId = replyingTo?.id,
                                quotedMessageContent = replyingTo?.content,
                                expireAt = if (ephemeralDuration != null) System.currentTimeMillis() + ephemeralDuration!! else null,
                                viewOnce = false
                            )
                            replyingTo = null
                            typingText = ""
                        },
                        onSendVoice = { file ->
                            vm.sendMessage(
                                "",
                                mediaUri = file.absolutePath,
                                expireAt = if (ephemeralDuration != null) System.currentTimeMillis() + ephemeralDuration!! else null,
                                viewOnce = false
                            )
                            typingText = ""
                        },
                        onSendZumbido = { vm.sendZumbido() },
                        onCameraClick = {
                            val intent = CameraContract.createIntent(context, "photo")
                            cameraLauncher.launch(intent)
                        },
                        onAttachmentClick = { showAttachmentPanel = true },
                        onTextChanged = { newText -> typingText = newText }
                    )
                }

                // Panel de emojis
                if (showEmojiPicker) {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E2A38))
                    ) {
                        val emojis = listOf("😀","😂","😍","😢","😡","👍","👋","🎉","❤️","🔥","😎","🙏","💪","🤔","😴","🥳")
                        Column(modifier = Modifier.padding(8.dp)) {
                            Row(horizontalArrangement = Arrangement.SpaceEvenly) {
                                emojis.take(8).forEach { emoji ->
                                    Text(emoji, fontSize = 24.sp, modifier = Modifier.padding(4.dp).clickable {
                                        text = text + emoji; showEmojiPicker = false
                                    })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.SpaceEvenly) {
                                emojis.drop(8).forEach { emoji ->
                                    Text(emoji, fontSize = 24.sp, modifier = Modifier.padding(4.dp).clickable {
                                        text = text + emoji; showEmojiPicker = false
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (pendingMediaUris.isNotEmpty()) {
        MediaPreviewPanel(
            uris = pendingMediaUris.toList(),
            viewOnceMap = viewOnceMap,
            caption = captionText,
            onCaptionChange = { captionText = it },
            onToggleViewOnce = { uri, checked -> viewOnceMap[uri] = checked },
            onRemove = { uri -> pendingMediaUris.remove(uri) },
            onAddMore = { showGalleryPanel = true },
            onDismiss = {
                pendingMediaUris.clear()
                captionText = ""
            },
            onSend = {
                coroutineScope.launch {
                    pendingMediaUris.forEachIndexed { index, uri ->
                        val textToSend = if (index == 0 && captionText.isNotBlank()) captionText else ""
                        vm.sendMessage(
                            if (textToSend == "Imagen") "" else textToSend,
                            mediaUri = uri.toString(),
                            expireAt = if (ephemeralDuration != null) System.currentTimeMillis() + ephemeralDuration!! else null,
                            viewOnce = viewOnceMap[uri] ?: false
                        )
                    }
                    pendingMediaUris.clear()
                    captionText = ""
                }
            }
        )
    }

    if (showChatSettings) {
        ChatCustomizationDialog(
            conversationId = conversationId,
            onDismiss = { showChatSettings = false }
        )
    }

    if (showChatSettings) {
        ChatCustomizationDialog(
            conversationId = conversationId,
            onDismiss = { showChatSettings = false }
        )
    }

    if (showEphemeralDialog) {
        EphemeralOptionsDialog(
            currentDuration = ephemeralDuration,
            onDismiss = { showEphemeralDialog = false },
            onConfirm = { duration ->
                ephemeralDuration = duration
                showEphemeralDialog = false
            }
        )
    }

    if (showForwardDialog) {
        AlertDialog(
            onDismissRequest = { showForwardDialog = false },
            title = { Text("Reenviar mensajes", color = Color.White) },
            text = {
                Column {
                    Text("Selecciona la conversación destino:", color = Color.Gray)
                    Spacer(Modifier.height(8.dp))
                    if (forwardConversations.isEmpty()) {
                        Text("No hay conversaciones disponibles.", color = Color.Gray)
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                            items(forwardConversations) { conv ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            vm.forwardMessages(selectedMessageIds.toList(), conv.id)
                                            showForwardDialog = false
                                            multiSelectMode = false
                                            selectedMessageIds = emptySet()
                                        },
                                    color = Color(0xFF1A2A3A),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        conv.title,
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showForwardDialog = false }) { Text("Cancelar", color = Color.Gray) }
            },
            containerColor = Color(0xFF15202B)
        )
    }

    if (showMultiDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showMultiDeleteDialog = false },
            title = { Text("Eliminar mensajes", color = Color.White) },
            text = { Text("Se eliminarán ${selectedMessageIds.size} mensaje(s).", color = Color.Gray) },
            confirmButton = {
                TextButton(onClick = {
                    val selectedMsgs = messages.filter { it.id in selectedMessageIds }
                    selectedMsgs.forEach { msg ->
                        if (msg.isOwn) vm.deleteForAll(msg.id) else vm.deleteMessage(msg.id)
                    }
                    showMultiDeleteDialog = false
                    multiSelectMode = false
                    selectedMessageIds = emptySet()
                }) { Text("Eliminar", color = Color(0xFFFF5252)) }
            },
            dismissButton = {
                TextButton(onClick = { showMultiDeleteDialog = false }) { Text("Cancelar", color = Color.Gray) }
            },
            containerColor = Color(0xFF15202B)
        )
    }

    if (showPinnedMessagesSheet) {
        val pinnedMessages = messages.filter { it.isPinned }
        PinnedMessagesSheet(
            pinnedMessages = pinnedMessages,
            onNavigate = { pinned ->
                val index = messages.indexOfFirst { it.id == pinned.id }
                if (index >= 0) {
                    coroutineScope.launch { listState.animateScrollToItem(index) }
                }
                showPinnedMessagesSheet = false
            },
            onUnpin = { id -> vm.togglePinMessage(id, false) },
            onDismiss = { showPinnedMessagesSheet = false }
        )
    }

    if (showZumbidoOverlay) {
        ZumbidoOverlay(onDismiss = { showZumbidoOverlay = false }, colorScheme = colorScheme)
    }


    // ── Panel de adjuntos premium ─────────────────────────────────
    if (showReactionPicker && selectedMessage != null) {
        FloatingReactionPopup(
            offset = IntOffset(selectedMessagePosition.x.toInt(), selectedMessagePosition.y.toInt() + 80),
            onDismiss = { showReactionPicker = false },
            onEmojiSelected = { emoji ->
                vm.addReaction(selectedMessage!!.id, emoji)
                showReactionPicker = false
                selectedMessage = null
            }
        )
    }

    if (showAttachmentPanel) {
        ModalBottomSheet(
            onDismissRequest = { showAttachmentPanel = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 8.dp)
                        .size(width = 40.dp, height = 4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colorScheme.outline.copy(alpha = 0.4f))
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    "Adjuntar",
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AttachmentOptionCompact(
                        icon = Icons.Default.Photo,
                        label = "Galería",
                        color = colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        onClick = { showAttachmentPanel = false; showGalleryPanel = true }
                    )
                    AttachmentOptionCompact(
                        icon = Icons.Default.InsertDriveFile,
                        label = "Documento",
                        color = colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        onClick = { /* TODO */ }
                    )
                    AttachmentOptionCompact(
                        icon = Icons.Default.Poll,
                        label = "Encuesta",
                        color = colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            showAttachmentPanel = false
                            showCreatePollDialog = true
                        }
                    )
                    AttachmentOptionCompact(
                        icon = Icons.Default.LocationOn,
                        label = "Ubicación",
                        color = colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            showAttachmentPanel = false
                            coroutineScope.launch {
                                isFetchingLocation = true
                                val loc = LocationProvider.getCurrentLocation(context)
                                isFetchingLocation = false
                                if (loc != null) {
                                    val lat = loc.latitude
                                    val lon = loc.longitude
                                    val mapsUrl = "https://maps.google.com/maps?q=$lat,$lon"
                                    vm.sendMessage("📍 Ubicación actual\nLat: $lat\nLon: $lon\n$mapsUrl")
                                } else {
                                    showLocationError = true
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    // Paneles externos (no se mueven con el shake)
    if (showAttachmentSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachmentSheet = false },
            sheetState = rememberModalBottomSheetState()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Enviar multimedia", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = { showAttachmentSheet = false; showGalleryPanel = true }) {
                            Icon(Icons.Filled.Photo, "Galería", tint = Color(0xFF4CE6FF))
                        }
                        Text("Galería", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = { /* TODO: documento */ }) {
                            Icon(Icons.Filled.InsertDriveFile, "Documento", tint = Color(0xFF4CE6FF))
                        }
                        Text("Documento", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = {
                            showAttachmentSheet = false
                            coroutineScope.launch {
                                isFetchingLocation = true
                                val loc = LocationProvider.getCurrentLocation(context)
                                isFetchingLocation = false
                                if (loc != null) {
                                    val lat = loc.latitude; val lon = loc.longitude
                                    vm.sendMessage("📍 Ubicación actual\nLat: $lat\nLon: $lon\nhttps://maps.google.com/maps?q=$lat,$lon")
                                } else {
                                    showLocationError = true
                                }
                            }
                        }) {
                            Icon(Icons.Filled.LocationOn, "Ubicación", tint = Color(0xFF4CE6FF))
                        }
                        Text("Ubicación", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = { /* TODO: contacto */ }) {
                            Icon(Icons.Filled.PersonAdd, "Contacto", tint = Color(0xFF4CE6FF))
                        }
                        Text("Contacto", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(onClick = { /* TODO: encuesta */ }) {
                            Icon(Icons.Filled.Poll, "Encuesta", tint = Color(0xFF4CE6FF))
                        }
                        Text("Encuesta", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
        }
    }

    if (showGalleryPanel) {
        GalleryPickerPanel(
            onDismiss = { showGalleryPanel = false },
            onConfirm = { uris ->
                pendingMediaUris.clear()
                pendingMediaUris.addAll(uris)
                showGalleryPanel = false
            },
            initialSelected = pendingMediaUris.toList()
        )
    }
    // ── Diálogo premium de creación de encuesta ─────────────
    if (showCreatePollDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePollDialog = false },
            title = { Text("Nueva encuesta", color = Color.White) },
            text = {
                Column {
                    OutlinedTextField(
                        value = pollQuestion,
                        onValueChange = { pollQuestion = it },
                        label = { Text("Pregunta") },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF4CE6FF),
                            unfocusedBorderColor = Color.Gray,
                            focusedLabelColor = Color(0xFF4CE6FF),
                            cursorColor = Color(0xFF4CE6FF)
                        )
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    pollOptions.forEachIndexed { index, option ->
                        OutlinedTextField(
                            value = option,
                            onValueChange = { pollOptions[index] = it },
                            label = { Text("Opción ${index + 1}") },
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF4CE6FF),
                                unfocusedBorderColor = Color.Gray,
                                focusedLabelColor = Color(0xFF4CE6FF),
                                cursorColor = Color(0xFF4CE6FF)
                            )
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    TextButton(onClick = { pollOptions.add("") }) {
                        Text("Añadir opción", color = Color(0xFF4CE6FF))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val options = pollOptions.filter { it.isNotBlank() }
                    if (pollQuestion.isNotBlank() && options.size >= 2) {
                        vm.createPoll(pollQuestion, options)
                        showCreatePollDialog = false
                        pollQuestion = ""
                        pollOptions.clear()
                        pollOptions.addAll(listOf("", ""))
                    }
                }) { Text("Crear", color = Color(0xFF4CE6FF)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePollDialog = false }) { Text("Cancelar", color = Color.Gray) }
            },
            containerColor = Color(0xFF15202B)
        )
    }

    if (isFetchingLocation) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Obteniendo ubicación...") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Espera unos segundos")
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }

    if (showLocationError) {
        AlertDialog(
            onDismissRequest = { showLocationError = false },
            title = { Text("Ubicación no disponible") },
            text = { Text("No se pudo obtener tu ubicación. Revisa que los permisos de ubicación estén concedidos y que el GPS esté activo.") },
            confirmButton = {
                TextButton(onClick = {
                    showLocationError = false
                    // Reintentar
                    coroutineScope.launch {
                        isFetchingLocation = true
                        val loc = LocationProvider.getCurrentLocation(context)
                        isFetchingLocation = false
                        if (loc != null) {
                            val lat = loc.latitude; val lon = loc.longitude
                            vm.sendMessage("📍 Ubicación actual\nLat: $lat\nLon: $lon\nhttps://maps.google.com/maps?q=$lat,$lon")
                        } else {
                            showLocationError = true
                        }
                    }
                }) { Text("Reintentar") }
            },
            dismissButton = {
                TextButton(onClick = { showLocationError = false }) { Text("Cancelar") }
            }
        )
    }

    if (isFetchingLocation) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Obteniendo ubicación...") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Espera unos segundos")
                }
            },
            confirmButton = {},
            dismissButton = {}
        )
    }

    if (showLocationError) {
        AlertDialog(
            onDismissRequest = { showLocationError = false },
            title = { Text("Ubicación no disponible") },
            text = { Text("No se pudo obtener tu ubicación. Revisa que los permisos de ubicación estén concedidos y que el GPS esté activo.") },
            confirmButton = {
                TextButton(onClick = {
                    showLocationError = false
                    coroutineScope.launch {
                        isFetchingLocation = true
                        val loc = LocationProvider.getCurrentLocation(context)
                        isFetchingLocation = false
                        if (loc != null) {
                            val lat = loc.latitude; val lon = loc.longitude
                            vm.sendMessage("📍 Ubicación actual\nLat: $lat\nLon: $lon\nhttps://maps.google.com/maps?q=$lat,$lon")
                        } else {
                            showLocationError = true
                        }
                    }
                }) { Text("Reintentar") }
            },
            dismissButton = {
                TextButton(onClick = { showLocationError = false }) { Text("Cancelar") }
            }
        )
    }

    // Diálogo de imagen a pantalla completa con zoom


    if (fullScreenImageUri != null || fullScreenBitmap != null) {
        Dialog(
            onDismissRequest = {
                if (fullScreenImageUri == expiringViewOnceUri) {
                    currentViewOnceMessageId?.let { vm.deleteMessage(it) }
                    expiringViewOnceUri = null
                    currentViewOnceMessageId = null
                }
                fullScreenImageUri = null
                fullScreenBitmap = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val scale = remember { Animatable(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }
            val scope = rememberCoroutineScope()

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable {
                        if (fullScreenImageUri == expiringViewOnceUri) {
                            currentViewOnceMessageId?.let { vm.deleteMessage(it) }
                            expiringViewOnceUri = null
                            currentViewOnceMessageId = null
                        }
                        fullScreenImageUri = null
                        fullScreenBitmap = null
                    }  // Cerrar al tocar fondo
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale.value * zoom).coerceIn(0.5f, 5f)
                            scope.launch { scale.snapTo(newScale) }
                            offset = offset + pan
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                scope.launch {
                                    if (scale.value > 1f) {
                                        scale.animateTo(1f, tween(200))
                                        offset = Offset.Zero
                                    } else {
                                        scale.animateTo(2f, tween(200))
                                    }
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                if (fullScreenBitmap != null) {
                    Image(
                        bitmap = fullScreenBitmap!!,
                        contentDescription = "Imagen ampliada",
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale.value
                                scaleY = scale.value
                                translationX = offset.x
                                translationY = offset.y
                            },
                        contentScale = ContentScale.Fit
                    )
                } else {
                    AsyncImage(
                        model = fullScreenImageUri!!,
                        contentDescription = "Imagen ampliada",
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale.value
                                scaleY = scale.value
                                translationX = offset.x
                                translationY = offset.y
                            },
                        contentScale = ContentScale.Fit
                    )
                }

                if (fullScreenImageUri == expiringViewOnceUri) {
                    val progress = remember { Animatable(1f) }
                    LaunchedEffect(fullScreenImageUri) {
                        progress.snapTo(1f)
                        progress.animateTo(0f, tween(5000, easing = LinearEasing))
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(24.dp)
                            .size(64.dp)
                            .background(Color.Black.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            progress = progress.value,
                            modifier = Modifier.size(48.dp),
                            color = Color(0xFF4CE6FF),
                            trackColor = Color.White.copy(alpha = 0.2f),
                            strokeWidth = 4.dp
                        )
                    }
                }
            }
        }
    }
    // ── Editar mensaje premium ───────────────────────────────
    if (editingMessage != null) {
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Editar mensaje", color = Color.White) },
            text = {
                Column {
                    Text("Modifica el contenido del mensaje.", color = Color.Gray, fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = editText,
                        onValueChange = { editText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Mensaje") },
                        minLines = 2,
                        maxLines = 5,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF4CE6FF),
                            unfocusedBorderColor = Color.Gray,
                            focusedLabelColor = Color(0xFF4CE6FF),
                            cursorColor = Color(0xFF4CE6FF)
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    editingMessage?.let { msg ->
                        if (editText.isNotBlank()) {
                            vm.editMessage(msg.id, editText)
                        }
                    }
                    editingMessage = null
                }) { Text("Guardar", color = Color(0xFF4CE6FF)) }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) { Text("Cancelar", color = Color.Gray) }
            },
            containerColor = Color(0xFF15202B)
        )
    }

    // ── Eliminar para todos premium ─────────────────────────
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Eliminar mensaje", color = Color.White) },
            text = { Text("¿Seguro que deseas eliminar este mensaje para todos?", color = Color.Gray) },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget?.let { msg -> vm.deleteForAll(msg.id) }
                    deleteTarget = null
                }) { Text("Eliminar", color = Color(0xFFFF5252)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancelar", color = Color.Gray) }
            },
            containerColor = Color(0xFF15202B)
        )
    }


}

@Composable
fun ViewOnceMessageBubble(
    msg: MessageData,
    onReveal: () -> Unit
) {
    val lockRotation = remember { Animatable(0f) }
    val lockColor = remember { Animatable(Color(0xFF4CE6FF)) }
    val coroutineScope = rememberCoroutineScope()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF1E2A38)
    ) {
        Row(
            modifier = Modifier
                .clickable {
                    coroutineScope.launch {
                        lockRotation.animateTo(180f, tween(300))
                        lockColor.animateTo(Color(0xFF4CAF50), tween(300))
                        onReveal()
                    }
                }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = "Vista única",
                tint = lockColor.value,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationY = lockRotation.value }
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Contenido de un solo vistazo",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    "Toca para revelar",
                    color = Color(0xFF8B949E),
                    fontSize = 12.sp
                )
            }
            Icon(
                Icons.Filled.Visibility,
                contentDescription = null,
                tint = Color(0xFF8B949E),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun MessageBubbleV2(
    msg: MessageData,
    animate: Boolean = false,
    onImageClick: (Uri?, androidx.compose.ui.graphics.ImageBitmap?) -> Unit = { _, _ -> },
    onLongClick: (MessageData) -> Unit = {},
    onClick: (MessageData) -> Unit = {},
    isSelected: Boolean = false,
    onSwipeToReply: (MessageData) -> Unit = {},
    onPositioned: (Offset) -> Unit = {},
    ownBubbleColorParam: Color? = null,
    otherBubbleColorParam: Color? = null,
    fontSizeParam: Float? = null,
    bubbleOpacityParam: Float? = null,
    ownTextColorParam: Color? = null,
    otherTextColorParam: Color? = null
) {
    val isOwn = msg.isOwn

    val ownBubbleColor = ownBubbleColorParam ?: AccessibilitySettings.ownBubbleColor.collectAsState().value
    val otherBubbleColor = otherBubbleColorParam ?: AccessibilitySettings.otherBubbleColor.collectAsState().value
    val baseColor = (if (isOwn) ownBubbleColor else otherBubbleColor) ?: if (isOwn) Color(0xFF1A3B4A) else Color(0xFF2A2A2A)
    val ownTextColor = ownTextColorParam ?: ChatSettings.ownTextColor.collectAsState().value
    val otherTextColor = otherTextColorParam ?: ChatSettings.otherTextColor.collectAsState().value
    val textColor = (if (isOwn) ownTextColor else otherTextColor) ?: contrastingTextColor(baseColor)
    val bubbleOpacity = bubbleOpacityParam ?: ChatSettings.bubbleOpacity.collectAsState().value
    val fontSize = fontSizeParam ?: ChatSettings.fontSize.collectAsState().value
    val onlyEmojis = msg.mediaUri == null && msg.content.length <= 4 && msg.content.isOnlyEmojis()


    val scale = remember { Animatable(1f) }
    val slideY = remember { Animatable(0f) }
    LaunchedEffect(msg.id, animate) {
        if (animate) {
            scale.snapTo(0.5f)
            slideY.snapTo(80f)
            slideY.animateTo(0f, tween(300))
            scale.animateTo(1.15f, spring(dampingRatio = 0.25f, stiffness = 800f))
            scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 900f))
        } else {
            scale.snapTo(1f)
            slideY.snapTo(0f)
        }
    }

    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
            .onGloballyPositioned { coordinates ->
                onPositioned(coordinates.positionInRoot())
            }
            .combinedClickable(onClick = { onClick(msg) }, onLongClick = { onLongClick(msg) })
            .pointerInput(msg.id) {
                var totalDrag = 0f
                var fired = false
                detectHorizontalDragGestures(
                    onDragStart = { totalDrag = 0f; fired = false },
                    onDragEnd = { totalDrag = 0f; fired = false },
                    onDragCancel = { totalDrag = 0f; fired = false },
                    onHorizontalDrag = { _, dragAmount ->
                        totalDrag += dragAmount
                        if (!fired && totalDrag < -100f) {
                            fired = true
                            onSwipeToReply(msg)
                        }
                    }
                )
            },
        contentAlignment = if (isOwn) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        if (onlyEmojis) {
            Text(
                text = msg.content,
                fontSize = 28.sp,
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        translationY = slideY.value
                    }
                    .then(if (isSelected) Modifier.border(2.dp, Color(0xFF4CE6FF), CircleShape) else Modifier)
            )
        } else {
            val shape = RoundedCornerShape(16.dp)
            Surface(
                shape = shape,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .widthIn(min = 100.dp, max = 280.dp)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        translationY = slideY.value
                        transformOrigin = if (isOwn) TransformOrigin(1f, 1f) else TransformOrigin(0f, 1f)
                    }
                    .alpha(bubbleOpacity)
                    .then(if (isSelected) Modifier.border(2.dp, Color(0xFF4CE6FF), shape) else Modifier),
                color = Color.Transparent
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            brush = Brush.verticalGradient(listOf(baseColor.lighten(0.15f), baseColor)),
                            shape = shape
                        )
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    BubbleContent(msg, textColor, fontSize, onImageClick)
                }
            }
        }
    }


}

@Composable
private fun BubbleContent(
    msg: MessageData,
    textColor: Color,
    fontSize: Float,
    onImageClick: (Uri?, androidx.compose.ui.graphics.ImageBitmap?) -> Unit
) {
    val base64Bitmap = remember(msg.content) {
        if (msg.mediaUri == null && msg.content.length > 100) {
            try {
                val bytes = android.util.Base64.decode(msg.content, android.util.Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Exception) { null }
        } else null
    }
    Column(horizontalAlignment = if (msg.isOwn) Alignment.End else Alignment.Start) {
        if (!msg.quotedMessageContent.isNullOrBlank()) {
            Surface(
                modifier = Modifier.padding(bottom = 4.dp),
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.08f)
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(28.dp)
                            .background(textColor.copy(alpha = 0.7f))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(
                            text = "Mensaje citado",
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor.copy(alpha = 0.7f)
                        )
                        Text(
                            text = msg.quotedMessageContent!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = textColor.copy(alpha = 0.8f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        val media = msg.mediaUri
        if (media != null) {
            val uri = Uri.parse(media)
            if (media.endsWith(".3gp") || media.endsWith(".m4a") || media.contains("voice_")) {
                AudioBubblePlayer(filePath = media, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(4.dp))
            } else {
                Box(
                    modifier = Modifier
                        .widthIn(max = 250.dp)
                        .heightIn(max = 300.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onImageClick(uri, null) }
                ) {
                    AsyncImage(
                        model = uri,
                        contentDescription = "Imagen enviada",
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = ContentScale.Crop
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        } else if (base64Bitmap != null) {
            Image(
                bitmap = base64Bitmap.asImageBitmap(),
                contentDescription = "Imagen recibida",
                modifier = Modifier
                    .widthIn(max = 250.dp)
                    .heightIn(max = 300.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onImageClick(null, base64Bitmap.asImageBitmap())
                    },
                contentScale = ContentScale.Crop
            )
            Spacer(modifier = Modifier.height(4.dp))
        }
        val hasMedia = msg.mediaUri != null || base64Bitmap != null
        if (msg.isDeleted) {
            Text(
                text = "Mensaje eliminado",
                color = textColor.copy(alpha = 0.5f),
                fontSize = fontSize.sp,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
            )
        } else if (!hasMedia && msg.content.isNotBlank() && msg.content != "Imagen") {
            val uriHandler = LocalUriHandler.current
            val context = LocalContext.current
            val linkRegex = Regex("https?://[^\\s]+")
            val match = linkRegex.find(msg.content)
            if (match != null) {
                val url = match.value
                val annotated = AnnotatedString(msg.content)
                ClickableText(
                    text = annotated,
                    style = androidx.compose.ui.text.TextStyle(
                        color = textColor,
                        fontSize = fontSize.sp
                    ),
                    onClick = {
                        try {
                            uriHandler.openUri(url)
                        } catch (e: Exception) {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    }
                )
            } else {
                Text(text = msg.content, color = textColor, fontSize = fontSize.sp)
            }
        }

        if (!msg.isDeleted) {
            val reaction = msg.reaction
            if (!reaction.isNullOrBlank()) {
                Text(
                    text = reaction,
                    color = textColor.copy(alpha = 0.9f),
                    fontSize = (fontSize + 2).sp
                )
            }
        }
        if (msg.expireAt != null && !msg.isDeleted) {
            val remainingMs = msg.expireAt!! - System.currentTimeMillis()
            if (remainingMs > 0) {
                val remainingLabel = when {
                    remainingMs < 60_000L -> "menos de 1 min"
                    remainingMs < 3_600_000L -> "${remainingMs / 60_000L} min"
                    remainingMs < 86_400_000L -> "${remainingMs / 3_600_000L} h"
                    else -> "${remainingMs / 86_400_000L} d"
                }
                Text(
                    text = "⏳ $remainingLabel",
                    color = textColor.copy(alpha = 0.5f),
                    fontSize = 10.sp
                )
            }
        }
        if (msg.isPinned) {
            Icon(
                imageVector = Icons.Filled.Star,
                contentDescription = "Fijado",
                tint = Color(0xFFFFD700),
                modifier = Modifier.size(10.dp)
            )
            Spacer(Modifier.width(2.dp))
        }
        Row(
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = buildString {
                    append(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestamp)))
                    if (msg.isEdited && !msg.isDeleted) append(" · editado")
                },
                color = textColor.copy(alpha = 0.5f),
                fontSize = 10.sp
            )
            if (msg.isOwn) {
                Spacer(modifier = Modifier.width(3.dp))
                when (msg.status) {
                    // Iter 73 (1b/1f): semántica alineada con MessageEntity.STATUS_*
                    // Antes el else caía en "Leído" para FAILED — mostraba ✓✓ cyan
                    // sobre mensajes que nunca salieron del device. Bug de seguridad
                    // percibida corregido acá. Literales 0/1/2/3 (no constantes) para
                    // no acoplar UI al módulo :data.
                    0 -> Icon(Icons.Filled.Schedule, contentDescription = "Pendiente", tint = textColor.copy(alpha = 0.5f), modifier = Modifier.size(14.dp))
                    1 -> Icon(Icons.Filled.Done, contentDescription = "Enviado", tint = textColor.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
                    2 -> Icon(Icons.Filled.DoneAll, contentDescription = "Entregado", tint = Color(0xFF4CE6FF), modifier = Modifier.size(16.dp))
                    3 -> Icon(Icons.Filled.ErrorOutline, contentDescription = "Falló", tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp))
                    else -> Icon(Icons.Filled.DoneAll, contentDescription = "Entregado", tint = textColor.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SystemBanner(
    text: String,
    timestamp: Long = 0L,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF1E2A38)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Filled.Lock, null, tint = Color(0xFF8B949E), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(text, color = Color(0xFF8B949E), fontSize = 14.sp)
            }
            if (timestamp > 0L) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(timestamp)),
                    color = Color(0xFF8B949E).copy(alpha = 0.6f),
                    fontSize = 11.sp
                )
            }
        }
    }
}

fun Color.lighten(factor: Float = 0.1f): Color {
    return Color(
        red = (red + (1f - red) * factor).coerceIn(0f, 1f),
        green = (green + (1f - green) * factor).coerceIn(0f, 1f),
        blue = (blue + (1f - blue) * factor).coerceIn(0f, 1f),
        alpha = alpha
    )
}

fun String.isOnlyEmojis(): Boolean {
    if (this.isBlank()) return false
    val cleaned = this.replace(Regex("[\\s\\u200D\\uFE0F]"), "")
    if (cleaned.isEmpty()) return false
    var i = 0
    while (i < cleaned.length) {
        val cp = cleaned.codePointAt(i)
        val isEmoji = (cp in 0x1F600..0x1F64F) || (cp in 0x1F300..0x1F5FF) || (cp in 0x1F680..0x1F6FF) ||
                      (cp in 0x2600..0x26FF) || (cp in 0x2700..0x27BF) || (cp in 0x1F900..0x1F9FF) ||
                      (cp in 0x1FA00..0x1FA6F) || (cp in 0x1FA70..0x1FAFF)
        if (!isEmoji) return false
        i += Character.charCount(cp)
    }
    return true
}

fun getBestLocation(context: Context): Location? {
    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
        return null
    }
    var best: Location? = null
    try { best = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER) } catch (_: Exception) {}
    if (best == null) try { best = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) } catch (_: Exception) {}
    if (best == null) try { best = locationManager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER) } catch (_: Exception) {}
    return best
}


@Composable
private fun EphemeralOptionsDialog(
    currentDuration: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long?) -> Unit
) {
    var selectedDuration by remember { mutableStateOf(currentDuration) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(min = 300.dp, max = 360.dp),
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF0A1B2A),
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF4CE6FF), Color(0xFF6C63FF))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Timer,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    "Mensaje temporal",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Elige cuánto tiempo permanecerá visible.",
                    color = Color(0xFF8B949E),
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(16.dp))

                listOf(
                    null to "Nunca",
                    24L * 60L * 60L * 1000L to "24 horas",
                    7L * 24L * 60L * 60L * 1000L to "7 días",
                    90L * 24L * 60L * 60L * 1000L to "90 días"
                ).forEach { (duration, label) ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedDuration = duration },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selectedDuration == duration) Color(0xFF4CE6FF).copy(alpha = 0.15f) else Color.White.copy(alpha = 0.05f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedDuration == duration,
                                onClick = { selectedDuration = duration },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = Color(0xFF4CE6FF),
                                    unselectedColor = Color.Gray
                                )
                            )
                            Text(
                                label,
                                color = Color.White,
                                fontSize = 15.sp,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }


                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancelar", color = Color.Gray)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = { onConfirm(selectedDuration) }) {
                        Text("Aplicar", color = Color(0xFF4CE6FF))
                    }
                }
            }
        }
    }
}

fun formatSeconds(seconds: Int): String {
    val min = seconds / 60
    val sec = seconds % 60
    return "%02d:%02d".format(min, sec)
}

@Composable
fun ZumbidoOverlay(onDismiss: () -> Unit, colorScheme: MallaColorScheme) {
    val scale = remember { Animatable(0.5f) }
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        scale.animateTo(1f, tween(300))
        delay(1200)
        alpha.animateTo(0f, tween(600))
        onDismiss()
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                }
                .background(colorScheme.primary.copy(alpha = 0.15f), CircleShape)
                .border(2.dp, colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("📳", fontSize = 36.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text("Zumbido", color = colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}


@Composable
fun AttachmentOptionCompact(
    icon: ImageVector,
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = color,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun PollMessageBubble(
    pollId: String,
    onVote: (String) -> Unit,
    isOwn: Boolean,
    modifier: Modifier = Modifier,
    vm: MeshChatViewModel
) {
    val polls by vm.polls.collectAsState()
    val poll = polls.find { it.id == pollId }
    val options by vm.getOptionsForPoll(pollId).collectAsState(initial = emptyList())

    if (poll == null) {
        Box(modifier = modifier.padding(16.dp)) {
            Text("Encuesta no disponible", color = Color.Gray)
        }
        return
    }
    val pollData = poll ?: return

    val totalVotes = options.sumOf { it.voteCount }
    val shape = RoundedCornerShape(20.dp)
    val accent = Color(0xFF4CE6FF)

    val scale = remember { Animatable(0.95f) }
    LaunchedEffect(pollData.id) { scale.animateTo(1f, tween(200, easing = FastOutSlowInEasing)) }

    Surface(
        modifier = modifier
            .widthIn(min = 240.dp, max = 320.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        shape = shape,
        color = Color.Transparent,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .background(
                    brush = Brush.verticalGradient(
                        listOf(
                            if (isOwn) Color(0xFF1F4D5A) else Color(0xFF252B36),
                            if (isOwn) Color(0xFF163A44) else Color(0xFF1A1E26)
                        )
                    ),
                    shape = shape
                )
                .border(1.dp, accent.copy(alpha = 0.25f), shape)
                .padding(16.dp)
        ) {
            Text(
                text = pollData.question,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                letterSpacing = 0.2.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            options.forEach { option ->
                val percentage = if (totalVotes > 0) (option.voteCount * 100f / totalVotes) else 0f
                val animatedFraction by animateFloatAsState(
                    targetValue = percentage / 100f,
                    animationSpec = tween(500, easing = FastOutSlowInEasing),
                    label = "poll_fraction_${option.id}"
                )

                val haptic = LocalHapticFeedback.current
                val isVoted = option.voteCount > 0
                val checkScale = remember { Animatable(if (isVoted) 1f else 0.6f) }
                LaunchedEffect(isVoted) {
                    if (isVoted) {
                        checkScale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 600f))
                    } else {
                        checkScale.snapTo(0.6f)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onVote(option.id)
                        }
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.15f))
                            .border(1.dp, accent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isVoted) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Votado",
                                tint = accent,
                                modifier = Modifier
                                    .size(16.dp)
                                    .scale(checkScale.value)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = option.text,
                            color = Color.White,
                            fontSize = 15.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedFraction)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(accent)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${percentage.toInt()}%",
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaPreviewPanel(
    uris: List<Uri>,
    viewOnceMap: Map<Uri, Boolean>,
    caption: String,
    onCaptionChange: (String) -> Unit,
    onToggleViewOnce: (Uri, Boolean) -> Unit,
    onRemove: (Uri) -> Unit,
    onAddMore: () -> Unit,
    onDismiss: () -> Unit,
    onSend: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0A1118)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Cerrar", tint = Color.White)
                    }
                    Text("Vista previa", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Spacer(modifier = Modifier.weight(1f))
                    Text("${uris.size} adjunto(s)", color = Color(0xFF4CE6FF), fontSize = 14.sp)
                }

                val pagerState = rememberPagerState(pageCount = { uris.size + 1 })
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    pageSpacing = 12.dp
                ) { page ->
                    val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                    val normalizedOffset = if (pageOffset < 0f) -pageOffset else pageOffset
                    val scale = 1f - (1f - 0.92f) * normalizedOffset.coerceIn(0f, 1f)
                    val alpha = 1f - 0.25f * normalizedOffset.coerceIn(0f, 1f)

                    if (page < uris.size) {
                        val uri = uris[page]
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(9f / 16f)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    this.alpha = alpha
                                }
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.Black.copy(alpha = 0.3f))
                        ) {
                            AsyncImage(
                                model = uri,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(12.dp)
                                    .clip(RoundedCornerShape(16.dp)),
                                color = Color(0xFF15202B).copy(alpha = 0.9f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Filled.Lock, null, tint = Color(0xFF4CE6FF), modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Vista única", color = Color.White, fontSize = 14.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Switch(
                                        checked = viewOnceMap[uri] ?: false,
                                        onCheckedChange = { checked -> onToggleViewOnce(uri, checked) },
                                        colors = SwitchDefaults.colors(
                                            checkedTrackColor = Color(0xFF4CE6FF),
                                            uncheckedTrackColor = Color.Gray.copy(alpha = 0.5f)
                                        )
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.6f))
                                    .clickable { onRemove(uri) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Close, "Eliminar", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(9f / 16f)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    this.alpha = alpha
                                }
                                .clip(RoundedCornerShape(24.dp))
                                .border(2.dp, Color(0xFF4CE6FF).copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                                .clickable { onAddMore() },
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = "Agregar más",
                                    tint = Color(0xFF4CE6FF),
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "Agregar más",
                                    color = Color(0xFF4CE6FF),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                    ) {
                        BasicTextField(
                            value = caption,
                            onValueChange = onCaptionChange,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                            maxLines = 2,
                            cursorBrush = SolidColor(Color(0xFF4CE6FF)),
                            decorationBox = { innerTextField ->
                                Box {
                                    if (caption.isEmpty()) {
                                        Text("Añade un pie de foto...", color = Color.Gray, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    innerTextField()
                                }
                            }
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF00E5FF))
                            .clickable { onSend() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, "Enviar", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}


@Composable
private fun FloatingReactionPopup(
    offset: IntOffset,
    onDismiss: () -> Unit,
    onEmojiSelected: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val favorites = ReactionFavorites.favorites
    var showExtended by remember { mutableStateOf(false) }

    Popup(
        alignment = Alignment.TopStart,
        offset = offset,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        AnimatedVisibility(
            visible = true,
            enter = scaleIn(initialScale = 0.85f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 300f)) + fadeIn(tween(180)),
            exit = scaleOut(targetScale = 0.85f, animationSpec = tween(120)) + fadeOut(tween(120))
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(min = 300.dp, max = 380.dp)
                    .shadow(16.dp, RoundedCornerShape(28.dp))
                    .clip(RoundedCornerShape(28.dp)),
                shape = RoundedCornerShape(28.dp),
                color = Color(0xFF101B26),
                border = BorderStroke(1.dp, Brush.linearGradient(listOf(Color(0xFF4CE6FF), Color(0xFF6C63FF))))
            ) {
                AnimatedContent(
                    targetState = showExtended,
                    transitionSpec = {
                        if (targetState) {
                            (fadeIn(tween(200)) + slideInHorizontally(initialOffsetX = { it / 3 }, animationSpec = tween(250, easing = FastOutSlowInEasing)))
                                .togetherWith(fadeOut(tween(120)) + slideOutHorizontally(targetOffsetX = { -it / 3 }, animationSpec = tween(150)))
                        } else {
                            (fadeIn(tween(200)) + slideInHorizontally(initialOffsetX = { -it / 3 }, animationSpec = tween(250, easing = FastOutSlowInEasing)))
                                .togetherWith(fadeOut(tween(120)) + slideOutHorizontally(targetOffsetX = { it / 3 }, animationSpec = tween(150)))
                        }
                    },
                    label = "reaction_panel"
                ) { isExtended ->
                    if (!isExtended) {
                        ReactionFavoritesRow(
                            favorites = favorites,
                            onEmojiSelected = onEmojiSelected,
                            onAddMore = { showExtended = true }
                        )
                    } else {
                        ExtendedEmojiPickerContent(
                            onBack = { showExtended = false },
                            onEmojiSelected = { emoji ->
                                ReactionFavorites.addOrReplace(emoji)
                                onEmojiSelected(emoji)
                                showExtended = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReactionFavoritesRow(
    favorites: SnapshotStateList<String>,
    onEmojiSelected: (String) -> Unit,
    onAddMore: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        favorites.forEach { emoji ->
            val scale = remember { Animatable(0.9f) }
            LaunchedEffect(emoji) {
                scale.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 400f))
            }
            Surface(
                modifier = Modifier
                    .size(44.dp)
                    .scale(scale.value)
                    .clip(CircleShape)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onEmojiSelected(emoji)
                    },
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(emoji, fontSize = 24.sp)
                }
            }
        }
        // Botón "+"
        val plusScale = remember { Animatable(1f) }
        Surface(
            modifier = Modifier
                .size(44.dp)
                .scale(plusScale.value)
                .clip(CircleShape)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    coroutineScope.launch {
                        plusScale.animateTo(1.1f, spring(dampingRatio = 0.5f, stiffness = 500f))
                        plusScale.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 400f))
                    }
                    onAddMore()
                },
            shape = CircleShape,
            color = Color(0xFF4CE6FF).copy(alpha = 0.15f),
            border = BorderStroke(1.dp, Color(0xFF4CE6FF))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Add, "Más reacciones", tint = Color(0xFF4CE6FF))
            }
        }
    }
}

@Composable
private fun ExtendedEmojiPickerContent(
    onBack: () -> Unit,
    onEmojiSelected: (String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val allEmojis = listOf(
        "😀","😃","😄","😁","😆","😅","😂","🤣","😊","😇",
        "🙂","🙃","😉","😌","😍","🥰","😘","😗","😙","😚",
        "😋","😛","😝","😜","🤪","🤨","🧐","🤓","😎","🤩",
        "🥳","😏","😒","😞","😔","😟","😕","🙁","☹️","😣",
        "😖","😫","😩","🥺","😢","😭","😤","😠","😡","🤬",
        "🤯","😳","🥵","🥶","😱","😨","😰","😥","😓","🤗",
        "🤔","🤭","🤫","🤥","😶","😐","😑","😬","🙄","😯",
        "😦","😧","😮","😲","🥱","😴","🤤","😪","😵","🤐",
        "🥴","🤢","🤮","🤧","😷","🤒","🤕","🤑","🤠","😈",
        "👿","👹","👺","🤡","💩","👻","💀","☠️","👽","👾",
        "👍","👎","👊","✊","🤛","🤜","👏","🙌","👐","🤲",
        "🤝","🙏","💪","🦾","🖕","✌️","🤞","🤟","🤘","👌",
        "❤️","🧡","💛","💚","💙","💜","🖤","🤍","🤎","💔",
        "💯","💢","💥","💫","💦","💨","🕳️","💣","💬","💭"
    )

    Column(modifier = Modifier.padding(16.dp)) {
        // Cabecera con botón atrás
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = Color.White
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                "Todas las reacciones",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.heightIn(max = 360.dp)
        ) {
            items(allEmojis.chunked(8)) { rowEmojis ->
                Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    rowEmojis.forEach { emoji ->
                        val scale = remember { Animatable(1f) }
                        Text(
                            emoji,
                            fontSize = 28.sp,
                            modifier = Modifier
                                .padding(4.dp)
                                .scale(scale.value)
                                .clickable {
                                    coroutineScope.launch {
                                        scale.animateTo(1.3f, spring(dampingRatio = 0.5f, stiffness = 600f))
                                        scale.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 400f))
                                    }
                                    onEmojiSelected(emoji)
                                }
                        )
                    }
                }
            }
        }
    }
}

object ReactionFavorites {
    val favorites = mutableStateListOf("👍", "❤️", "😂", "😮", "😢", "🙏", "🔥", "🎉", "👏", "💯")
    private val usageCounts = mutableStateMapOf<String, Int>()

    fun addOrReplace(emoji: String) {
        val count = usageCounts.getOrPut(emoji) { 0 } + 1
        usageCounts[emoji] = count
        if (!favorites.contains(emoji)) {
            if (favorites.size >= 10) {
                val leastUsed = favorites.minByOrNull { usageCounts[it] ?: 0 }
                if (leastUsed != null) {
                    favorites.remove(leastUsed)
                    usageCounts.remove(leastUsed)
                }
            }
            favorites.add(emoji)
        }
    }
}


@Composable
private fun PinnedMessageBanner(
    message: MessageData,
    onNavigate: () -> Unit,
    onUnpin: () -> Unit
) {
    AnimatedVisibility(
        visible = true,
        enter = fadeIn(tween(200)) + expandVertically(),
        exit = fadeOut(tween(150)) + shrinkVertically()
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onNavigate),
            color = Color(0xFF1A2A3A),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Star, null, tint = Color(0xFFFFD700), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Mensaje fijado", color = Color(0xFF8B949E), fontSize = 12.sp)
                    Text(
                        message.content.take(60),
                        color = Color.White,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onUnpin, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Filled.Close, "Desfijar", tint = Color(0xFF8B949E), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PinnedMessagesSheet(
    pinnedMessages: List<MessageData>,
    onNavigate: (MessageData) -> Unit,
    onUnpin: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF101B26),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
            Text(
                "Mensajes fijados",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (pinnedMessages.isEmpty()) {
                Text(
                    "No hay mensajes fijados en esta conversación.",
                    color = Color(0xFF8B949E),
                    fontSize = 14.sp
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    items(pinnedMessages) { msg ->
                        PinnedMessageRow(
                            message = msg,
                            onClick = { onNavigate(msg) },
                            onUnpin = { onUnpin(msg.id) }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PinnedMessageRow(
    message: MessageData,
    onClick: () -> Unit,
    onUnpin: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        color = Color(0xFF1A2A3A),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Star, null, tint = Color(0xFFFFD700), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    message.content.take(80),
                    color = Color.White,
                    fontSize = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(message.timestamp)),
                    color = Color(0xFF8B949E),
                    fontSize = 11.sp
                )
            }
            IconButton(onClick = onUnpin, modifier = Modifier.size(24.dp)) {
                Icon(Icons.Filled.Close, "Desfijar", tint = Color(0xFF8B949E), modifier = Modifier.size(16.dp))
            }
        }
    }
}
