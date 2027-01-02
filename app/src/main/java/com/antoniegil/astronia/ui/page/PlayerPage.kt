package com.antoniegil.astronia.ui.page

import android.content.Intent
import android.os.Build
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.antoniegil.astronia.player.PlaybackService
import com.antoniegil.astronia.player.QualityManager
import com.antoniegil.astronia.util.common.PlayerConstants
import com.antoniegil.astronia.ui.component.*
import com.antoniegil.astronia.util.manager.SettingsManager
import com.antoniegil.astronia.viewmodel.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerPage(
    url: String,
    initialChannelUrl: String? = null,
    initialVideoTitle: String? = null,
    initialChannelId: String? = null,
    onBack: () -> Unit = {},
    viewModel: PlayerViewModel = viewModel(key = url)
) {
    PlayerPageContent(
        url = url,
        initialChannelUrl = initialChannelUrl,
        initialVideoTitle = initialVideoTitle,
        initialChannelId = initialChannelId,
        onBack = onBack,
        viewModel = viewModel
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerPageContent(
    url: String,
    initialChannelUrl: String? = null,
    initialVideoTitle: String? = null,
    initialChannelId: String? = null,
    onBack: () -> Unit = {},
    viewModel: PlayerViewModel
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    
    DisposableEffect(Unit) {
        PlaybackService.isPlayerPageActive = true
        activity?.window?.setSustainedPerformanceMode(true)
        val keepScreenOn = SettingsManager.getKeepScreenOn(context)
        if (keepScreenOn) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            PlaybackService.isPlayerPageActive = false
            val serviceIntent = Intent(context, PlaybackService::class.java)
            context.stopService(serviceIntent)
            
            activity?.window?.setSustainedPerformanceMode(false)
            if (keepScreenOn) {
                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
    
    val uiState by viewModel.uiState.collectAsState()
    val progressState by viewModel.progressState.collectAsState()
    val watchTimeTracker = viewModel.getWatchTimeTracker()
    
    var settingsVersion by remember { mutableIntStateOf(0) }
    
    LaunchedEffect(Unit) {
        activity?.let { viewModel.initOrientationHelper(it) }
    }
    
    val isBackgroundPlayEnabled = remember(uiState.backgroundPlay) { uiState.backgroundPlay }
    
    var media3Player by remember { 
        mutableStateOf(viewModel.getOrCreatePlayer(isBackgroundPlayEnabled))
    }
    
    LaunchedEffect(media3Player, settingsVersion) {
        val decoderType = SettingsManager.getDecoderType(context)
        media3Player.setHardwareAcceleration(decoderType == 0)
        
        if (settingsVersion > 0 && uiState.availableQualities.isNotEmpty()) {
            val qualityPref = viewModel.getQualityPreference()
            val autoSelected = QualityManager.selectQualityByPreference(uiState.availableQualities, qualityPref)
            if (autoSelected != null) {
                viewModel.setVideoQuality(autoSelected)
            }
        }
    }
    
    val isFullscreen = uiState.isFullscreen
    val listState = rememberLazyListState()
    var showPlayerSettings by remember { mutableStateOf(false) }
    var showEpgSidebar by remember { mutableStateOf(false) }
    
    val gestureState = rememberGestureControlState(context, activity)
    
    val originalBrightness = remember {
        activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0 } ?: -1f
    }
    
    val configuration = LocalConfiguration.current
    var isInPictureInPictureMode by remember { mutableStateOf(false) }
    
    var pendingAutoPlay by remember { mutableStateOf(false) }
    
    LaunchedEffect(Unit) {
        viewModel.refreshPreferences()
    }
    
    var isPlayerClean by remember { mutableStateOf(false) }

    LaunchedEffect(url) {
        media3Player.apply {
            stop()
            clearVideoSurface()
            exoPlayer?.clearMediaItems()
        }
        isPlayerClean = true
        viewModel.loadChannels(url, initialChannelUrl, initialChannelId, initialVideoTitle)
    }
    
    LaunchedEffect(url, uiState.currentChannelUrl) {
        if (uiState.currentChannelUrl.isNotEmpty()) {
            val currentMediaUrl = media3Player.exoPlayer?.currentMediaItem?.localConfiguration?.uri?.toString()
            val autoPlayEnabled = SettingsManager.getAutoPlay(context)
            
            if (currentMediaUrl != uiState.currentChannelUrl) {
                media3Player.setDataSource(
                    uiState.currentChannelUrl,
                    uiState.currentLicenseType,
                    uiState.currentLicenseKey
                )
                media3Player.updateMediaTitle(uiState.videoTitle)
                if (autoPlayEnabled || uiState.isPlaying) {
                    pendingAutoPlay = true
                    media3Player.start()
                }
            } else if (autoPlayEnabled && !media3Player.isPlaying) {
                media3Player.start()
            }
        }
    }
    
    LaunchedEffect(configuration) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val isPip = activity?.isInPictureInPictureMode == true
            if (isPip != isInPictureInPictureMode) {
                isInPictureInPictureMode = isPip
            }
        }
    }
    
    LaunchedEffect(uiState.shouldScrollToChannel, uiState.channels, uiState.currentChannelUrl) {
        if (uiState.shouldScrollToChannel && uiState.channels.isNotEmpty() && uiState.currentChannelUrl.isNotEmpty()) {
            val currentIndex = uiState.channels.indexOfFirst { it.url == uiState.currentChannelUrl }
            if (currentIndex >= 0) {
                listState.scrollToItem(currentIndex)
            }
            viewModel.clearScrollFlag()
        }
    }

    LaunchedEffect(uiState.videoTitle, uiState.currentChannelUrl, uiState.currentChannelId) {
        viewModel.saveHistory()
    }

    LaunchedEffect(uiState.isPlaying) {
        if (uiState.isPlaying) {
            viewModel.startWatchTimeTracking()
        } else {
            viewModel.stopWatchTimeTracking()
        }
    }

    LaunchedEffect(uiState.showControls, uiState.autoHideControls, uiState.isPlaying, uiState.isBuffering) {
        if (uiState.autoHideControls && uiState.showControls && uiState.isPlaying && !uiState.isBuffering) {
            delay(PlayerConstants.AUTO_HIDE_CONTROLS_DELAY_MS)
            viewModel.hideControls()
        }
    }

    LaunchedEffect(uiState.autoHideControls) {
        viewModel.showControls()
    }

    LaunchedEffect(uiState.isBuffering) {
        if (uiState.isBuffering) {
            viewModel.showControls()
        }
    }

    var wasPlayingBeforePause by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, uiState.enablePip) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val isPip = activity?.isInPictureInPictureMode == true
                        isInPictureInPictureMode = isPip
                    }
                    viewModel.onAppBackground()
                }

                Lifecycle.Event.ON_RESUME -> {
                    val oldSettingsVersion = settingsVersion
                    viewModel.refreshPreferences()
                    settingsVersion = oldSettingsVersion + 1
                    
                    isInPictureInPictureMode = activity?.isInPictureInPictureMode == true
                    
                    viewModel.onAppForeground()
                    
                    val currentPos = media3Player.currentPosition
                    val buffered = media3Player.bufferedPosition
                    val dur = media3Player.duration
                    val isPlaying = media3Player.isPlaying
                    
                    viewModel.updatePlaybackState(isPlaying, currentPos, buffered, dur)
                }

                Lifecycle.Event.ON_STOP -> {
                    val backgroundPlay = SettingsManager.getBackgroundPlay(context)
                    val wasPipActive = isInPictureInPictureMode
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val isPip = activity?.isInPictureInPictureMode == true
                        isInPictureInPictureMode = isPip
                        
                        if ((isPip || wasPipActive) && !backgroundPlay) {
                            media3Player.pause()
                            wasPlayingBeforePause = false
                            return@LifecycleEventObserver
                        }
                    }
                    if (!backgroundPlay && !isInPictureInPictureMode) {
                        wasPlayingBeforePause = media3Player.isPlaying
                        media3Player.pause()
                    } else if (backgroundPlay && PlaybackService.isPlayerPageActive) {
                        media3Player.exoPlayer?.let { player ->
                            PlaybackService.currentPlayer = player
                            PlaybackService.currentTitle = uiState.videoTitle
                            val currentChannel = uiState.channels.find { it.url == uiState.currentChannelUrl }
                            PlaybackService.currentChannel = currentChannel
                            val serviceIntent = Intent(context, PlaybackService::class.java)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                context.startForegroundService(serviceIntent)
                            } else {
                                context.startService(serviceIntent)
                            }
                        }
                    }
                }

                Lifecycle.Event.ON_START -> {
                    val backgroundPlay = SettingsManager.getBackgroundPlay(context)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val isPip = activity?.isInPictureInPictureMode == true
                        if (!isPip && isInPictureInPictureMode) {
                            wasPlayingBeforePause = false
                        }
                    }
                    if (!backgroundPlay && !isInPictureInPictureMode && wasPlayingBeforePause) {
                        pendingAutoPlay = true
                        wasPlayingBeforePause = false
                    } else if (backgroundPlay) {
                        val serviceIntent = Intent(context, PlaybackService::class.java)
                        context.stopService(serviceIntent)
                    }
                }

                else -> {}
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.saveHistory(force = true)
            media3Player.pause()
            media3Player.attachSurface(null)
            viewModel.releaseOrientationHelper()
            activity?.window?.attributes = activity.window.attributes.apply {
                screenBrightness = originalBrightness
            }
        }
    }

    LaunchedEffect(isFullscreen) {
        activity?.window?.let { window ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (isFullscreen) {
                    window.insetsController?.hide(android.view.WindowInsets.Type.systemBars())
                    window.insetsController?.systemBarsBehavior = 
                        android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else {
                    window.insetsController?.show(android.view.WindowInsets.Type.systemBars())
                }
            }
        }
    }

    BackHandler(enabled = true) {
        if (isFullscreen) {
            val delay = viewModel.backToPortrait()
            if (delay > 0) {
                scope.launch {
                    delay(delay.toLong())
                }
            }
        } else {
            PlaybackService.isPlayerPageActive = false
            viewModel.saveHistory(force = true)
            media3Player.pause()
            onBack()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize()
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (isFullscreen) PaddingValues(0.dp) else paddingValues)
            ) {
                GestureControlEffects(
                    gestureState = gestureState,
                    onGestureStateChange = { gestureState.value = it }
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isFullscreen) {
                                Modifier.fillMaxHeight()
                            } else {
                                Modifier.aspectRatio(16f / 9f)
                            }
                        )
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .gestureControlModifier(
                                    context = context,
                                    activity = activity,
                                    gestureState = gestureState,
                                    onGestureStateChange = { gestureState.value = it }
                                )
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                                ) {
                                    viewModel.toggleControls()
                                }
                        ) {
                            if (uiState.currentChannelUrl.isNotEmpty() && isPlayerClean) {
                                PlayerSurface(
                                    player = media3Player,
                                    aspectRatio = uiState.aspectRatio,
                                    mirrorFlip = uiState.mirrorFlip,
                                    onSurfaceReady = {
                                        if (pendingAutoPlay && !media3Player.isPlaying) {
                                            pendingAutoPlay = false
                                            media3Player.start()
                                        } else if (pendingAutoPlay) {
                                            pendingAutoPlay = false
                                        }
                                    },
                                    currentChannelUrl = uiState.currentChannelUrl
                                )
                            }
                            
                            val onPlayPauseClick = remember(uiState.isPlaying) {
                                {
                                    if (uiState.isPlaying) {
                                        media3Player.pause()
                                    } else {
                                        media3Player.start()
                                    }
                                }
                            }
                            
                            val onBackClick = remember(isFullscreen) {
                                {
                                    if (isFullscreen) {
                                        val delay = viewModel.backToPortrait()
                                        if (delay > 0) {
                                            scope.launch {
                                                delay(delay.toLong())
                                            }
                                        }
                                    } else {
                                        PlaybackService.isPlayerPageActive = false
                                        viewModel.saveHistory(force = true)
                                        onBack()
                                    }
                                }
                            }
                            
                            val onFullscreenClick = remember {
                                { viewModel.toggleFullscreen() }
                            }
                            
                            val onSettingsClick = remember {
                                { showPlayerSettings = true }
                            }
                            
                            val onEpgClick = remember {
                                { showEpgSidebar = !showEpgSidebar }
                            }
                            
                            androidx.compose.animation.AnimatedVisibility(
                                visible = uiState.showControls && !isInPictureInPictureMode,
                                enter = fadeIn(tween(100)),
                                exit = fadeOut(tween(100))
                            ) {
                                PlayerControlsOverlay(
                                    modifier = Modifier.fillMaxSize(),
                                    isPlaying = uiState.isPlaying,
                                    isFullscreen = isFullscreen,
                                    enablePip = uiState.enablePip,
                                    isBuffering = uiState.isBuffering,
                                    activity = activity,
                                    media3Player = media3Player,
                                    watchTimeTracker = watchTimeTracker,
                                    currentCycleDuration = progressState.currentCycleDuration,
                                    onCycleDurationChange = { viewModel.updateCycleDuration(it) },
                                    onPlayPauseClick = onPlayPauseClick,
                                    onBackClick = onBackClick,
                                    onFullscreenClick = onFullscreenClick,
                                    onSettingsClick = onSettingsClick,
                                    isLocked = uiState.isLocked,
                                    onLockChange = { viewModel.setLocked(it) },
                                    onEpgClick = onEpgClick,
                                    hasEpgData = uiState.channels.find { it.url == uiState.currentChannelUrl }?.epgPrograms?.isNotEmpty() == true,
                                    epgPrograms = uiState.channels.find { it.url == uiState.currentChannelUrl }?.epgPrograms ?: emptyList()
                                )
                            }

                            VolumeIndicator(
                                show = gestureState.value.showVolumeIndicator,
                                value = gestureState.value.volumeIndicatorValue,
                                modifier = Modifier.align(Alignment.Center)
                            )

                            BrightnessIndicator(
                                show = gestureState.value.showBrightnessIndicator,
                                value = gestureState.value.brightnessIndicatorValue,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        
                        if (isFullscreen) {
                            val currentChannel = uiState.channels.find { it.url == uiState.currentChannelUrl }
                            EpgSidebar(
                                visible = showEpgSidebar,
                                programs = currentChannel?.epgPrograms ?: emptyList(),
                                onDismiss = { showEpgSidebar = false }
                            )
                        }
                    }
                }

                if (!isFullscreen && !isInPictureInPictureMode) {
                    if (uiState.videoTitle.isNotEmpty()) {
                        Text(
                            text = uiState.videoTitle,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(16.dp)
                        )
                    }

                    ChannelListSection(
                        channels = uiState.channels,
                        currentChannelUrl = uiState.currentChannelUrl,
                        actualPlayingUrl = uiState.actualPlayingUrl,
                        isLoadingChannels = uiState.isLoadingChannels,
                        listState = listState,
                        media3Player = media3Player,
                        onChannelClick = { channel ->
                            viewModel.switchChannel(channel)
                        },
                        modifier = Modifier.fillMaxHeight()
                    )
                }
            }
        }

        if (showPlayerSettings && !isInPictureInPictureMode) {
            PlayerSettingsBottomSheet(
                enablePip = uiState.enablePip,
                backgroundPlay = uiState.backgroundPlay,
                aspectRatio = uiState.aspectRatio,
                mirrorFlip = uiState.mirrorFlip,
                onEnablePipChange = { viewModel.updateEnablePip(it) },
                onBackgroundPlayChange = { viewModel.updateBackgroundPlay(it) },
                onAspectRatioChange = { viewModel.updateAspectRatio(it) },
                onMirrorFlipChange = { viewModel.updateMirrorFlip(it) },
                onDismiss = { showPlayerSettings = false },
                availableQualities = uiState.availableQualities,
                currentQuality = uiState.currentQuality,
                onQualityChange = { viewModel.setVideoQuality(it) }
            )
        }
    }
}
