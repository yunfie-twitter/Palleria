package com.yunfie.illustia

/** JVM(デスクトップ) ではライフサイクルを持たない素のクラスとして振る舞う。 */
actual abstract class PlatformViewModel actual constructor() {
    protected actual open fun onCleared() {}
}
