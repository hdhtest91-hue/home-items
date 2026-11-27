package com.family.myhome

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter

abstract class Screen(val act: MainActivity) {
    abstract val view: View
    abstract fun refresh()
    open fun onShow() {}
}

fun scrollPage(act: MainActivity): Pair<ScrollView, LinearLayout> {
    val sv = ScrollView(act).apply { setBackgroundColor(C.BG); isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
    val col = act.vbox().apply { setPadding(act.dp(16), act.dp(18), act.dp(16), act.dp(28)) }
    sv.addView(col, FrameLayout.LayoutParams(MATCH, WRAP)); return Pair(sv, col)
}

// ===================== 홈 =====================
class HomeScreen(act: MainActivity) : Screen(act) {
    private val repo = act.repo
    private val page = scrollPage(act)
    private var expanded = false
    override val view: View get() = page.first
    init { refresh() }

    override fun refresh() {
        val ctx = act; val col = page.second; col.removeAllViews()
        val today = repo.today(); val urgent = repo.urgent()
        // 맨 위: 제목 + 추가 버튼
        val top = ctx.hbox()
        val titles = ctx.vbox()
        titles.addView(ctx.tv("우리집 물품관리", 25f, C.INK, 2))
        titles.addView(ctx.tv(Dates.korean(today), 14f, C.MUTED, 0), ctx.lp(WRAP, WRAP, 0f, 0, 6, 0, 0))
        titles.addView(ctx.tv(act.syncText(), 12.5f, if (repo.offline) C.WARN else C.MUTED, 1), ctx.lp(WRAP, WRAP, 0f, 0, 4, 0, 0))
        top.addView(titles, LinearLayout.LayoutParams(0, WRAP, 1f))
        top.addView(ctx.iconButton(Ic.REFRESH, C.PRIMARY_DARK, C.PRIMARY_SOFT, 44, 20) { act.syncNow() }, ctx.lp(44, 44, 0f, 0, 0, 10, 0))
        top.addView(ctx.iconButton(Ic.PLUS, Color.WHITE, C.PRIMARY, 46, 22) { act.openEditor(null) })
        col.addView(top, ctx.lp(MATCH, WRAP, 0f, 2, 0, 2, 16))

        // 요약 카드
        val expired = urgent.count { it.days < 0 }; val soon = urgent.size - expired
        val hero = ctx.vbox(20).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF139488.toInt(), C.PRIMARY_DARK)).apply { cornerRadius = ctx.dp(26).toFloat() }
            elevation = ctx.dp(3).toFloat()
        }
        hero.addView(ctx.tv("오늘 확인할 물품", 14f, 0xCCFFFFFF.toInt(), 1))
        hero.addView(ctx.tv(if (!repo.loaded) "불러오는 중…" else if (repo.items.isEmpty()) "아직 비어 있어요" else if (urgent.isEmpty()) "모두 괜찮아요 🎉" else "${urgent.size}개", 32f, Color.WHITE, 2), ctx.lp(WRAP, WRAP, 0f, 0, 6, 0, 16))
        val tiles = ctx.hbox(false)
        fun statTile(n: Int, text: String, onClick: () -> Unit): View = ctx.vbox(12).apply {
            fill(0x26FFFFFF, 16); tappable(0x26FFFFFF, 16, 0, 0, 0x33FFFFFF)
            addView(ctx.tv(n.toString(), 24f, Color.WHITE, 2)); addView(ctx.tv(text, 13f, 0xD9FFFFFF.toInt(), 1), ctx.lp(WRAP, WRAP, 0f, 0, 3, 0, 0)); setOnClickListener { onClick() }
        }
        tiles.addView(statTile(expired, "지남") { act.showItems(Status.EXPIRED) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        tiles.addView(statTile(soon, "${repo.alertDays}일 이내") { act.showItems(Status.SOON) }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = ctx.dp(8) })
        tiles.addView(statTile(repo.items.size, "전체") { act.showItems(null) }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = ctx.dp(8) })
        hero.addView(tiles)
        col.addView(hero, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 16))

        if (!repo.loaded) {
            val c = ctx.card(16); c.addView(ctx.tv("서버에서 물품 목록을 가져오고 있어요. 잠시만 기다려 주세요.", 14.5f, C.MUTED)); col.addView(c, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 16))
        } else if (repo.items.isEmpty()) {
            val c = ctx.card(8); c.addView(ctx.emptyState("🏠", "첫 물품을 등록해 보세요", "냉장고 속 우유부터 서랍 속 약까지,\n유통기한이 있는 물건을 담아 두면\n기한이 다가올 때 알려 드려요.", "+ 물품 추가") { act.openEditor(null) }); col.addView(c, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 16))
        } else if (urgent.isNotEmpty()) {
            // 확인이 필요해요 (3개까지만 보이고 더보기/접기)
            val c = ctx.card(14)
            c.addView(ctx.sectionTitle("확인이 필요해요", ctx.pill("냉장·냉동·실온 먼저", C.PRIMARY_DARK, C.PRIMARY_SOFT, 11f)), ctx.lp(MATCH, WRAP, 0f, 4, 2, 4, 6))
            val shown = if (expanded) urgent.take(30) else urgent.take(3)
            for (u in shown) c.addView(Cards.urgentRow(act, u))
            if (urgent.size > 3) {
                val more = ctx.hbox().apply {
                    gravity = Gravity.CENTER; setPadding(0, ctx.dp(12), 0, ctx.dp(6)); tappable(Color.TRANSPARENT, 12)
                    addView(ctx.tv(if (expanded) "접기" else "… ${urgent.size - 3}개 더보기", 14f, C.PRIMARY, 2)); addView(ctx.icon(if (expanded) Ic.UP else Ic.DOWN, 18, C.PRIMARY), ctx.lp(18, 18, 0f, 4, 0, 0, 0))
                    setOnClickListener { expanded = !expanded; refresh() }
                }
                c.addView(more)
            }
            col.addView(c, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 16))
        } else {
            val c = ctx.card(16).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            c.addView(ctx.tv("✅", 26f)); c.addView(ctx.vbox().apply { setPadding(ctx.dp(14), 0, 0, 0); addView(ctx.tv("임박하거나 지난 물품이 없어요", 16f, C.INK, 2)); addView(ctx.tv("기한이 다가오면 알림으로 알려 드릴게요.", 13.5f, C.MUTED), ctx.lp(WRAP, WRAP, 0f, 0, 4, 0, 0)) })
            col.addView(c, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 16))
        }

        // 최근 기록
        if (repo.logs.isNotEmpty()) {
            val c = ctx.card(14)
            c.addView(ctx.sectionTitle("최근 기록", ctx.textButton("전체 보기") { LogSheet.show(act) }), ctx.lp(MATCH, WRAP, 0f, 4, 0, 0, 4))
            for (l in repo.logs.take(5)) c.addView(LogSheet.row(act, l))
            col.addView(c)
        }
    }
}

// 필터 상태 (물품 화면과 홈이 같이 써요)
object ItemFilter {
    var q = ""; var status: Status? = null; var catId = ""; var roomId = ""; var spotId = ""; var group = 0
    fun reset() { q = ""; status = null; catId = ""; roomId = ""; spotId = "" }
}

// ===================== 물품 =====================
class ItemsScreen(act: MainActivity) : Screen(act) {
    private val repo = act.repo
    private val root = FrameLayout(act)
    private val dynamicBox = act.vbox()
    private val listBox = act.vbox().apply { setPadding(act.dp(16), act.dp(4), act.dp(16), act.dp(96)) }
    private val countView = act.tv("", 14f, C.MUTED, 1)
    private lateinit var searchEt: EditText
    private var limit = 40
    override val view: View get() = root

    init {
        val ctx = act
        val page = ctx.vbox().apply { setBackgroundColor(C.BG) }
        val head = ctx.vbox().apply { setPadding(ctx.dp(16), ctx.dp(18), ctx.dp(16), ctx.dp(4)) }
        val titleRow = ctx.hbox(); titleRow.addView(ctx.tv("물품", 25f, C.INK, 2), LinearLayout.LayoutParams(0, WRAP, 1f)); titleRow.addView(countView)
        head.addView(titleRow, ctx.lp(MATCH, WRAP, 0f, 2, 0, 2, 12))
        val box = ctx.hbox().apply { fill(C.SURFACE, 16, C.LINE, 1); setPadding(ctx.dp(14), 0, ctx.dp(8), 0) }
        box.addView(ctx.icon(Ic.SEARCH, 20, C.MUTED))
        searchEt = EditText(ctx).apply {
            hint = "이름, 용도, 위치로 찾기"; textSize = 16f; setTextColor(C.INK); setHintTextColor(0xFF9AA8A5.toInt()); background = null; setSingleLine(true)
            setPadding(ctx.dp(10), ctx.dp(13), ctx.dp(6), ctx.dp(13)); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable?) { val t = s?.toString() ?: ""; if (t != ItemFilter.q) { ItemFilter.q = t; limit = 40; rebuildList() } }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        box.addView(searchEt, LinearLayout.LayoutParams(0, WRAP, 1f))
        head.addView(box, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        head.addView(dynamicBox)
        page.addView(head)
        val sv = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        sv.addView(listBox, FrameLayout.LayoutParams(MATCH, WRAP)); page.addView(sv, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(page, FrameLayout.LayoutParams(MATCH, MATCH))
        val fab = FrameLayout(ctx).apply {
            tappable(C.PRIMARY, 30, 0, 0, 0x33FFFFFF); elevation = ctx.dp(6).toFloat()
            addView(ctx.icon(Ic.PLUS, 26, Color.WHITE).apply { layoutParams = FrameLayout.LayoutParams(ctx.dp(26), ctx.dp(26), Gravity.CENTER) })
            setOnClickListener { act.openEditor(null, ItemFilter.spotId, ItemFilter.catId) }
        }
        root.addView(fab, FrameLayout.LayoutParams(ctx.dp(60), ctx.dp(60), Gravity.BOTTOM or Gravity.END).also { it.setMargins(0, 0, ctx.dp(18), ctx.dp(18)) })
        refresh()
    }

    private fun hscroll(build: (LinearLayout) -> Unit): View {
        val h = HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        val row = act.hbox().apply { setPadding(0, 0, act.dp(8), 0) }; build(row); h.addView(row); return h
    }

    override fun refresh() {
        val ctx = act
        if (searchEt.text.toString() != ItemFilter.q) searchEt.setText(ItemFilter.q)
        dynamicBox.removeAllViews()
        // 상태 칩
        dynamicBox.addView(hscroll { row ->
            val st = listOf<Pair<Status?, String>>(null to "전체", Status.EXPIRED to "지남", Status.SOON to "임박", Status.OK to "여유", Status.NONE to "기한 없음")
            for ((s, t) in st) row.addView(ctx.chip(t, ItemFilter.status == s) { ItemFilter.status = s; limit = 40; refresh() }, ctx.lp(WRAP, WRAP, 0f, 0, 0, 8, 0))
        }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        // 분류 칩
        dynamicBox.addView(hscroll { row ->
            row.addView(ctx.chip("모든 분류", ItemFilter.catId.isEmpty()) { ItemFilter.catId = ""; limit = 40; refresh() }, ctx.lp(WRAP, WRAP, 0f, 0, 0, 8, 0))
            for (c in repo.cats) row.addView(ctx.chip("${repo.catIcon(c.id)} ${c.label}", ItemFilter.catId == c.id) { ItemFilter.catId = if (ItemFilter.catId == c.id) "" else c.id; limit = 40; refresh() }, ctx.lp(WRAP, WRAP, 0f, 0, 0, 8, 0))
        }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        // 위치 필터 표시 + 보기 방식
        val line = ctx.hbox()
        if (ItemFilter.roomId.isNotEmpty()) {
            val t = if (ItemFilter.roomId == "__none") "위치 미정" else listOf(repo.roomName(ItemFilter.roomId), repo.spotName(ItemFilter.spotId)).filter { it.isNotEmpty() }.joinToString(" › ")
            val pill = ctx.hbox().apply { setPadding(ctx.dp(12), ctx.dp(7), ctx.dp(8), ctx.dp(7)); tappable(C.PRIMARY_SOFT, 99); addView(ctx.icon(Ic.PIN, 16, C.PRIMARY_DARK)); addView(ctx.tv(t, 13.5f, C.PRIMARY_DARK, 2), ctx.lp(WRAP, WRAP, 0f, 5, 0, 5, 0)); addView(ctx.icon(Ic.CLOSE, 16, C.PRIMARY_DARK)); setOnClickListener { ItemFilter.roomId = ""; ItemFilter.spotId = ""; limit = 40; refresh() } }
            line.addView(pill)
        }
        line.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        val seg = ctx.hbox().apply { fill(C.FIELD, 12); setPadding(ctx.dp(3), ctx.dp(3), ctx.dp(3), ctx.dp(3)) }
        listOf("위치별", "분류별", "기한순").forEachIndexed { i, t ->
            val sel = ItemFilter.group == i
            seg.addView(ctx.tv(t, 13f, if (sel) C.INK else C.MUTED, if (sel) 2 else 1).apply { setPadding(ctx.dp(11), ctx.dp(7), ctx.dp(11), ctx.dp(7)); if (sel) fill(C.SURFACE, 9); setOnClickListener { ItemFilter.group = i; limit = 40; refresh() } })
        }
        line.addView(seg)
        dynamicBox.addView(line, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 6))
        rebuildList()
    }

    private fun visible(): List<Item> = repo.items.filter { i ->
        (ItemFilter.status == null || repo.status(i) == ItemFilter.status) &&
            (ItemFilter.catId.isEmpty() || i.catId == ItemFilter.catId) && (ItemFilter.roomId.isEmpty() || (if (ItemFilter.roomId == "__none") repo.spot(i.spotId) == null else repo.roomIdOf(i) == ItemFilter.roomId)) &&
            (ItemFilter.spotId.isEmpty() || i.spotId == ItemFilter.spotId) &&
            Logic.matches(i, ItemFilter.q, repo.roomName(repo.roomIdOf(i)), repo.spotName(i.spotId), repo.cat(i.catId).label)
    }

    private fun rebuildList() {
        val ctx = act; listBox.removeAllViews()
        val items = Logic.sortByExpiry(visible(), repo.today())
        countView.text = if (items.size == repo.items.size) "${items.size}개" else "${items.size} / ${repo.items.size}개"
        if (items.isEmpty()) {
            val filtered = repo.items.isNotEmpty()
            listBox.addView(ctx.emptyState(if (filtered) "🔍" else "📦", if (filtered) "찾는 물품이 없어요" else "물품이 없어요", if (filtered) "검색어나 필터를 바꿔 보세요." else "오른쪽 아래 + 버튼으로 첫 물품을 등록해 보세요.", if (filtered) "필터 지우기" else null, if (filtered) ({ ItemFilter.reset(); limit = 40; refresh() }) else null))
            return
        }
        val slice = items.take(limit)
        // 묶음 만들기
        data class G(val key: String, val title: String, val order: Int, val list: MutableList<Item>)
        val groups = LinkedHashMap<String, G>()
        for (i in slice) {
            val (key, title, order) = when (ItemFilter.group) {
                0 -> { val sp = repo.spot(i.spotId); val r = if (sp != null) repo.room(sp.roomId) else null
                    if (sp == null || r == null) Triple("-", "위치 미정", 99999)
                    else Triple(sp.id, "${r.icon} ${r.name} › ${sp.name}", repo.rooms.indexOfFirst { it.id == r.id } * 100 + repo.spotsOf(r.id).indexOfFirst { it.id == sp.id }) }
                1 -> { val c = repo.cat(i.catId); Triple(c.id, "${repo.catIcon(c.id)} ${c.label}", repo.cats.indexOfFirst { it.id == c.id }) }
                else -> Triple("all", "", 0)
            }
            groups.getOrPut(key) { G(key, title, order, ArrayList()) }.list.add(i)
        }
        for (g in groups.values.sortedBy { it.order }) {
            if (g.title.isNotEmpty()) listBox.addView(ctx.hbox().apply { addView(ctx.tv(g.title, 14.5f, C.INK, 2), LinearLayout.LayoutParams(0, WRAP, 1f)); addView(ctx.pill("${g.list.size}", C.MUTED, C.FIELD, 12f)) }, ctx.lp(MATCH, WRAP, 0f, 4, 14, 4, 8))
            for (i in g.list) listBox.addView(Cards.item(act, i, { act.openEditor(i) }), ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        }
        if (items.size > limit) listBox.addView(ctx.button("더 보기 (${items.size - limit}개 남음)", false) { limit += 40; rebuildList() }, ctx.lp(MATCH, WRAP, 0f, 0, 6, 0, 0))
    }
}
