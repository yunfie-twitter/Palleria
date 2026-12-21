package com.yunfie.illustia

import com.yunfie.illustia.ui.components.AppHapticEffect
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UIImpactFeedbackStyleHeavy
import platform.UIKit.UIImpactFeedbackStyleLight
import platform.UIKit.UIImpactFeedbackStyleMedium
import platform.UIKit.UIImpactFeedbackStyleRigid
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UINotificationFeedbackTypeError
import platform.UIKit.UINotificationFeedbackTypeSuccess
import platform.UIKit.UINotificationFeedbackTypeWarning
import platform.UIKit.UISelectionFeedbackGenerator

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
        AppHapticEffect.Click -> impact(UIImpactFeedbackStyleLight)
        AppHapticEffect.Toggle -> UISelectionFeedbackGenerator().selectionChanged()
        AppHapticEffect.Success -> notification(UINotificationFeedbackTypeSuccess)
        AppHapticEffect.Error -> notification(UINotificationFeedbackTypeError)
        AppHapticEffect.BookmarkBurst -> impact(UIImpactFeedbackStyleMedium)
        AppHapticEffect.BoundaryLimit -> notification(UINotificationFeedbackTypeWarning)
        AppHapticEffect.ThresholdSnap -> impact(UIImpactFeedbackStyleRigid)
        AppHapticEffect.WheelTick -> impact(UIImpactFeedbackStyleLight)
        AppHapticEffect.Peek -> impact(UIImpactFeedbackStyleLight)
        AppHapticEffect.Dismiss -> impact(UIImpactFeedbackStyleHeavy)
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
