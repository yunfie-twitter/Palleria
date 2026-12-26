package com.yunfie.illustia.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/**
 * Shared-element wiring for the artwork card to detail transition.
 *
 * The two halves of a shared element live in different Navigation3 entries, so the
 * [SharedTransitionScope] comes from around the nav host while the [AnimatedVisibilityScope]
 * belongs to whichever entry is currently composing. Both are carried in composition locals so
 * grids and cards stay unaware of the feature and keep their existing signatures. Everything is
 * null when the feature is off, and [sharedArtworkElement] then returns the modifier untouched,
 * which leaves the default transition exactly as before.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalNavSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/**
 * Supplied per Navigation3 entry, because the animated visibility scope exists only inside the
 * entry that Navigation3 is currently animating.
 */
val LocalNavEntryAnimatedVisibilityScope =
    compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * True for rows that must keep the previous slide animation, such as the related artworks under a
 * detail page. Those cards open a page that already shows that artwork, so growing a small row into
 * the hero image would read as a different move from the rest of the page.
 */
val LocalSuppressSharedArtworkTransition = compositionLocalOf { false }

/**
 * The key both the card thumbnail and the detail image register under. Keying on the artwork id
 * rather than a composable instance is what lets the two screens match up.
 */
fun sharedArtworkKey(illustId: Long): String = "artwork-image-$illustId"

/**
 * True while a card-to-detail shared element flight is still running.
 *
 * The progressive quality placeholder is suppressed during the flight: the card bitmap the
 * shared element is already showing is a better underlay than a second, lower-tier request that
 * would replace it for a frame, and drawing both makes the image look like it steps down in
 * quality while it grows.
 */
val LocalArtworkTransitionInFlight = staticCompositionLocalOf { false }

/**
 * Marks this element as the artwork image for [illustId]. Returns the modifier unchanged when the
 * feature is off or suppressed, so callers need no branching of their own.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedArtworkElement(illustId: Long): Modifier {
    val scope = LocalNavSharedTransitionScope.current
    val visibilityScope = LocalNavEntryAnimatedVisibilityScope.current
    val suppressed = LocalSuppressSharedArtworkTransition.current
    if (scope == null || visibilityScope == null || suppressed) return this
    return with(scope) {
        sharedElement(
            sharedContentState = rememberSharedContentState(key = sharedArtworkKey(illustId)),
            animatedVisibilityScope = visibilityScope,
        )
    }
}

/**
 * The key the card panel and the detail hero panel register under, separate from the image key
 * so the panel (background, rounded corners, badges frame) can grow independently of the bitmap
 * that flies inside it. This is the container half of a "card unfolds into the page" move.
 */
fun sharedCardBoundsKey(illustId: Long): String = "artwork-bounds-$illustId"

/**
 * Convergence spring for the card-to-page bounds flight, mirroring the reference's critical-damped
 * spring: no bounce, quick settle, and — the reason it is a spring rather than a tween — the
 * growth can carry its current velocity and turn smoothly if the user navigates back mid-flight.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
private val sharedCardBoundsSpec: FiniteAnimationSpec<androidx.compose.ui.geometry.Rect> =
    spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 450f,
    )

@OptIn(ExperimentalSharedTransitionApi::class)
private val sharedCardBoundsTransform: BoundsTransform
    get() = BoundsTransform { _, _ -> sharedCardBoundsSpec }

/**
 * Marks this element as the artwork card panel for [illustId] so it unfolds into the detail page
 * as a shared-bound container while the image itself flies via [sharedArtworkElement]. Returns the
 * modifier unchanged when the feature is off or suppressed, so callers need no branching.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedCardBounds(illustId: Long): Modifier {
    val scope = LocalNavSharedTransitionScope.current
    val visibilityScope = LocalNavEntryAnimatedVisibilityScope.current
    val suppressed = LocalSuppressSharedArtworkTransition.current
    if (scope == null || visibilityScope == null || suppressed) return this
    return with(scope) {
        sharedBounds(
            sharedContentState = rememberSharedContentState(key = sharedCardBoundsKey(illustId)),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = sharedCardBoundsTransform,
        )
    }
}
