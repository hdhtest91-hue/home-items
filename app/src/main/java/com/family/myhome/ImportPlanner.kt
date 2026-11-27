package com.family.myhome

// 엑셀에서 읽은 줄들을 지금 물품과 비교해서 "새로 등록 / 업데이트 / 건너뜀"을 정해요 (저장은 하지 않아요).
object ImportPlanner {
    val HEAD = listOf("물품 이름", "용도", "메모", "방", "수납 위치", "수량", "단위", "유통기한", "보관 분류")

    class Plan(
        val adds: MutableList<Item> = ArrayList(),
        val updates: MutableList<Item> = ArrayList(),
        val newSpots: MutableList<Spot> = ArrayList(),
        val skipped: MutableList<String> = ArrayList(),
        var unchanged: Int = 0,
    ) { val total get() = adds.size + updates.size }

    private fun norm(s: String) = s.trim().lowercase().replace(Regex("\\s+"), " ")
    const val MAX_SPOTS_PER_ROOM = 20

    fun plan(rows: List<List<String>>, cats: List<Cat>, rooms: List<Room>, spots: List<Spot>, items: List<Item>, newId: () -> String, max: Int = 500): Plan {
        val plan = Plan()
        if (rows.isEmpty()) { plan.skipped.add("엑셀이 비어 있어요."); return plan }
        val head = rows[0].map { norm(it) }
        val hasHead = head.any { it == "물품 이름" || it == "이름" || it == "물품" }
        fun col(vararg names: String, default: Int): Int { if (!hasHead) return default; return head.indexOfFirst { h -> names.any { norm(it) == h } } }
        val cName = col("물품 이름", "이름", "물품", default = 0); val cPurpose = col("용도", default = 1); val cMemo = col("메모", default = 2)
        val cRoom = col("방", default = 3); val cSpot = col("수납 위치", "위치", default = 4); val cQty = col("수량", default = 5)
        val cUnit = col("단위", default = 6); val cExp = col("유통기한", default = 7); val cCat = col("보관 분류", "분류", default = 8)
        if (cName < 0) { plan.skipped.add("'물품 이름' 칸을 찾지 못했어요."); return plan }
        val body = if (hasHead) rows.drop(1) else rows
        val offset = if (hasHead) 2 else 1
        if (body.size > max) { plan.skipped.add("한 번에 ${max}줄까지만 올릴 수 있어요. (${body.size}줄)"); return plan }

        val roomByName = HashMap<String, Room>(); rooms.forEach { roomByName[norm(it.name)] = it }
        val spotKey = HashMap<String, Spot>(); spots.forEach { spotKey[it.roomId + "|" + norm(it.name)] = it }
        val spotCount = HashMap<String, Int>(); spots.forEach { spotCount[it.roomId] = (spotCount[it.roomId] ?: 0) + 1 }
        val newInRoom = HashMap<String, Int>()
        val catByLabel = HashMap<String, Cat>(); cats.forEach { catByLabel[norm(it.label)] = it }
        val etc = catByLabel[norm("기타")] ?: cats.lastOrNull()
        val work = HashMap<String, Item>(); val order = ArrayList<String>()
        val existing = HashMap<String, Item>(); items.forEach { existing[norm(it.name) + "|" + it.spotId] = it }

        body.forEachIndexed { idx, r ->
            fun cell(c: Int) = if (c >= 0 && c < r.size) r[c].trim() else ""
            val name = cell(cName)
            if (name.isEmpty()) return@forEachIndexed
            val line = "${idx + offset}행 ($name)"
            var exp: String? = null
            if (cExp >= 0) { val raw = cell(cExp); if (raw.isEmpty()) exp = "" else { val d = Dates.parse(raw); if (d == null) { plan.skipped.add("$line: 유통기한 모양을 읽지 못했어요 ($raw)"); return@forEachIndexed }; exp = Dates.fmt(d) } }
            val qtyRaw = cell(cQty); var qty: Int? = null
            if (qtyRaw.isNotEmpty()) { val q = qtyRaw.toDoubleOrNull(); if (q == null || q < 0 || q > 99999) { plan.skipped.add("$line: 수량을 읽지 못했어요 ($qtyRaw)"); return@forEachIndexed }; qty = Math.round(q).toInt() }
            val catLabel = cell(cCat); var cat: Cat? = null
            if (catLabel.isNotEmpty()) { cat = catByLabel[norm(catLabel)]; if (cat == null) { plan.skipped.add("$line: 모르는 보관 분류예요 ($catLabel). 기타로 등록해요."); cat = etc } }
            // 방은 정해져 있어서 이름이 같아야 해요. 수납 위치는 없으면 새로 만들어요.
            val roomName = cell(cRoom); val spotName = cell(cSpot)
            var spotId = ""
            if (roomName.isNotEmpty()) {
                val room = roomByName[norm(roomName)]
                if (room == null) plan.skipped.add("$line: '$roomName' 방을 찾지 못해서 위치 미정으로 등록해요. (방 이름은 앱의 위치 탭과 같아야 해요)")
                else if (spotName.isEmpty()) plan.skipped.add("$line: 수납 위치가 없어서 위치 미정으로 등록해요.")
                else {
                    var sp = spotKey[room.id + "|" + norm(spotName)]
                    if (sp == null) {
                        val have = spotCount[room.id] ?: 0
                        if (have >= MAX_SPOTS_PER_ROOM) plan.skipped.add("$line: ${room.name}에는 수납 위치를 ${MAX_SPOTS_PER_ROOM}개까지만 만들 수 있어서 위치 미정으로 등록해요.")
                        else {
                            val def = HouseData.rooms.firstOrNull { it.id == room.id }
                            val k = newInRoom[room.id] ?: 0; newInRoom[room.id] = k + 1
                            val g = if (def != null) Protocol.newSpotRect(def, k) else intArrayOf(10, 10, 30, 20)
                            sp = Spot(newId(), room.id, spotName.take(20), g[0], g[1], g[2], g[3])
                            plan.newSpots.add(sp); spotKey[room.id + "|" + norm(spotName)] = sp; spotCount[room.id] = have + 1
                        }
                    }
                    spotId = sp?.id ?: ""
                }
            } else if (spotName.isNotEmpty()) plan.skipped.add("$line: 방이 없어서 수납 위치($spotName)는 빼고 등록해요.")
            val key = norm(name) + "|" + spotId
            val base = work[key] ?: existing[key]?.copy() ?: Item(id = newId(), name = name.take(60), spotId = spotId, qty = 1)
            if (!work.containsKey(key)) order.add(key)
            val isNew = existing[key] == null
            if (cPurpose >= 0) base.purpose = cell(cPurpose).take(30)
            if (cMemo >= 0) base.memo = cell(cMemo).take(100)
            if (qty != null) base.qty = qty
            if (cell(cUnit).isNotEmpty()) base.unit = cell(cUnit).take(10)
            if (exp != null) base.expiry = exp
            if (cat != null) base.catId = cat.id
            if (isNew && catLabel.isEmpty()) base.catId = etc?.id ?: "etc"
            work[key] = base
        }
        for (k in order) {
            val w = work[k]!!; val old = existing[k]
            if (old == null) plan.adds.add(w)
            else if (old.purpose != w.purpose || old.memo != w.memo || old.qty != w.qty || old.unit != w.unit || old.expiry != w.expiry || old.catId != w.catId) plan.updates.add(w)
            else plan.unchanged++
        }
        return plan
    }
}
