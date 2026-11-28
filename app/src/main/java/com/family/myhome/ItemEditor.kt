package com.family.myhome

import android.app.DatePickerDialog
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.view.ViewOutlineProvider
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

        // ----- 라벨 사진으로 자동 입력 -----
        var scanning = false
        var startScan: (Boolean) -> Unit = {}
        fun showScanResult(res: Protocol.ScanResult) {
            val sh = Sheet(ctx, "읽은 결과")
            var useName = res.name.isNotEmpty(); var useExp = res.expiry.isNotEmpty()
            val d = Dates.parse(res.expiry)
            fun row(title: String, value: String, valueColor: Int, canUse: Boolean, on: Boolean, change: (Boolean) -> Unit): View = ctx.hbox().apply {
                setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(10), ctx.dp(12)); fill(C.FIELD, 16)
                addView(ctx.vbox().apply { addView(ctx.tv(title, 13f, C.MUTED, 1)); addView(ctx.tv(value, 17f, valueColor, 2), ctx.lp(WRAP, WRAP, 0f, 0, 4, 0, 0)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
                if (canUse) addView(ctx.vbox().apply { gravity = Gravity.CENTER; addView(ctx.switchView(on) { v -> change(v) }); addView(ctx.tv("적용", 11.5f, C.MUTED), ctx.lp(WRAP, WRAP, 0f, 2, 0, 0, 0)) })
            }
            sh.body.addView(row("제품 이름", res.name.ifEmpty { "읽지 못했어요" }, if (res.name.isEmpty()) C.MUTED else C.INK, res.name.isNotEmpty(), useName) { useName = it }, ctx.lp(MATCH, WRAP, 0f, 0, 4, 0, 10))
            val expText = if (d == null) "찾지 못했어요" else "${d.year}년 " + Dates.korean(d)
            sh.body.addView(row("유통기한" + (if (res.label.isNotEmpty()) " (${res.label})" else ""), expText, if (d == null) C.MUTED else C.INK, d != null, useExp) { useExp = it }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
            if (res.computed) sh.body.addView(ctx.pill("제조일 + 기간으로 계산한 날짜예요. 포장에 적힌 소비기한과 맞는지 꼭 확인해 주세요.", C.WARN, C.WARN_SOFT, 12.5f), ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            if (d != null && res.expired) sh.body.addView(ctx.pill("이미 지난 날짜예요. 날짜가 맞는지 확인해 주세요.", C.DANGER, C.DANGER_SOFT, 12.5f), ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            if (d == null) sh.body.addView(ctx.tv("날짜 부분이 크게 보이게, 빛 반사 없이 가까이에서 다시 찍어 보세요.", 13.5f, C.MUTED), ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            if (res.note.isNotEmpty()) sh.body.addView(ctx.tv("참고: ${res.note}", 13f, C.MUTED).apply { setLineSpacing(0f, 1.2f) }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            sh.body.addView(ctx.tv("자동으로 읽은 내용은 틀릴 수 있어요. 적용한 뒤에도 한 번 더 확인해 주세요.", 12.5f, C.MUTED))
            sh.footer.addView(ctx.button("다시 찍기", false) { sh.dismiss(); startScan(true) }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.rightMargin = ctx.dp(10) })
            sh.footer.addView(ctx.button("적용") {
                if (useName && res.name.isNotEmpty()) etName.setText(res.name)
                if (useExp && d != null) { expiry = res.expiry; drawExp() }
                sh.dismiss(); toast(ctx, "입력했어요. 확인하고 저장을 눌러 주세요.")
            }, LinearLayout.LayoutParams(0, WRAP, 1f))
            sh.show()
        }
        fun runScan(camera: Boolean) {
            if (scanning) return
            act.pickScanPhoto(camera) { b64 ->
                if (b64 == null) { toast(ctx, "사진을 가져오지 못했어요. 다시 시도해 주세요."); return@pickScanPhoto }
                scanning = true; toast(ctx, "사진을 읽는 중이에요. 몇 초 걸려요.")
                repo.scanLabel(b64) { err, res -> scanning = false; if (err != null || res == null) toast(ctx, err ?: "읽지 못했어요.") else showScanResult(res) }
            }
        }
        startScan = { camera: Boolean ->
            val go = {
                if (!repo.hasGemini) {
                    val sh = Sheet(ctx, "사진 인식 설정이 필요해요")
                    sh.body.addView(ctx.tv("라벨 사진으로 유통기한을 읽으려면 Gemini 키가 필요해요.\n더보기 → 사진 인식에서 키를 넣으면 바로 쓸 수 있어요. (무료 키로 돼요)", 15f, C.MUTED).apply { setLineSpacing(0f, 1.3f) })
                    sh.footer.addView(ctx.button("알겠어요") { sh.dismiss() }, LinearLayout.LayoutParams(MATCH, WRAP)); sh.show()
                } else runScan(camera)
            }
            if (repo.kakao == null) repo.loadKakao { go() } else go()
        }
        val banner = ctx.vbox(14).apply { fill(C.PRIMARY_SOFT, 18) }
        banner.addView(ctx.tv("📷 라벨 사진으로 자동 입력", 16f, C.PRIMARY_DARK, 2))
        banner.addView(ctx.tv("제품 이름과 유통기한이 보이게 찍으면 읽어서 채워 줘요.", 13f, C.MUTED), ctx.lp(MATCH, WRAP, 0f, 0, 4, 0, 10))
        banner.addView(ctx.hbox().apply { addView(btn(Ic.CAMERA, "라벨 찍기") { startScan(true) }); addView(btn(Ic.IMAGE, "갤러리") { startScan(false) }, ctx.lp(WRAP, WRAP, 0f, 8, 0, 0, 0)) })
        s.body.addView(banner, 0, ctx.lp(MATCH, WRAP, 0f, 0, 6, 0, 14))

        // ----- 제품 검색 (이름 후보 + 사진 후보) -----
        fun openSearch() {
            val sh = Sheet(ctx, "제품 검색", tall = true)
            val et = ctx.input("제품 이름 (예: 서울우유 흰우유)", etName.text.toString().trim(), max = 40)
            val status = ctx.tv("", 13.5f, C.MUTED).apply { setLineSpacing(0f, 1.2f) }
            val products = ctx.vbox(); val photos = FlowLayout(ctx, 10, 10)
            fun usePhoto(url: String) {
                toast(ctx, "사진을 가져오는 중이에요…")
                repo.productImage(url) { err, data ->
                    if (err != null || data == null) toast(ctx, err ?: "사진을 가져오지 못했어요.")
                    else { val small = Photos.shrinkToThumb(data); if (small == null) toast(ctx, "사진을 줄이지 못했어요. 다른 사진을 골라 주세요.") else { image = small; drawPhoto(); sh.dismiss(); toast(ctx, "사진을 넣었어요. 저장을 눌러야 반영돼요.") } }
                }
            }
            fun thumb(url: String, size: Int): ImageView = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP; fill(C.FIELD, 14); outlineProvider = ViewOutlineProvider.BACKGROUND; clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(ctx.dp(size), ctx.dp(size)); act.loadThumb(url, this)
            }
            fun drawPhotos(list: List<Protocol.PhotoCand>) { photos.removeAllViews(); for (pc in list) photos.addView(thumb(pc.image, 92).apply { setOnClickListener { usePhoto(pc.image) } }) }
            fun drawProducts(list: List<Protocol.Product>) {
                products.removeAllViews()
                for (p in list) products.addView(ctx.hbox().apply {
                    setPadding(ctx.dp(10), ctx.dp(8), ctx.dp(10), ctx.dp(8)); tappable(C.FIELD, 14)
                    if (p.image.startsWith("https://")) addView(thumb(p.image, 44).apply { setOnClickListener { usePhoto(p.image) } }, ctx.lp(44, 44, 0f, 0, 0, 10, 0))
                    addView(ctx.vbox().apply { addView(ctx.tv(p.name, 15.5f, C.INK, 2)); if (p.brand.isNotEmpty()) addView(ctx.tv(p.brand, 12.5f, C.MUTED), ctx.lp(WRAP, WRAP, 0f, 0, 2, 0, 0)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
                    setOnClickListener {
                        etName.setText(p.name); toast(ctx, "이름을 넣었어요. 아래에서 사진을 골라 보세요.")
                        val q = (if (p.brand.isNotEmpty() && !p.name.contains(p.brand)) p.brand + " " else "") + p.name
                        repo.photoSearch(q) { err, list -> if (err == null && list != null && list.isNotEmpty()) drawPhotos(list) }
                    }
                }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            }
            fun search() {
                val q = et.text.toString().trim()
                if (q.length < 2) { toast(ctx, "두 글자 이상 입력해 주세요."); return }
                status.text = "검색하는 중이에요…"
                repo.productSearch(q) { err, res ->
                    if (err != null || res == null) { status.text = err ?: "검색하지 못했어요." ; return@productSearch }
                    drawProducts(res.products); drawPhotos(res.photos)
                    val sb = StringBuilder(if (res.products.isEmpty() && res.photos.isEmpty()) "검색 결과가 없어요. 이름을 조금 바꿔 보세요." else "제품 ${res.products.size}개 · 사진 ${res.photos.size}개")
                    if (res.foodErr.isNotEmpty()) sb.append("\n").append(res.foodErr)
                    if (res.kakaoErr.isNotEmpty()) sb.append("\n").append(res.kakaoErr)
                    else if (!res.hasKakao) sb.append("\n사진 후보를 보려면 구글 시트 설정에 카카오 REST API 키가 필요해요.")
                    status.text = sb.toString()
                }
            }
            et.setOnEditorActionListener { _, _, _ -> search(); true }
            sh.body.addView(ctx.hbox().apply { addView(et, LinearLayout.LayoutParams(0, WRAP, 1f)); addView(ctx.button("검색") { search() }, ctx.lp(WRAP, WRAP, 0f, 8, 0, 0, 0)) }, ctx.lp(MATCH, WRAP, 0f, 2, 0, 0, 8))
            sh.body.addView(status, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
            sh.body.addView(products)
            sh.body.addView(ctx.label("사진 후보 (눌러서 고르기)"), ctx.lp(MATCH, WRAP, 0f, 8, 0, 0, 0)); sh.body.addView(photos)
            sh.hideFooterIfEmpty(); sh.show()
            if (et.text.toString().trim().length >= 2) search()
        }
        val ni = s.body.indexOfChild(etName)
        s.body.addView(btn(Ic.SEARCH, "제품 검색 (이름·사진 찾기)") { openSearch() }, ni + 1, ctx.lp(WRAP, WRAP, 0f, 0, 0, 0, 14))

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
