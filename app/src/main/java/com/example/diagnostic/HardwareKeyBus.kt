package com.example.diagnostic

object HardwareKeyBus {
    @Volatile
    var consumeVolumeKeys: Boolean = false

    @Volatile
    var onVolumeUpPressed: (() -> Unit)? = null

    @Volatile
    var onVolumeDownPressed: (() -> Unit)? = null

    fun attach(
        onVolumeUp: () -> Unit,
        onVolumeDown: () -> Unit,
    ) {
        onVolumeUpPressed = onVolumeUp
        onVolumeDownPressed = onVolumeDown
        consumeVolumeKeys = true
    }

    fun detach() {
        consumeVolumeKeys = false
        onVolumeUpPressed = null
        onVolumeDownPressed = null
    }
}
