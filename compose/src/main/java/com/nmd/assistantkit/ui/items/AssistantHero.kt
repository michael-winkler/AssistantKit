package com.nmd.assistantkit.ui.items

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.nmd.assistantkit.core.Assistant
import com.nmd.assistantkit.core.AssistantIcon
import com.nmd.assistantkit.ui.AssistantItemPreviews
import com.nmd.assistantkit.ui.AssistantPreviewIcons
import com.nmd.assistantkit.ui.AssistantTheme
import com.nmd.assistantkit.ui.assistantBorderColor
import com.nmd.assistantkit.ui.assistantBrandColor
import com.nmd.assistantkit.ui.assistantOnBrandColor
import com.nmd.assistantkit.ui.assistantBrandLightColor
import com.nmd.assistantkit.ui.assistantBrandPaleColor
import com.nmd.assistantkit.ui.assistantCircleGlow
import com.nmd.assistantkit.ui.assistantSheetBackgroundColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * The mark above the greeting: a breathing core with the app's own abilities circling it.
 *
 * **What it is for.** This is the first thing anybody sees of the assistant, and before the first
 * sentence there is nothing to read - only the question "what is this?". A still logo answers that
 * with a shrug. The core breathes, and around it circle exactly the icons of the things this app
 * can actually do; whoever watches for two seconds has understood that something is on offer here,
 * without a word having been written.
 *
 * **Why the icons come from the catalogue.** They are the host app's own starter skills, not a
 * fixed set. A second app that installs the module gets its own abilities circling here - the
 * mark says what *this* assistant can do, not what some assistant can do in general.
 *
 * **Why it costs almost nothing.** Every animated value is read inside a `graphicsLayer` block, so
 * the whole thing runs on the drawing layer: no recomposition, no relayout, one frame's work per
 * frame. What turns is the position of four small boxes and the scale of one circle.
 *
 * **Why the icons stay upright.** They travel around the circle but are turned back by the same
 * angle. An icon that rotates with the orbit is upside down half the time, and a clock face on its
 * head reads as a fault rather than as motion.
 *
 * **Why the app's icon comes first.** For the first two seconds the core is the host app's own
 * mark, and then it becomes the assistant. It is a small thing and it answers the question
 * somebody arriving here actually has - not "what is an assistant" but "whose assistant is this?".
 * The screen says out loud that this is *your app* speaking before it says anything else. Which
 * mark that is comes from `AssistantHost.appIconRes`, once; without it, the launcher icon.
 *
 * @param icons The abilities to circle - up to [ORBIT_COUNT] are used. Fewer is fine; none draws
 * the core alone.
 */
@Composable
fun AssistantHero(
    icons: List<ImageVector>,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = HERO_LABEL)

    val orbit by transition.animateFloat(
        initialValue = 0f,
        targetValue = FULL_TURN,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = ORBIT_MILLIS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = ORBIT_LABEL
    )

    // Deliberately its own, slower clock: breathing that kept time with the orbit would read as one
    // mechanism rather than as two things happening at once.
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = PULSE_MILLIS, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = PULSE_LABEL
    )

    // What the host set once in `AssistantHost.appIconRes` - and if it set nothing, the app's own
    // launcher icon. That order is what keeps the module portable in both directions: it shows
    // something sensible in any app without being configured, and it shows the right thing in an
    // app whose launcher icon does not survive being shrunk into a circle. A context that cannot
    // answer at all - a preview, mostly - simply gets no handover.
    val context = LocalContext.current
    val appIcon = remember(context) {
        runCatching {
            val configured = if (Assistant.isInstalled) Assistant.host().appIconRes else null

            val drawable = configured?.let { ContextCompat.getDrawable(context, it) }
                ?: context.packageManager.getApplicationIcon(context.packageName)

            drawable.toBitmap(width = APP_ICON_PX, height = APP_ICON_PX).asImageBitmap()
        }.getOrNull()
    }

    // Saved, not merely remembered: the pane sits in a lazy list, and an item that scrolls out of
    // sight leaves the composition. Without this the app icon would flash again on every scroll
    // back up, which would stop being an introduction and start being a twitch.
    var handedOver by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(appIcon) {
        if (appIcon != null) {
            delay(HANDOVER_DELAY_MILLIS.milliseconds)
            handedOver = true
        }
    }

    val handover by animateFloatAsState(
        targetValue = if (handedOver || appIcon == null) 1f else 0f,
        animationSpec = tween(durationMillis = HANDOVER_MILLIS, easing = HandoverEasing),
        label = HANDOVER_LABEL
    )

    val orbiting = icons.take(ORBIT_COUNT)

    // Read here, not inside the drawing lambda: a `DrawScope` is no composition, and a theme
    // colour is only readable in one.
    val track = ringColor
    val chipGround = chipColor
    // Fixed white, not the sheet colour. An app's mark is usually drawn to sit on a light ground,
    // often in a dark brand colour - so on the dark theme's near-black sheet colour the first two
    // seconds of the greeting showed an empty disc. A launcher icon that brings its own background
    // covers this anyway; one that does not gets the ground it was drawn for.
    val appGround = APP_ICON_GROUND

    Box(
        // One decorative node: the greeting underneath says what this is, and a screen reader that
        // stopped at four unlabelled icons on the way there would only be delayed by them.
        modifier = modifier
            .size(AssistantHeroSize)
            .semantics {},
        contentAlignment = Alignment.Center
    ) {
        // The track the icons run on. Two rings, because one alone looks like a border: the outer
        // one carries them, the inner one only suggests depth.
        //
        // It is not there at first. The mark begins as the app and assembles itself: the ring and
        // the abilities on it arrive in the second half of the turn, once the assistant is facing
        // forwards. Drawn from the start they would have given the ending away.
        Canvas(
            modifier = Modifier
                .size(ORBIT_DIAMETER)
                .graphicsLayer { alpha = orbitAlpha(handover) }
        ) {
            val middle = size.minDimension / 2f

            drawCircle(
                color = track,
                radius = middle,
                style = Stroke(width = RING_WIDTH.toPx())
            )
            drawCircle(
                color = track.copy(alpha = INNER_RING_ALPHA),
                radius = middle - INNER_RING_GAP.toPx(),
                style = Stroke(width = RING_WIDTH.toPx())
            )
        }

        // The core.
        //
        // **It turns over.** The app's mark is on the front, the assistant on the back, and the
        // whole disc rotates half a turn: one object becoming another. A crossfade was the first
        // attempt and it read as a picture dissolving - two things, one replacing the other,
        // neither of them quite present in the middle. A turn has a direction and a moment where
        // it commits, which is what makes it read as a change rather than as a glitch.
        //
        // It dips a little as it goes, the way a card lifts off the table when it is turned, and
        // it breathes throughout on its own slower clock - all on the drawing layer, so the layout
        // around it never moves. A mark that pushed the greeting up and down twice a second would
        // be unreadable.
        Box(
            modifier = Modifier
                .size(CORE_SIZE)
                .graphicsLayer {
                    rotationY = handover * HALF_TURN

                    // Without this the perspective at 90 degrees is so steep that the disc looks
                    // folded rather than turned.
                    cameraDistance = CAMERA_DISTANCE * density

                    val breath = 1f + pulse * PULSE_SCALE
                    val dip = 1f - sin(handover * PI).toFloat() * TURN_DIP
                    scaleX = breath * dip
                    scaleY = breath * dip
                }
                .assistantCircleGlow(
                    color = assistantBrandColor.copy(alpha = CORE_GLOW_ALPHA),
                    radius = CORE_GLOW_RADIUS
                )
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            // The back: the assistant. Turned a further half turn of its own, otherwise it would
            // arrive mirrored - and a mirrored mark reads as a fault, not as a flourish.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = if (handover >= TURN_MIDPOINT) 1f else 0f
                        rotationY = HALF_TURN
                    }
                    .background(
                        Brush.linearGradient(listOf(assistantBrandColor, assistantBrandLightColor))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(CORE_ICON_SIZE),
                    tint = assistantOnBrandColor
                )
            }

            // The front: the app. On a ground of its own, because an app mark is not always drawn
            // on one - a bare logo on nothing would show the assistant's green through it and give
            // the turn away before it happens.
            if (appIcon != null) {
                Image(
                    bitmap = appIcon,
                    contentDescription = null,
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            alpha = if (handover < TURN_MIDPOINT) 1f else 0f
                        }
                        .background(appGround),
                    contentScale = ContentScale.Crop
                )
            }
        }

        orbiting.forEachIndexed { index, icon ->
            // Evenly spread, so the ring never looks like a queue.
            val start = index * (FULL_TURN / orbiting.size)

            Box(
                modifier = Modifier
                    .size(CHIP_SIZE)
                    .graphicsLayer {
                        val radians = ((start + orbit) * PI / HALF_TURN)
                        val radius = ORBIT_RADIUS.toPx()
                        translationX = (radius * cos(radians)).toFloat()
                        translationY = (radius * sin(radians)).toFloat()

                        // They arrive with the ring they run on, and swing out to it rather than
                        // appearing on it.
                        val arrival = orbitAlpha(handover)
                        alpha = arrival
                        scaleX = arrival
                        scaleY = arrival
                    }
                    .clip(CircleShape)
                    .background(chipGround)
                    // hairline: a ring around a picture, nothing to tap.
                    .border(RING_WIDTH, assistantBorderColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(CHIP_ICON_SIZE),
                    tint = assistantBrandColor
                )
            }
        }
    }
}

/** The track's colour - the brand, quiet enough to stay a track and not become a border. */
private val ringColor: Color
    @Composable
    get() = assistantBrandPaleColor.copy(alpha = RING_ALPHA)

/** The ground of a circling chip: the sheet colour, so it reads as lifted off the page. */
private val chipColor: Color
    @Composable
    get() = assistantSheetBackgroundColor

/** How many abilities circle. More than four and they stop being readable at this size. */
const val ORBIT_COUNT: Int = 4

/** The room the whole mark takes. Public, because the pane above it has to reserve exactly that. */
internal val AssistantHeroSize: Dp = 176.dp
private val ORBIT_DIAMETER: Dp = 132.dp
private val ORBIT_RADIUS: Dp = 66.dp
private val CORE_SIZE: Dp = 72.dp
private val CORE_ICON_SIZE: Dp = 30.dp
private val CORE_GLOW_RADIUS: Dp = 26.dp
private val CHIP_SIZE: Dp = 32.dp
private val CHIP_ICON_SIZE: Dp = 17.dp
private val RING_WIDTH: Dp = 1.dp
private val INNER_RING_GAP: Dp = 7.dp

/** One full turn. Slow enough to be watched, not slow enough to look stuck. */
private const val ORBIT_MILLIS = 26_000

/** One breath in or out. */
private const val PULSE_MILLIS = 2_200

/** How much the core grows. Four per cent reads as breathing; more reads as a heartbeat. */
private const val PULSE_SCALE = 0.04f

/**
 * How long the app's own icon stands there before it gives way.
 *
 * Under a second. Two seconds was the first guess and it was too long: the screen has already been
 * read by then, and the turn arrives as an afterthought rather than as the greeting it is meant to
 * be. Long enough to register whose app this is, short enough that nobody has moved on.
 */
private const val HANDOVER_DELAY_MILLIS = 900L

/** How long the change itself takes. Longer than the delay it saved, so it stays unhurried. */
private const val HANDOVER_MILLIS = 1_100

/**
 * The shape of the turn: creeps off, moves through the middle, settles.
 *
 * Not Material's standard easing, which leaves fast and slows down - that starts with a jerk, and
 * the whole point of beginning earlier is that the beginning must not be noticed as an event. Slow
 * at both ends is how something that was already there starts moving.
 */
private val HandoverEasing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

/**
 * How far into the turn the disc has to be before the back is what faces forward.
 *
 * Exactly halfway - that is where a turning disc is edge-on and neither side is visible anyway,
 * so the swap happens in the one frame where nothing can be seen of it.
 */
private const val TURN_MIDPOINT = 0.5f

/** How much the disc shrinks at the midpoint - the lift of a card being turned over. */
private const val TURN_DIP = 0.12f

/** The eye's distance from the disc, in densities. Larger is flatter. */
private const val CAMERA_DISTANCE = 16f

/** How far into the turn the ring starts to arrive. */
private const val ORBIT_ARRIVAL = 0.45f

/** The size the launcher icon is rasterised at. The core is 72dp, so this covers every density. */
private const val APP_ICON_PX = 288

/** What the app's mark stands on - the same in both themes, because a mark is drawn for one. */
private val APP_ICON_GROUND = Color.White

private const val CORE_GLOW_ALPHA = 0.40f
private const val RING_ALPHA = 0.55f
private const val INNER_RING_ALPHA = 0.5f

private const val FULL_TURN = 360f
private const val HALF_TURN = 180f

private const val HERO_LABEL = "assistant-hero"
private const val ORBIT_LABEL = "assistant-hero-orbit"
private const val PULSE_LABEL = "assistant-hero-pulse"
private const val HANDOVER_LABEL = "assistant-hero-handover"

/**
 * How far the ring and the abilities on it have arrived.
 *
 * Nothing until the disc has committed to the turn, then all the way by the end of it. Fading them
 * in from the very first frame would have shown what the mark becomes before it became it.
 */
private fun orbitAlpha(handover: Float): Float =
    ((handover - ORBIT_ARRIVAL) / (1f - ORBIT_ARRIVAL)).coerceIn(0f, 1f)

@AssistantItemPreviews
@Composable
private fun AssistantHeroPreview() {
    AssistantTheme {
        AssistantHero(
            icons = listOf(
                AssistantPreviewIcons.CLOCK.vector,
                AssistantPreviewIcons.SUN.vector,
                AssistantPreviewIcons.FOLDER.vector,
                AssistantPreviewIcons.EVENT.vector
            )
        )
    }
}