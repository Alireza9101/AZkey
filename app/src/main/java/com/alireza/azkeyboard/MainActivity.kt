package com.alireza.azkeyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * AZ Key home + settings. Persian, RTL, framework Views only.
 * No typed text is stored or logged anywhere in this app.
 */
class MainActivity : Activity() {

    private lateinit var p: Palette
    private var statusView: TextView? = null

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun rounded(fill: Int, radius: Float = 16f, stroke: Int? = null) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(maxOf(1, dp(0.8f)), stroke)
        }

    private fun buildUi() {
        p = Palettes.resolve(this)
        window.statusBarColor = p.bg
        window.navigationBarColor = p.bg
        if (!p.dark) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }

        val scroll = ScrollView(this).apply {
            setBackgroundColor(p.bg)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isVerticalScrollBarEnabled = false
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18f), dp(22f), dp(18f), dp(28f))
        }
        scroll.addView(root)

        root.addView(header())
        root.addView(activationCard())
        root.addView(testCard())
        root.addView(appearanceCard())
        root.addView(behaviorCard())
        root.addView(phrasesCard())
        root.addView(privacyCard())
        root.addView(TextView(this).apply {
            text = "AZ Key • نسخهٔ ۰٫۱٫۰ • ساخته‌شده برای علیرضا"
            gravity = Gravity.CENTER
            textSize = 12f
            setTextColor(p.subText)
            setPadding(0, dp(14f), 0, 0)
        })

        setContentView(scroll)
        refreshStatus()
    }

    // ------------------------------------------------------------ building blocks

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        background = rounded(p.cardBg, 20f, p.border)
        setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14f) }
    }

    private fun title(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 17f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(p.text)
    }

    private fun body(text: String, size: Float = 14f): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(p.subText)
        setLineSpacing(dp(4f).toFloat(), 1f)
        setPadding(0, dp(6f), 0, 0)
    }

    private fun primaryButton(label: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(p.onAccent)
            background = rounded(p.accent, 14f)
            setPadding(dp(14f), dp(13f), dp(14f), dp(13f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12f) }
            setOnClickListener { action() }
        }

    private fun secondaryButton(label: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(p.accent)
            background = rounded(p.specialBg, 14f, p.border)
            setPadding(dp(14f), dp(13f), dp(14f), dp(13f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10f) }
            setOnClickListener { action() }
        }

    private fun segmented(
        options: List<String>, selected: Int, onPick: (Int) -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = rounded(p.specialBg, 14f)
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8f) }
        }
        options.forEachIndexed { index, label ->
            row.addView(TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 14f
                if (index == selected) typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (index == selected) p.onAccent else p.text)
                if (index == selected) background = rounded(p.accent, 11f)
                setPadding(dp(8f), dp(10f), dp(8f), dp(10f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { onPick(index) }
            })
        }
        return row
    }

    private fun switchRow(
        label: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12f) }
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(p.text)
        })
        if (hint.isNotEmpty()) texts.addView(TextView(this).apply {
            text = hint
            textSize = 12.5f
            setTextColor(p.subText)
            setPadding(0, dp(2f), 0, 0)
        })
        row.addView(texts)
        row.addView(Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        })
        return row
    }

    private fun sectionLabel(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(p.text)
        setPadding(0, dp(16f), 0, 0)
    }

    // ------------------------------------------------------------ sections

    private fun header(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(this).apply {
            text = "AZ"
            gravity = Gravity.CENTER
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(p.onAccent)
            background = rounded(p.accent, 18f)
            layoutParams = LinearLayout.LayoutParams(dp(60f), dp(60f))
        })
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), 0, 0, 0)
        }
        texts.addView(TextView(this).apply {
            text = "ای‌زد کی"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(p.text)
        })
        texts.addView(TextView(this).apply {
            text = "AZ Key • کیبورد فارسی و انگلیسی خودت"
            textSize = 13.5f
            setTextColor(p.subText)
            setPadding(0, dp(2f), 0, 0)
        })
        row.addView(texts)
        return row
    }

    private fun activationCard(): View {
        val c = card()
        c.addView(title("فعال‌سازی کیبورد"))
        statusView = body("", 14f)
        c.addView(statusView)
        c.addView(
            body(
                "۱. در تنظیمات اندروید «ای‌زد کی» را فعال کن.\n" +
                    "۲. بعد آن را به‌عنوان کیبورد فعلی انتخاب کن.\n" +
                    "۳. در کادر تست پایین تایپ کن تا مطمئن شوی همه‌چیز کار می‌کند."
            )
        )
        c.addView(primaryButton("باز کردن تنظیمات کیبورد اندروید") {
            try {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            } catch (e: Exception) {
                Toast.makeText(this, "باز کردن تنظیمات ممکن نشد", Toast.LENGTH_SHORT).show()
            }
        })
        c.addView(secondaryButton("انتخاب ای‌زد کی به‌عنوان کیبورد فعلی") {
            try {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .showInputMethodPicker()
            } catch (e: Exception) {
                Toast.makeText(this, "نمایش انتخاب‌گر کیبورد ممکن نشد", Toast.LENGTH_SHORT)
                    .show()
            }
        })
        return c
    }

    private fun refreshStatus() {
        val tv = statusView ?: return
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
            val current = Settings.Secure.getString(
                contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD
            ) ?: ""
            val isCurrent = current.startsWith(packageName)
            tv.text = when {
                isCurrent -> "✅ ای‌زد کی فعال و کیبورد فعلی توست."
                enabled -> "🟡 ای‌زد کی فعال شده، ولی هنوز کیبورد فعلی نیست؛ دکمهٔ انتخاب را بزن."
                else -> "🔴 ای‌زد کی هنوز در تنظیمات اندروید فعال نشده است."
            }
            tv.setTextColor(p.text)
        } catch (e: Exception) {
            tv.text = ""
        }
    }

    private fun testCard(): View {
        val c = card()
        c.addView(title("تست تایپ"))
        c.addView(
            body(
                "اینجا تایپ کن؛ فارسی، انگلیسی، ایموجی و پنل‌های بالای کیبورد را امتحان کن. " +
                    "روی اسپیس بکش تا مکان‌نما حرکت کند؛ نگه‌داشتن اسپیس نیم‌فاصله می‌گذارد."
            )
        )
        c.addView(EditText(this).apply {
            hint = "اینجا بنویس…"
            textSize = 17f
            setTextColor(p.text)
            setHintTextColor(p.subText)
            background = rounded(p.specialBg, 14f, p.border)
            setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
            minLines = 2
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12f) }
        })
        return c
    }

    private fun appearanceCard(): View {
        val c = card()
        c.addView(title("ظاهر کیبورد"))

        c.addView(sectionLabel("تم"))
        c.addView(segmented(listOf("سیستم", "روشن", "تیره"), Prefs.themeMode) { index ->
            Prefs.themeMode = index
            buildUi()
        })

        c.addView(sectionLabel("رنگ تأکیدی"))
        val accents = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10f) }
        }
        Accents.all.forEachIndexed { index, accent ->
            val color = if (p.dark) accent.dark else accent.light
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
                setOnClickListener {
                    Prefs.accentIndex = index
                    buildUi()
                }
            }
            cell.addView(View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    if (index == Prefs.accentIndex) {
                        setStroke(dp(3f), p.text)
                    }
                }
                layoutParams = LinearLayout.LayoutParams(dp(38f), dp(38f))
            })
            cell.addView(TextView(this).apply {
                text = accent.nameFa
                textSize = 11.5f
                gravity = Gravity.CENTER
                setTextColor(if (index == Prefs.accentIndex) p.text else p.subText)
                if (index == Prefs.accentIndex) typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(5f), 0, 0)
            })
            accents.addView(cell)
        }
        c.addView(accents)

        c.addView(sectionLabel("اندازهٔ کلیدها"))
        c.addView(segmented(listOf("کوچک", "متوسط", "بزرگ"), Prefs.keySize) { index ->
            Prefs.keySize = index
            buildUi()
        })

        c.addView(
            switchRow("ردیف اعداد", "نمایش ردیف اعداد بالای حروف", Prefs.numberRow) {
                Prefs.numberRow = it
            }
        )
        c.addView(sectionLabel("شکل اعداد"))
        c.addView(
            segmented(
                listOf("فارسی ۱۲۳", "انگلیسی 123"),
                if (Prefs.persianDigits) 0 else 1
            ) { index ->
                Prefs.persianDigits = index == 0
                buildUi()
            }
        )
        c.addView(
            switchRow("حاشیهٔ کلیدها", "خط دور هر کلید", Prefs.keyBorder) {
                Prefs.keyBorder = it
            }
        )
        return c
    }

    private fun behaviorCard(): View {
        val c = card()
        c.addView(title("رفتار کلیدها"))
        c.addView(
            switchRow("لرزش هنگام تایپ", "لرزش ملایم با هر ضربه", Prefs.vibration) {
                Prefs.vibration = it
            }
        )
        c.addView(
            switchRow("صدای کلید", "پیش‌فرض خاموش است", Prefs.sound) {
                Prefs.sound = it
            }
        )
        c.addView(
            body(
                "ترفندها: نگه‌داشتن حرف‌ها شکل‌های دیگرشان را می‌آورد؛ " +
                    "دوبار زدن ⇧ قفل حروف بزرگ است؛ نگه‌داشتن دکمهٔ زبان (EN/فا) " +
                    "انتخاب‌گر کیبوردهای اندروید را باز می‌کند؛ کشیدن روی اسپیس مکان‌نما را جابه‌جا می‌کند."
            )
        )
        return c
    }

    private fun phrasesCard(): View {
        val c = card()
        c.addView(title("عبارات آماده ⚡"))
        c.addView(
            body(
                "ضربه روی دکمهٔ ⚡ بالای کیبورد = ارسال درجا یک عبارت رندوم از " +
                    "عبارت‌های ذخیره‌شده‌ات؛ نگه‌داشتن ⚡ = انتخاب عبارت دلخواه " +
                    "(آن هم درجا ارسال می‌شود). فقط روی همین گوشی می‌مانند."
            )
        )
        val phrases = Prefs.phrases()
        phrases.forEachIndexed { index, phrase ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(p.specialBg, 12f, p.border)
                setPadding(dp(12f), dp(6f), dp(6f), dp(6f))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8f) }
            }
            row.addView(TextView(this).apply {
                text = phrase
                textSize = 15f
                setTextColor(p.text)
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )
            })
            row.addView(TextView(this).apply {
                text = "حذف"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(p.accent)
                setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
                setOnClickListener {
                    val list = Prefs.phrases()
                    if (index in list.indices) {
                        list.removeAt(index)
                        Prefs.savePhrases(list)
                    }
                    buildUi()
                }
            })
            c.addView(row)
        }

        val input = EditText(this).apply {
            hint = "عبارت تازه… مثلاً: رسیدم خونه"
            textSize = 15f
            setTextColor(p.text)
            setHintTextColor(p.subText)
            background = rounded(p.specialBg, 12f, p.border)
            setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12f) }
        }
        c.addView(input)
        c.addView(primaryButton("افزودن عبارت") {
            val text = input.text?.toString()?.trim().orEmpty()
            if (text.isEmpty()) {
                Toast.makeText(this, "اول عبارت را بنویس", Toast.LENGTH_SHORT).show()
            } else {
                val list = Prefs.phrases()
                list.add(text)
                Prefs.savePhrases(list)
                buildUi()
                Toast.makeText(this, "عبارت ذخیره شد ⚡", Toast.LENGTH_SHORT).show()
            }
        })
        return c
    }

    private fun privacyCard(): View {
        val c = card()
        c.addView(title("حریم خصوصی 🔒"))
        c.addView(
            body(
                "ای‌زد کی هیچ متن تایپ‌شده‌ای را ذخیره یا ثبت نمی‌کند، " +
                    "به اینترنت وصل نمی‌شود و هیچ آمار و آنالیتیکسی ندارد. " +
                    "کلیپ‌بورد فقط وقتی خوانده می‌شود که خودت دکمهٔ 📋 را بزنی. " +
                    "دکمهٔ لغو حذف (↩) متن حذف‌شده را فقط تا وقتی کیبورد باز است " +
                    "در حافظه نگه می‌دارد و با بستن کیبورد پاک می‌شود. " +
                    "تنها چیزهایی که روی گوشی می‌مانند تنظیمات خودت، عبارات آماده‌ای " +
                    "است که خودت ذخیره کرده‌ای و ایموجی‌های اخیر."
            )
        )
        return c
    }
}
