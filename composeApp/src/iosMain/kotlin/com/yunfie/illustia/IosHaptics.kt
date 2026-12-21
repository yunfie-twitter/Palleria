package com.yunfie.illustia

import com.yunfie.illustia.ui.components.AppHapticEffect
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UISelectionFeedbackGenerator

// UIImpactFeedbackStyle / UINotificationFeedbackType は cinterop 上 `NSInteger` の
// typealias。列挙値の cinterop 名に依存しないよう、安定した数値を直接使う。
private const val IMPACT_LIGHT: UIImpactFeedbackStyle = 0L
private const val IMPACT_MEDIUM: UIImpactFeedbackStyle = 1L
private const val IMPACT_HEAVY: UIImpactFeedbackStyle = 2L
private const val IMPACT_RIGID: UIImpactFeedbackStyle = 3L

private const val NOTIFICATION_SUCCESS: UINotificationFeedbackType = 0L
private const val NOTIFICATION_WARNING: UINotificationFeedbackType = 1L
private const val NOTIFICATION_ERROR: UINotificationFeedbackType = 2L

/**
 * iOS のハプティクス。Android の `Vibrator` に相当する。
 *
 * 効果は `UIImpactFeedbackGenerator` / `UINotificationFeedbackGenerator` /
 * `UISelectionFeedbackGenerator` にマップする。iOS には任意の振動パターンはなく、
 * これら標準の触覚が端末に応じて最適化される。
 */
@OptIn(ExperimentalForeignApi::class)
internal fun performIosHaptic(effect: AppHapticEffect) {
    when (effect) {
        AppHapticEffect.Click -> impact(IMPACT_LIGHT)
        AppHapticEffect.Toggle -> UISelectionFeedbackGenerator().selectionChanged()
        AppHapticEffect.Success -> notification(NOTIFICATION_SUCCESS)
        AppHapticEffect.Error -> notification(NOTIFICATION_ERROR)
        AppHapticEffect.BookmarkBurst -> impact(IMPACT_MEDIUM)
        AppHapticEffect.BoundaryLimit -> notification(NOTIFICATION_WARNING)
        AppHapticEffect.ThresholdSnap -> impact(IMPACT_RIGID)
        AppHapticEffect.WheelTick -> impact(IMPACT_LIGHT)
        AppHapticEffect.Peek -> impact(IMPACT_LIGHT)
        AppHapticEffect.Dismiss -> impact(IMPACT_HEAVY)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun impact(style: UIImpactFeedbackStyle) {
    UIImpactFeedbackGenerator(style = style).impactOccurred()
}

@OptIn(ExperimentalForeignApi::class)
private fun notification(type: UINotificationFeedbackType) {
    UINotificationFeedbackGenerator().notificationOccurred(type)
}
