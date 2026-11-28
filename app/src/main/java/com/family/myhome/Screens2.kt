package com.family.myhome

import android.app.TimePickerDialog
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

// ===================== 위치 =====================
class PlacesScreen(act: MainActivity) : Screen(act) {
    private val repo = act.repo
    private val page = scrollPage(act)
    override val view: View get() = page.first
    init { refresh() }

    override fun refresh() {
        val ctx = act; val col = page.second; col.removeAllViews()
        col.addView(ctx.tv("위치", 25f, C.INK, 2), ctx.lp(MATCH, WRAP, 0f, 2, 0, 2, 4))
        col.addView(ctx.tv("방을 눌러 수납 위치를 관리하고, 그 위치의 물품을 모아 봐요.", 14f, C.MUTED), ctx.lp(MATCH, WRAP, 0f, 2, 0, 2, 16))
        val rooms = repo.rooms
        var i = 0
        while (i < rooms.size) {
            val row = ctx.hbox(false)
            for (k in 0..1) {
                val r = rooms.getOrNull(i + k)
                row.addView(if (r != null) roomCard(r) else View(ctx), LinearLayout.LayoutParams(0, WRAP, 1f).also { if (k == 1) it.leftMargin = ctx.dp(12) })
            }
            col.addView(row, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 12)); i += 2
        }
        val none = repo.items.count { repo.spot(it.spotId) == null }
        if (none > 0) {
            val c = ctx.hbox().apply { setPadding(ctx.dp(16), ctx.dp(14), ctx.dp(16), ctx.dp(14)); tappable(C.SURFACE, 18, C.LINE, 1); setOnClickListener { act.showPlace("__none", "") } }
            c.addView(ctx.tv("📭", 22f)); c.addView(ctx.tv("위치 미정 물품", 16f, C.INK, 1), LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = ctx.dp(12) }); c.addView(ctx.pill("${none}개", C.MUTED, C.FIELD, 12.5f))
            col.addView(c, ctx.lp(MATCH, WRAP, 0f, 0, 4, 0, 0))
        }
    }

    private fun roomCard(r: Room): View {
        val ctx = act
        val inRoom = repo.items.filter { repo.roomIdOf(it) == r.id }
        val urgent = inRoom.count { val d = repo.daysLeft(it); d != null && d <= repo.alertDays }
        val c = ctx.vbox(16).apply { tappable(C.SURFACE, 20, C.LINE, 1); elevation = ctx.dp(1).toFloat(); setOnClickListener { RoomSheet.show(act, r.id) } }
        val top = ctx.hbox(); top.addView(ctx.tv(r.icon, 30f), LinearLayout.LayoutParams(0, WRAP, 1f))
        if (urgent > 0) top.addView(ctx.pill("확인 $urgent", C.DANGER, C.DANGER_SOFT, 11.5f))
        c.addView(top); c.addView(ctx.tv(r.name, 17f, C.INK, 2), ctx.lp(WRAP, WRAP, 0f, 0, 12, 0, 0))
        c.addView(ctx.tv("물품 ${inRoom.size}개", 13.5f, C.MUTED), ctx.lp(WRAP, WRAP, 0f, 0, 4, 0, 0))
        return c
    }
}

// ===================== 더보기 =====================
class SettingsScreen(act: MainActivity) : Screen(act) {
    private val repo = act.repo
    private val page = scrollPage(act)
    override val view: View get() = page.first
    init { refresh() }

    override fun onShow() { if (repo.connected) repo.loadKakao { refresh() } }

    private fun section(title: String): LinearLayout {
        val ctx = act; val c = ctx.card(16)
        page.second.addView(ctx.tv(title, 14f, C.MUTED, 2), ctx.lp(MATCH, WRAP, 0f, 6, 8, 0, 8)); page.second.addView(c); return c
    }
    private fun row(emoji: String, title: String, sub: String = "", danger: Boolean = false, onClick: () -> Unit): View {
        val ctx = act
        return ctx.hbox().apply {
            setPadding(ctx.dp(4), ctx.dp(12), ctx.dp(4), ctx.dp(12)); tappable(Color.TRANSPARENT, 12, 0, 0, 0x14000000)
            addView(ctx.tv(emoji, 20f).apply { gravity = Gravity.CENTER; minWidth = ctx.dp(38) })
            addView(ctx.vbox().apply { addView(ctx.tv(title, 16f, if (danger) C.DANGER else C.INK, 1)); if (sub.isNotEmpty()) addView(ctx.tv(sub, 12.5f, C.MUTED).apply { setLineSpacing(0f, 1.2f) }, ctx.lp(WRAP, WRAP, 0f, 0, 3, 0, 0)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(ctx.icon(Ic.RIGHT, 18, C.MUTED)); setOnClickListener { onClick() }
        }
    }
    private fun divider(): View = View(act).apply { setBackgroundColor(C.LINE) }.also { it.layoutParams = LinearLayout.LayoutParams(MATCH, 1).also { p -> p.setMargins(act.dp(4), 0, act.dp(4), 0) } }
    private fun small(text: String, sp: Float = 13f, color: Int = C.MUTED) = act.tv(text, sp, color).apply { setLineSpacing(0f, 1.25f) }

    @Suppress("UNCHECKED_CAST")
    override fun refresh() {
        val ctx = act; val col = page.second; col.removeAllViews()
        col.addView(ctx.tv("더보기", 25f, C.INK, 2), ctx.lp(MATCH, WRAP, 0f, 2, 0, 2, 8))

        // ----- 이 폰의 알림 -----
        val n = section("이 폰의 알림")
        val permOk = Notifier.canNotify(ctx)
        n.addView(ctx.hbox().apply {
            addView(ctx.vbox().apply { addView(ctx.tv("유통기한 알림", 16.5f, C.INK, 2)); addView(ctx.tv("정한 시각에 이 폰으로 알려 줘요", 12.5f, C.MUTED), ctx.lp(WRAP, WRAP, 0f, 0, 3, 0, 0)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(ctx.switchView(repo.alertOn) { v -> repo.alertOn = v; Notifier.schedule(ctx); if (v && !Notifier.canNotify(ctx)) act.askNotifyPermission(); refresh() })
        }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 12))
        if (repo.alertOn) {
            if (!permOk) n.addView(ctx.hbox().apply {
                fill(C.WARN_SOFT, 14); setPadding(ctx.dp(14), ctx.dp(12), ctx.dp(8), ctx.dp(12))
                addView(ctx.tv("알림 권한이 꺼져 있어요", 14f, C.WARN, 2), LinearLayout.LayoutParams(0, WRAP, 1f)); addView(ctx.textButton("허용하기", C.WARN) { act.askNotifyPermission() })
            }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 12))
            val timeText = (if (repo.alertHour < 12) "오전 " else "오후 ") + (if (repo.alertHour % 12 == 0) 12 else repo.alertHour % 12) + ":" + String.format("%02d", repo.alertMinute)
            n.addView(ctx.hbox().apply {
                addView(ctx.tv("알림 시각", 15.5f, C.INK, 1), LinearLayout.LayoutParams(0, WRAP, 1f))
                addView(ctx.tv(timeText, 16f, C.PRIMARY_DARK, 2).apply { setPadding(ctx.dp(16), ctx.dp(10), ctx.dp(16), ctx.dp(10)); tappable(C.PRIMARY_SOFT, 12); setOnClickListener {
                    TimePickerDialog(ctx, { _, h, m -> repo.alertHour = h; repo.alertMinute = m; Notifier.schedule(ctx); refresh() }, repo.alertHour, repo.alertMinute, false).show()
                } })
            }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 12))
            n.addView(ctx.tv("알림 받을 분류", 14f, C.MUTED, 1), ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            val flow = FlowLayout(ctx, 8, 8)
            for (c in repo.cats) flow.addView(ctx.chip("${repo.catIcon(c.id)} ${c.label}", repo.isAlertCat(c.id)) { repo.setAlertCat(c.id, !repo.isAlertCat(c.id)); refresh() })
            n.addView(flow, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 14))
            n.addView(ctx.button("지금 알림 받아보기", false) { if (!Notifier.canNotify(ctx)) act.askNotifyPermission() else { Notifier.show(ctx, true); toast(ctx, "알림을 보냈어요. 상단바를 확인해 보세요.") } }, ctx.lp(MATCH, WRAP))
        }
        n.addView(ctx.hbox().apply {
            addView(ctx.vbox().apply { addView(ctx.tv("임박 기준", 15.5f, C.INK, 1)); addView(ctx.tv("유통기한 며칠 전부터 알릴까요? (가족 모두에게 적용)", 12.5f, C.MUTED), ctx.lp(WRAP, WRAP, 0f, 0, 3, 0, 0)) }, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(ctx.stepper(repo.alertDays, 0, 60) { d -> act.saveDays(d) })
        }, ctx.lp(MATCH, WRAP, 0f, 14, 0, 0, 0))

        // ----- 가족 카카오톡 알림 (서버) -----
        val k = section("가족 카카오톡 알림")
        val kv = repo.kakao
        if (kv == null) k.addView(small("불러오는 중이에요…"))
        else {
            val connected = kv["connected"] == true
            val status = (kv["status"] as? String) ?: ""
            k.addView(ctx.hbox().apply {
                addView(ctx.pill(if (connected) "보내는 계정 연결됨" else "보내는 계정 연결 안 됨", if (connected) C.OK else C.WARN, if (connected) C.OK_SOFT else C.WARN_SOFT, 12.5f))
            }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            if (status.isNotEmpty()) k.addView(small("최근 상태: $status", 12.5f), ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
            val rec = (kv["recipients"] as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
            if (rec.isEmpty()) k.addView(small("아직 알림 받을 사람이 없어요. 아래 \"카톡 알림 받기\"를 눌러 등록해 보세요."), ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
            for (r in rec) {
                val uuid = (r["uuid"] as? String) ?: continue; val on = r["on"] == true; val live = r["live"] != false
                k.addView(ctx.hbox().apply {
                    setPadding(0, ctx.dp(4), 0, ctx.dp(4))
                    addView(ctx.vbox().apply {
                        addView(ctx.tv((r["name"] as? String) ?: "", 15.5f, C.INK, 1))
                        if (!live) addView(ctx.tv("지금 카카오 목록에 없음 · 다시 등록이 필요해요", 12f, C.WARN), ctx.lp(WRAP, WRAP, 0f, 0, 2, 0, 0))
                    }, LinearLayout.LayoutParams(0, WRAP, 1f))
                    addView(ctx.switchView(on) { v -> repo.setRecipient(uuid, v) { err -> if (err != null) { toast(ctx, err); refresh() } } })
                })
            }
            k.addView(ctx.button("💬 카톡 알림 받기") { act.startKakaoJoin() }, ctx.lp(MATCH, WRAP, 0f, 12, 0, 0, 8))
            k.addView(ctx.hbox().apply {
                addView(ctx.button("목록 새로고침", false) { repo.refreshFriends { err -> if (err != null) toast(ctx, err) else { toast(ctx, "목록을 새로고쳤어요."); refresh() } } }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.rightMargin = ctx.dp(8) })
                addView(ctx.button("테스트 카톡", false) { repo.testKakao { err, ok -> toast(ctx, err ?: "${ok}명에게 테스트 카톡을 보냈어요.") } }, LinearLayout.LayoutParams(0, WRAP, 1f))
            })
            k.addView(ctx.textButton(if (connected) "보내는 계정 다시 연결하기" else "보내는 계정 연결하기") { act.openSenderPage() }, ctx.lp(WRAP, WRAP, 0f, 6, 0, 0, 0))
            k.addView(small("\"카톡 알림 받기\"를 누르면 카카오 동의 화면이 열려요. 로그인하고 두 항목에 동의한 뒤 앱으로 돌아오면 알림 목록에 자동으로 추가돼요. 받는 사람은 보내는 계정의 카톡 친구여야 해요.", 12.5f), ctx.lp(MATCH, WRAP, 0f, 8, 0, 0, 0))
        }

        // ----- 사진 인식 (Gemini) -----
        val gm = section("사진 인식 (Gemini)")
        val kv2 = repo.kakao
        if (kv2 == null) gm.addView(small("불러오는 중이에요…"))
        else {
            val has = repo.hasGemini
            gm.addView(ctx.hbox().apply { addView(ctx.pill(if (has) "키가 저장돼 있어요" else "키가 없어요", if (has) C.OK else C.WARN, if (has) C.OK_SOFT else C.WARN_SOFT, 12.5f)) }, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            gm.addView(small("물품 등록 화면에서 라벨을 찍으면 제품 이름과 유통기한을 읽어서 채워 줘요. Google Gemini의 무료 키가 필요해요. 키는 구글 시트의 설정 시트에 저장되고 가족 모두에게 적용돼요."), ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
            val et = ctx.input("Gemini 키를 붙여넣어요 (AQ… 또는 AIza…)", "", max = 300)
            gm.addView(et, ctx.lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
            gm.addView(ctx.hbox().apply {
                addView(ctx.button("키 저장") { val k = et.text.toString().trim(); if (k.isEmpty()) toast(ctx, "키를 먼저 붙여넣어 주세요.") else repo.saveGeminiKey(k) { err -> if (err != null) toast(ctx, err) else { toast(ctx, "키를 저장했어요."); refresh() } } }, LinearLayout.LayoutParams(0, WRAP, 1f))
                if (has) addView(ctx.button("키 지우기", false, true) { repo.clearGeminiKey { err -> if (err != null) toast(ctx, err) else { toast(ctx, "키를 지웠어요."); refresh() } } }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = ctx.dp(8) })
            })
            gm.addView(small("키 만드는 방법: ① 브라우저에서 aistudio.google.com/apikey 에 들어가 구글 계정으로 로그인해요. ② \"API 키 만들기\"를 누르고 프로젝트를 고르거나 새로 만들어요. ③ 나온 긴 키(AQ… 또는 AIza…로 시작)를 복사해서 위에 붙여넣고 저장해요.", 12.5f), ctx.lp(MATCH, WRAP, 0f, 12, 0, 0, 6))
            gm.addView(small("사진은 읽기 위해 Google로 전송돼요. 무료 키는 사진 내용이 서비스 개선에 쓰일 수 있으니 사람 얼굴이나 개인정보가 보이는 사진은 찍지 마세요. 읽은 결과는 틀릴 수 있어서, 저장 전에 꼭 확인해 주세요.", 12.5f))
        }

        // ----- 정리 -----
        val o = section("정리")
        o.addView(row("🏷️", "보관 분류", "${repo.cats.size}개 · 이름 바꾸기·추가·삭제") { CatSheet.show(act) })
        o.addView(divider())
        o.addView(row("🗒️", "기록 보기", "가족이 등록·수정한 내역") { LogSheet.show(act) })

        // ----- 데이터 -----
        val d = section("데이터")
        d.addView(row("🔄", "지금 새로 불러오기", "서버(구글 시트)에서 최신 목록을 가져와요") { act.syncNow() })
        d.addView(divider())
        d.addView(row("📤", "엑셀로 내보내기", "지금 물품을 엑셀 파일로 저장해요 (등록 양식으로도 써요)") { act.exportXlsx() })
        d.addView(divider())
        d.addView(row("📥", "엑셀로 가져오기", "엑셀로 한꺼번에 등록·업데이트해요") { act.importXlsx() })

        // ----- 연결 -----
        val c = section("연결")
        c.addView(ctx.tv("연결된 이름: ${repo.userName}", 15.5f, C.INK, 1))
        c.addView(small("서버: ${repo.url.take(48)}…", 12f), ctx.lp(MATCH, WRAP, 0f, 4, 0, 0, 10))
        c.addView(ctx.hbox().apply {
            addView(ctx.button("이름·서버 바꾸기", false) { act.showGate("") }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.rightMargin = ctx.dp(8) })
            addView(ctx.button("연결 끊기", false, true) { confirmSheet(ctx, "연결 끊기", "이 폰에 저장된 서버 주소와 비밀번호, 목록을 지워요. 서버의 데이터는 그대로 남아요.", "연결 끊기", true) { repo.disconnect(); act.showGate("") } }, LinearLayout.LayoutParams(0, WRAP, 1f))
        })
        c.addView(small("앱 버전 ${act.versionText()} · 데이터는 구글 시트에 저장돼요.", 12f), ctx.lp(MATCH, WRAP, 0f, 10, 0, 0, 0))
    }
}
