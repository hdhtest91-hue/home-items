package com.family.myhome

import android.app.DatePickerDialog
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.time.LocalDate

// 물품 등록·수정 창
class ItemEditor(private val act: MainActivity) {
    private val repo = act.repo

    fun show(existing: Item?, preSpot: String = "", preCat: String = "") {
        val ctx = act
        val isNew = existing == null
        val s = Sheet(ctx, if (isNew) "물품 추가" else "물품 수정", tall = true)
        var image = existing?.image ?: ""
        var qty = existing?.qty ?: 1
        var unit = existing?.unit ?: "개"
        var expiry = existing?.expiry ?: ""
        var spotId = existing?.spotId ?: preSpot
        var roomId = repo.spot(spotId)?.roomId ?: ""
        var catId = existing?.catId ?: preCat.ifEmpty { "etc" }
        var saving = false

        // ----- 사진 -----
        val photoBox = FrameLayout(ctx)
        fun drawPhoto() { photoBox.removeAllViews(); photoBox.addView(Cards.tile(act, Item(id = "tmp", name = "", image = image, catId = catId), 84)) }
        val photoBtns = ctx.vbox().apply { setPadding(ctx.dp(14), 0, 0, 0) }
        fun btn(kind: Ic, text: String, onClick: () -> Unit): View = ctx.hbox().apply {
            setPadding(ctx.dp(12), ctx.dp(9), ctx.dp(14), ctx.dp(9)); tappable(C.FIELD, 12)
            addView(ctx.icon(kind, 18, C.PRIMARY_DARK)); addView(ctx.tv(text, 14f, C.INK, 1), ctx.lp(WRAP, WRAP, 0f, 8, 0, 0, 0)); setOnClickListener { onClick() }
        }
        fun onPicked(data: String?) { if (data == null) toast(ctx, "사진을 가져오지 못했어요. 다른 사진을 골라 주세요.") else { image = data; drawPhoto() } }
        photoBtns.addView(btn(Ic.CAMERA, "카메라로 찍기") { act.pickPhoto(true) { onPicked(it) } })
        photoBtns.addView(btn(Ic.IMAGE, "갤러리에서 고르기") { act.pickPhoto(false) { onPicked(it) } }, ctx.lp(WRAP, WRAP, 0f, 0, 6, 0, 0))
        photoBtns.addView(btn(Ic.TRASH, "사진 빼기") { image = ""; drawPhoto() }, ctx.lp(WRAP, WRAP, 0f, 0, 6, 0, 0))
        drawPhoto()
        s.body.addView(ctx.hbox().apply { addView(photoBox); addView(photoBtns) }, ctx.lp(MATCH, WRAP, 0f, 0, 8, 0, 14))

        // ----- 글자 칸 -----
        val etName = ctx.input("예: 우유", existing?.name ?: "", max = 60)
        val etPurpose = ctx.input("예: 아침 식사용", existing?.purpose ?: "", max = 30)
        val etMemo = ctx.input("개봉일, 구매처 등", existing?.memo ?: "", lines = 2, max = 100)
        s.body.addView(ctx.label("물품 이름 *")); s.body.addView(etName, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 14))
        s.body.addView(ctx.label("용도")); s.body.addView(etPurpose, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 14))
        s.body.addView(ctx.label("메모")); s.body.addView(etMemo, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 수량과 단위 -----
        val unitBtn = ctx.tv(unit, 16f, C.PRIMARY_DARK, 2).apply { gravity = Gravity.CENTER; setPadding(ctx.dp(18), ctx.dp(12), ctx.dp(18), ctx.dp(12)); tappable(C.PRIMARY_SOFT, 14) }
        unitBtn.setOnClickListener { chooseSheet(ctx, "단위", (UNITS + listOfNotNull(unit.takeIf { it !in UNITS })).map { it to it }, unit) { unit = it; unitBtn.text = it } }
        s.body.addView(ctx.label("수량과 단위"))
        s.body.addView(ctx.hbox().apply { addView(ctx.stepper(qty, 0, 99999) { qty = it }); addView(unitBtn, ctx.lp(WRAP, WRAP, 0f, 14, 0, 0, 0)) }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 유통기한 -----
        val expBtn = ctx.tv("", 16f, C.INK, 1).apply { setPadding(ctx.dp(14), ctx.dp(13), ctx.dp(14), ctx.dp(13)); tappable(C.FIELD, 14) }
        fun drawExp() {
            val d = Dates.parse(expiry)
            expBtn.text = if (d == null) "기한 없음 (눌러서 고르기)" else "${d.year}년 " + Dates.korean(d)
            expBtn.setTextColor(if (d == null) C.MUTED else C.INK)
        }
        drawExp()
        expBtn.setOnClickListener {
            val d = Dates.parse(expiry) ?: LocalDate.now()
            DatePickerDialog(ctx, { _, y, m, day -> expiry = Dates.fmt(LocalDate.of(y, m + 1, day)); drawExp() }, d.year, d.monthValue - 1, d.dayOfMonth).show()
        }
        val quick = FlowLayout(ctx, 8, 8)
        fun q(text: String, f: () -> LocalDate?) = quick.addView(ctx.chip(text, false) { expiry = f()?.let { Dates.fmt(it) } ?: ""; drawExp() })
        q("+1주") { LocalDate.now().plusWeeks(1) }; q("+1개월") { LocalDate.now().plusMonths(1) }; q("+3개월") { LocalDate.now().plusMonths(3) }; q("+1년") { LocalDate.now().plusYears(1) }; q("기한 없음") { null }
        s.body.addView(ctx.label("유통기한")); s.body.addView(expBtn, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 8)); s.body.addView(quick, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 위치 (방 → 수납 위치) -----
        val roomBtn = ctx.tv("", 16f, C.INK, 1).apply { setPadding(ctx.dp(14), ctx.dp(13), ctx.dp(14), ctx.dp(13)); tappable(C.FIELD, 14) }
        val spotBtn = ctx.tv("", 16f, C.INK, 1).apply { setPadding(ctx.dp(14), ctx.dp(13), ctx.dp(14), ctx.dp(13)); tappable(C.FIELD, 14) }
        fun drawPlace() {
            roomBtn.text = repo.roomName(roomId).ifEmpty { "방 고르기 (미정)" }; roomBtn.setTextColor(if (roomId.isEmpty()) C.MUTED else C.INK)
            spotBtn.text = if (roomId.isEmpty()) "먼저 방을 골라 주세요" else repo.spotName(spotId).ifEmpty { "수납 위치 고르기" }
            spotBtn.setTextColor(if (spotId.isEmpty()) C.MUTED else C.INK); spotBtn.alpha = if (roomId.isEmpty()) 0.5f else 1f
        }
        drawPlace()
        roomBtn.setOnClickListener {
            chooseSheet(ctx, "방", listOf("" to "미정") + repo.rooms.map { it.id to "${it.icon}  ${it.name}" }, roomId) { roomId = it; spotId = ""; drawPlace() }
        }
        spotBtn.setOnClickListener {
            if (roomId.isEmpty()) { toast(ctx, "먼저 방을 골라 주세요."); return@setOnClickListener }
            chooseSheet(ctx, "수납 위치", repo.spotsOf(roomId).map { it.id to it.name }, spotId) { spotId = it; drawPlace() }
        }
        s.body.addView(ctx.label("위치"))
        s.body.addView(ctx.hbox().apply { addView(roomBtn, LinearLayout.LayoutParams(0, WRAP, 1f)); addView(spotBtn, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = ctx.dp(8) }) }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 14))

        // ----- 보관 분류 -----
        val catBox = FlowLayout(ctx, 8, 8)
        fun drawCats() {
            catBox.removeAllViews()
            for (c in repo.cats) catBox.addView(ctx.chip("${repo.catIcon(c.id)} ${c.label}", c.id == catId) { catId = c.id; drawCats(); drawPhoto() })
        }
        drawCats()
        s.body.addView(ctx.label("보관 분류")); s.body.addView(catBox, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 20))

        // ----- 아래 버튼 -----
        val saveBtn = ctx.button("저장") {}
        if (!isNew) s.footer.addView(ctx.textButton("삭제", C.DANGER) {
            if (saving) return@textButton
            confirmSheet(ctx, "물품 삭제", "'${existing!!.name}'을(를) 목록에서 지울까요? 되돌릴 수 없어요.", "삭제", true) {
                repo.deleteItem(existing.id) { err -> if (err != null) toast(ctx, err) else { s.dismiss(); toast(ctx, "지웠어요.") } }
            }
        })
        s.footer.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        s.footer.addView(ctx.button("취소", false) { s.dismiss() }, LinearLayout.LayoutParams(WRAP, WRAP).also { it.rightMargin = ctx.dp(10) })
        saveBtn.setOnClickListener {
            if (saving) return@setOnClickListener
            val name = etName.text.toString().trim()
            if (name.isEmpty()) { toast(ctx, "물품 이름을 입력해 주세요."); etName.requestFocus(); return@setOnClickListener }
            if (roomId.isNotEmpty() && spotId.isEmpty()) { toast(ctx, "수납 위치도 골라 주세요. (위치를 정하지 않으려면 방을 '미정'으로 바꿔 주세요)"); return@setOnClickListener }
            if (expiry.isNotEmpty() && Dates.parse(expiry) == null) expiry = ""
            val it = existing?.copy() ?: Item(id = "", name = name)
            it.name = name; it.purpose = etPurpose.text.toString().trim(); it.memo = etMemo.text.toString().trim()
            it.qty = qty; it.unit = unit; it.expiry = expiry; it.catId = catId; it.spotId = spotId; it.image = image
            saving = true; saveBtn.text = "저장 중…"; saveBtn.alpha = 0.6f
            val done = { err: String? ->
                if (err != null) { saving = false; saveBtn.text = "저장"; saveBtn.alpha = 1f; toast(ctx, err) }
                else { s.dismiss(); toast(ctx, if (isNew) "등록했어요." else "저장했어요.") }
            }
            if (isNew) repo.addItem(it, done) else repo.updateItem(it, done)
        }
        s.footer.addView(saveBtn)
        s.show()
        if (isNew) etName.showKeyboard()
    }
}
