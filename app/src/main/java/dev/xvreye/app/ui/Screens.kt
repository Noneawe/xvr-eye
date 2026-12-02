@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.xvreye.app.ui

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.xvreye.app.Device
import dev.xvreye.app.connect
import dev.xvreye.app.Net
import dev.xvreye.app.Prefs
import dev.xvreye.app.R
import dev.xvreye.app.t
import dev.xvreye.app.net.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Channel counts learned at login, so later screens need no extra connection. */
object ChannelCounts { val byDevice = mutableMapOf<String, Int>() }

/** Which channels keep a sub-stream recording (empty = the account could not read it, so assume yes). */
object SubInfo { val byDevice = mutableMapOf<String, BooleanArray>() }

private val TimeFmt get() = DateTimeFormatter.ofPattern("HH:mm:ss")
private val DayFmt get() = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", java.util.Locale.getDefault())

// ---------------------------------------------------------------- device home
@Composable
fun DeviceHomeScreen(d: Device, onBack: () -> Unit, onLive: (Int) -> Unit, onPlayback: (Int) -> Unit, onCount: (Int) -> Unit = {}, onOwnPasswordChanged: (String) -> Unit = {}) {
    var count by remember { mutableStateOf(ChannelCounts.byDevice[d.id]) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(d, attempt) {
        error = null
        withContext(Dispatchers.IO) {
            try { d.connect().use { count = it.channelCount; ChannelCounts.byDevice[d.id] = it.channelCount; onCount(it.channelCount) } }
            catch (e: DvripError) { error = e.userMessage() }
            catch (e: Exception) { error = t(R.string.no_conn_dev, d.name) }
        }
    }
    var tab by remember { mutableIntStateOf(0) }
    var thumbTick by remember { mutableIntStateOf(0) }
    Scaffold(topBar = {
        TopAppBar(title = { Column { Text(d.name); Net.used[d.id]?.let { Text(t(R.string.via_label, it.label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } } },
            navigationIcon = { BackButton(onBack) })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            val n = count
            TabRow(tab) {
                Tab(tab == 0, { tab = 0 }, text = { Text(t(R.string.tab_channels)) }, icon = { Icon(Icons.Default.Videocam, null) })
                Tab(tab == 1, { tab = 1 }, text = { Text(t(R.string.tab_state)) }, icon = { Icon(Icons.Default.Dns, null) })
                Tab(tab == 2, { tab = 2 }, text = { Text(t(R.string.tab_settings)) }, icon = { Icon(Icons.Default.Tune, null) })
            }
            if (tab == 1) ManageTab(d, Modifier.weight(1f)) else if (tab == 2) SettingsTab(d, Modifier.weight(1f), onOwnPasswordChanged) else when {
                error != null -> ErrorBox(error!!, Modifier.weight(1f)) { attempt++ }
                n == null -> Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { CircularProgressIndicator() }
                else -> {
                    Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton(onClick = { onLive(-1) }) { Icon(Icons.Default.GridView, null); Spacer(Modifier.width(8.dp)); Text(t(R.string.view_all)) }
                        Spacer(Modifier.weight(1f))
                        IconButton({ thumbTick++ }) { Icon(Icons.Default.Refresh, t(R.string.refresh_thumbs)) }
                    }
                    LazyVerticalGrid(GridCells.Adaptive(160.dp), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items((0 until n).toList()) { ch -> ChannelCard(d, ch, thumbTick, onLive, onPlayback) }
                    }
                }
            }
        }
    }
}

/** Channel card: sub-stream thumbnail (fetched when the card appears, kept in memory), name and the Live / Recordings buttons. */
@Composable
private fun ChannelCard(d: Device, ch: Int, tick: Int, onLive: (Int) -> Unit, onPlayback: (Int) -> Unit) {
    var bmp by remember(d.id, ch) { mutableStateOf(Thumbs.get(d.id, ch)) }
    var aspect by remember(d.id, ch) { mutableStateOf(Aspects.cached(d.id, ch)) }          // main-stream aspect: sub pictures are stretched to it
    LaunchedEffect(d.id, ch) { Aspects.get(d, ch)?.let { aspect = it } }
    var state by remember(d.id, ch) { mutableStateOf(if (bmp != null) 1 else 0) }          // 0 loading, 1 ready, 2 no picture
    LaunchedEffect(d.id, ch, tick) {
        if (tick == 0 && bmp == null && Thumbs.recentlyFailed(d.id, ch)) { state = 2; return@LaunchedEffect }
        if (bmp == null) state = 0
        val b = Thumbs.load(d, ch)
        if (b != null) { bmp = b; state = 1 } else if (bmp == null) state = 2
    }
    Card(onClick = { onLive(ch) }, Modifier.fillMaxWidth()) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).background(Color.Black), Alignment.Center) {
                val b = bmp
                if (b != null) androidx.compose.foundation.Image(b.asImageBitmap(), t(R.string.ch_preview, ch + 1), Modifier.aspectRatio(aspect ?: (b.width.toFloat() / b.height), matchHeightConstraintsFirst = true),
                    contentScale = androidx.compose.ui.layout.ContentScale.FillBounds)
                else if (state == 0) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.VideocamOff, null, tint = Color(0x99FFFFFF)); Text(t(R.string.no_picture), style = MaterialTheme.typography.labelSmall, color = Color(0x99FFFFFF))
                }
            }
            Column(Modifier.padding(12.dp)) {
                Text(t(R.string.channel_n, ch + 1), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilledTonalButton({ onLive(ch) }, Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text(t(R.string.live), maxLines = 1) }
                    OutlinedButton({ onPlayback(ch) }, Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text(t(R.string.recordings), maxLines = 1) }
                }
            }
        }
    }
}

@Composable private fun BackButton(onBack: () -> Unit) = IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t(R.string.back)) }

@Composable
private fun ErrorBox(text: String, modifier: Modifier = Modifier, onRetry: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(Icons.Default.ErrorOutline, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(12.dp))
        FilledTonalButton(onRetry) { Text(t(R.string.retry)) }
    }
}

// ---------------------------------------------------------------- video surface
@Composable
fun VideoSurface(job: StreamJob, modifier: Modifier = Modifier, hint: String? = null, aspect: Float? = null, cover: Boolean = false, zoom: ZoomState? = null) {
    val size = job.videoSize
    val ratio = aspect ?: job.displayAspect ?: size?.let { it.first.toFloat() / it.second }
    Box(modifier.background(Color.Black).clipToBounds(), Alignment.Center) {
        // A new StreamJob needs a new SurfaceView: the factory below runs once and binds its callback to the job it was created with.
        // Without the key, switching HD/SD (or paging the live grid) left the new job without a surface: stretched, frozen picture.
        val make: (android.content.Context) -> SurfaceView = { ctx ->
            SurfaceView(ctx).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(h: SurfaceHolder) = job.attach(h.surface)
                    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {}
                    override fun surfaceDestroyed(h: SurfaceHolder) = job.detach()
                })
            }
        }
        Box(Modifier.fillMaxSize().graphicsLayer { if (zoom != null) { scaleX = zoom.scale; scaleY = zoom.scale; translationX = zoom.tx; translationY = zoom.ty } }, Alignment.Center) {
            key(job, cover) {
                if (cover && ratio != null) BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), Alignment.Center) {
                    // "fill": the picture is scaled to cover the whole area and the overflow is cropped
                    val rc = maxWidth / maxHeight
                    val w = if (rc > ratio) maxWidth else maxHeight * ratio
                    val h = if (rc > ratio) maxWidth / ratio else maxHeight
                    AndroidView(make, Modifier.requiredSize(w, h))
                } else AndroidView(make, modifier = ratio?.let { Modifier.aspectRatio(it) } ?: Modifier.fillMaxSize())
            }
        }
        // a SurfaceView keeps its last picture after the stream stops (channel switch, no recording): cover it until a new picture plays
        if (job.status != Status.Playing && job.status != Status.Paused && job.status != Status.Ended) Box(Modifier.matchParentSize().background(Color.Black))
        if (zoom != null && zoom.zoomed) Text(t(R.string.zoom_pill, zoom.scale), color = Color.White, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color(0x99000000), RoundedCornerShape(8.dp)).clickable { zoom.reset() }.padding(horizontal = 8.dp, vertical = 4.dp))
        if (job.recording) Row(Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            val secs by produceState(0L, job.recStartMs) { while (true) { value = (android.os.SystemClock.elapsedRealtime() - job.recStartMs) / 1000; kotlinx.coroutines.delay(1000) } }
            Icon(Icons.Default.FiberManualRecord, null, Modifier.size(12.dp), tint = Color(0xFFFF5252)); Spacer(Modifier.width(4.dp))
            Text("REC %02d:%02d".format(secs / 60, secs % 60), color = Color.White, style = MaterialTheme.typography.labelMedium)
            if (job.recAudio) { Spacer(Modifier.width(4.dp)); Icon(Icons.AutoMirrored.Filled.VolumeUp, t(R.string.with_sound), Modifier.size(12.dp), tint = Color.White) }
        }
        when (job.status) {
            Status.Connecting -> {
                // a channel without a camera is claimed fine but never sends a frame: say so instead of spinning forever
                var noPicture by remember(job) { mutableStateOf(false) }
                LaunchedEffect(job) { kotlinx.coroutines.delay(10_000); noPicture = true }
                if (noPicture) Text(t(R.string.no_cam_picture), color = Color(0xCCFFFFFF), textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                else CircularProgressIndicator(Modifier.size(32.dp))
            }
            Status.Error -> Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                Text(job.error ?: t(R.string.error_generic), style = MaterialTheme.typography.bodySmall, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Status.Ended -> Text(t(R.string.rec_ended), color = Color.White)
            Status.Idle -> if (hint != null) Text(hint, color = Color(0xCCFFFFFF), textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
            else -> {}
        }
    }
}

/** How the full-size live picture is scaled. AUTO = the main stream's aspect (sub streams stretched to it), FILL = cover the screen and crop. */
private enum class ScaleMode { AUTO, R169, R43, FILL;
    val label: String get() = when (this) { AUTO -> "Auto"; R169 -> "16:9"; R43 -> "4:3"; FILL -> t(R.string.scale_fill) }
    fun next() = entries[(ordinal + 1) % entries.size] }

// ---------------------------------------------------------------- live
@Composable
fun LiveScreen(d: Device, startChannel: Int, onBack: () -> Unit) {
    val count = ChannelCounts.byDevice[d.id] ?: 1
    var focused by remember { mutableStateOf(startChannel.takeIf { it >= 0 }) }
    var page by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    var hd by remember { mutableStateOf(!Prefs.defaultSd(ctx)) }   // global setting; HD only when the user switches to it
    val pages = (count + 3) / 4
    var audioOn by remember { mutableStateOf(Prefs.recordAudio(ctx)) }
    // system back: leave the single-channel view first when it was opened from the grid
    BackHandler { if (focused != null && startChannel < 0) focused = null else onBack() }

    val f = focused
    if (f != null) {
        LiveFocus(d, f, hd, { hd = it }, audioOn, { audioOn = it; Prefs.setRecordAudio(ctx, it) },
            onSwipe = { delta -> focused = (f + delta).mod(count) },
            onBack = { if (startChannel < 0) focused = null else onBack() })
        return
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(t(R.string.live_title, page * 4 + 1, minOf(count, page * 4 + 4), count)) }, navigationIcon = { BackButton(onBack) })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            val chs = (page * 4 until minOf(count, page * 4 + 4)).toList()
            Column(Modifier.weight(1f).padding(4.dp).horizontalSwipe(onLeft = { if (page < pages - 1) page++ }, onRight = { if (page > 0) page-- }),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                for (row in chs.chunked(2)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (c in row) LiveTile(d, c, sub = true, Modifier.weight(1f).aspectRatio(16f / 9)) { focused = c }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (pages > 1) Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.Center, Alignment.CenterVertically) {
                IconButton({ page-- }, enabled = page > 0) { Icon(Icons.Default.ChevronLeft, t(R.string.prev_page)) }
                Text("${page + 1} / $pages")
                IconButton({ page++ }, enabled = page < pages - 1) { Icon(Icons.Default.ChevronRight, t(R.string.next_page)) }
            }
        }
    }
}

/**
 * Full-size live view of one channel, no app bar: the picture uses the screen, controls are an overlay on the picture.
 * Always visible: channel label and, while recording, the REC pill with elapsed time. Back, sound, record and HD/SD appear on a tap and hide after
 * 3 s; they stay visible on an error and when TalkBack is on. Landscape hides the system bars (swipe from the edge to bring them back).
 * Swipe left = previous channel, right = next (starts within 24 dp of the edge are left to the system back gesture).
 */
@Composable
private fun LiveFocus(
    d: Device, ch: Int, hd: Boolean, onHd: (Boolean) -> Unit, audioOn: Boolean, onAudio: (Boolean) -> Unit,
    onSwipe: (Int) -> Unit, onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val sub = !hd
    val job = remember(d, ch, sub) { StreamJob(d) }
    DisposableEffect(job) { job.play(Source.Live(ch, sub)); onDispose { job.stop() } }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(job.savedNote) { job.savedNote?.let { snack.showSnackbar(it); job.savedNote = null } }

    // immersive only in landscape: portrait keeps the status and navigation bars
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val activity = ctx as? android.app.Activity
    DisposableEffect(landscape) {
        val w = activity?.window
        val ctl = w?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView) }
        val wasLight = ctl?.isAppearanceLightStatusBars == true
        ctl?.isAppearanceLightStatusBars = false; ctl?.isAppearanceLightNavigationBars = false       // the picture is always on black
        if (landscape) { ctl?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; ctl?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
        onDispose { ctl?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()); ctl?.isAppearanceLightStatusBars = wasLight; ctl?.isAppearanceLightNavigationBars = wasLight }
    }

    var mode by remember(d.id, ch) { mutableStateOf(runCatching { ScaleMode.valueOf(Prefs.scale(ctx, d.id, ch)) }.getOrDefault(ScaleMode.AUTO)) }
    val zoom = remember(d.id, ch) { ZoomState() }
    var show by remember { mutableStateOf(true) }       // shown at first so the controls can be found
    var touch by remember { mutableIntStateOf(0) }
    val touchExplore = remember { (ctx.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager).isTouchExplorationEnabled }
    val error = job.status == Status.Error
    val visible = show || error || touchExplore
    LaunchedEffect(show, touch) { if (show) { kotlinx.coroutines.delay(3000); show = false } }
    val autoRatio = job.displayAspect ?: job.videoSize?.let { it.first.toFloat() / it.second } ?: (16f / 9f)
    val ratio = when (mode) { ScaleMode.R169 -> 16f / 9f; ScaleMode.R43 -> 4f / 3f; else -> autoRatio }
    val fill = mode == ScaleMode.FILL
    val scrim = Color(0x80000000)

    // Portrait: keep only the top/bottom safe areas. The side insets of the previous landscape layout (side navigation bar, notch) can stay stale
    // after rotating back and showed up as a black strip on the right.
    val insetSides = if (landscape) WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical else WindowInsetsSides.Vertical
    Box(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing.only(insetSides))) {
        Box((if (fill) Modifier.fillMaxSize() else Modifier.align(Alignment.Center).aspectRatio(ratio))
            .zoomGestures(zoom)
            .horizontalSwipe(onLeft = { onSwipe(1) }, onRight = { onSwipe(-1) })
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom.toggle(it, size.width.toFloat(), size.height.toFloat()) }, onTap = { show = !show; touch++ }) }
            .semantics { contentDescription = t(R.string.channel_n, ch + 1) + ", " + (if (hd) "HD" else "SD") }) {
            VideoSurface(job, Modifier.fillMaxSize(), aspect = ratio, cover = fill, zoom = zoom)
            if (visible) {
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(72.dp).background(Brush.verticalGradient(listOf(scrim, Color.Transparent))))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(96.dp).background(Brush.verticalGradient(listOf(Color.Transparent, scrim))))
            }
            Row(Modifier.align(Alignment.TopStart).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (visible) IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t(R.string.back), tint = Color.White) }
                Text(t(R.string.channel_n, ch + 1), Modifier.background(Color(0x66000000), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                    color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
            if (visible) Row(Modifier.align(Alignment.BottomEnd).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconToggleButton(audioOn, { onAudio(it); touch++ }, Modifier.size(48.dp), enabled = !job.recording) {
                    Icon(if (audioOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, if (audioOn) t(R.string.audio_on) else t(R.string.audio_off), tint = Color.White)
                }
                IconButton({ if (job.recording) job.stopRecording() else job.startRecording(ctx); touch++ }, Modifier.size(48.dp)) {
                    Icon(if (job.recording) Icons.Default.StopCircle else Icons.Default.FiberManualRecord, if (job.recording) t(R.string.stop_rec_cd) else t(R.string.start_rec_cd), tint = Color(0xFFFF5252))
                }
                AssistChip({ mode = mode.next(); Prefs.setScale(ctx, d.id, ch, mode.name); touch++ }, label = { Text(mode.label) },
                    leadingIcon = { Icon(Icons.Default.AspectRatio, null, Modifier.size(18.dp)) }, modifier = Modifier.padding(start = 4.dp)
                        .semantics { contentDescription = t(R.string.scale_cd, mode.label) })
                FilterChip(hd, { onHd(!hd); touch++ }, label = { Text(if (hd) "HD" else "SD") }, Modifier.padding(start = 4.dp))
            }
            if (error) Button({ job.play(Source.Live(ch, sub)) }, Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp)) { Text(t(R.string.retry)) }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun LiveTile(d: Device, ch: Int, sub: Boolean, modifier: Modifier, holder: MutableState<StreamJob?>? = null, onClick: (() -> Unit)?) {
    val job = remember(d, ch, sub) { StreamJob(d) }
    DisposableEffect(job) { holder?.value = job; job.play(Source.Live(ch, sub)); onDispose { job.stop(); if (holder?.value === job) holder.value = null } }
    Box(modifier.clip(RoundedCornerShape(8.dp)).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .semantics { contentDescription = t(R.string.channel_n, ch + 1) }) {
        VideoSurface(job, Modifier.fillMaxSize())
        Text(t(R.string.channel_n, ch + 1), Modifier.padding(8.dp).background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}

// ---------------------------------------------------------------- playback
private val speeds = listOf("0.5×" to -1, "1×" to 0, "2×" to 1, "5×" to 3, "11×" to 4)
private val speedRates = doubleArrayOf(0.5, 1.0, 2.0, 5.1, 11.0)   // measured on the test NVR (Fast 1/3/4, Slow 1)

@Composable
fun PlaybackScreen(d: Device, startChannel: Int, onBack: () -> Unit) {
    val count = ChannelCounts.byDevice[d.id] ?: (startChannel + 1)
    var ch by remember { mutableIntStateOf(startChannel) }
    val zoom = remember(ch) { ZoomState() }
    var day by remember { mutableStateOf(LocalDate.now()) }
    var bitmap by remember { mutableStateOf<IntArray?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var started by remember { mutableStateOf(false) }
    val ctxSub = LocalContext.current
    var wantSub by remember { mutableStateOf(Prefs.defaultSd(ctxSub)) }   // the user's choice, starting from the global default
    var speedIdx by remember { mutableIntStateOf(1) }
    var picker by remember { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }
    var subOk by remember { mutableStateOf(true) }
    val sub = wantSub && subOk                                             // SD only where the recorder keeps a sub-stream recording
    val ctx0 = LocalContext.current
    var audioOn by remember { mutableStateOf(Prefs.recordAudio(ctx0)) }
    var download by remember { mutableStateOf<DownloadJob?>(null) }
    val ctx = LocalContext.current
    val snack = remember { SnackbarHostState() }
    var channelMenu by remember { mutableStateOf(false) }
    var lastPos by remember { mutableStateOf<LocalDateTime?>(null) }   // survives channel / quality changes
    var resumeAt by remember { mutableStateOf<LocalDateTime?>(null) }   // start here once the new channel's map has loaded
    var resumeIntent by remember { mutableStateOf<LocalDateTime?>(null) }   // time to keep through channels with no recording there, until the user starts or changes the day
    val job = remember(d) { StreamJob(d) }
    DisposableEffect(job) { onDispose { job.stop() } }
    LaunchedEffect(job.position) { job.position?.let { lastPos = it } }

    fun startAt(t: LocalDateTime) { resumeIntent = null; job.play(Source.Playback(ch, t, sub)); started = true; speedIdx = 1 }
    /** Where playback is right now (extrapolated between key frames), or the last known time. */
    fun nowPos(): LocalDateTime? = job.positionNow(speedRates[speedIdx]) ?: lastPos
    /** Next (+1) or previous (-1) channel, wrapping around, at the same time of the same day. */
    fun switchChannel(delta: Int) {
        if (count < 2) return
        resumeAt = if (started) nowPos() else resumeIntent
        ch = (ch + delta).mod(count)
    }

    LaunchedEffect(ch, day) {
        job.stop(); started = false; bitmap = null; loadError = null; speedIdx = 1
        withContext(Dispatchers.IO) {
            try {
                d.connect().use {
                    bitmap = it.recordBitmap(ch, day)
                    if (SubInfo.byDevice[d.id] == null) SubInfo.byDevice[d.id] = runCatching { it.subRecorded() }.getOrNull() ?: BooleanArray(0)
                }
                val si = SubInfo.byDevice[d.id]
                subOk = si == null || si.isEmpty() || si.getOrElse(ch) { true }
            }
            catch (e: DvripError) { loadError = e.userMessage() }
            catch (e: Exception) { loadError = t(R.string.no_conn_dev2) }
        }
        val want = resumeAt; resumeAt = null
        if (want == null && resumeIntent?.toLocalDate() != day) resumeIntent = null   // another day: the old intent no longer applies
        if (want != null && want.toLocalDate() == day && bitmap != null) {
            if (bitmap!![want.hour * 60 + want.minute] != 0) startAt(want)
            else { lastPos = want; resumeIntent = want; snack.showSnackbar(t(R.string.no_rec_at, ch + 1, want.format(TimeFmt))) }
        }
    }

    fun seekTo(second: Int) {
        val t = day.atStartOfDay().plusSeconds(second.toLong())
        if (!started) startAt(t) else job.seek(t)
    }
    val firstMinute = bitmap?.indexOfFirst { it != 0 }?.takeIf { it >= 0 }
    val curMinute = job.position?.takeIf { it.toLocalDate() == day }?.let { it.hour * 60 + it.minute } ?: -1
    val nextStart = bitmap?.let { b -> (maxOf(curMinute, -1) + 1 until 1440).firstOrNull { b[it] != 0 && (it == 0 || b[it - 1] == 0) } }
    val playing = started && job.status != Status.Paused && job.status != Status.Ended

    LaunchedEffect(job.savedNote) { job.savedNote?.let { snack.showSnackbar(it); job.savedNote = null } }
    LaunchedEffect(download?.finished) { download?.takeIf { it.finished }?.let { snack.showSnackbar(it.message ?: t(R.string.done)); download = null } }
    Scaffold(snackbarHost = { SnackbarHost(snack) }, topBar = {
        TopAppBar(
            title = {
                Box {
                    TextButton({ channelMenu = true }, enabled = count > 1) { Text(t(R.string.channel_n, ch + 1), style = MaterialTheme.typography.titleLarge); if (count > 1) Icon(Icons.Default.ArrowDropDown, t(R.string.change_channel)) }
                    DropdownMenu(channelMenu, { channelMenu = false }) {
                        for (c in 0 until count) DropdownMenuItem({ Text(t(R.string.channel_n, c + 1)) }, {
                            channelMenu = false
                            if (c != ch) { resumeAt = if (started) nowPos() else resumeIntent; ch = c }
                        }, trailingIcon = { if (c == ch) Icon(Icons.Default.Check, null) })
                    }
                }
            },
            navigationIcon = { BackButton(onBack) },
            actions = {
                SingleChoiceSegmentedButtonRow(Modifier.padding(end = 8.dp)) {
                    listOf("HD" to false, "SD" to true).forEachIndexed { i, (label, isSub) ->
                        SegmentedButton(sub == isSub, { if (sub != isSub) { wantSub = isSub; if (started) startAt(nowPos() ?: day.atStartOfDay()) } },
                            SegmentedButtonDefaults.itemShape(i, 2), enabled = !isSub || subOk) { Text(label) }
                    }
                }
            })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            VideoSurface(job, Modifier.fillMaxWidth().aspectRatio(16f / 9).zoomGestures(zoom).horizontalSwipe(onLeft = { switchChannel(1) }, onRight = { switchChannel(-1) })
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom.toggle(it, size.width.toFloat(), size.height.toFloat()) }) },
                zoom = zoom,
                hint = if (!started && bitmap != null && bitmap!!.any { it != 0 }) t(R.string.tap_hint) else null)
            Row(Modifier.fillMaxWidth().padding(8.dp, 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconButton({ day = day.minusDays(1) }) { Icon(Icons.Default.ChevronLeft, t(R.string.prev_day)) }
                TextButton({ picker = true }) { Icon(Icons.Default.CalendarMonth, null); Spacer(Modifier.width(8.dp)); Text(day.format(DayFmt)) }
                IconButton({ day = day.plusDays(1) }, enabled = day < LocalDate.now()) { Icon(Icons.Default.ChevronRight, t(R.string.next_day)) }
            }
            Timeline(bitmap, job.position?.takeIf { it.toLocalDate() == day }, loadError, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { seekTo(it) }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.Center, Alignment.CenterVertically) {
                IconButton({ nowPos()?.let { job.seek(it.minusSeconds(10)) } }, Modifier.size(48.dp), enabled = started) { Icon(Icons.Default.Replay10, t(R.string.back_10)) }
                FilledIconButton({
                    when {
                        !started -> startAt(day.atStartOfDay().plusMinutes((firstMinute ?: 0).toLong()))
                        job.status == Status.Paused -> job.resume()
                        job.status == Status.Ended -> startAt(lastPos ?: day.atStartOfDay())
                        else -> job.pause()
                    }
                }, Modifier.padding(horizontal = 12.dp).size(56.dp), enabled = bitmap != null) {
                    Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) t(R.string.pause) else t(R.string.play))
                }
                IconButton({ nowPos()?.let { job.seek(it.plusSeconds(10)) } }, Modifier.size(48.dp), enabled = started) { Icon(Icons.Default.Forward10, t(R.string.fwd_10)) }
                IconButton({ nextStart?.let { seekTo(it * 60) } }, Modifier.size(48.dp), enabled = nextStart != null) { Icon(Icons.Default.SkipNext, t(R.string.next_rec)) }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) {
                speeds.forEachIndexed { i, (label, level) ->
                    SegmentedButton(i == speedIdx, { speedIdx = i; if (started) job.speed(level) }, SegmentedButtonDefaults.itemShape(i, speeds.size), enabled = started) { Text(label, maxLines = 1) }
                }
            }
            if (!subOk && bitmap != null) Text(t(R.string.no_sub), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(16.dp, 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton({ if (job.recording) job.stopRecording() else job.startRecording(ctx) }, Modifier.weight(1.3f).heightIn(min = 48.dp), enabled = started,
                    colors = if (job.recording) ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF8C1D18), contentColor = Color.White) else ButtonDefaults.filledTonalButtonColors()) {
                    Icon(if (job.recording) Icons.Default.StopCircle else Icons.Default.FiberManualRecord, null, tint = if (job.recording) Color.White else Color(0xFFFF5252))
                    Spacer(Modifier.width(6.dp)); Text(if (job.recording) t(R.string.stop_btn) else t(R.string.rec_btn), maxLines = 1, softWrap = false)
                }
                FilledTonalButton({ saveDialog = true }, Modifier.weight(2f).heightIn(min = 48.dp), enabled = bitmap != null && bitmap!!.any { it != 0 } && download == null) {
                    Icon(Icons.Default.Download, null); Spacer(Modifier.width(6.dp)); Text(t(R.string.save_clip), maxLines = 1)
                }
                IconToggleButton(audioOn, { audioOn = it; Prefs.setRecordAudio(ctx, it) }, enabled = !job.recording) {
                    Icon(if (audioOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, if (audioOn) t(R.string.audio_on) else t(R.string.audio_off))
                }
            }
            if (job.recording) Text(
                if (speedIdx == 1) t(R.string.rec_note_1) else t(R.string.rec_note_n, speeds[speedIdx].first),
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
        }
    }
    if (saveDialog) {
        val from = (lastPos?.takeIf { started && it.toLocalDate() == day } ?: day.atStartOfDay().plusMinutes((firstMinute ?: 0).toLong()))
        var lenIdx by remember { mutableIntStateOf(1) }
        var dlSub by remember { mutableStateOf(sub && subOk) }
        val lens = listOf("30 s" to 30L, "1 min" to 60L, "5 min" to 300L, "15 min" to 900L)
        AlertDialog(onDismissRequest = { saveDialog = false }, title = { Text(t(R.string.save_clip)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(t(R.string.clip_info, ch + 1, from.format(TimeFmt), day.format(DayFmt)))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!dlSub, { dlSub = false }, label = { Text(t(R.string.hd_main)) })
                        FilterChip(dlSub, { dlSub = true }, enabled = subOk, label = { Text(t(R.string.sd_sub)) })
                        FilterChip(audioOn, { audioOn = !audioOn; Prefs.setRecordAudio(ctx, audioOn) }, label = { Text(t(R.string.sound)) },
                            leadingIcon = { Icon(if (audioOn) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, null, Modifier.size(18.dp)) })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        lens.forEachIndexed { i, (n, _) -> FilterChip(i == lenIdx, { lenIdx = i }, label = { Text(n, maxLines = 1, softWrap = false) }) }
                    }
                    Text(t(R.string.mp4_note),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton({
                    saveDialog = false
                    val end = minOf(from.plusSeconds(lens[lenIdx].second), day.plusDays(1).atStartOfDay().minusSeconds(1))
                    download = DownloadJob(d, ctx, ch, from, end, dlSub).also { it.start() }
                }) { Text(t(R.string.save)) }
            }, dismissButton = { TextButton({ saveDialog = false }) { Text(t(R.string.cancel)) } })
    }
    download?.takeIf { !it.finished }?.let { dl ->
        AlertDialog(onDismissRequest = {}, title = { Text(t(R.string.saving)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { LinearProgressIndicator(progress = { dl.progress }, Modifier.fillMaxWidth()); Text("${(dl.progress * 100).toInt()}%") } },
            confirmButton = { TextButton({ dl.cancel() }) { Text(t(R.string.abort)) } })
    }
    if (picker) {
        val st = rememberDatePickerState(day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            selectableDates = object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis() })
        DatePickerDialog({ picker = false }, confirmButton = {
            TextButton({ st.selectedDateMillis?.let { day = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }; picker = false }) { Text(t(R.string.ok)) }
        }, dismissButton = { TextButton({ picker = false }) { Text(t(R.string.cancel)) } }) { DatePicker(st) }
    }
}

/**
 * Horizontal swipe on a view: left = [onLeft] (previous channel / page), right = [onRight] (next). Needs a drag of about a quarter of the
 * width; vertical scrolling and taps are not affected.
 */
/** Pinch zoom of the picture (live and playback): scale 1..8 and the pan offset in pixels from the centre. */
@Stable
class ZoomState {
    var scale by mutableFloatStateOf(1f)
    var tx by mutableFloatStateOf(0f)
    var ty by mutableFloatStateOf(0f)
    val zoomed get() = scale > 1.01f
    fun reset() { scale = 1f; tx = 0f; ty = 0f }
    /** Zoom by [factor] around [c] (relative to the picture centre) and pan by [pan]; keeps the picture covering its frame. */
    fun apply(factor: Float, c: Offset, pan: Offset, w: Float, h: Float) {
        val ns = (scale * factor).coerceIn(1f, 8f); val zr = ns / scale
        scale = ns
        if (ns <= 1.001f) { reset(); return }
        val mx = (ns - 1f) * w / 2f; val my = (ns - 1f) * h / 2f
        tx = ((tx - c.x) * zr + c.x + pan.x).coerceIn(-mx, mx)
        ty = ((ty - c.y) * zr + c.y + pan.y).coerceIn(-my, my)
    }
    /** Double tap: back to 1x, or 2.5x around the tapped point. */
    fun toggle(tap: Offset, w: Float, h: Float) { if (zoomed) reset() else apply(2.5f, tap - Offset(w / 2f, h / 2f), Offset.Zero, w, h) }
}

/**
 * Two-finger pinch zoom and, while zoomed, one-finger panning. Works in the Initial pass and consumes only what it uses, so taps and the channel
 * swipe still work at 1x; while zoomed (or with two fingers) the horizontal swipe does not fire.
 */
private fun Modifier.zoomGestures(z: ZoomState): Modifier = pointerInput(z) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var moved = false; var acc = Offset.Zero
        do {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val down = ev.changes.count { it.pressed }
            if (down >= 2) {
                moved = true
                z.apply(ev.calculateZoom(), ev.calculateCentroid() - Offset(size.width / 2f, size.height / 2f), ev.calculatePan(), size.width.toFloat(), size.height.toFloat())
                ev.changes.forEach { if (it.positionChanged()) it.consume() }
            } else if (down == 1 && z.zoomed) {
                acc += ev.calculatePan()
                if (moved || acc.getDistance() > viewConfiguration.touchSlop) {
                    moved = true
                    z.apply(1f, Offset.Zero, ev.calculatePan(), size.width.toFloat(), size.height.toFloat())
                    ev.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            }
        } while (ev.changes.any { it.pressed })
    }
}

private fun Modifier.horizontalSwipe(onLeft: () -> Unit, onRight: () -> Unit): Modifier = composed {
    val left by rememberUpdatedState(onLeft); val right by rememberUpdatedState(onRight)
    pointerInput(Unit) {
        var total = 0f
        val edge = 24.dp.toPx()
        var ignore = false
        detectHorizontalDragGestures(
            onDragStart = { o -> total = 0f; ignore = o.x < edge || o.x > size.width - edge },
            onDragCancel = { total = 0f },
            onDragEnd = { if (!ignore) { if (total < -size.width / 4f) left() else if (total > size.width / 4f) right() }; total = 0f },
        ) { _, dx -> total += dx }
    }
}
