package com.alireza.azkeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * AZ Key input method.
 *
 * Privacy: typed text is never stored, logged or sent anywhere. The undo buffer
 * below lives only in this process's memory for the current keyboard session
 * and is cleared whenever the keyboard hides. The app has no INTERNET permission.
 */
class AzKeyboardService : InputMethodService() {

    private enum class Panel { LETTERS, SYMBOLS1, SYMBOLS2, EMOJI, EDIT, PHRASES, CALC }

    private var root: LinearLayout? = null
    private var palette: Palette? = null
    private var lang = "fa"
    private var panel = Panel.LETTERS
    private var shiftOnce = false
    private var capsLock = false
    private var lastShiftTap = 0L
    private var emojiTab = 0 // 0 = recent, 1..4 categories, 5 = kaomoji
    private var enterLabel = "⏎"

    /** In-memory only; cleared on hide. Never persisted. */
    private var undoBuffer: String = ""

    private var calcExpr = ""
    private var calcResult = ""

    /** Index of last randomly sent quick phrase; memory only, avoids immediate repeats. */
    private var lastPhraseIndex = -1

    private val handler = Handler(Looper.getMainLooper())
    private var popup: PopupWindow? = null

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()
    private fun pal(): Palette = palette ?: Palettes.resolve(this).also { palette = it }

    private fun rowHeightDp(): Float = when (Prefs.keySize) {
        0 -> 46f
        2 -> 60f
        else -> 53f
    }

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        lang = Prefs.language
    }

    override fun onCreateInputView(): View {
        palette = Palettes.resolve(this)
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(4f), dp(2f), dp(4f), dp(6f))
        }
        root = view
        rebuild()
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        palette = Palettes.resolve(this)
        lang = Prefs.language
        shiftOnce = false
        capsLock = false
        panel = if (isNumericField(info)) Panel.SYMBOLS1 else Panel.LETTERS
        enterLabel = enterLabelFor(info)
        rebuild()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        dismissPopup()
        undoBuffer = ""
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowHidden() {
        dismissPopup()
        undoBuffer = ""
        super.onWindowHidden()
    }

    override fun onCurrentInputMethodSubtypeChanged(subtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(subtype)
        val locale = subtype?.locale ?: return
        lang = if (locale.startsWith("fa")) "fa" else "en"
        Prefs.language = lang
        if (panel == Panel.LETTERS) rebuild()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    private fun isNumericField(info: EditorInfo?): Boolean {
        val type = info?.inputType ?: return false
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME -> true
            else -> false
        }
    }

    private fun enterLabelFor(info: EditorInfo?): String {
        val options = info?.imeOptions ?: return "⏎"
        if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "⏎"
        return when (options and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEND -> "➤"
            EditorInfo.IME_ACTION_SEARCH -> "🔍"
            EditorInfo.IME_ACTION_GO -> "➜"
            EditorInfo.IME_ACTION_DONE -> "✓"
            EditorInfo.IME_ACTION_NEXT -> "⇥"
            EditorInfo.IME_ACTION_PREVIOUS -> "⇤"
            else -> "⏎"
        }
    }

    // ------------------------------------------------------------------ UI

    private fun rebuild() {
        val view = root ?: return
        val p = pal()
        view.setBackgroundColor(p.bg)
        view.removeAllViews()
        view.addView(buildToolbar())
        when (panel) {
            Panel.LETTERS -> {
                if (Prefs.numberRow) view.addView(
                    buildRow(Layouts.digitRow(Prefs.persianDigits), heightScale = 0.72f)
                )
                Layouts.letterRows(lang, shiftOnce || capsLock, enterLabel)
                    .forEach { view.addView(buildRow(it)) }
            }
            Panel.SYMBOLS1, Panel.SYMBOLS2 -> {
                val page = if (panel == Panel.SYMBOLS1) 1 else 2
                Layouts.symbolRows(page, lang, Prefs.persianDigits, enterLabel)
                    .forEach { view.addView(buildRow(it)) }
            }
            Panel.EMOJI -> view.addView(buildEmojiPanel())
            Panel.EDIT -> view.addView(buildEditPanel())
            Panel.PHRASES -> view.addView(buildPhrasesPanel())
            Panel.CALC -> view.addView(buildCalcPanel())
        }
    }

    private fun keyBackground(style: KeyStyle, pressed: Boolean): GradientDrawable {
        val p = pal()
        val fill = when {
            style == KeyStyle.ACCENT -> if (pressed) p.specialPressed else p.accent
            style == KeyStyle.SPECIAL -> if (pressed) p.specialPressed else p.specialBg
            else -> if (pressed) p.keyPressed else p.keyBg
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(8f).toFloat()
            setColor(fill)
            if (Prefs.keyBorder && style != KeyStyle.ACCENT) {
                setStroke(maxOf(1, dp(0.7f)), p.border)
            }
        }
    }

    private fun buildRow(keys: List<Key>, heightScale: Float = 1f): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(rowHeightDp() * heightScale)
            )
        }
        keys.forEach { key ->
            val tv = makeKeyView(key)
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, key.weight)
            lp.setMargins(dp(2.5f), dp(3f), dp(2.5f), dp(3f))
            tv.layoutParams = lp
            row.addView(tv)
        }
        return row
    }

    private fun makeKeyView(key: Key): TextView {
        val p = pal()
        val tv = TextView(this).apply {
            text = key.label
            gravity = Gravity.CENTER
            textSize = key.textSizeSp
            setTextColor(if (key.style == KeyStyle.ACCENT) p.onAccent else p.text)
            background = keyBackground(key.style, false)
            isClickable = true
            contentDescription = key.label
            includeFontPadding = false
        }
        attachTouch(tv, key)
        return tv
    }

    private fun attachTouch(tv: TextView, key: Key) {
        var longFired = false
        var repeatRunnable: Runnable? = null
        var downX = 0f
        var swiped = false
        var swipeAccum = 0f

        val longPressRunnable = Runnable {
            longFired = true
            when (key.action) {
                KeyAction.BACKSPACE -> {
                    val r = object : Runnable {
                        override fun run() {
                            doBackspace(accumulate = true)
                            handler.postDelayed(this, 55)
                        }
                    }
                    repeatRunnable = r
                    handler.post(r)
                }
                KeyAction.SPACE -> {
                    feedback()
                    commit(Layouts.ZWNJ) // long-press space = نیم‌فاصله
                    tv.background = keyBackground(key.style, false)
                }
                KeyAction.LANGUAGE -> {
                    feedback()
                    showKeyboardPicker()
                    tv.background = keyBackground(key.style, false)
                }
                else -> if (key.alternates.isNotEmpty()) {
                    feedback()
                    showAlternates(tv, key)
                }
            }
        }

        tv.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longFired = false
                    swiped = false
                    swipeAccum = 0f
                    downX = event.rawX
                    tv.background = keyBackground(key.style, true)
                    if (key.action == KeyAction.BACKSPACE) {
                        feedback()
                        doBackspace(accumulate = false)
                    }
                    handler.postDelayed(longPressRunnable, 380)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (key.action == KeyAction.SPACE) {
                        val dx = event.rawX - downX
                        if (abs(dx) > dp(14f)) {
                            if (!swiped) {
                                swiped = true
                                handler.removeCallbacks(longPressRunnable)
                            }
                            // Move the cursor once per step of finger travel.
                            val step = dp(22f).toFloat()
                            val steps = (dx / step).toInt()
                            val last = (tv.tag as? Int) ?: 0
                            if (steps != last) {
                                val dir = if (steps > last) 1 else -1
                                repeat(abs(steps - last)) { moveCursor(dir) }
                                tv.tag = steps
                                feedback(light = true)
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    repeatRunnable?.let { handler.removeCallbacks(it) }
                    repeatRunnable = null
                    tv.background = keyBackground(key.style, false)
                    tv.tag = 0
                    if (event.actionMasked == MotionEvent.ACTION_UP &&
                        !longFired && !swiped && key.action != KeyAction.BACKSPACE
                    ) {
                        val inside = event.x >= -dp(10f) && event.x <= v.width + dp(10f) &&
                            event.y >= -dp(14f) && event.y <= v.height + dp(14f)
                        if (inside) {
                            feedback()
                            onKey(key)
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun showAlternates(anchor: View, key: Key) {
        dismissPopup()
        val p = pal()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            background = GradientDrawable().apply {
                cornerRadius = dp(12f).toFloat()
                setColor(p.cardBg)
                setStroke(maxOf(1, dp(0.8f)), p.border)
            }
        }
        val all = listOf(key.text) + key.alternates
        all.forEach { alt ->
            val tv = TextView(this).apply {
                text = alt
                gravity = Gravity.CENTER
                textSize = 20f
                setTextColor(p.text)
                background = keyBackground(KeyStyle.NORMAL, false)
                layoutParams = LinearLayout.LayoutParams(dp(46f), dp(52f)).apply {
                    setMargins(dp(2f), dp(2f), dp(2f), dp(2f))
                }
                setOnClickListener {
                    feedback()
                    commit(alt)
                    afterLetter()
                    dismissPopup()
                }
            }
            container.addView(tv)
        }
        val pw = PopupWindow(
            container,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false
        ).apply {
            isTouchable = true
            isOutsideTouchable = true
            elevation = dp(6f).toFloat()
        }
        popup = pw
        container.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val screenW = resources.displayMetrics.widthPixels
        var x = loc[0] + anchor.width / 2 - container.measuredWidth / 2
        x = x.coerceIn(dp(4f), maxOf(dp(4f), screenW - container.measuredWidth - dp(4f)))
        val y = loc[1] - container.measuredHeight - dp(6f)
        try {
            pw.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
        } catch (e: Exception) {
            // Popup is a nicety; never crash the IME for it.
        }
    }

    private fun dismissPopup() {
        try {
            popup?.dismiss()
        } catch (e: Exception) {
            // ignore
        }
        popup = null
    }

    // ------------------------------------------------------------- Toolbar

    private fun buildToolbar(): LinearLayout {
        val p = pal()
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42f)
            )
        }
        fun tool(
            label: String, desc: String, enabled: Boolean = true,
            longAction: (() -> Unit)? = null, action: () -> Unit
        ) {
            val tv = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 17f
                contentDescription = desc
                setTextColor(if (enabled) p.text else p.subText)
                alpha = if (enabled) 1f else 0.35f
                background = GradientDrawable().apply {
                    cornerRadius = dp(10f).toFloat()
                    setColor(p.specialBg)
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(34f), 1f).apply {
                    setMargins(dp(2f), dp(2f), dp(2f), dp(2f))
                }
                if (enabled) {
                    setOnClickListener { feedback(); action() }
                    if (longAction != null) {
                        isLongClickable = true
                        // Returning true consumes the gesture, so tap does not also fire.
                        setOnLongClickListener { feedback(); longAction(); true }
                    }
                }
            }
            bar.addView(tv)
        }
        fun panelTool(label: String, desc: String, target: Panel) =
            tool(label, desc) {
                panel = if (panel == target) Panel.LETTERS else target
                rebuild()
            }

        tool("📋", "چسباندن از کلیپ‌بورد") { pasteFromClipboard() }
        panelTool("✎", "پنل ویرایش متن", Panel.EDIT)
        // Tap ⚡ = instantly send a random saved phrase; long-press = choose one.
        tool(
            "⚡",
            "ارسال درجا عبارت آمادهٔ رندوم؛ نگه‌داشتن برای انتخاب عبارت",
            longAction = {
                panel = if (panel == Panel.PHRASES) Panel.LETTERS else Panel.PHRASES
                rebuild()
            }
        ) { sendRandomPhrase() }
        panelTool("🧮", "ماشین‌حساب", Panel.CALC)
        tool("↩", "لغو حذف", enabled = undoBuffer.isNotEmpty()) { undoDelete() }
        tool(if (p.dark) "☀" else "🌙", "تغییر تم روشن و تیره") { toggleTheme() }
        tool("⚙", "تنظیمات ای‌زد کی") { openSettings() }
        tool("⌄", "بستن کیبورد") { requestHideSelf(0) }
        return bar
    }

    private fun toggleTheme() {
        val nowDark = pal().dark
        Prefs.themeMode = if (nowDark) Prefs.THEME_LIGHT else Prefs.THEME_DARK
        palette = Palettes.resolve(this)
        rebuild()
    }

    private fun openSettings() {
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            // Settings shortcut must never crash the IME.
        }
    }

    private fun showKeyboardPicker() {
        try {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .showInputMethodPicker()
        } catch (e: Exception) {
            // ignore
        }
    }

    // -------------------------------------------------------------- Panels

    private fun panelHeight(): Int {
        val rows = 4 + if (Prefs.numberRow && panel == Panel.LETTERS) 1 else 0
        return dp(rowHeightDp() * rows)
    }

    private fun panelContainer(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, panelHeight()
        )
    }

    private fun actionButton(
        label: String, weight: Float = 1f, accent: Boolean = false,
        sizeSp: Float = 15f, action: () -> Unit
    ): TextView {
        val p = pal()
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = sizeSp
            setTextColor(if (accent) p.onAccent else p.text)
            background = keyBackground(
                if (accent) KeyStyle.ACCENT else KeyStyle.SPECIAL, false
            )
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
                .apply { setMargins(dp(2.5f), dp(3f), dp(2.5f), dp(3f)) }
            setOnClickListener { feedback(); action() }
        }
    }

    private fun buttonRow(vararg buttons: TextView): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            buttons.forEach { addView(it) }
        }

    private fun backToLettersButton(): TextView =
        actionButton(if (lang == "fa") "⌨ الفبا" else "⌨ ABC", weight = 1.6f) {
            panel = Panel.LETTERS; rebuild()
        }

    private fun buildEditPanel(): View {
        val c = panelContainer()
        c.addView(
            buttonRow(
                actionButton("▲", sizeSp = 18f) { sendKey(KeyEvent.KEYCODE_DPAD_UP) },
                actionButton("انتخاب همه") { contextAction(android.R.id.selectAll) },
                actionButton("کپی") { contextAction(android.R.id.copy) },
                actionButton("برش") { cutSelection() }
            )
        )
        c.addView(
            buttonRow(
                actionButton("◀", sizeSp = 18f) { moveCursor(-1) },
                actionButton("▼", sizeSp = 18f) { sendKey(KeyEvent.KEYCODE_DPAD_DOWN) },
                actionButton("▶", sizeSp = 18f) { moveCursor(1) },
                actionButton("چسباندن") { pasteFromClipboard() }
            )
        )
        c.addView(
            buttonRow(
                actionButton("ابتدا") { sendKey(KeyEvent.KEYCODE_MOVE_HOME) },
                actionButton("انتها") { sendKey(KeyEvent.KEYCODE_MOVE_END) },
                actionButton("حذف کلمه") { deleteWord() },
                actionButton("حذف جلو") { forwardDelete() }
            )
        )
        c.addView(
            buttonRow(
                backToLettersButton(),
                actionButton("↩ لغو حذف", enabledUndo()) { undoDelete() },
                actionButton("⌫", sizeSp = 20f) { doBackspace(accumulate = false) },
                actionButton(enterLabel, accent = true, sizeSp = 18f) { doEnter() }
            )
        )
        return c
    }

    private fun enabledUndo(): Float = 1f // weight; visual state handled in toolbar

    private fun buildPhrasesPanel(): View {
        val p = pal()
        val c = panelContainer()
        val phrases = Prefs.phrases()
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            isVerticalScrollBarEnabled = false
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        }
        if (phrases.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "عبارتی ذخیره نشده. از تنظیمات ⚙ عبارت اضافه کن."
                gravity = Gravity.CENTER
                textSize = 15f
                setTextColor(p.subText)
                setPadding(dp(12f), dp(24f), dp(12f), dp(24f))
            })
        }
        phrases.forEach { phrase ->
            list.addView(TextView(this).apply {
                text = phrase
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                textSize = 16f
                setTextColor(p.text)
                background = keyBackground(KeyStyle.NORMAL, false)
                setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(2f), dp(3f), dp(2f), dp(3f)) }
                setOnClickListener {
                    feedback()
                    sendPhrase(phrase)
                    panel = Panel.LETTERS
                    rebuild()
                }
            })
        }
        scroll.addView(list)
        c.addView(scroll)
        c.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(rowHeightDp())
                )
                addView(backToLettersButton())
                addView(actionButton("⚙ مدیریت عبارات", weight = 2f) { openSettings() })
                addView(actionButton("⌫", sizeSp = 20f) { doBackspace(accumulate = false) })
            }
        )
        return c
    }

    private fun buildEmojiPanel(): View {
        val p = pal()
        val c = panelContainer()
        // Category tabs: recent, categories, kaomoji
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40f)
            )
        }
        val tabLabels = listOf("🕘") + Layouts.emojiCategories.map { it.first } + listOf("(ツ)")
        tabLabels.forEachIndexed { index, label ->
            tabs.addView(TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = if (index == tabLabels.lastIndex) 14f else 18f
                setTextColor(if (index == emojiTab) p.onAccent else p.text)
                background = keyBackground(
                    if (index == emojiTab) KeyStyle.ACCENT else KeyStyle.SPECIAL, false
                )
                layoutParams = LinearLayout.LayoutParams(0, dp(34f), 1f).apply {
                    setMargins(dp(2f), dp(3f), dp(2f), dp(3f))
                }
                setOnClickListener {
                    feedback()
                    emojiTab = index
                    rebuild()
                }
            })
        }
        c.addView(tabs)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            isVerticalScrollBarEnabled = false
        }
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        if (emojiTab == tabLabels.lastIndex) {
            Layouts.kaomoji.chunked(2).forEach { pair ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                }
                pair.forEach { kao ->
                    row.addView(TextView(this).apply {
                        text = kao
                        gravity = Gravity.CENTER
                        textSize = 15f
                        setTextColor(p.text)
                        background = keyBackground(KeyStyle.NORMAL, false)
                        layoutParams = LinearLayout.LayoutParams(0, dp(46f), 1f).apply {
                            setMargins(dp(2.5f), dp(3f), dp(2.5f), dp(3f))
                        }
                        setOnClickListener { feedback(); commit(kao) }
                    })
                }
                if (pair.size == 1) row.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(46f), 1f)
                })
                grid.addView(row)
            }
        } else {
            val items = if (emojiTab == 0) Prefs.recentEmojis()
            else Layouts.emojiCategories[emojiTab - 1].second
            if (items.isEmpty()) {
                grid.addView(TextView(this).apply {
                    text = "هنوز ایموجی‌ای استفاده نکردی؛ از دسته‌ها انتخاب کن 😀"
                    gravity = Gravity.CENTER
                    textSize = 15f
                    setTextColor(p.subText)
                    setPadding(dp(12f), dp(28f), dp(12f), dp(28f))
                })
            }
            items.chunked(8).forEach { chunk ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                }
                chunk.forEach { emoji ->
                    row.addView(TextView(this).apply {
                        text = emoji
                        gravity = Gravity.CENTER
                        textSize = 24f
                        background = keyBackground(KeyStyle.NORMAL, false)
                        layoutParams = LinearLayout.LayoutParams(0, dp(50f), 1f).apply {
                            setMargins(dp(2f), dp(3f), dp(2f), dp(3f))
                        }
                        setOnClickListener {
                            feedback()
                            commit(emoji)
                            Prefs.pushRecentEmoji(emoji)
                        }
                    })
                }
                repeat(8 - chunk.size) {
                    row.addView(View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(50f), 1f)
                    })
                }
                grid.addView(row)
            }
        }
        scroll.addView(grid)
        c.addView(scroll)
        c.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(rowHeightDp())
                )
                addView(backToLettersButton())
                addView(actionButton("فاصله", weight = 2.4f) { commit(" ") })
                addView(actionButton("⌫", sizeSp = 20f) { doBackspace(accumulate = false) })
                addView(actionButton(enterLabel, accent = true, sizeSp = 18f) { doEnter() })
            }
        )
        return c
    }

    private fun buildCalcPanel(): View {
        val p = pal()
        val c = panelContainer()
        val display = TextView(this).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
            setPadding(dp(14f), dp(4f), dp(14f), dp(4f))
            background = keyBackground(KeyStyle.SPECIAL, false)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52f)
            ).apply { setMargins(dp(2.5f), dp(3f), dp(2.5f), dp(3f)) }
            text = calcDisplay()
            textSize = 22f
            setTextColor(p.text)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        c.addView(display)
        fun refresh() { display.text = calcDisplay() }
        fun calcKey(label: String, accent: Boolean = false, action: () -> Unit) =
            actionButton(label, accent = accent, sizeSp = 19f) { action(); refresh() }
        fun input(s: String) {
            if (calcResult.isNotEmpty() && s.firstOrNull()?.isDigit() == true) {
                calcExpr = ""; calcResult = ""
            }
            if (calcExpr.length < 40) calcExpr += s
        }
        val rows = listOf(
            listOf(
                calcKey("C") { calcExpr = ""; calcResult = "" },
                calcKey("(") { input("(") },
                calcKey(")") { input(")") },
                calcKey("÷") { input("÷") },
                calcKey("⌫") {
                    calcExpr = calcExpr.dropLast(1); calcResult = ""
                }
            ),
            listOf(
                calcKey("7") { input("7") }, calcKey("8") { input("8") },
                calcKey("9") { input("9") }, calcKey("×") { input("×") },
                calcKey("%") { input("%") }
            ),
            listOf(
                calcKey("4") { input("4") }, calcKey("5") { input("5") },
                calcKey("6") { input("6") }, calcKey("−") { input("-") },
                calcKey("درج نتیجه", accent = true) {
                    val value = calcResult.ifEmpty { evaluate(calcExpr) ?: "" }
                    if (value.isNotEmpty() && value != "خطا") {
                        commit(value)
                        panel = Panel.LETTERS
                        rebuild()
                    }
                }
            ),
            listOf(
                calcKey("1") { input("1") }, calcKey("2") { input("2") },
                calcKey("3") { input("3") }, calcKey("+") { input("+") },
                calcKey("=", accent = true) {
                    calcResult = evaluate(calcExpr) ?: "خطا"
                }
            ),
            listOf(
                backToLettersButton(),
                calcKey("0") { input("0") },
                calcKey(".") { input(".") },
                calcKey("00") { input("00") },
                actionButton("⌫ متن", sizeSp = 15f) { doBackspace(accumulate = false) }
            )
        )
        rows.forEach { row -> c.addView(buttonRow(*row.toTypedArray())) }
        return c
    }

    private fun calcDisplay(): String = when {
        calcResult.isNotEmpty() -> "$calcExpr = $calcResult"
        calcExpr.isEmpty() -> "0"
        else -> calcExpr
    }

    /** Safe tiny arithmetic evaluator: + − × ÷ % parentheses, decimals. */
    private fun evaluate(expr: String): String? {
        if (expr.isBlank()) return null
        return try {
            val parser = CalcParser(expr.replace("×", "*").replace("÷", "/"))
            val value = parser.parse()
            if (value.isNaN() || value.isInfinite()) null
            else if (value == value.toLong().toDouble() && abs(value) < 1e15) {
                value.toLong().toString()
            } else {
                val s = String.format(java.util.Locale.US, "%.8f", value)
                    .trimEnd('0').trimEnd('.')
                s
            }
        } catch (e: Exception) {
            null
        }
    }

    private class CalcParser(private val s: String) {
        private var pos = 0
        fun parse(): Double {
            val v = expr()
            if (pos != s.length) throw IllegalArgumentException("trailing")
            return v
        }
        private fun expr(): Double {
            var v = term()
            while (pos < s.length && (s[pos] == '+' || s[pos] == '-')) {
                val op = s[pos++]
                val rhs = term()
                v = if (op == '+') v + rhs else v - rhs
            }
            return v
        }
        private fun term(): Double {
            var v = factor()
            while (pos < s.length && (s[pos] == '*' || s[pos] == '/' || s[pos] == '%')) {
                val op = s[pos++]
                val rhs = factor()
                v = when (op) {
                    '*' -> v * rhs
                    '/' -> v / rhs
                    else -> v % rhs
                }
            }
            return v
        }
        private fun factor(): Double {
            if (pos >= s.length) throw IllegalArgumentException("eof")
            return when {
                s[pos] == '(' -> {
                    pos++
                    val v = expr()
                    if (pos >= s.length || s[pos] != ')') {
                        throw IllegalArgumentException("paren")
                    }
                    pos++
                    v
                }
                s[pos] == '-' -> { pos++; -factor() }
                s[pos] == '+' -> { pos++; factor() }
                else -> {
                    val start = pos
                    while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                    if (start == pos) throw IllegalArgumentException("number")
                    s.substring(start, pos).toDouble()
                }
            }
        }
    }

    // -------------------------------------------------------------- Actions

    private fun onKey(key: Key) {
        when (key.action) {
            KeyAction.TEXT -> {
                commit(key.text)
                afterLetter()
            }
            KeyAction.SPACE -> commit(" ")
            KeyAction.SHIFT -> onShift()
            KeyAction.ENTER -> doEnter()
            KeyAction.LANGUAGE -> {
                lang = if (lang == "fa") "en" else "fa"
                Prefs.language = lang
                shiftOnce = false
                capsLock = false
                rebuild()
            }
            KeyAction.SYMBOLS -> { panel = Panel.SYMBOLS1; rebuild() }
            KeyAction.SYMBOLS2 -> { panel = Panel.SYMBOLS2; rebuild() }
            KeyAction.LETTERS -> { panel = Panel.LETTERS; rebuild() }
            KeyAction.EMOJI -> { panel = Panel.EMOJI; rebuild() }
            KeyAction.BACKSPACE -> doBackspace(accumulate = false)
        }
    }

    private fun onShift() {
        val now = System.currentTimeMillis()
        when {
            capsLock -> {
                capsLock = false
                shiftOnce = false
            }
            shiftOnce && now - lastShiftTap < 350 -> {
                capsLock = true
                shiftOnce = false
            }
            shiftOnce -> shiftOnce = false
            else -> shiftOnce = true
        }
        lastShiftTap = now
        rebuild()
    }

    private fun afterLetter() {
        if (shiftOnce) {
            shiftOnce = false
            if (panel == Panel.LETTERS) rebuild()
        }
    }

    private fun commit(text: String) {
        try {
            currentInputConnection?.commitText(text, 1)
        } catch (e: Exception) {
            // Editor may have gone away; typing must never crash.
        }
    }

    /**
     * Tap on ⚡: pick a random user-saved phrase and send it immediately —
     * no second tap on the editor's send button needed.
     */
    private fun sendRandomPhrase() {
        val phrases = Prefs.phrases().filter { it.isNotBlank() }
        if (phrases.isEmpty()) {
            Toast.makeText(
                this, "عبارتی ذخیره نشده؛ از تنظیمات اضافه کن", Toast.LENGTH_SHORT
            ).show()
            panel = Panel.PHRASES
            rebuild()
            return
        }
        var index = phrases.indices.random()
        if (phrases.size > 1) {
            while (index == lastPhraseIndex) index = phrases.indices.random()
        }
        lastPhraseIndex = index
        sendPhrase(phrases[index])
    }

    /** Commit [phrase], then trigger send in the same tap. */
    private fun sendPhrase(phrase: String) {
        val ic = currentInputConnection ?: return
        if (phrase.isBlank()) return
        try {
            ic.commitText(phrase, 1)
            val action = (currentInputEditorInfo?.imeOptions ?: 0) and
                EditorInfo.IME_MASK_ACTION
            when (action) {
                EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_SEARCH,
                EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_DONE,
                EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_PREVIOUS ->
                    ic.performEditorAction(action)
                else -> {
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                }
            }
        } catch (e: Exception) {
            // Editor may have gone away; sending a phrase must never crash.
        }
    }

    private fun doEnter() {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val options = info?.imeOptions ?: 0
        val action = options and EditorInfo.IME_MASK_ACTION
        val noEnterAction = options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        val multiline = (info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        try {
            if (!noEnterAction && !multiline &&
                action != EditorInfo.IME_ACTION_NONE &&
                action != EditorInfo.IME_ACTION_UNSPECIFIED
            ) {
                ic.performEditorAction(action)
            } else {
                ic.commitText("\n", 1)
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun doBackspace(accumulate: Boolean) {
        val ic = currentInputConnection ?: return
        try {
            val selected = ic.getSelectedText(0)
            if (!selected.isNullOrEmpty()) {
                undoBuffer = selected.toString()
                ic.commitText("", 1)
            } else {
                val before = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
                if (before.isNotEmpty()) {
                    // Delete one grapheme-ish unit (handles surrogate pairs).
                    val last = before.last()
                    val deleteCount =
                        if (before.length >= 2 && Character.isLowSurrogate(last) &&
                            Character.isHighSurrogate(before[before.length - 2])
                        ) 2 else 1
                    val deleted = before.takeLast(deleteCount)
                    undoBuffer = if (accumulate) deleted + undoBuffer else deleted
                    ic.deleteSurroundingText(deleteCount, 0)
                }
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun forwardDelete() {
        val ic = currentInputConnection ?: return
        try {
            val after = ic.getTextAfterCursor(2, 0)?.toString() ?: ""
            if (after.isNotEmpty()) {
                val deleteCount =
                    if (after.length >= 2 && Character.isHighSurrogate(after[0]) &&
                        Character.isLowSurrogate(after[1])
                    ) 2 else 1
                undoBuffer = after.take(deleteCount)
                ic.deleteSurroundingText(0, deleteCount)
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun deleteWord() {
        val ic = currentInputConnection ?: return
        try {
            val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
            if (before.isEmpty()) return
            var i = before.length
            while (i > 0 && before[i - 1].isWhitespace()) i--
            while (i > 0 && !before[i - 1].isWhitespace()) i--
            val count = before.length - i
            if (count > 0) {
                undoBuffer = before.takeLast(count)
                ic.deleteSurroundingText(count, 0)
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun undoDelete() {
        if (undoBuffer.isEmpty()) {
            Toast.makeText(this, "حذفی برای برگرداندن نیست", Toast.LENGTH_SHORT).show()
            return
        }
        commit(undoBuffer)
        undoBuffer = ""
        rebuild()
    }

    private fun moveCursor(dir: Int) {
        sendKey(if (dir > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
    }

    private fun sendKey(code: Int) {
        val ic = currentInputConnection ?: return
        try {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun contextAction(id: Int) {
        try {
            currentInputConnection?.performContextMenuAction(id)
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun cutSelection() {
        try {
            val selected = currentInputConnection?.getSelectedText(0)
            if (!selected.isNullOrEmpty()) undoBuffer = selected.toString()
        } catch (e: Exception) {
            // ignore
        }
        contextAction(android.R.id.cut)
    }

    /** Clipboard is read ONLY here, on explicit user tap. */
    private fun pasteFromClipboard() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip: ClipData? = cm.primaryClip
            val text = if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(this)?.toString()
            } else null
            if (text.isNullOrEmpty()) {
                Toast.makeText(this, "کلیپ‌بورد خالی است", Toast.LENGTH_SHORT).show()
            } else {
                commit(text)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "چسباندن ممکن نشد", Toast.LENGTH_SHORT).show()
        }
    }

    // ------------------------------------------------------------- Feedback

    private fun feedback(light: Boolean = false) {
        if (Prefs.vibration) {
            try {
                val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
                    (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager)
                        .defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(
                        if (light) 4L else 9L,
                        VibrationEffect.DEFAULT_AMPLITUDE
                    )
                )
            } catch (e: Exception) {
                // ignore
            }
        }
        if (Prefs.sound && !light) {
            try {
                (getSystemService(Context.AUDIO_SERVICE) as AudioManager)
                    .playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.4f)
            } catch (e: Exception) {
                // ignore
            }
        }
    }
}
