package com.nevoit.cirro.data

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import com.nevoit.material.theme.PaletteAccent
import com.nevoit.material.theme.tokens.Amber500
import com.nevoit.material.theme.tokens.Blue500
import com.nevoit.material.theme.tokens.Cyan500
import com.nevoit.material.theme.tokens.Emerald500
import com.nevoit.material.theme.tokens.Fuchsia500
import com.nevoit.material.theme.tokens.Green500
import com.nevoit.material.theme.tokens.Indigo500
import com.nevoit.material.theme.tokens.Lime500
import com.nevoit.material.theme.tokens.Orange500
import com.nevoit.material.theme.tokens.Pink500
import com.nevoit.material.theme.tokens.Purple500
import com.nevoit.material.theme.tokens.Sky500
import com.nevoit.material.theme.tokens.Teal500
import com.nevoit.material.theme.tokens.Violet500
import com.nevoit.material.theme.tokens.Yellow500
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LyricsTypeface(val displayName: String) {
    Inter("Inter"),
    System("系统字体"),
    Serif("衬线体"),
    Monospace("等宽体"),
}

enum class AccentColor(val displayName: String, val color: Color) {
    /** The palette's own accent, so the picker can restore the look the app ships with. */
    Default("默认", PaletteAccent),
    Orange("橙色", Orange500),
    Amber("琥珀", Amber500),
    Yellow("黄色", Yellow500),
    Lime("青柠", Lime500),
    Green("绿色", Green500),
    Emerald("翡翠", Emerald500),
    Teal("青色", Teal500),
    Cyan("天青", Cyan500),
    Sky("天蓝", Sky500),
    Blue("蓝色", Blue500),
    Indigo("靛蓝", Indigo500),
    Violet("紫罗兰", Violet500),
    Purple("紫色", Purple500),
    Fuchsia("品红", Fuchsia500),
    Pink("粉色", Pink500),
}

enum class PlayerControlStyle(val displayName: String) {
    Default("默认"),
    Immersive("沉浸"),
}

class UiSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("cirro_ui", Context.MODE_PRIVATE)
    private val _listBlurEnabled = MutableStateFlow(preferences.getBoolean(KeyListBlur, true))
    val listBlurEnabled = _listBlurEnabled.asStateFlow()
    private val _lyricsBlurEnabled = MutableStateFlow(preferences.getBoolean(KeyLyricsBlur, true))
    val lyricsBlurEnabled = _lyricsBlurEnabled.asStateFlow()
    private val _lyricsWaitForBackgroundVocals = MutableStateFlow(
        preferences.getBoolean(KeyLyricsWaitForBackgroundVocals, false),
    )
    val lyricsWaitForBackgroundVocals = _lyricsWaitForBackgroundVocals.asStateFlow()
    private val _fluidBackgroundBlurDisabled = MutableStateFlow(preferences.getBoolean(KeyFluidBackgroundBlurDisabled, false))
    val fluidBackgroundBlurDisabled = _fluidBackgroundBlurDisabled.asStateFlow()
    private val _continuousTransitionsEnabled =
        MutableStateFlow(preferences.getBoolean(KeyContinuousTransitions, true))
    val continuousTransitionsEnabled = _continuousTransitionsEnabled.asStateFlow()
    private val _librarySorts = MutableStateFlow(LibrarySortPage.entries.associateWith { page ->
        val field = LibrarySortField.entries.firstOrNull {
            it.name == preferences.getString("library_sort_${page.name}_field", null)
        } ?: LibrarySort().field
        val sort = LibrarySort(
            field = field.takeUnless { it == LibrarySortField.Album && page != LibrarySortPage.Songs }
                ?: LibrarySortField.Name,
        )
        sort.copy(
            descending = preferences.getBoolean("library_sort_${page.name}_descending", sort.descending),
        )
    })
    val librarySorts = _librarySorts.asStateFlow()
    private val _lyricsFontScale = MutableStateFlow(
        // The old size menu never affected rendering, so its entries all keep the existing 1x size.
        LyricsFontScale.snap(preferences.getFloat(KeyLyricsFontScale, LyricsFontScale.Default)),
    )
    val lyricsFontScale = _lyricsFontScale.asStateFlow()
    private val _lyricsTypeface = MutableStateFlow(
        LyricsTypeface.entries.firstOrNull {
            it.name == preferences.getString(KeyLyricsTypeface, null)
        } ?: LyricsTypeface.Inter,
    )
    val lyricsTypeface = _lyricsTypeface.asStateFlow()
    private val _accentColor = MutableStateFlow(
        AccentColor.entries.firstOrNull {
            it.name == preferences.getString(KeyAccentColor, null)
        } ?: AccentColor.Default,
    )
    val accentColor = _accentColor.asStateFlow()
    private val _dynamicAccentEnabled = MutableStateFlow(preferences.getBoolean(KeyDynamicAccent, false))
    val dynamicAccentEnabled = _dynamicAccentEnabled.asStateFlow()
    private val _playerControlStyle = MutableStateFlow(
        PlayerControlStyle.entries.firstOrNull {
            it.name == preferences.getString(KeyPlayerControlStyle, null)
        } ?: PlayerControlStyle.Default,
    )
    val playerControlStyle = _playerControlStyle.asStateFlow()
    private val _vinylArtworkEnabled = MutableStateFlow(preferences.getBoolean(KeyVinylArtwork, false))
    val vinylArtworkEnabled = _vinylArtworkEnabled.asStateFlow()

    fun setListBlurEnabled(enabled: Boolean) {
        if (enabled == _listBlurEnabled.value) return
        preferences.edit { putBoolean(KeyListBlur, enabled) }
        _listBlurEnabled.value = enabled
    }

    fun setLyricsBlurEnabled(enabled: Boolean) {
        if (enabled == _lyricsBlurEnabled.value) return
        preferences.edit { putBoolean(KeyLyricsBlur, enabled) }
        _lyricsBlurEnabled.value = enabled
    }

    fun setLyricsWaitForBackgroundVocals(enabled: Boolean) {
        if (enabled == _lyricsWaitForBackgroundVocals.value) return
        preferences.edit { putBoolean(KeyLyricsWaitForBackgroundVocals, enabled) }
        _lyricsWaitForBackgroundVocals.value = enabled
    }

    fun setFluidBackgroundBlurDisabled(disabled: Boolean) {
        if (disabled == _fluidBackgroundBlurDisabled.value) return
        preferences.edit { putBoolean(KeyFluidBackgroundBlurDisabled, disabled) }
        _fluidBackgroundBlurDisabled.value = disabled
    }

    fun setLibrarySort(page: LibrarySortPage, sort: LibrarySort) {
        if (_librarySorts.value[page] == sort) return
        preferences.edit {
            putString("library_sort_${page.name}_field", sort.field.name)
            putBoolean("library_sort_${page.name}_descending", sort.descending)
        }
        _librarySorts.value = _librarySorts.value + (page to sort)
    }

    fun setContinuousTransitionsEnabled(enabled: Boolean) {
        if (enabled == _continuousTransitionsEnabled.value) return
        preferences.edit { putBoolean(KeyContinuousTransitions, enabled) }
        _continuousTransitionsEnabled.value = enabled
    }

    fun setLyricsFontScale(scale: Float) {
        val snapped = LyricsFontScale.snap(scale)
        if (snapped == _lyricsFontScale.value) return
        preferences.edit { putFloat(KeyLyricsFontScale, snapped) }
        _lyricsFontScale.value = snapped
    }

    fun setLyricsTypeface(typeface: LyricsTypeface) {
        if (typeface == _lyricsTypeface.value) return
        preferences.edit { putString(KeyLyricsTypeface, typeface.name) }
        _lyricsTypeface.value = typeface
    }

    fun setAccentColor(color: AccentColor) {
        if (color == _accentColor.value) return
        preferences.edit { putString(KeyAccentColor, color.name) }
        _accentColor.value = color
    }

    fun setDynamicAccentEnabled(enabled: Boolean) {
        if (enabled == _dynamicAccentEnabled.value) return
        preferences.edit { putBoolean(KeyDynamicAccent, enabled) }
        _dynamicAccentEnabled.value = enabled
    }

    fun setPlayerControlStyle(style: PlayerControlStyle) {
        if (style == _playerControlStyle.value) return
        preferences.edit { putString(KeyPlayerControlStyle, style.name) }
        _playerControlStyle.value = style
    }

    fun setVinylArtworkEnabled(enabled: Boolean) {
        if (enabled == _vinylArtworkEnabled.value) return
        preferences.edit { putBoolean(KeyVinylArtwork, enabled) }
        _vinylArtworkEnabled.value = enabled
    }

    private companion object {
        const val KeyListBlur = "list_blur_enabled"
        const val KeyLyricsBlur = "lyrics_blur_enabled"
        const val KeyLyricsWaitForBackgroundVocals = "lyrics_wait_for_background_vocals"
        const val KeyFluidBackgroundBlurDisabled = "fluid_background_blur_disabled"
        const val KeyContinuousTransitions = "continuous_transitions_enabled"
        const val KeyLyricsFontScale = "lyrics_font_scale"
        const val KeyLyricsTypeface = "lyrics_typeface"
        const val KeyAccentColor = "accent_color"
        const val KeyDynamicAccent = "dynamic_accent_enabled"
        const val KeyPlayerControlStyle = "player_control_style"
        const val KeyVinylArtwork = "vinyl_artwork_enabled"
    }
}
