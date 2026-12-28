package com.alireza.azkeyboard

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import org.json.JSONArray

/**
 * All persisted state for AZ Key.
 *
 * Privacy contract: typed text is NEVER stored here. The only user content kept
 * on disk is what the user explicitly saved themselves (quick phrases) plus the
 * list of recently used emojis. No network, no analytics, no logging.
 */
object Prefs {
    private const val FILE = "azkey_prefs"

    const val THEME_SYSTEM = 0
    const val THEME_LIGHT = 1
    const val THEME_DARK = 2

    fun sp(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var themeMode: Int
        get() = _sp.getInt("theme_mode", THEME_SYSTEM)
        set(v) = _sp.edit().putInt("theme_mode", v).apply()

    var accentIndex: Int
        get() = _sp.getInt("accent", 0)
        set(v) = _sp.edit().putInt("accent", v).apply()

    /** 0 = small, 1 = medium, 2 = large */
    var keySize: Int
        get() = _sp.getInt("key_size", 1)
        set(v) = _sp.edit().putInt("key_size", v).apply()

    var vibration: Boolean
        get() = _sp.getBoolean("vibration", true)
        set(v) = _sp.edit().putBoolean("vibration", v).apply()

    var sound: Boolean
        get() = _sp.getBoolean("sound", false)
        set(v) = _sp.edit().putBoolean("sound", v).apply()

    var numberRow: Boolean
        get() = _sp.getBoolean("number_row", false)
        set(v) = _sp.edit().putBoolean("number_row", v).apply()

    /** true = Persian digits (۱۲۳), false = Latin digits (123) */
    var persianDigits: Boolean
        get() = _sp.getBoolean("persian_digits", true)
        set(v) = _sp.edit().putBoolean("persian_digits", v).apply()

    var keyBorder: Boolean
        get() = _sp.getBoolean("key_border", true)
        set(v) = _sp.edit().putBoolean("key_border", v).apply()

    /** Last used language: "fa" or "en". Not typed content. */
    var language: String
        get() = _sp.getString("language", "fa") ?: "fa"
        set(v) = _sp.edit().putString("language", v).apply()

    // ---- Quick phrases (explicitly saved by the user) ----

    fun phrases(): MutableList<String> {
        if (!_sp.contains("phrases")) {
            val defaults = mutableListOf("سلام 👋", "ممنونم 🙏", "چشم", "حله 👍")
            savePhrases(defaults)
            return defaults
        }
        return try {
            val arr = JSONArray(_sp.getString("phrases", "[]"))
            MutableList(arr.length()) { arr.optString(it) }.filter { it.isNotEmpty() }
                .toMutableList()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun savePhrases(list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        _sp.edit().putString("phrases", arr.toString()).apply()
    }

    // ---- Recent emojis (emoji characters only) ----

    fun recentEmojis(): MutableList<String> = try {
        val arr = JSONArray(_sp.getString("recent_emoji", "[]"))
        MutableList(arr.length()) { arr.optString(it) }.filter { it.isNotEmpty() }
            .toMutableList()
    } catch (e: Exception) {
        mutableListOf()
    }

    fun pushRecentEmoji(emoji: String) {
        val list = recentEmojis()
        list.remove(emoji)
        list.add(0, emoji)
        val trimmed = list.take(32)
        val arr = JSONArray()
        trimmed.forEach { arr.put(it) }
        _sp.edit().putString("recent_emoji", arr.toString()).apply()
    }

    private lateinit var _sp: SharedPreferences

    fun init(ctx: Context) {
        if (!::_sp.isInitialized) _sp = sp(ctx.applicationContext)
    }
}

/** Accent color choices, selectable in settings. */
data class Accent(val nameFa: String, val light: Int, val dark: Int)

object Accents {
    val all = listOf(
        Accent("بنفش", Color.parseColor("#6D28D9"), Color.parseColor("#A78BFA")),
        Accent("فیروزه‌ای", Color.parseColor("#0F766E"), Color.parseColor("#2DD4BF")),
        Accent("کهربایی", Color.parseColor("#B45309"), Color.parseColor("#FBBF24")),
        Accent("رز", Color.parseColor("#BE123C"), Color.parseColor("#FB7185")),
        Accent("آبی", Color.parseColor("#1D4ED8"), Color.parseColor("#60A5FA"))
    )
}

/** Resolved colors for one theme + accent combination. */
data class Palette(
    val dark: Boolean,
    val bg: Int,
    val keyBg: Int,
    val keyPressed: Int,
    val specialBg: Int,
    val specialPressed: Int,
    val text: Int,
    val subText: Int,
    val border: Int,
    val accent: Int,
    val onAccent: Int,
    val cardBg: Int
)

object Palettes {
    fun resolve(ctx: Context): Palette {
        Prefs.init(ctx)
        val systemDark =
            (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val dark = when (Prefs.themeMode) {
            Prefs.THEME_LIGHT -> false
            Prefs.THEME_DARK -> true
            else -> systemDark
        }
        val accentDef = Accents.all[Prefs.accentIndex.coerceIn(0, Accents.all.lastIndex)]
        return if (dark) Palette(
            dark = true,
            bg = Color.parseColor("#14171E"),
            keyBg = Color.parseColor("#272D3A"),
            keyPressed = Color.parseColor("#39414F"),
            specialBg = Color.parseColor("#1C212C"),
            specialPressed = Color.parseColor("#2B323F"),
            text = Color.parseColor("#EDF1F8"),
            subText = Color.parseColor("#9AA6BA"),
            border = Color.parseColor("#39414F"),
            accent = accentDef.dark,
            onAccent = Color.parseColor("#14171E"),
            cardBg = Color.parseColor("#1C212C")
        ) else Palette(
            dark = false,
            bg = Color.parseColor("#E9EDF4"),
            keyBg = Color.parseColor("#FFFFFF"),
            keyPressed = Color.parseColor("#DDE3EE"),
            specialBg = Color.parseColor("#D3DAE7"),
            specialPressed = Color.parseColor("#BFC9DB"),
            text = Color.parseColor("#1B2432"),
            subText = Color.parseColor("#5B6B82"),
            border = Color.parseColor("#C9D2E0"),
            accent = accentDef.light,
            onAccent = Color.WHITE,
            cardBg = Color.WHITE
        )
    }
}
