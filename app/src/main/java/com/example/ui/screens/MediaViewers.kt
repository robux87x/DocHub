package com.example.ui.screens

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.local.DocEntity
import com.example.ui.components.ErrorViewerState
import com.example.ui.components.FormatUtils
import com.example.ui.components.LoadingViewerState
import com.example.ui.theme.JetBrainsMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

// ==================== IMAGE VIEWER ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageViewerScreen(
    doc: DocEntity,
    onPrintPreview: (DocEntity) -> Unit,
    onShare: (DocEntity) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var rotationDeg by remember { mutableFloatStateOf(0f) }
    var darkBackdrop by remember { mutableStateOf(true) }
    var showInfo by remember { mutableStateOf(false) }

    val model: Any = remember(doc.uriString, doc.isInternal) {
        if (doc.isInternal) File(doc.uriString) else Uri.parse(doc.uriString)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = if (darkBackdrop) Color(0xFF0E1014) else MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (darkBackdrop) Color(0xCC12141A) else MaterialTheme.colorScheme.surface,
                    titleContentColor = if (darkBackdrop) Color.White else MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = if (darkBackdrop) Color.White else MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = if (darkBackdrop) Color.White else MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("img_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                title = {
                    Text(
                        text = doc.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    IconButton(onClick = { rotationDeg = (rotationDeg + 90f) % 360f }) {
                        Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Xoay 90°")
                    }
                    IconButton(onClick = { darkBackdrop = !darkBackdrop }) {
                        Icon(Icons.Rounded.Contrast, contentDescription = "Đổi nền")
                    }
                    IconButton(onClick = { showInfo = true }) {
                        Icon(Icons.Outlined.Info, contentDescription = "Thông tin ảnh")
                    }
                    IconButton(
                        onClick = { onPrintPreview(doc) },
                        modifier = Modifier.testTag("img_print_preview_button")
                    ) {
                        Icon(Icons.Outlined.Print, contentDescription = "Xem trước khi in")
                    }
                    IconButton(onClick = { onShare(doc) }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Chia sẻ")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f; offsetX = 0f; offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val next = (scale * zoom).coerceIn(1f, 6f)
                        scale = next
                        if (next > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            offsetX = 0f; offsetY = 0f
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = model,
                contentDescription = doc.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                        rotationZ = rotationDeg
                    }
            )
        }
    }

    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text("Thông tin hình ảnh") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoRow("Tên tệp", doc.name)
                    InfoRow("Định dạng", doc.extension.uppercase())
                    InfoRow("Dung lượng", FormatUtils.formatFileSize(doc.sizeBytes))
                    InfoRow("MIME", doc.mimeType)
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfo = false }) { Text("Đóng") }
            }
        )
    }
}

// ==================== AUDIO PLAYER ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioViewerScreen(
    doc: DocEntity,
    getSeekableFile: suspend (DocEntity) -> File,
    onShare: (DocEntity) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var isLoading by remember(doc.id) { mutableStateOf(true) }
    var errorMsg by remember(doc.id) { mutableStateOf<String?>(null) }
    var mediaPlayer by remember(doc.id) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(doc.id) { mutableStateOf(false) }
    var positionMs by remember(doc.id) { mutableIntStateOf(0) }
    var durationMs by remember(doc.id) { mutableIntStateOf(0) }
    var isLooping by remember(doc.id) { mutableStateOf(false) }
    var speed by remember(doc.id) { mutableFloatStateOf(1f) }
    var trackTitle by remember(doc.id) { mutableStateOf(doc.name.substringBeforeLast('.')) }
    var trackArtist by remember(doc.id) { mutableStateOf("Tệp âm thanh cục bộ") }
    var albumArt by remember(doc.id) { mutableStateOf<android.graphics.Bitmap?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(doc.id) {
        isLoading = true
        errorMsg = null
        runCatching {
            val file = getSeekableFile(doc)
            withContext(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                var title: String? = null
                var artist: String? = null
                var art: android.graphics.Bitmap? = null
                runCatching {
                    retriever.setDataSource(file.absolutePath)
                    title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    val embedded = retriever.embeddedPicture
                    if (embedded != null) art = BitmapFactory.decodeByteArray(embedded, 0, embedded.size)
                }
                runCatching { retriever.release() }

                val mp = MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    prepare()
                }
                Triple(mp, Triple(title, artist, art), mp.duration)
            }
        }.onSuccess { (mp, meta, dur) ->
            mediaPlayer = mp
            durationMs = dur.coerceAtLeast(0)
            if (!meta.first.isNullOrBlank()) trackTitle = meta.first!!
            if (!meta.second.isNullOrBlank()) trackArtist = meta.second!!
            albumArt = meta.third
            mp.setOnCompletionListener {
                if (!mp.isLooping) {
                    isPlaying = false
                    positionMs = 0
                }
            }
            isLoading = false
        }.onFailure { err ->
            errorMsg = err.message ?: "Không thể phát tệp âm thanh này."
            isLoading = false
        }
    }

    // Update seek position while playing
    LaunchedEffect(isPlaying, mediaPlayer) {
        while (isPlaying) {
            mediaPlayer?.let { mp ->
                runCatching { positionMs = mp.currentPosition }
            }
            delay(250L)
        }
    }

    DisposableEffect(lifecycleOwner, mediaPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                mediaPlayer?.let { mp ->
                    if (mp.isPlaying) {
                        mp.pause()
                        isPlaying = false
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(doc.id) {
        onDispose {
            runCatching {
                mediaPlayer?.stop()
                mediaPlayer?.release()
            }
        }
    }

    val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("aud_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                title = { Text("Trình phát âm thanh", style = MaterialTheme.typography.titleMedium) },
                actions = {
                    IconButton(onClick = { onShare(doc) }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Chia sẻ")
                    }
                }
            )
        }
    ) { innerPadding ->
        when {
            isLoading -> LoadingViewerState("Đang nạp âm thanh...")
            errorMsg != null -> ErrorViewerState(errorMsg!!, onBack)
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .navigationBarsPadding()
                        .padding(horizontal = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Album Art / Stylized Vinyl Card
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shadowElevation = 6.dp,
                        modifier = Modifier.size(220.dp)
                    ) {
                        val art = albumArt
                        if (art != null) {
                            Image(
                                bitmap = art.asImageBitmap(),
                                contentDescription = "Ảnh bìa âm thanh",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(86.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                    AudioEqualizerBars(isPlaying = isPlaying)
                    Spacer(Modifier.height(18.dp))

                    Text(
                        text = trackTitle,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "$trackArtist • ${doc.extension.uppercase()} • ${FormatUtils.formatFileSize(doc.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(28.dp))

                    Slider(
                        value = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                        onValueChange = { fraction ->
                            val target = (fraction * durationMs).toInt()
                            positionMs = target
                            mediaPlayer?.seekTo(target)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = FormatUtils.formatDurationMs(positionMs),
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = FormatUtils.formatDurationMs(durationMs),
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(20.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        IconButton(onClick = {
                            val nextLoop = !isLooping
                            isLooping = nextLoop
                            mediaPlayer?.isLooping = nextLoop
                        }) {
                            Icon(
                                if (isLooping) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                contentDescription = "Lặp lại",
                                tint = if (isLooping) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            mediaPlayer?.let { mp ->
                                val target = (mp.currentPosition - 10_000).coerceAtLeast(0)
                                mp.seekTo(target); positionMs = target
                            }
                        }) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "Lùi 10 giây", modifier = Modifier.size(30.dp))
                        }
                        FilledIconButton(
                            onClick = {
                                mediaPlayer?.let { mp ->
                                    if (mp.isPlaying) {
                                        mp.pause(); isPlaying = false
                                    } else {
                                        mp.start(); isPlaying = true
                                    }
                                }
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .size(68.dp)
                                .testTag("aud_play_pause")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        IconButton(onClick = {
                            mediaPlayer?.let { mp ->
                                val target = (mp.currentPosition + 10_000).coerceAtMost(durationMs)
                                mp.seekTo(target); positionMs = target
                            }
                        }) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "Tua tới 10 giây", modifier = Modifier.size(30.dp))
                        }
                        TextButton(onClick = {
                            val nextIdx = (speeds.indexOf(speed) + 1) % speeds.size
                            val nextSpeed = speeds[nextIdx]
                            speed = nextSpeed
                            mediaPlayer?.let { mp ->
                                runCatching {
                                    mp.playbackParams = PlaybackParams().setSpeed(nextSpeed)
                                    if (!isPlaying) mp.pause()
                                }
                            }
                        }) {
                            Text(
                                text = "${speed}x",
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioEqualizerBars(isPlaying: Boolean) {
    val transition = rememberInfiniteTransition(label = "eq")
    val barCount = 12
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(28.dp)
    ) {
        for (i in 0 until barCount) {
            val anim by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = if (isPlaying) (0.55f + (i % 3) * 0.22f) else 0.25f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 360 + (i % 5) * 90),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar_$i"
            )
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height((26f * anim).dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isPlaying) 0.9f else 0.35f))
            )
        }
    }
}

// ==================== VIDEO PLAYER ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoViewerScreen(
    doc: DocEntity,
    getSeekableFile: suspend (DocEntity) -> File,
    onShare: (DocEntity) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var videoFile by remember(doc.id) { mutableStateOf<File?>(null) }
    var errorMsg by remember(doc.id) { mutableStateOf<String?>(null) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var playerRef by remember { mutableStateOf<MediaPlayer?>(null) }

    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(0) }
    var isMuted by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }

    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(doc.id) {
        runCatching { getSeekableFile(doc) }
            .onSuccess { videoFile = it }
            .onFailure { errorMsg = it.message ?: "Không thể nạp tệp video." }
    }

    LaunchedEffect(isPlaying, videoViewRef) {
        while (isPlaying) {
            videoViewRef?.let { vv ->
                runCatching {
                    positionMs = vv.currentPosition
                    if (durationMs <= 0) durationMs = vv.duration.coerceAtLeast(0)
                }
            }
            delay(250L)
        }
    }

    LaunchedEffect(showControls, isPlaying) {
        if (showControls && isPlaying) {
            delay(3500L)
            showControls = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                videoViewRef?.let { if (it.isPlaying) { it.pause(); isPlaying = false } }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { showControls = !showControls }
    ) {
        when {
            errorMsg != null -> {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    ErrorViewerState(errorMsg!!, onBack)
                }
            }
            videoFile == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LoadingViewerState("Đang chuẩn bị video...")
                }
            }
            else -> {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoPath(videoFile!!.absolutePath)
                            setOnPreparedListener { mp ->
                                playerRef = mp
                                durationMs = mp.duration.coerceAtLeast(0)
                                val vol = if (isMuted) 0f else 1f
                                mp.setVolume(vol, vol)
                                start()
                                isPlaying = true
                            }
                            setOnCompletionListener {
                                isPlaying = false
                                positionMs = 0
                                showControls = true
                            }
                            setOnErrorListener { _, _, _ ->
                                errorMsg = "Thiết bị không hỗ trợ định dạng codec của video này."
                                true
                            }
                            videoViewRef = this
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center)
                )
            }
        }

        // Auto-hiding top overlay
        AnimatedVisibility(
            visible = showControls,
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.6f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("vid_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                title = {
                    Text(
                        text = doc.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    IconButton(onClick = { onShare(doc) }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Chia sẻ")
                    }
                }
            )
        }

        // Auto-hiding bottom playback controls
        AnimatedVisibility(
            visible = showControls && videoFile != null && errorMsg == null,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Slider(
                    value = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                    onValueChange = { f ->
                        val target = (f * durationMs).toInt()
                        positionMs = target
                        videoViewRef?.seekTo(target)
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${FormatUtils.formatDurationMs(positionMs)} / ${FormatUtils.formatDurationMs(durationMs)}",
                        color = Color.White,
                        fontFamily = JetBrainsMono,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            videoViewRef?.let {
                                val t = (it.currentPosition - 10_000).coerceAtLeast(0)
                                it.seekTo(t); positionMs = t
                            }
                        }) {
                            Icon(Icons.Rounded.Replay10, contentDescription = "Lùi 10 giây", tint = Color.White)
                        }
                        IconButton(onClick = {
                            videoViewRef?.let { vv ->
                                if (vv.isPlaying) { vv.pause(); isPlaying = false }
                                else { vv.start(); isPlaying = true }
                            }
                        }) {
                            Icon(
                                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        IconButton(onClick = {
                            videoViewRef?.let {
                                val t = (it.currentPosition + 10_000).coerceAtMost(durationMs)
                                it.seekTo(t); positionMs = t
                            }
                        }) {
                            Icon(Icons.Rounded.Forward10, contentDescription = "Tua tới 10 giây", tint = Color.White)
                        }
                        IconButton(onClick = {
                            isMuted = !isMuted
                            val v = if (isMuted) 0f else 1f
                            playerRef?.setVolume(v, v)
                        }) {
                            Icon(
                                if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isMuted) "Bật tiếng" else "Tắt tiếng",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End
        )
    }
}
