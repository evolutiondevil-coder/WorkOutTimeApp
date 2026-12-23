package bg.evolution.ritam.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp

/** The scopes that let something on one screen grow into the next screen. */
@OptIn(ExperimentalSharedTransitionApi::class)
class SharedScopes(val transition: SharedTransitionScope, val content: AnimatedVisibilityScope)

/** Null where screens aren't changed by the app's root (tests, previews): then nothing is shared. */
val LocalShared = staticCompositionLocalOf<SharedScopes?> { null }

/**
 * A card that opens into the screen with the same [key], and that the screen closes back into.
 * The card and the screen both carry this modifier, each with its own [corner].
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.opensInto(key: String, corner: Dp): Modifier = composed {
    val shared = LocalShared.current ?: return@composed this
    with(shared.transition) {
        this@composed.sharedBounds(
            rememberSharedContentState(key),
            shared.content,
            enter = fadeIn(tween(220, 60)),
            exit = fadeOut(tween(200)),
            boundsTransform = { _: Rect, _: Rect -> spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow) },
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(corner)),
        )
    }
}
