package com.family.myhome

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

// ---------- 색과 크기 ----------
object C {
    val BG = 0xFFF3F7F6.toInt(); val SURFACE = 0xFFFFFFFF.toInt()
    val PRIMARY = 0xFF0E7C70.toInt(); val PRIMARY_DARK = 0xFF0A5A51.toInt(); val PRIMARY_SOFT = 0xFFDDF1EE.toInt()
    val INK = 0xFF12201E.toInt(); val MUTED = 0xFF667874.toInt(); val LINE = 0xFFE3EAE8.toInt(); val FIELD = 0xFFF0F4F3.toInt()
    val DANGER = 0xFFD93A3A.toInt(); val DANGER_SOFT = 0xFFFDECEC.toInt()
    val WARN = 0xFFB26A00.toInt(); val WARN_SOFT = 0xFFFFF1D6.toInt()
    val OK = 0xFF2C8C5A.toInt(); val OK_SOFT = 0xFFE2F4E9.toInt()
}
const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun View.dp(v: Int): Int = context.dp(v)

fun shape(color: Int, radiusPx: Float, strokeColor: Int = 0, strokePx: Int = 0): GradientDrawable =
    GradientDrawable().apply { setColor(color); cornerRadius = radiusPx; if (strokePx > 0) setStroke(strokePx, strokeColor) }

fun View.fill(color: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0) {
    background = shape(color, dp(radiusDp).toFloat(), strokeColor, if (strokeDp > 0) Math.max(1, dp(strokeDp)) else 0)
}

// 누르면 물결이 퍼지는 배경
fun View.tappable(color: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0, rippleColor: Int = 0x22000000) {
    val r = dp(radiusDp).toFloat()
    background = RippleDrawable(ColorStateList.valueOf(rippleColor), shape(color, r, strokeColor, if (strokeDp > 0) Math.max(1, dp(strokeDp)) else 0), shape(Color.WHITE, r))
    isClickable = true
}

fun Context.lp(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(if (w > 0) dp(w) else w, if (h > 0) dp(h) else h, weight).also { it.setMargins(dp(l), dp(t), dp(r), dp(b)) }

fun toast(ctx: Context, msg: String) { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }

private fun face(w: Int): Typeface = when (w) { 2 -> Typeface.create("sans-serif", Typeface.BOLD); 1 -> Typeface.create("sans-serif-medium", Typeface.NORMAL); else -> Typeface.create("sans-serif", Typeface.NORMAL) }

// weight: 0 보통, 1 약간 굵게, 2 굵게
fun Context.tv(text: CharSequence, sp: Float = 15f, color: Int = C.INK, weight: Int = 0): TextView =
    TextView(this).apply { this.text = text; textSize = sp; setTextColor(color); typeface = face(weight); includeFontPadding = false }

fun LinearLayout.add(v: View, params: LinearLayout.LayoutParams? = null): View { if (params != null) addView(v, params) else addView(v); return v }

fun Context.vbox(pad: Int = 0): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(pad), dp(pad), dp(pad), dp(pad)) }
fun Context.hbox(center: Boolean = true): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; if (center) gravity = Gravity.CENTER_VERTICAL }

// ---------- 직접 그린 아이콘 ----------
enum class Ic { HOME, BOX, PIN, SLIDERS, PLUS, MINUS, SEARCH, BELL, DOWN, UP, RIGHT, CLOSE, CAMERA, IMAGE, TRASH, CHECK, EDIT, CLOCK, REFRESH }

class IconView(ctx: Context, var kind: Ic, var color: Int = C.INK, private val strokeUnits: Float = 2f) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    override fun onDraw(c: Canvas) {
        val s = Math.min(width, height) / 24f
        c.save(); c.translate((width - 24 * s) / 2f, (height - 24 * s) / 2f); c.scale(s, s)
        p.color = color; p.strokeWidth = strokeUnits; p.style = Paint.Style.STROKE
        val pa = Path()
        when (kind) {
            Ic.HOME -> { pa.moveTo(3f, 11f); pa.lineTo(12f, 3.5f); pa.lineTo(21f, 11f); pa.moveTo(5f, 9.5f); pa.lineTo(5f, 20f); pa.lineTo(19f, 20f); pa.lineTo(19f, 9.5f); pa.moveTo(10f, 20f); pa.lineTo(10f, 14f); pa.lineTo(14f, 14f); pa.lineTo(14f, 20f) }
            Ic.BOX -> { pa.addRoundRect(RectF(3f, 3.5f, 21f, 9f), 1.5f, 1.5f, Path.Direction.CW); pa.moveTo(4.5f, 9f); pa.lineTo(4.5f, 19f); pa.lineTo(19.5f, 19f); pa.lineTo(19.5f, 9f); pa.moveTo(10f, 13f); pa.lineTo(14f, 13f) }
            Ic.PIN -> { pa.moveTo(12f, 21.5f); pa.cubicTo(12f, 21.5f, 5f, 15.5f, 5f, 10f); pa.arcTo(RectF(5f, 3f, 19f, 17f), 180f, 180f); pa.cubicTo(19f, 15.5f, 12f, 21.5f, 12f, 21.5f); pa.addCircle(12f, 10f, 2.8f, Path.Direction.CW) }
            Ic.SLIDERS -> { pa.moveTo(4f, 6f); pa.lineTo(20f, 6f); pa.moveTo(4f, 12f); pa.lineTo(20f, 12f); pa.moveTo(4f, 18f); pa.lineTo(20f, 18f); c.drawPath(pa, p); p.style = Paint.Style.FILL; c.drawCircle(8f, 6f, 2.4f, p); c.drawCircle(16f, 12f, 2.4f, p); c.drawCircle(10f, 18f, 2.4f, p); c.restore(); return }
            Ic.PLUS -> { pa.moveTo(12f, 5f); pa.lineTo(12f, 19f); pa.moveTo(5f, 12f); pa.lineTo(19f, 12f) }
            Ic.MINUS -> { pa.moveTo(5f, 12f); pa.lineTo(19f, 12f) }
            Ic.SEARCH -> { pa.addCircle(10.5f, 10.5f, 6.5f, Path.Direction.CW); pa.moveTo(15.5f, 15.5f); pa.lineTo(21f, 21f) }
            Ic.BELL -> { pa.moveTo(5.5f, 17f); pa.lineTo(5.5f, 11f); pa.arcTo(RectF(5.5f, 4f, 18.5f, 17f), 180f, 180f); pa.lineTo(18.5f, 17f); pa.lineTo(20f, 18.5f); pa.lineTo(4f, 18.5f); pa.close(); pa.moveTo(10f, 21f); pa.lineTo(14f, 21f) }
            Ic.DOWN -> { pa.moveTo(6f, 9f); pa.lineTo(12f, 15f); pa.lineTo(18f, 9f) }
            Ic.UP -> { pa.moveTo(6f, 15f); pa.lineTo(12f, 9f); pa.lineTo(18f, 15f) }
            Ic.RIGHT -> { pa.moveTo(9f, 6f); pa.lineTo(15f, 12f); pa.lineTo(9f, 18f) }
            Ic.CLOSE -> { pa.moveTo(6f, 6f); pa.lineTo(18f, 18f); pa.moveTo(18f, 6f); pa.lineTo(6f, 18f) }
            Ic.CAMERA -> { pa.addRoundRect(RectF(3f, 7f, 21f, 19.5f), 2.5f, 2.5f, Path.Direction.CW); pa.addCircle(12f, 13.2f, 3.6f, Path.Direction.CW); pa.moveTo(8f, 7f); pa.lineTo(9.5f, 4.5f); pa.lineTo(14.5f, 4.5f); pa.lineTo(16f, 7f) }
            Ic.IMAGE -> { pa.addRoundRect(RectF(3f, 4.5f, 21f, 19.5f), 2.5f, 2.5f, Path.Direction.CW); pa.addCircle(8.5f, 10f, 1.6f, Path.Direction.CW); pa.moveTo(3.5f, 17f); pa.lineTo(9f, 12.5f); pa.lineTo(13f, 16f); pa.lineTo(16f, 13.5f); pa.lineTo(20.5f, 17.5f) }
            Ic.TRASH -> { pa.moveTo(4f, 7f); pa.lineTo(20f, 7f); pa.moveTo(9f, 7f); pa.lineTo(9f, 4f); pa.lineTo(15f, 4f); pa.lineTo(15f, 7f); pa.moveTo(6f, 7f); pa.lineTo(6.8f, 20f); pa.lineTo(17.2f, 20f); pa.lineTo(18f, 7f); pa.moveTo(10f, 11f); pa.lineTo(10f, 16f); pa.moveTo(14f, 11f); pa.lineTo(14f, 16f) }
            Ic.CHECK -> { pa.moveTo(5f, 12.5f); pa.lineTo(10f, 17.5f); pa.lineTo(19f, 7f) }
            Ic.EDIT -> { pa.moveTo(4f, 20f); pa.lineTo(4.8f, 15.5f); pa.lineTo(16f, 4.3f); pa.lineTo(19.7f, 8f); pa.lineTo(8.5f, 19.2f); pa.close() }
            Ic.REFRESH -> { pa.arcTo(RectF(4f, 4f, 20f, 20f), -60f, 300f, true); pa.moveTo(20f, 3f); pa.lineTo(20f, 8f); pa.lineTo(15f, 8f) }
            Ic.CLOCK -> { pa.addCircle(12f, 12f, 8.5f, Path.Direction.CW); pa.moveTo(12f, 7f); pa.lineTo(12f, 12f); pa.lineTo(15.5f, 14f) }
        }
        c.drawPath(pa, p); c.restore()
    }
}

fun Context.icon(kind: Ic, sizeDp: Int = 22, color: Int = C.INK): IconView = IconView(this, kind, color).apply { layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)) }

// 둥근 아이콘 버튼
fun Context.iconButton(kind: Ic, color: Int = C.INK, bg: Int = C.FIELD, sizeDp: Int = 40, iconDp: Int = 20, onClick: () -> Unit): FrameLayout =
    FrameLayout(this).apply {
        tappable(bg, sizeDp / 2); layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        addView(IconView(context, kind, color).apply { layoutParams = FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER) })
        setOnClickListener { onClick() }
    }

// ---------- 줄바꿈되는 칩 배치 ----------
class FlowLayout(ctx: Context, private val gapH: Int = 8, private val gapV: Int = 8) : ViewGroup(ctx) {
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val maxW = MeasureSpec.getSize(wSpec) - paddingLeft - paddingRight
        var x = 0; var y = 0; var rowH = 0
        val gh = context.dp(gapH); val gv = context.dp(gapV)
        for (i in 0 until childCount) {
            val v = getChildAt(i); if (v.visibility == GONE) continue
            v.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
            if (x > 0 && x + v.measuredWidth > maxW) { x = 0; y += rowH + gv; rowH = 0 }
            x += v.measuredWidth + gh; rowH = Math.max(rowH, v.measuredHeight)
        }
        setMeasuredDimension(MeasureSpec.getSize(wSpec), y + rowH + paddingTop + paddingBottom)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l - paddingLeft - paddingRight
        var x = 0; var y = 0; var rowH = 0
        val gh = context.dp(gapH); val gv = context.dp(gapV)
        for (i in 0 until childCount) {
            val v = getChildAt(i); if (v.visibility == GONE) continue
            if (x > 0 && x + v.measuredWidth > maxW) { x = 0; y += rowH + gv; rowH = 0 }
            v.layout(paddingLeft + x, paddingTop + y, paddingLeft + x + v.measuredWidth, paddingTop + y + v.measuredHeight)
            x += v.measuredWidth + gh; rowH = Math.max(rowH, v.measuredHeight)
        }
    }
}

// ---------- 자주 쓰는 부품 ----------
fun Context.card(pad: Int = 16): LinearLayout = vbox(pad).apply { fill(C.SURFACE, 20, C.LINE, 1); elevation = dp(1).toFloat() }

fun Context.pill(text: String, fg: Int, bg: Int, sp: Float = 12f): TextView = tv(text, sp, fg, 1).apply { setPadding(dp(9), dp(4), dp(9), dp(4)); fill(bg, 99) }

fun Context.chip(text: String, selected: Boolean, onClick: () -> Unit): TextView =
    tv(text, 14f, if (selected) Color.WHITE else C.INK, 1).apply {
        setPadding(dp(14), dp(9), dp(14), dp(9))
        tappable(if (selected) C.PRIMARY else C.SURFACE, 99, if (selected) C.PRIMARY else C.LINE, 1, if (selected) 0x33FFFFFF else 0x14000000)
        setOnClickListener { onClick() }
    }

fun Context.button(text: String, primary: Boolean = true, danger: Boolean = false, onClick: () -> Unit): TextView {
    val bg = when { danger -> C.DANGER; primary -> C.PRIMARY; else -> C.SURFACE }
    val fg = if (primary || danger) Color.WHITE else C.PRIMARY
    return tv(text, 16f, fg, 2).apply {
        gravity = Gravity.CENTER; setPadding(dp(18), dp(14), dp(18), dp(14))
        tappable(bg, 14, if (primary || danger) bg else C.LINE, 1, if (primary || danger) 0x33FFFFFF else 0x14000000)
        setOnClickListener { onClick() }
    }
}

fun Context.textButton(text: String, color: Int = C.PRIMARY, onClick: () -> Unit): TextView =
    tv(text, 15f, color, 1).apply { setPadding(dp(10), dp(10), dp(10), dp(10)); tappable(Color.TRANSPARENT, 10, 0, 0, 0x14000000); setOnClickListener { onClick() } }

fun Context.input(hint: String, value: String = "", lines: Int = 1, number: Boolean = false, max: Int = 0): EditText =
    EditText(this).apply {
        setText(value); this.hint = hint; textSize = 16f; setTextColor(C.INK); setHintTextColor(0xFF9AA8A5.toInt()); typeface = face(0)
        setPadding(dp(14), dp(12), dp(14), dp(12)); fill(C.FIELD, 14)
        inputType = if (number) InputType.TYPE_CLASS_NUMBER else if (lines > 1) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES else InputType.TYPE_CLASS_TEXT
        if (lines > 1) { minLines = lines; gravity = Gravity.TOP or Gravity.START } else { setSingleLine(true); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE }
        background = shape(C.FIELD, dp(14).toFloat())
        if (max > 0) filters = arrayOf(android.text.InputFilter.LengthFilter(max))
    }

fun EditText.showKeyboard() {
    postDelayed({ requestFocus(); (context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(this, 0) }, 250)
}

fun Context.label(text: String): TextView = tv(text, 13f, C.MUTED, 1).apply { setPadding(dp(2), 0, 0, dp(6)) }

fun Context.sectionTitle(text: String, right: View? = null): LinearLayout = hbox().apply {
    addView(tv(text, 18f, C.INK, 2), LinearLayout.LayoutParams(0, WRAP, 1f)); if (right != null) addView(right)
}

fun Context.emptyState(emoji: String, title: String, sub: String, btn: String? = null, onClick: (() -> Unit)? = null): LinearLayout = vbox(24).apply {
    gravity = Gravity.CENTER_HORIZONTAL
    addView(tv(emoji, 44f), lp(WRAP, WRAP, 0f, 0, 12, 0, 8))
    addView(tv(title, 18f, C.INK, 2).apply { gravity = Gravity.CENTER }, lp(WRAP, WRAP, 0f, 0, 0, 0, 6))
    addView(tv(sub, 14f, C.MUTED).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f) }, lp(MATCH, WRAP, 0f, 8, 0, 8, 14))
    if (btn != null && onClick != null) addView(button(btn, true, false, onClick), lp(WRAP, WRAP))
}

fun statusColors(s: Status): Pair<Int, Int> = when (s) {
    Status.EXPIRED -> Pair(C.DANGER, C.DANGER_SOFT); Status.SOON -> Pair(C.WARN, C.WARN_SOFT); Status.OK -> Pair(C.OK, C.OK_SOFT); Status.NONE -> Pair(C.MUTED, C.FIELD)
}

fun Context.ddayPill(repo: Repo, item: Item): TextView { val st = repo.status(item); val (fg, bg) = statusColors(st); return pill(Dates.dday(repo.daysLeft(item)), fg, bg) }

fun Context.switchView(on: Boolean, onChange: (Boolean) -> Unit): android.widget.Switch =
    android.widget.Switch(this).apply {
        isChecked = on
        thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Color.WHITE, 0xFFF4F4F4.toInt()))
        trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(C.PRIMARY, 0xFFB7C4C1.toInt()))
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

// 숫자 올리고 내리는 부품
fun Context.stepper(value: Int, min: Int, max: Int, onChange: (Int) -> Unit): LinearLayout {
    var v = value
    val label = tv(v.toString(), 18f, C.INK, 2).apply { gravity = Gravity.CENTER; minWidth = dp(44) }
    fun btn(kind: Ic, d: Int): View = FrameLayout(this).apply {
        tappable(C.FIELD, 12); layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        addView(IconView(context, kind, C.INK).apply { layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER) })
        setOnClickListener { val n = (v + d).coerceIn(min, max); if (n != v) { v = n; label.text = n.toString(); onChange(n) } }
    }
    return hbox().apply { addView(btn(Ic.MINUS, -1)); addView(label); addView(btn(Ic.PLUS, 1)) }
}

// ---------- 아래에서 올라오는 창 ----------
class Sheet(val ctx: Context, title: String, private val tall: Boolean = false) {
    val dialog = Dialog(ctx)
    val body: LinearLayout = ctx.vbox().apply { setPadding(ctx.dp(20), ctx.dp(4), ctx.dp(20), ctx.dp(16)) }
    val footer: LinearLayout = ctx.hbox().apply { setPadding(ctx.dp(20), ctx.dp(10), ctx.dp(20), ctx.dp(16)) }
    private val root: LinearLayout = ctx.vbox()
    private val scroll = ScrollView(ctx)
    var onClose: (() -> Unit)? = null

    init {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val r = ctx.dp(26).toFloat()
        root.background = GradientDrawable().apply { setColor(C.SURFACE); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
        root.addView(View(ctx).apply { fill(C.LINE, 99) }, ctx.lp(40, 4, 0f, 0, 10, 0, 0).also { it.gravity = Gravity.CENTER_HORIZONTAL })
        val head = ctx.hbox().apply { setPadding(ctx.dp(20), ctx.dp(10), ctx.dp(12), ctx.dp(4)) }
        head.addView(ctx.tv(title, 20f, C.INK, 2), LinearLayout.LayoutParams(0, WRAP, 1f))
        head.addView(ctx.iconButton(Ic.CLOSE, C.MUTED, C.FIELD, 38, 18) { dialog.dismiss() })
        root.addView(head)
        scroll.isFillViewport = false; scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.addView(body, FrameLayout.LayoutParams(MATCH, WRAP))
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, if (tall) 0 else WRAP, if (tall) 1f else 0f))
        root.addView(footer)
        dialog.setContentView(root, ViewGroup.LayoutParams(MATCH, if (tall) MATCH else WRAP))
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnDismissListener { onClose?.invoke() }
    }

    fun show() {
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val dm = ctx.resources.displayMetrics
            setLayout(MATCH, if (tall) (dm.heightPixels * 0.92f).toInt() else WRAP)
            setGravity(Gravity.BOTTOM); setDimAmount(0.45f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            attributes = attributes.also { it.verticalMargin = 0f }
        }
        val maxH = (ctx.resources.displayMetrics.heightPixels * 0.7f).toInt()
        if (!tall) scroll.layoutParams = (scroll.layoutParams as LinearLayout.LayoutParams)
        root.post {
            if (!tall && scroll.height > maxH) scroll.layoutParams = LinearLayout.LayoutParams(MATCH, maxH)
            root.translationY = root.height.toFloat(); root.animate().translationY(0f).setDuration(220).start()
        }
    }
    fun dismiss() = dialog.dismiss()
    fun hideFooterIfEmpty() { if (footer.childCount == 0) footer.visibility = View.GONE }
}

fun confirmSheet(ctx: Context, title: String, message: String, okText: String, danger: Boolean = false, onOk: () -> Unit) {
    val s = Sheet(ctx, title)
    s.body.addView(ctx.tv(message, 15f, C.MUTED).apply { setLineSpacing(0f, 1.3f) })
    s.footer.addView(ctx.button("취소", false) { s.dismiss() }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.rightMargin = ctx.dp(10) })
    s.footer.addView(ctx.button(okText, !danger, danger) { s.dismiss(); onOk() }, LinearLayout.LayoutParams(0, WRAP, 1f))
    s.show()
}

fun askTextSheet(ctx: Context, title: String, hint: String, initial: String = "", okText: String = "저장", onOk: (String) -> Unit) {
    val s = Sheet(ctx, title)
    val et = ctx.input(hint, initial)
    s.body.addView(et, ctx.lp(MATCH, WRAP))
    val go = { val t = et.text.toString().trim(); if (t.isEmpty()) toast(ctx, "이름을 입력해 주세요.") else { s.dismiss(); onOk(t) } }
    et.setOnEditorActionListener { _, _, _ -> go(); true }
    s.footer.addView(ctx.button("취소", false) { s.dismiss() }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.rightMargin = ctx.dp(10) })
    s.footer.addView(ctx.button(okText) { go() }, LinearLayout.LayoutParams(0, WRAP, 1f))
    s.show(); et.showKeyboard()
}

// 목록에서 하나 고르기
fun chooseSheet(ctx: Context, title: String, options: List<Pair<String, String>>, selected: String?, onPick: (String) -> Unit) {
    val s = Sheet(ctx, title)
    for ((id, text) in options) {
        val sel = id == selected
        val row = ctx.hbox().apply {
            setPadding(ctx.dp(14), ctx.dp(14), ctx.dp(14), ctx.dp(14)); tappable(if (sel) C.PRIMARY_SOFT else C.SURFACE, 14)
            addView(ctx.tv(text, 16f, if (sel) C.PRIMARY_DARK else C.INK, if (sel) 2 else 0), LinearLayout.LayoutParams(0, WRAP, 1f))
            if (sel) addView(ctx.icon(Ic.CHECK, 20, C.PRIMARY))
            setOnClickListener { s.dismiss(); onPick(id) }
        }
        s.body.addView(row, ctx.lp(MATCH, WRAP, 0f, 0, 2, 0, 2))
    }
    s.hideFooterIfEmpty(); s.show()
}
