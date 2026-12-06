package com.yomidroid.config

import android.content.Context

/** Settings for the Kaku-style capture box (Tesseract OCR on a user-placed box). */
data class KakuBoxConfig(
    val enabled: Boolean = true,
    /** OCR automatically when you let go after moving/resizing a small box (Kaku's "instant mode"). */
    val instantMode: Boolean = false,
    /** Black-and-white filter before recognition (Kaku's "image filter"). */
    val binarize: Boolean = false,
    val threshold: Int = 128,
    /** 0 = auto from box shape, 1 = horizontal, 2 = vertical. */
    val direction: Int = 0
)

class KakuBoxConfigManager(context: Context) {
    private val prefs = context.getSharedPreferences("kaku_box_config", Context.MODE_PRIVATE)

    fun getConfig() = KakuBoxConfig(
        enabled = prefs.getBoolean("enabled", true),
        instantMode = prefs.getBoolean("instant_v2", false),
        binarize = prefs.getBoolean("binarize_v2", false),
        threshold = prefs.getInt("threshold", 128),
        direction = prefs.getInt("direction", 0)
    )

    fun saveConfig(c: KakuBoxConfig) {
        prefs.edit()
            .putBoolean("enabled", c.enabled)
            .putBoolean("instant_v2", c.instantMode)
            .putBoolean("binarize_v2", c.binarize)
            .putInt("threshold", c.threshold.coerceIn(1, 254))
            .putInt("direction", c.direction)
            .apply()
    }
}
