package com.music.zenith.ui.player

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.request.ImageRequest
import com.music.zenith.data.canvas.CanvasArtwork
import com.music.zenith.data.lyrics.LyricLine
import com.music.zenith.data.model.Song
import com.music.zenith.data.model.artworkAt
import com.music.zenith.playback.PlaybackPosition
import com.music.zenith.sharedui.resources.Res
import com.music.zenith.sharedui.resources.close_lyrics
import com.music.zenith.sharedui.resources.ic_player_next
import com.music.zenith.sharedui.resources.ic_player_pause
import com.music.zenith.sharedui.resources.ic_player_play
import com.music.zenith.sharedui.resources.ic_player_previous
import com.music.zenith.sharedui.resources.like
import com.music.zenith.sharedui.resources.open_lyrics
import com.music.zenith.sharedui.resources.pause
import com.music.zenith.sharedui.resources.play
import com.music.zenith.sharedui.resources.remove_from_liked
import com.music.zenith.sharedui.resources.widget_next
import com.music.zenith.sharedui.resources.widget_previous
import com.music.zenith.ui.components.ExplicitBadge
import com.music.zenith.ui.haptics.Haptic
import com.music.zenith.ui.haptics.rememberHaptics
import com.music.zenith.ui.icons.ZenithIcons
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * The lock screen card's contents, drawn with the main player's own parts so
 * the two read as one design: its title and artist marquee in its type, its
 * star, transport glyphs (press motion included) and lyrics glyph, its
 * scrubber, and its blend — secondary ink colour-dodged into whatever is
 * behind, so the cover's colour comes through the glyphs and the times.
 *
 * Laid out as Apple's lock screen card: credits on top, the scrubber with the
 * times either side, then the star, the transport and the lyrics in one row.
 */
@Composable
fun LockScreenNowPlaying(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    positionMs: () -> Long,
    durationMs: Long,
    liked: Boolean,
    canLike: Boolean,
    hasNext: Boolean,
    onToggleLike: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    /** The lyrics are up over the blurred screen above the card. */
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
    /** The sideways skip, whose slide the credits follow; see [lockScreenTrackSwipe]. */
    swipe: LockScreenTrackSwipe,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalPlayerChrome provides true) {
        Column(modifier.fillMaxWidth()) {
            SlidingLockCredits(
                song = song,
                swipe = swipe,
                modifier = Modifier.fillMaxWidth().additiveChrome(true),
            )
            Spacer(Modifier.height(10.dp))
            LockScrubber(positionMs = positionMs, durationMs = durationMs, onSeek = onSeek)
            Spacer(Modifier.height(4.dp))
            LockTransport(
                isPlaying = isPlaying,
                isLoading = isLoading,
                liked = liked,
                canLike = canLike,
                hasNext = hasNext,
                onToggleLike = onToggleLike,
                onPrevious = onPrevious,
                onPlayPause = onPlayPause,
                onNext = onNext,
                lyricsOpen = lyricsOpen,
                onToggleLyrics = onToggleLyrics,
            )
        }
    }
}

@Composable
private fun SlidingLockCredits(
    song: Song,
    swipe: LockScreenTrackSwipe,
    modifier: Modifier = Modifier,
) {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    Box(
        modifier
            .clipToBounds()
            .graphicsLayer {
                translationX = if (reduceAnimation) 0f else swipe.dragOffsetPx.value
                alpha = if (reduceAnimation) 1f else {
                    val fraction = (kotlin.math.abs(swipe.dragOffsetPx.value) / 280f).coerceIn(0f, 1f)
                    1f - fraction * 0.45f
                }
            },
    ) {
        LockCredits(song)
    }
}

/**
 * Title over artist, centred as the lock screen card sets them, crawling when
 * too long as the main player's credits do: a line that fits wraps its text
 * and sits in the middle, one that doesn't fills the width and scrolls.
 */
@Composable
private fun LockCredits(song: Song) {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    var titleOverflowing by remember(song.videoId) { mutableStateOf(false) }
    val artistColor = chromeWhite(0.55f)
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MarqueeText(
            text = song.title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = LOCK_CREDIT_SIZE),
            color = Color.White,
            enabled = !reduceAnimation,
            leading = if (song.isExplicit == true) {
                { ExplicitBadge(color = artistColor) }
            } else {
                null
            },
            onOverflowChange = { titleOverflowing = it },
        )
        MarqueeText(
            text = song.artist,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.W500, fontSize = LOCK_CREDIT_SIZE),
            color = artistColor,
            enabled = !reduceAnimation,
            startDelayMillis = if (titleOverflowing) MARQUEE_ARTIST_STAGGER_MS else 0L,
        )
    }
}

/** A step under the main player's 20sp: the card is narrower than the player's column. */
private val LOCK_CREDIT_SIZE = 18.sp

@Composable
@ReadOnlyComposable
private fun lockRowInk(): Color =
    if (LocalChromeSoftened.current) Color(0xFFA2A2A2) else VibrantChromeInk

/** Elapsed, the bar, and what is left; dragged, it scrubs and seeks on letting go. */
@Composable
private fun LockScrubber(positionMs: () -> Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var scrub by remember { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(0L)
    val played = scrub?.let { (it * duration).toLong() } ?: positionMs().coerceIn(0L, duration)
    val fraction = scrub ?: if (duration > 0) played.toFloat() / duration else 0f
    val timeStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp)
    val timeColor = lockRowInk()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = lockTime(played),
            style = timeStyle,
            color = timeColor,
            modifier = Modifier.widthIn(min = 36.dp).vibrantChrome(true),
        )
        ThinSlider(
            value = fraction.coerceIn(0f, 1f),
            onValueChange = { scrub = it },
            onValueChangeFinished = {
                scrub?.takeIf { duration > 0 }?.let { onSeek((it * duration).toLong()) }
                scrub = null
            },
            idleHeight = 6.dp,
            activeHeight = 11.dp,
            additive = true,
            activeColor = Color.White.copy(alpha = 0.72f),
            inactiveColor = Color.White.copy(alpha = 0.24f),
            markerColor = Color.White.copy(alpha = 0.45f),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(
            text = "-" + lockTime((duration - played).coerceAtLeast(0L)),
            style = timeStyle.copy(textAlign = TextAlign.End),
            color = timeColor,
            modifier = Modifier.widthIn(min = 40.dp).vibrantChrome(true),
        )
    }
}

private fun lockTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(Locale.ROOT, total / 60, total % 60)
}

/** Star, previous, play/pause, next and lyrics — the main player's glyphs, card-sized. */
@Composable
private fun LockTransport(
    isPlaying: Boolean,
    isLoading: Boolean,
    liked: Boolean,
    canLike: Boolean,
    hasNext: Boolean,
    onToggleLike: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    lyricsOpen: Boolean,
    onToggleLyrics: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (canLike) {
            // Dodged into the cover as the lyrics glyph is, outlined or filled.
            BottomGlyph(
                icon = if (liked) ZenithIcons.StarFilled else ZenithIcons.Star,
                contentDescription = stringResource(if (liked) Res.string.remove_from_liked else Res.string.like),
                onClick = onToggleLike,
                haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
                iconSize = 25.dp,
                vibrant = true,
            )
        } else {
            Spacer(Modifier.size(34.dp))
        }
        TransportGlyph(
            icon = Res.drawable.ic_player_previous,
            contentDescription = stringResource(Res.string.widget_previous),
            size = LOCK_SKIP_SIZE,
            touchSize = LOCK_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            direction = -1,
            onClick = onPrevious,
            haptic = Haptic.SkipPrevious,
        )
        if (isLoading && !isPlaying) {
            Box(Modifier.size(LOCK_TOUCH_SIZE), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
            }
        } else {
            TransportGlyph(
                icon = if (isPlaying) Res.drawable.ic_player_pause else Res.drawable.ic_player_play,
                altIcon = if (isPlaying) Res.drawable.ic_player_play else Res.drawable.ic_player_pause,
                contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                size = LOCK_PLAY_SIZE,
                touchSize = LOCK_TOUCH_SIZE,
                onClick = onPlayPause,
                haptic = if (isPlaying) Haptic.Pause else Haptic.Resume,
            )
        }
        TransportGlyph(
            icon = Res.drawable.ic_player_next,
            contentDescription = stringResource(Res.string.widget_next),
            size = LOCK_SKIP_SIZE,
            touchSize = LOCK_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            direction = 1,
            onClick = onNext,
            enabled = hasNext,
            haptic = Haptic.SkipNext,
        )
        // The main player's own lyrics button: dodged into the cover, and lit
        // while the lyrics are up.
        BottomGlyph(
            icon = ZenithIcons.LyricsQuote,
            contentDescription = stringResource(if (lyricsOpen) Res.string.close_lyrics else Res.string.open_lyrics),
            onClick = onToggleLyrics,
            highlighted = lyricsOpen,
            vibrant = true,
        )
    }
}

/**
 * The main player's sideways skip, for the lock screen: the credits slide with
 * the finger, and a drag past the threshold settles the slide and changes the track.
 */
@Stable
class LockScreenTrackSwipe internal constructor(private val scope: CoroutineScope) {
    internal val dragOffsetPx = Animatable(0f)
    private var currentVideoId: String? = null
    internal var dragActive by mutableStateOf(false)

    internal fun observe(song: Song) {
        if (currentVideoId != null && currentVideoId != song.videoId) {
            scope.launch { dragOffsetPx.snapTo(0f) }
        }
        currentVideoId = song.videoId
    }

    internal fun dragBy(totalPx: Float) {
        scope.launch { dragOffsetPx.snapTo(totalPx * 0.55f) }
    }

    internal fun finishDrag(next: Boolean, action: () -> Unit, reduceAnimation: Boolean) {
        dragActive = false
        val target = if (next) -140f else 140f
        scope.launch {
            if (!reduceAnimation) {
                dragOffsetPx.animateTo(target, tween(130, easing = FastOutSlowInEasing))
            }
            action()
            if (!reduceAnimation) {
                dragOffsetPx.snapTo(-target * 0.6f)
                dragOffsetPx.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 420f))
            } else {
                dragOffsetPx.snapTo(0f)
            }
        }
    }

    internal fun cancelDrag(reduceAnimation: Boolean) {
        dragActive = false
        scope.launch {
            if (reduceAnimation) {
                dragOffsetPx.snapTo(0f)
            } else {
                dragOffsetPx.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 420f))
            }
        }
    }

    internal fun clear() {
        dragActive = false
    }
}

@Composable
fun rememberLockScreenTrackSwipe(song: Song): LockScreenTrackSwipe {
    val scope = rememberCoroutineScope()
    val swipe = remember(scope) { LockScreenTrackSwipe(scope) }
    SideEffect { swipe.observe(song) }
    DisposableEffect(swipe) { onDispose { swipe.clear() } }
    return swipe
}

/**
 * A sideways drag anywhere under this skips: left to the next track, right to
 * the one before, as on the main player. Anything under it that takes a
 * sideways drag first (the scrubber) keeps it.
 */
@Composable
fun Modifier.lockScreenTrackSwipe(
    swipe: LockScreenTrackSwipe,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
): Modifier {
    val haptics = rememberHaptics()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    val release by rememberUpdatedState { total: Float ->
        when {
            total <= -threshold && hasNext -> {
                haptics.play(Haptic.SkipNext)
                swipe.finishDrag(next = true, action = onNext, reduceAnimation = reduceAnimation)
            }
            total >= threshold && hasPrevious -> {
                haptics.play(Haptic.SkipPrevious)
                swipe.finishDrag(next = false, action = onPrevious, reduceAnimation = reduceAnimation)
            }
            else -> swipe.cancelDrag(reduceAnimation = reduceAnimation)
        }
    }
    val canSwipe = hasPrevious || hasNext
    return pointerInput(swipe, canSwipe) {
        if (!canSwipe) return@pointerInput
        var total = 0f
        var accepted = false
        detectHorizontalDragGestures(
            onDragStart = {
                total = 0f
                accepted = true
                swipe.dragActive = true
            },
            onDragCancel = { if (accepted) swipe.cancelDrag(reduceAnimation = reduceAnimation) },
            onDragEnd = { if (accepted) release(total) },
            onHorizontalDrag = { change, delta ->
                if (!accepted) return@detectHorizontalDragGestures
                change.consume()
                total += delta
                swipe.dragBy(total)
            },
        )
    }
}

/**
 * The clip the main player would play for [this] in a window [windowWidth]
 * wide — the tall rendition where it runs full-window — so the lock screen
 * asks for the same file and the canvas cache serves it, rather than a second
 * rendition coming over the network.
 */
fun CanvasArtwork.lockScreenRendition(windowWidth: Dp): CanvasArtwork {
    val tall = portraitUrl
    return if (tall != null && playerFillsWindow(windowWidth)) {
        copy(url = tall, fallbackUrl = url, portraitUrl = null)
    } else {
        this
    }
}

/**
 * The main player's own cover request for [artworkUrl]: the same URL and size,
 * so the lock screen reuses the decode the player already holds instead of
 * fetching it again.
 */
fun lockScreenCoverRequest(context: Context, artworkUrl: String?): ImageRequest.Builder =
    ImageRequest.Builder(context)
        .data(artworkUrl.artworkAt(ART_PX))
        .size(ART_PX)

/**
 * The main player's lyrics panel, for the lock screen: the same lines, sweep,
 * glow and spacing, following [position] through the listener's lyric offset,
 * and a tap on a line seeks to it. Nothing to reveal by tapping here, so the
 * panel is told its controls are already open.
 */
@Composable
fun LockScreenLyrics(
    lines: List<LyricLine>?,
    trackKey: String,
    /** The lookup for this track is still running. */
    looking: Boolean,
    position: PlaybackPosition,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    /** Where the sung line sits from the panel's top: below whatever fade is laid over it. */
    focusTop: Dp,
    modifier: Modifier = Modifier,
) {
    val playhead = rememberLyricPlayhead(position)
    val offsetMs by PlayerSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    LyricsPanel(
        lines = lines.orEmpty(),
        trackKey = trackKey,
        playhead = playhead,
        looking = looking,
        isPlaying = isPlaying && position.advancing,
        onSeekToLine = { onSeek(adjustedLyricsSeekTarget(it, offsetMs)) },
        controlsOpen = true,
        onRevealControls = {},
        onHideControls = {},
        focusTop = focusTop,
        modifier = modifier,
    )
}

/**
 * The transport at card size, in the main player's proportions: play/pause
 * 74dp beside 53dp skips there, so 1.4 times the skips here too. The skips
 * are also drawn a little flatter than wide, which a play glyph at their size
 * would never make up for.
 */
private val LOCK_SKIP_SIZE = 37.dp
private val LOCK_PLAY_SIZE = 52.dp
private val LOCK_TOUCH_SIZE = 56.dp
