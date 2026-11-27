package com.family.myhome

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------- 기록 (서버에 남은 기록) ----------
object LogSheet {
    private val fmt = DateTimeFormatter.ofPattern("M/d HH:mm")
    fun text(l: LogEntry): String = when (l.type) {
        "add" -> "${l.name} ${l.qty}${l.unit} 등록"; "in" -> "${l.name} +${l.qty}${l.unit}"; "out" -> "${l.name} -${l.qty}${l.unit}"
        "used" -> "${l.name} 다 썼어요"; "delete" -> "${l.name} 삭제"; "edit" -> l.name + (if (l.note.isNotEmpty()) " (${l.note})" else ""); else -> l.name
    }
    private fun icon(t: String) = when (t) { "add" -> "➕"; "in" -> "📥"; "out" -> "📤"; "used" -> "✅"; "delete" -> "🗑️"; "edit" -> "✏️"; else -> "•" }
    fun row(ctx: Context, l: LogEntry): View = ctx.hbox().apply {
        setPadding(ctx.dp(4), ctx.dp(9), ctx.dp(4), ctx.dp(9))
        addView(ctx.tv(icon(l.type), 18f).apply { gravity = Gravity.CENTER; minWidth = ctx.dp(34) })
        addView(ctx.vbox().apply {
            addView(ctx.tv(text(l), 14.5f, C.INK, 1).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            if (l.by.isNotEmpty()) addView(ctx.tv(l.by, 12f, C.MUTED), ctx.lp(WRAP, WRAP, 0f, 0, 2, 0, 0))
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(ctx.tv(Instant.ofEpochMilli(l.ts).atZone(ZoneId.systemDefault()).format(fmt), 12.5f, C.MUTED))
    }
    fun show(act: MainActivity) {
        val s = Sheet(act, "기록", tall = true)
        if (act.repo.logs.isEmpty()) s.body.addView(act.emptyState("🗒️", "아직 기록이 없어요", "물품을 등록하거나 수량을 바꾸면 여기에 남아요."))
        for (l in act.repo.logs) s.body.addView(row(act, l))
        s.body.addView(act.tv("최근 ${act.repo.logs.size}개만 보여 줘요.", 12.5f, C.MUTED).apply { gravity = Gravity.CENTER }, act.lp(MATCH, WRAP, 0f, 0, 12, 0, 0))
        s.hideFooterIfEmpty(); s.show()
    }
}

// ---------- 방과 수납 위치 (방은 고정, 위치는 추가·이름 바꾸기·삭제) ----------
object RoomSheet {
    private fun done(act: MainActivity, s: Sheet, roomId: String): (String?) -> Unit = { err -> if (err != null) toast(act, err) else { s.dismiss(); show(act, roomId) } }

    fun show(act: MainActivity, roomId: String) {
        val repo = act.repo; val room = repo.room(roomId) ?: return
        val s = Sheet(act, "${room.icon} ${room.name}", tall = true)
        val inRoom = repo.items.filter { repo.roomIdOf(it) == roomId }
        val spots = repo.spotsOf(roomId)
        s.body.addView(act.tv("물품 ${inRoom.size}개 · 수납 위치 ${spots.size}개", 14f, C.MUTED), act.lp(MATCH, WRAP, 0f, 2, 0, 0, 12))
        s.body.addView(act.button("이 방의 물품 모두 보기") { s.dismiss(); act.showPlace(roomId, "") }, act.lp(MATCH, WRAP, 0f, 0, 0, 0, 16))
        s.body.addView(act.tv("수납 위치", 16f, C.INK, 2), act.lp(MATCH, WRAP, 0f, 2, 0, 0, 8))
        for (sp in spots) {
            val n = inRoom.count { it.spotId == sp.id }
            val row = act.hbox().apply {
                setPadding(act.dp(14), act.dp(10), act.dp(8), act.dp(10)); tappable(C.FIELD, 14)
                addView(act.tv(sp.name, 16f, C.INK, 1), LinearLayout.LayoutParams(0, WRAP, 1f))
                addView(act.pill("${n}개", C.PRIMARY_DARK, C.PRIMARY_SOFT, 12f))
                addView(act.iconButton(Ic.EDIT, C.MUTED, Color.TRANSPARENT, 40, 18) { askTextSheet(act, "수납 위치 이름", "예: 서랍장", sp.name) { name -> repo.renameSpot(roomId, sp.id, name, done(act, s, roomId)) } })
                addView(act.iconButton(Ic.TRASH, C.DANGER, Color.TRANSPARENT, 40, 18) { deleteSpot(act, room, sp) { s.dismiss(); show(act, roomId) } })
                setOnClickListener { s.dismiss(); act.showPlace(roomId, sp.id) }
            }
            s.body.addView(row, act.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        }
        s.body.addView(act.textButton("방 이름 바꾸기") { askTextSheet(act, "방 이름 (12자까지)", "예: 주방", room.name) { n -> repo.renameRoom(roomId, n, done(act, s, roomId)) } }, act.lp(WRAP, WRAP, 0f, 0, 10, 0, 0))
        s.footer.addView(act.button("+ 수납 위치 추가") { askTextSheet(act, "수납 위치 추가", "예: 냉장실, 서랍장", "", "추가") { repo.addSpot(roomId, it, done(act, s, roomId)) } }, LinearLayout.LayoutParams(MATCH, WRAP))
        s.show()
    }

    private fun deleteSpot(act: MainActivity, room: Room, sp: Spot, reopen: () -> Unit) {
        val repo = act.repo
        val others = repo.spotsOf(room.id).filter { it.id != sp.id }
        if (others.isEmpty()) { toast(act, "방마다 수납 위치가 하나는 있어야 해요."); return }
        val n = repo.items.count { it.spotId == sp.id }
        val go = { target: String -> repo.deleteSpot(room.id, sp, target) { err -> if (err != null) toast(act, err) else { toast(act, "지웠어요."); reopen() } } }
        if (n == 0) confirmSheet(act, "수납 위치 삭제", "'${sp.name}'을(를) 지울까요?", "삭제", true) { go("") }
        else chooseSheet(act, "'${sp.name}'의 물품 ${n}개를 어디로 옮길까요?", others.map { it.id to it.name }, null) { target ->
            confirmSheet(act, "수납 위치 삭제", "'${sp.name}'을(를) 지우고 물품 ${n}개를 '${repo.spotName(target)}'(으)로 옮길까요?", "삭제", true) { go(target) }
        }
    }
}

// ---------- 보관 분류 (서버 분류. 알림 받을 분류는 이 폰에서만 정해요) ----------
object CatSheet {
    fun show(act: MainActivity) {
        val repo = act.repo
        val s = Sheet(act, "보관 분류", tall = true)
        s.body.addView(act.tv("분류 이름은 가족 모두에게 바뀌어요. 스위치는 이 폰의 알림에서 받을 분류예요. 분류를 지우면 그 물품은 '기타'로 옮겨져요.", 13.5f, C.MUTED).apply { setLineSpacing(0f, 1.25f) }, act.lp(MATCH, WRAP, 0f, 2, 0, 0, 10))
        val reopen: (String?) -> Unit = { err -> if (err != null) toast(act, err) else { s.dismiss(); show(act) } }
        for (c in repo.cats) {
            val n = repo.items.count { it.catId == c.id }
            val row = act.hbox().apply {
                setPadding(act.dp(12), act.dp(8), act.dp(6), act.dp(8)); tappable(C.FIELD, 14)
                addView(act.tv(repo.catIcon(c.id), 22f).apply { gravity = Gravity.CENTER; minWidth = act.dp(40) })
                addView(act.vbox().apply {
                    addView(act.tv(c.label, 16f, C.INK, 2)); addView(act.tv("물품 ${n}개" + (if (c.hint.isNotEmpty()) " · ${c.hint}" else ""), 12.5f, C.MUTED), act.lp(WRAP, WRAP, 0f, 0, 3, 0, 0))
                    setOnClickListener { askTextSheet(act, "분류 이름 (12자까지)", "예: 냉장", c.label) { n2 -> repo.catOp(mapOf("op" to "edit", "id" to c.id, "label" to n2, "hint" to c.hint), reopen) } }
                }, LinearLayout.LayoutParams(0, WRAP, 1f))
                addView(act.switchView(repo.isAlertCat(c.id)) { v -> repo.setAlertCat(c.id, v) })
                if (c.id != "etc") addView(act.iconButton(Ic.TRASH, C.DANGER, Color.TRANSPARENT, 40, 18) {
                    confirmSheet(act, "분류 삭제", "'${c.label}' 분류를 지울까요? 물품 ${n}개는 '기타'로 옮겨져요. 가족 모두에게 적용돼요.", "삭제", true) { repo.catOp(mapOf("op" to "delete", "id" to c.id), reopen) }
                })
            }
            s.body.addView(row, act.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        }
        s.footer.addView(act.button("+ 분류 추가") { askTextSheet(act, "분류 추가 (12자까지)", "예: 반려동물", "", "추가") { n -> repo.catOp(mapOf("op" to "add", "label" to n, "hint" to ""), reopen) } }, LinearLayout.LayoutParams(MATCH, WRAP))
        s.show()
    }
}

// ---------- 엑셀 가져오기 미리보기 ----------
object ImportSheet {
    fun show(act: MainActivity, plan: ImportPlanner.Plan) {
        val s = Sheet(act, "엑셀 가져오기", tall = plan.skipped.size > 3)
        val total = plan.total
        if (total == 0 && plan.skipped.isNotEmpty() && plan.unchanged == 0) s.body.addView(act.tv("가져올 수 있는 줄이 없어요.", 16f, C.INK, 2), act.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        else {
            s.body.addView(act.hbox(false).apply {
                fun box(n: Int, t: String, fg: Int, bg: Int): View = act.vbox(12).apply { fill(bg, 16); addView(act.tv(n.toString(), 24f, fg, 2)); addView(act.tv(t, 13f, fg, 1), act.lp(WRAP, WRAP, 0f, 0, 3, 0, 0)) }
                addView(box(plan.adds.size, "새로 등록", C.OK, C.OK_SOFT), LinearLayout.LayoutParams(0, WRAP, 1f))
                addView(box(plan.updates.size, "업데이트", C.PRIMARY_DARK, C.PRIMARY_SOFT), LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = act.dp(8) })
                addView(box(plan.unchanged, "변경 없음", C.MUTED, C.FIELD), LinearLayout.LayoutParams(0, WRAP, 1f).also { it.leftMargin = act.dp(8) })
            }, act.lp(MATCH, WRAP, 0f, 0, 0, 0, 12))
            if (plan.newSpots.isNotEmpty()) s.body.addView(act.tv("새 수납 위치 ${plan.newSpots.size}개도 함께 만들어요.", 13.5f, C.MUTED), act.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
            s.body.addView(act.tv("사진은 엑셀로 옮기지 않아요. 새로 등록한 물품에는 사진이 없고, 업데이트하는 물품의 사진은 그대로 남아요.", 12.5f, C.MUTED).apply { setLineSpacing(0f, 1.2f) }, act.lp(MATCH, WRAP, 0f, 0, 0, 0, 8))
        }
        if (plan.skipped.isNotEmpty()) {
            s.body.addView(act.tv("확인이 필요한 줄 ${plan.skipped.size}개", 14f, C.WARN, 2), act.lp(MATCH, WRAP, 0f, 4, 0, 0, 6))
            for (m in plan.skipped.take(12)) s.body.addView(act.tv("· $m", 13f, C.MUTED).apply { setLineSpacing(0f, 1.2f) }, act.lp(MATCH, WRAP, 0f, 0, 0, 0, 4))
            if (plan.skipped.size > 12) s.body.addView(act.tv("… 외 ${plan.skipped.size - 12}줄", 13f, C.MUTED))
        }
        s.footer.addView(act.button("닫기", false) { s.dismiss() }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.rightMargin = act.dp(10) })
        if (total > 0) {
            var busy = false
            val go = act.button("${total}개 반영") {}
            go.setOnClickListener {
                if (busy) return@setOnClickListener
                busy = true; go.text = "반영 중…"; go.alpha = 0.6f
                act.repo.applyImport(plan) { err -> if (err != null) { busy = false; go.text = "${total}개 반영"; go.alpha = 1f; toast(act, err) } else { s.dismiss(); toast(act, "엑셀 내용을 반영했어요.") } }
            }
            s.footer.addView(go, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        s.show()
    }
}
