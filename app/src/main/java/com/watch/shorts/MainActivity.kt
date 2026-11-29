package com.watch.shorts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            MaterialTheme {
                ShortsFeedScreen()
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShortsFeedScreen() {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val authManager = remember { AuthManager(context) }
    val repository = remember { ShortsRepository(context, authManager) }
    val shorts = remember { mutableStateListOf<ShortItem>() }

    var isSignedIn by remember { mutableStateOf(authManager.isSignedIn()) }
    var accountLabel by remember { mutableStateOf(authManager.getAccountLabel()) }
    var showAuthSheet by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(true) }
    var isPaused by remember { mutableStateOf(false) }
    var zoomCrop by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf("Обновление ленты...") }
    var streamDiagText by remember { mutableStateOf("") }
    var streamFailed by remember { mutableStateOf(false) }
    var currentStream by remember { mutableStateOf<ResolvedStream?>(null) }
    var reloadTrigger by remember { mutableIntStateOf(0) }
    var videoRetryTrigger by remember { mutableIntStateOf(0) }
    var isPaginating by remember { mutableStateOf(false) }
    var embedVideoId by remember { mutableStateOf<String?>(null) }
    var embedPlaying by remember { mutableStateOf(false) }
    val embedController = remember { EmbedController() }

    val screenWidthDp = config.screenWidthDp
    val horizontalSafePadding = (screenWidthDp * 0.17f).dp
    val bottomSafePadding = (screenWidthDp * 0.10f).dp
    val topSafePadding = (screenWidthDp * 0.06f).dp

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val cid = intent?.getStringExtra("client_id") ?: return
                val csec = intent.getStringExtra("client_secret") ?: ""
                authManager.saveClientConfig(cid, csec)
            }
        }
        val filter = IntentFilter(AuthManager.ACTION_SET_AUTH)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    val httpDataSourceFactory = remember {
        DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(25_000)
            .setReadTimeoutMs(30_000)
            .setUserAgent(OkHttpDownloader.WEB_USER_AGENT)
    }

    val exoPlayer = remember {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = true
            }
    }

    val pagerState = rememberPagerState(pageCount = { shorts.size })

    DisposableEffect(lifecycleOwner) {
        var leftApp = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    leftApp = true
                    exoPlayer.pause()
                    embedController.pause()
                    isPaused = true
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (leftApp) {
                        leftApp = false
                        if (!showAuthSheet) {
                            exoPlayer.stop()
                            currentStream = null
                            embedVideoId = null
                            shorts.clear()
                            isLoading = true
                            statusText = "Обновление ленты..."
                            reloadTrigger++
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val idx = pagerState.currentPage
                currentStream = null
                if (idx in shorts.indices) {
                    repository.invalidateStream(shorts[idx].url)
                    repository.noteDirectFailure()
                    // прямой поток не заиграл — включаем официальный встроенный плеер
                    embedPlaying = false
                    streamFailed = false
                    streamDiagText = ""
                    embedVideoId = shorts[idx].id
                } else {
                    streamFailed = true
                    streamDiagText = "Ошибка видео (${error.errorCodeName})\nСвайпни вниз"
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(reloadTrigger) {
        isLoading = true
        statusText = "Обновление ленты..."
        val initial = runCatching { repository.loadShorts(loadMore = false) }.getOrDefault(emptyList())
        shorts.clear()
        shorts.addAll(initial)
        if (shorts.isNotEmpty()) {
            pagerState.scrollToPage(0)
        }
        isLoading = false
        if (shorts.isEmpty()) {
            val err = repository.lastError.ifEmpty { "проверьте интернет" }
            statusText = "Нет видео ($err)"
        }
    }

    LaunchedEffect(pagerState.currentPage, reloadTrigger, videoRetryTrigger) {
        val index = pagerState.currentPage
        if (index !in shorts.indices) return@LaunchedEffect

        repository.markAsWatched(shorts[index].id)

        isPaused = false
        streamFailed = false
        currentStream = null
        embedVideoId = null
        embedPlaying = false
        streamDiagText = "Получение потока..."
        exoPlayer.stop()

        val resolved = if (repository.shouldTryDirect()) {
            repository.resolveDirectStream(shorts[index].url)
        } else {
            null
        }
        if (resolved != null && pagerState.currentPage == index) {
            streamDiagText = ""
            httpDataSourceFactory.setUserAgent(resolved.userAgent)
            httpDataSourceFactory.setDefaultRequestProperties(emptyMap())

            currentStream = resolved
            val mediaItemBuilder = MediaItem.Builder().setUri(resolved.url)
            if (resolved.isHls) {
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            exoPlayer.setMediaItem(mediaItemBuilder.build())
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } else if (pagerState.currentPage == index) {
            // прямой поток недоступен — официальный встроенный плеер YouTube
            streamDiagText = ""
            embedPlaying = false
            embedVideoId = shorts[index].id
        }

        if (index + 1 < shorts.size && repository.shouldPrefetchDirect()) {
            launch { repository.resolveDirectStream(shorts[index + 1].url) }
        }

        if (index >= shorts.size - 3 && !isPaginating) {
            isPaginating = true
            launch {
                val more = runCatching { repository.loadShorts(loadMore = true) }.getOrDefault(emptyList())
                shorts.addAll(more)
                isPaginating = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading && shorts.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = horizontalSafePadding)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(30.dp),
                    indicatorColor = Color.White,
                    strokeWidth = 2.5.dp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = statusText,
                    color = Color.LightGray,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else if (shorts.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = horizontalSafePadding)
            ) {
                Text(
                    text = statusText,
                    color = Color.LightGray,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { reloadTrigger++ },
                    colors = ButtonDefaults.secondaryButtonColors(),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(text = "Повторить", fontSize = 10.sp)
                }
            }
        } else {
            VerticalPager(
                state = pagerState,
                userScrollEnabled = !showAuthSheet,
                beyondBoundsPageCount = 0,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val isCurrent = page == pagerState.currentPage

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    if (streamFailed) {
                                        videoRetryTrigger++
                                    } else if (embedVideoId != null) {
                                        if (isPaused) {
                                            embedController.play()
                                            isPaused = false
                                        } else {
                                            embedController.pause()
                                            isPaused = true
                                        }
                                    } else if (exoPlayer.isPlaying) {
                                        exoPlayer.pause()
                                        isPaused = true
                                    } else {
                                        exoPlayer.play()
                                        isPaused = false
                                    }
                                },
                                onDoubleTap = {
                                    zoomCrop = !zoomCrop
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isCurrent && currentStream != null) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    useController = false
                                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    player = exoPlayer
                                }
                            },
                            update = { view ->
                                if (view.player !== exoPlayer) view.player = exoPlayer
                                view.resizeMode = if (zoomCrop) {
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                } else {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (isCurrent && embedVideoId == shorts[page].id) {
                        val embedId = shorts[page].id
                        Box(modifier = Modifier.fillMaxSize()) {
                            EmbedPlayer(
                                videoId = embedId,
                                controller = embedController,
                                onPlaying = { embedPlaying = true },
                                onError = { code ->
                                    scope.launch {
                                        if (embedVideoId == embedId) {
                                            val idx = pagerState.currentPage
                                            embedVideoId = null
                                            streamFailed = true
                                            streamDiagText = "Видео недоступно ($code)\nСвайпни вниз"
                                            if (idx + 1 < shorts.size) {
                                                delay(900)
                                                if (pagerState.currentPage == idx) {
                                                    pagerState.animateScrollToPage(idx + 1)
                                                }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                            if (!embedPlaying) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(26.dp),
                                    indicatorColor = Color.White.copy(alpha = 0.75f),
                                    strokeWidth = 2.dp
                                )
                            }
                            // прозрачный слой: WebView не перехватывает свайпы и тапы
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent()
                                            }
                                        }
                                    }
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = horizontalSafePadding)
                        ) {
                            if (!streamFailed) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(26.dp),
                                    indicatorColor = Color.White.copy(alpha = 0.75f),
                                    strokeWidth = 2.dp
                                )
                            }
                            if (isCurrent && streamDiagText.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = streamDiagText,
                                    color = Color.LightGray,
                                    fontSize = 10.sp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 4
                                )
                                if (streamFailed) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Button(
                                            onClick = { videoRetryTrigger++ },
                                            colors = ButtonDefaults.secondaryButtonColors(),
                                            modifier = Modifier.height(28.dp)
                                        ) {
                                            Text(text = "Повтор", fontSize = 10.sp)
                                        }
                                        if (!isSignedIn) {
                                            Button(
                                                onClick = {
                                                    exoPlayer.pause()
                                                    isPaused = true
                                                    embedController.pause(); showAuthSheet = true
                                                },
                                                colors = ButtonDefaults.primaryButtonColors(
                                                    backgroundColor = Color(0xFFDA2222)
                                                ),
                                                modifier = Modifier.height(28.dp)
                                            ) {
                                                Text(text = "Войти", fontSize = 10.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                )
                            )
                            .padding(
                                start = horizontalSafePadding,
                                end = horizontalSafePadding,
                                top = 14.dp,
                                bottom = bottomSafePadding
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = shorts[page].title,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (isCurrent && isPaused && !streamFailed && !showAuthSheet) {
                        Text(
                            text = "❚❚",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 24.sp
                        )
                    }
                }
            }
        }

        if (!showAuthSheet) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topSafePadding)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    .clickable {
                        exoPlayer.pause()
                        isPaused = true
                        embedController.pause(); showAuthSheet = true
                    }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isSignedIn) accountLabel else "Войти",
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (showAuthSheet) {
            PhoneSignInOverlay(
                authManager = authManager,
                isSignedIn = isSignedIn,
                accountLabel = accountLabel,
                horizontalSafePadding = horizontalSafePadding,
                onSignedIn = { newLabel ->
                    isSignedIn = true
                    accountLabel = newLabel
                    showAuthSheet = false
                    repository.clearStreamCache()
                    shorts.clear()
                    isLoading = true
                    reloadTrigger++
                },
                onSignedOut = {
                    authManager.signOut()
                    isSignedIn = false
                    accountLabel = "Аккаунт"
                    showAuthSheet = false
                    repository.clearStreamCache()
                    shorts.clear()
                    isLoading = true
                    reloadTrigger++
                },
                onDismiss = {
                    showAuthSheet = false
                }
            )
        }
    }
}

@Composable
private fun PhoneSignInOverlay(
    authManager: AuthManager,
    isSignedIn: Boolean,
    accountLabel: String,
    horizontalSafePadding: androidx.compose.ui.unit.Dp,
    onSignedIn: (String) -> Unit,
    onSignedOut: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var stepState by remember { mutableStateOf<String>("init") }
    var codeInfo by remember { mutableStateOf<DeviceCodeInfo?>(null) }
    var errorMsg by remember { mutableStateOf("") }
    var phoneOpened by remember { mutableStateOf(false) }
    var pollJob by remember { mutableStateOf<Job?>(null) }

    fun beginAuthFlow() {
        pollJob?.cancel()
        stepState = "loading"
        errorMsg = ""
        pollJob = scope.launch {
            when (val res = authManager.startDeviceAuth()) {
                is DeviceAuthStartResult.CodeReady -> {
                    codeInfo = res.info
                    stepState = "code"
                    phoneOpened = authManager.openUrlOnPhone(res.info.verificationUrl)
                    val tokenRes = authManager.pollForToken(res.info)
                    tokenRes.onSuccess { label ->
                        onSignedIn(label)
                    }.onFailure { err ->
                        stepState = "error"
                        errorMsg = err.message ?: "Ошибка входа"
                    }
                }
                is DeviceAuthStartResult.MissingClientConfig -> {
                    stepState = "missing_config"
                }
                is DeviceAuthStartResult.Error -> {
                    stepState = "error"
                    errorMsg = res.message
                }
            }
        }
    }

    LaunchedEffect(isSignedIn) {
        if (!isSignedIn) {
            beginAuthFlow()
        } else {
            stepState = "signed_in"
        }
    }

    DisposableEffect(Unit) {
        onDispose { pollJob?.cancel() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF50B0C0E))
            .padding(horizontal = horizontalSafePadding),
        contentAlignment = Alignment.Center
    ) {
        when (stepState) {
            "signed_in" -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = accountLabel,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Вход выполнен через телефон",
                        color = Color.Gray,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onSignedOut,
                        colors = ButtonDefaults.primaryButtonColors(backgroundColor = Color(0xFFDA2222)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                    ) {
                        Text(text = "Выйти из аккаунта", fontSize = 10.sp)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.secondaryButtonColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(30.dp)
                    ) {
                        Text(text = "Закрыть", fontSize = 10.sp)
                    }
                }
            }

            "loading", "init" -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        indicatorColor = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Запрос кода входа...",
                        color = Color.LightGray,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            "code" -> {
                val info = codeInfo
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (phoneOpened) "Введи код на телефоне:" else "Открой на телефоне:",
                        color = Color.LightGray,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center
                    )
                    if (!phoneOpened) {
                        Text(
                            text = "google.com/device",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1C1E24))
                            .border(1.dp, Color(0xFFDA2222), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = info?.userCode ?: "",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            info?.verificationUrl?.let { url ->
                                phoneOpened = authManager.openUrlOnPhone(url)
                            }
                        },
                        colors = ButtonDefaults.secondaryButtonColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                    ) {
                        Text(text = "Открыть на телефоне", fontSize = 10.sp)
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "Отмена",
                        color = Color.Gray,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clickable { onDismiss() }
                            .padding(vertical = 2.dp, horizontal = 8.dp)
                    )
                }
            }

            "missing_config" -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Вход не нужен",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Вход не настроен. Шортсы работают и без входа - просто закрой это окно",
                        color = Color.LightGray,
                        fontSize = 9.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 3
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { authManager.openUrlOnPhone(AuthManager.CLOUD_CONSOLE_URL) },
                        colors = ButtonDefaults.secondaryButtonColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(28.dp)
                    ) {
                        Text(text = "Открыть на телефоне", fontSize = 9.sp)
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "Закрыть",
                        color = Color.Gray,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clickable { onDismiss() }
                            .padding(vertical = 2.dp, horizontal = 8.dp)
                    )
                }
            }

            else -> {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = errorMsg,
                        color = Color.LightGray,
                        fontSize = 10.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 3
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { beginAuthFlow() },
                        colors = ButtonDefaults.secondaryButtonColors(),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text(text = "Повторить", fontSize = 10.sp)
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "Закрыть",
                        color = Color.Gray,
                        fontSize = 10.sp,
                        modifier = Modifier
                            .clickable { onDismiss() }
                            .padding(vertical = 2.dp, horizontal = 8.dp)
                    )
                }
            }
        }
    }
}
