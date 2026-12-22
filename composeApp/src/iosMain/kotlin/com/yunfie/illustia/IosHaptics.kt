package com.yunfie.illustia

import com.yunfie.illustia.ui.components.AppHapticEffect
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType
import platform.UIKit.UISelectionFeedbackGenerator

/**
 * iOS のハプティクス。Android の `Vibrator` に相当する。
 *
 * 効果は `UIImpactFeedbackGenerator` / `UINotificationFeedbackGenerator` /
 * `UISelectionFeedbackGenerator` にマップする。iOS には任意の振動パターンはなく、
 * これら標準の触覚が端末に応じて最適化される。
 *
 * `UIImpactFeedbackStyle` / `UINotificationFeedbackType` は `NS_ENUM` 由来で、
 * Kotlin/Native では列挙値が同名型のメンバとして公開されるため、
 * `UIImpactFeedbackStyle.UIImpactFeedbackStyleLight` の形で参照する。
 */
@OptIn(ExperimentalForeignApi::class)
internal fun performIosHaptic(effect: AppHapticEffect) {
    when (effect) {
        AppHapticEffect.Click -> impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
        AppHapticEffect.Toggle -> UISelectionFeedbackGenerator().selectionChanged()
        AppHapticEffect.Success -> notification(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)
        AppHapticEffect.Error -> notification(UINotificationFeedbackType.UINotificationFeedbackTypeError)
        AppHapticEffect.BookmarkBurst -> impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium)
        AppHapticEffect.BoundaryLimit -> notification(UINotificationFeedbackType.UINotificationFeedbackTypeWarning)
        AppHapticEffect.ThresholdSnap -> impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleRigid)
        AppHapticEffect.WheelTick -> impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
        AppHapticEffect.Peek -> impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
        AppHapticEffect.Dismiss -> impact(UIImpactFeedbackStyle.UIImpactFeedbackStyleHeavy)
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
