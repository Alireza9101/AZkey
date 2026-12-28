package com.alireza.azkeyboard

enum class KeyAction {
    TEXT, SHIFT, BACKSPACE, SPACE, ENTER, LANGUAGE, SYMBOLS, SYMBOLS2, LETTERS, EMOJI
}

enum class KeyStyle { NORMAL, SPECIAL, ACCENT }

data class Key(
    val label: String,
    val text: String = label,
    val action: KeyAction = KeyAction.TEXT,
    val weight: Float = 1f,
    val alternates: List<String> = emptyList(),
    val style: KeyStyle = KeyStyle.NORMAL,
    val textSizeSp: Float = 19f
)

object Layouts {
    const val ZWNJ = "\u200C"

    private fun k(label: String, vararg alt: String) =
        Key(label, alternates = alt.toList())

    // ---------------- Persian ----------------
    // Standard ISIRI arrangement; all 32 Persian letters on the base layer.
    private val faRow1 = listOf(
        k("ض", "ؤ", "ّ"), k("ص", "ئ"), k("ث", "أ"), k("ق", "إ"), k("ف", "آ"),
        k("غ", "ة"), k("ع", "ك"), k("ه", "ة", "ۀ"), k("خ", "ى"), k("ح", "ء"),
        k("ج", "ٔ"), k("چ")
    )
    private val faRow2 = listOf(
        k("ش"), k("س"), k("ی", "ي", "ى", "ئ"), k("ب"), k("ل"),
        k("ا", "آ", "أ", "إ", "ٱ"), k("ت", "ة"), k("ن"), k("م"),
        k("ک", "ك"), k("گ")
    )
    private val faRow3 = listOf(
        k("ظ"), k("ط"), k("ز", "ژ"), k("ر"), k("ذ"), k("د"),
        k("پ"), k("و", "ؤ"), k("ژ")
    )
    /** Persian shift layer: Arabic variants + diacritics. */
    private val faShift = mapOf(
        "ض" to "ؤ", "ص" to "ئ", "ث" to "أ", "ق" to "إ", "ف" to "آ", "غ" to "ة",
        "ع" to "ك", "ه" to "ي", "خ" to "ى", "ح" to "ۀ", "ج" to "ء", "چ" to "ٔ",
        "ش" to "ّ", "س" to "ً", "ی" to "ي", "ب" to "ٌ", "ل" to "ٍ", "ا" to "آ",
        "ت" to "َ", "ن" to "ُ", "م" to "ِ", "ک" to "ك", "گ" to "ْ",
        "ظ" to "ٰ", "ط" to "ٱ", "ز" to "ژ", "ر" to "ڕ", "ذ" to "ٰ",
        "د" to "ـ", "پ" to "٬", "و" to "ؤ", "ژ" to "ز"
    )

    // ---------------- English ----------------
    private val enRow1 = listOf(
        k("q", "1"), k("w", "2"), k("e", "3", "é", "è", "ê"), k("r", "4"),
        k("t", "5"), k("y", "6", "ý"), k("u", "7", "ú", "ù", "ü"), k("i", "8", "í", "ì"),
        k("o", "9", "ó", "ò", "ö"), k("p", "0")
    )
    private val enRow2 = listOf(
        k("a", "á", "à", "â", "ä", "ã", "å"), k("s", "ß", "ś"), k("d"),
        k("f"), k("g"), k("h"), k("j"), k("k"), k("l", "ł")
    )
    private val enRow3 = listOf(
        k("z", "ž"), k("x"), k("c", "ç", "ć"), k("v"), k("b"),
        k("n", "ñ"), k("m")
    )

    fun digitRow(persian: Boolean): List<Key> {
        val digits = if (persian) listOf("۱", "۲", "۳", "۴", "۵", "۶", "۷", "۸", "۹", "۰")
        else listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        val latin = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        val fa = listOf("۱", "۲", "۳", "۴", "۵", "۶", "۷", "۸", "۹", "۰")
        return digits.mapIndexed { i, d ->
            Key(d, alternates = listOf(if (persian) latin[i] else fa[i]))
        }
    }

    fun letterRows(lang: String, shifted: Boolean, enterLabel: String): List<List<Key>> {
        val shiftKey = Key(
            if (shifted) "⇪" else "⇧", action = KeyAction.SHIFT,
            weight = 1.5f, style = if (shifted) KeyStyle.ACCENT else KeyStyle.SPECIAL,
            textSizeSp = 18f
        )
        val backspace = Key(
            "⌫", action = KeyAction.BACKSPACE, weight = 1.5f,
            style = KeyStyle.SPECIAL, textSizeSp = 20f
        )
        return if (lang == "fa") {
            fun mapRow(row: List<Key>) = row.map { key ->
                if (shifted) {
                    val s = faShift[key.label] ?: key.label
                    Key(s, alternates = listOf(key.label) + key.alternates)
                } else key
            }
            listOf(
                mapRow(faRow1),
                mapRow(faRow2),
                listOf(shiftKey) + mapRow(faRow3) + listOf(backspace),
                bottomRow(lang, enterLabel)
            )
        } else {
            fun mapRow(row: List<Key>) = row.map { key ->
                if (shifted) Key(
                    key.label.uppercase(),
                    alternates = key.alternates.map {
                        if (it.length == 1 && it[0].isLetter()) it.uppercase() else it
                    }
                ) else key
            }
            listOf(
                mapRow(enRow1),
                mapRow(enRow2),
                listOf(shiftKey) + mapRow(enRow3) + listOf(backspace),
                bottomRow(lang, enterLabel)
            )
        }
    }

    private fun bottomRow(lang: String, enterLabel: String): List<Key> {
        val fa = lang == "fa"
        return listOf(
            Key(
                if (fa) "?۱۲۳" else "?123", action = KeyAction.SYMBOLS, weight = 1.4f,
                style = KeyStyle.SPECIAL, textSizeSp = 15f
            ),
            Key(
                "😀", action = KeyAction.EMOJI, weight = 1f,
                style = KeyStyle.SPECIAL, textSizeSp = 18f
            ),
            Key(
                if (fa) "EN" else "فا", action = KeyAction.LANGUAGE, weight = 1.1f,
                style = KeyStyle.SPECIAL, textSizeSp = 15f
            ),
            Key(
                if (fa) "،" else ",", weight = 0.9f,
                alternates = if (fa) listOf("؛", "؟", "…") else listOf(";", ":", "'")
            ),
            Key(
                if (fa) "فاصله" else "space", text = " ", action = KeyAction.SPACE,
                weight = 3.2f, textSizeSp = 14f
            ),
            if (fa) Key(
                "نیم‌فاصله", text = ZWNJ, weight = 1.3f, textSizeSp = 12f,
                style = KeyStyle.SPECIAL
            ) else Key(".", weight = 0.9f, alternates = listOf("!", "?", "…")),
            Key(
                enterLabel, action = KeyAction.ENTER, weight = 1.5f,
                style = KeyStyle.ACCENT, textSizeSp = 18f
            )
        )
    }

    // ---------------- Symbols ----------------
    fun symbolRows(page: Int, lang: String, persianDigits: Boolean, enterLabel: String):
        List<List<Key>> {
        val backspace = Key(
            "⌫", action = KeyAction.BACKSPACE, weight = 1.5f,
            style = KeyStyle.SPECIAL, textSizeSp = 20f
        )
        val bottom = listOf(
            Key(
                if (lang == "fa") "الفبا" else "ABC", action = KeyAction.LETTERS,
                weight = 1.6f, style = KeyStyle.SPECIAL, textSizeSp = 15f
            ),
            Key(
                if (page == 1) "=\\<" else "?123",
                action = if (page == 1) KeyAction.SYMBOLS2 else KeyAction.SYMBOLS,
                weight = 1.3f, style = KeyStyle.SPECIAL, textSizeSp = 15f
            ),
            Key(
                if (lang == "fa") "فاصله" else "space", text = " ",
                action = KeyAction.SPACE, weight = 3.4f, textSizeSp = 14f
            ),
            Key(
                enterLabel, action = KeyAction.ENTER, weight = 1.6f,
                style = KeyStyle.ACCENT, textSizeSp = 18f
            )
        )
        return if (page == 1) {
            listOf(
                digitRow(persianDigits),
                listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/").map { k(it) },
                listOf(
                    Key("*", weight = 1.2f), k("\""), k("'"), k(":"), k(";"),
                    k("!"), k("?"), k("،"), k("؛"), k("؟"),
                    backspace
                ),
                bottom
            )
        } else {
            // Page 2: diacritics (اعراب), Arabic extras, currency & math symbols.
            listOf(
                listOf("َ", "ِ", "ُ", "ّ", "ْ", "ً", "ٍ", "ٌ", "ٰ", "ٔ").map {
                    Key("◌$it", text = it, textSizeSp = 20f)
                },
                listOf("ؤ", "ئ", "ة", "ك", "ي", "إ", "أ", "آ", "ٱ", "ۀ").map { k(it) },
                listOf(
                    Key("ـ", weight = 1.2f), k("€"), k("£"), k("¥"), k("٪"),
                    k("×"), k("÷"), k("="), k("<"), k(">"),
                    backspace
                ),
                bottom
            )
        }
    }

    // ---------------- Emoji ----------------
    val emojiCategories: List<Pair<String, List<String>>> = listOf(
        "😀" to listOf(
            "😀", "😁", "😂", "🤣", "😊", "😍", "😘", "😎", "🤩", "😏",
            "😌", "😴", "🤔", "🤨", "😐", "🙄", "😬", "🥺", "😢", "😭",
            "😱", "😡", "🤯", "🥳", "😇", "🤠", "🥰", "😋", "🤤", "🫠",
            "🙂", "🙃", "😉", "😌", "🤗", "🫡", "🤫", "🤭", "🫣", "😷"
        ),
        "👋" to listOf(
            "👍", "👎", "👏", "🙌", "🙏", "🤝", "💪", "✌️", "🤞", "🫶",
            "👌", "🤌", "👋", "🖐️", "✋", "🤟", "🤘", "👊", "✊", "🫰",
            "☝️", "👆", "👇", "👈", "👉", "🖖", "🤙", "👀", "🧠", "🫀"
        ),
        "❤️" to listOf(
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "💔", "💖",
            "🔥", "⭐", "✨", "💯", "🎉", "🎂", "🎁", "🏆", "⚽", "🎮",
            "📱", "💻", "⌨️", "🎧", "📷", "🚗", "✈️", "🏠", "💰", "📌"
        ),
        "🐶" to listOf(
            "🐶", "🐱", "🦁", "🐼", "🐸", "🦊", "🐵", "🦄", "🐝", "🦋",
            "🌸", "🌹", "🌻", "🍎", "🍌", "🍇", "🍓", "🍕", "🍔", "🍟",
            "☕", "🍵", "🧋", "🍰", "🍫", "🌙", "☀️", "🌧️", "❄️", "🌈"
        )
    )

    val kaomoji = listOf(
        "¯\\_(ツ)_/¯", "(╯°□°)╯︵ ┻━┻", "(¬‿¬)", "(◕‿◕)", "ʕ•ᴥ•ʔ",
        "( ͡° ͜ʖ ͡°)", "(づ｡◕‿‿◕｡)づ", "(╥﹏╥)", "٩(◕‿◕｡)۶", "(•_•)",
        "ᕙ(⇀‸↼‶)ᕗ", "(ง'̀-'́)ง", "(◔_◔)", "ლ(ಠ益ಠლ)", "(✿◠‿◠)",
        "♪┏(・o･)┛♪", "(⊙_⊙)", "(´･_･`)", "ヽ(・∀・)ﾉ", "(⌐■_■)"
    )
}
