package com.family.myhome

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.time.LocalDate
import java.util.concurrent.Executors

// 구글 시트(서버)와 주고받는 모든 데이터의 창구예요. 화면은 여기서 읽고, 바뀌면 onChange 로 알려 받아요.
class Repo private constructor(private val app: Context) {
    companion object {
        @Volatile private var inst: Repo? = null
        fun get(ctx: Context): Repo = inst ?: synchronized(this) { inst ?: Repo(ctx.applicationContext).also { inst = it } }
        val URL_RE = Regex("^https://script\\.google\\.com/macros/s/[A-Za-z0-9_-]+/exec$")
        val DEFAULT_ALERT_CATS = setOf("fridge", "freezer", "pantry")
    }

    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val cacheFile = File(app.filesDir, "state.json")

    // ---------- 연결 정보 ----------
    var url: String get() = prefs.getString("url", "") ?: ""; set(v) { prefs.edit().putString("url", v).apply() }
    var pin: String get() = prefs.getString("pin", "") ?: ""; set(v) { prefs.edit().putString("pin", v).apply() }
    var userName: String get() = prefs.getString("name", "") ?: ""; set(v) { prefs.edit().putString("name", v).apply() }
    val connected: Boolean get() = url.isNotEmpty() && userName.isNotEmpty()

    // ---------- 폰 알림 설정 (이 폰에서만) ----------
    var alertOn: Boolean get() = prefs.getBoolean("alertOn", true); set(v) { prefs.edit().putBoolean("alertOn", v).apply() }
    var alertHour: Int get() = prefs.getInt("alertHour", 8); set(v) { prefs.edit().putInt("alertHour", v).apply() }
    var alertMinute: Int get() = prefs.getInt("alertMinute", 0); set(v) { prefs.edit().putInt("alertMinute", v).apply() }
    var askedNotify: Boolean get() = prefs.getBoolean("askedNotify", false); set(v) { prefs.edit().putBoolean("askedNotify", v).apply() }
    val alertCats: Set<String> get() = prefs.getStringSet("alertCats", null) ?: DEFAULT_ALERT_CATS
    fun setAlertCat(id: String, on: Boolean) { val s = HashSet(alertCats); if (on) s.add(id) else s.remove(id); prefs.edit().putStringSet("alertCats", s).apply(); changed() }
    fun isAlertCat(id: String) = alertCats.contains(id)

    // ---------- 데이터 ----------
    var items: List<Item> = emptyList(); private set
    var cats: List<Cat> = emptyList(); private set
    var logs: List<LogEntry> = emptyList(); private set
    var rooms: List<Room> = HouseData.rooms.map { Room(it.id, it.name, it.icon) }; private set
    var spots: List<Spot> = HouseData.rooms.flatMap { it.spots }; private set
    var alertDays = 3; private set
    var appUrl = ""; private set
    var layoutRev = 0L; private set
    var lastSync = 0L; private set
    var offline = false; private set
    var loaded = false; private set
    var busy = 0; private set
    private var pendingBumps = 0
    private var needResync = false
    var kakao: Map<String, Any?>? = null; private set

    private val listeners = ArrayList<() -> Unit>()
    var onAuthFail: ((String) -> Unit)? = null
    fun onChange(f: () -> Unit) { listeners.add(f) }
    fun offChange(f: () -> Unit) { listeners.remove(f) }
    private fun changed() { for (l in listeners.toList()) l() }

    init { loadCache() }

    // ---------- 찾아보기 ----------
    fun cat(id: String): Cat = cats.firstOrNull { it.id == id } ?: cats.firstOrNull { it.id == "etc" } ?: Cat("etc", "기타")
    fun catIcon(id: String): String { val c = cat(id); return CatIcons.of(c.id, c.label) }
    fun spot(id: String): Spot? = if (id.isEmpty()) null else spots.firstOrNull { it.id == id }
    fun room(id: String): Room? = rooms.firstOrNull { it.id == id }
    fun roomName(id: String): String = room(id)?.name ?: ""
    fun spotName(id: String): String = spot(id)?.name ?: ""
    fun roomIdOf(i: Item): String = spot(i.spotId)?.roomId ?: ""
    fun spotsOf(roomId: String): List<Spot> = spots.filter { it.roomId == roomId }
    fun placeText(i: Item): String { val s = spot(i.spotId) ?: return "위치 미정"; return "${roomName(s.roomId)} › ${s.name}" }
    fun today(): LocalDate = LocalDate.now()
    fun daysLeft(i: Item): Int? = Dates.daysLeft(i.expiry, today())
    fun status(i: Item): Status = Dates.status(daysLeft(i), alertDays)
    fun urgent(): List<Logic.Urgent> = Logic.urgent(items, alertDays, today())
    fun notifyUrgent(): List<Logic.Urgent> = urgent().filter { isAlertCat(it.item.catId) }
    fun newId(): String = Protocol.newId()

    // ---------- 서버 호출 ----------
    private fun withBy(payload: Map<String, Any?>?): Map<String, Any?> { val m = LinkedHashMap<String, Any?>(); if (payload != null) m.putAll(payload); m["by"] = userName; return m }

    fun call(action: String, payload: Map<String, Any?>?, cb: (Res) -> Unit) {
        busy++; changed()
        val u = url; val p = pin; val body = withBy(payload)
        io.execute {
            val r = Net.post(u, action, p, body)
            main.post {
                busy--
                if (r.isAuth) onAuthFail?.invoke(Net.friendlyError(r.error))
                cb(r); changed()
            }
        }
    }

    // 서버가 주는 전체 상태를 받아서 반영해요 (사진 칸이 비어 있어도 서버가 아는 값이 정답이에요)
    fun applyState(data: Any?): Boolean {
        val st = try { Protocol.parseState(data) } catch (e: Exception) { return false }
        items = st.items; cats = st.cats.ifEmpty { cats }; logs = st.logs
        st.alertDays?.let { alertDays = it }
        if (st.appUrl.isNotEmpty()) appUrl = st.appUrl
        if (st.spots != null && st.layoutRev >= layoutRev) {
            layoutRev = st.layoutRev; spots = st.spots
            rooms = HouseData.rooms.map { Room(it.id, st.roomNames[it.id] ?: it.name, it.icon) }
        }
        loaded = true; offline = false; lastSync = System.currentTimeMillis()
        saveCache(data)
        return true
    }

    private fun saveCache(data: Any?) { val text = try { Json.encode(data) } catch (e: Exception) { return }; io.execute { try { cacheFile.writeText(text) } catch (e: Exception) { } } }
    private fun loadCache() {
        try {
            if (!cacheFile.exists()) return
            val data = Json.parse(cacheFile.readText())
            val st = Protocol.parseState(data)
            items = st.items; cats = st.cats; logs = st.logs; st.alertDays?.let { alertDays = it }; appUrl = st.appUrl
            if (st.spots != null) { layoutRev = st.layoutRev; spots = st.spots; rooms = HouseData.rooms.map { Room(it.id, st.roomNames[it.id] ?: it.name, it.icon) } }
            loaded = true; offline = true; lastSync = cacheFile.lastModified()
        } catch (e: Exception) { }
    }

    // 서버에서 최신 상태를 가져와요
    fun refresh(cb: ((String?) -> Unit)? = null) {
        if (!connected) { cb?.invoke("서버에 연결되어 있지 않아요."); return }
        if (pendingBumps > 0) { cb?.invoke(null); return }
        call("load", null) { r ->
            if (r.ok && pendingBumps == 0) { applyState(r.data); changed(); cb?.invoke(null) }
            else if (r.ok) cb?.invoke(null)
            else { if (loaded) { offline = true; changed() }; cb?.invoke(Net.friendlyError(r.error)) }
        }
    }

    // 쓰기 공통: 성공하면 서버가 돌려준 전체 상태를 반영해요
    private fun write(action: String, payload: Map<String, Any?>, cb: (String?) -> Unit) {
        call(action, payload) { r ->
            if (r.ok) { if (pendingBumps == 0) applyState(r.data); changed(); cb(null) } else cb(Net.friendlyError(r.error))
        }
    }

    // ---------- 물품 ----------
    fun addItem(i: Item, cb: (String?) -> Unit) = write("add", Protocol.itemPayload(i, userName, false), cb)
    fun updateItem(i: Item, cb: (String?) -> Unit) = write("update", Protocol.itemPayload(i, userName, true), cb)
    fun deleteItem(id: String, cb: (String?) -> Unit) = write("delete", mapOf("id" to id), cb)
    fun useUp(id: String, cb: (String?) -> Unit) = write("move", mapOf("id" to id, "type" to "out", "n" to 1, "removeIfZero" to true), cb)

    // 목록의 −/+ : 먼저 화면에 바로 반영하고, 서버에는 조용히 보내요
    fun bump(id: String, delta: Int, onError: (String) -> Unit) {
        val old = items.firstOrNull { it.id == id } ?: return
        val q = (old.qty + delta).coerceIn(0, 99999); if (q == old.qty) return
        items = items.map { if (it.id == id) it.copy(qty = q) else it }
        pendingBumps++; changed()
        call("move", mapOf("id" to id, "type" to if (delta > 0) "in" else "out", "n" to 1, "removeIfZero" to false)) { r ->
            pendingBumps--
            if (r.ok) { if (pendingBumps == 0) { applyState(r.data); if (needResync) { needResync = false; refresh() } } }
            else { needResync = true; onError(Net.friendlyError(r.error)); if (pendingBumps == 0) { needResync = false; refresh() } }
            changed()
        }
    }

    // ---------- 분류 ----------
    fun catOp(p: Map<String, Any?>, cb: (String?) -> Unit) = write("cat", p, cb)

    // ---------- 방 · 수납 위치 ----------
    private fun applyLayoutResult(data: Any?): Boolean {
        val m = data as? Map<*, *> ?: return false
        if (m.containsKey("items")) return applyState(data)
        val lay = m["layout"] as? Map<*, *> ?: return false
        val fake = linkedMapOf<String, Any?>("items" to emptyList<Any?>(), "layout" to lay, "layoutRev" to (m["layoutRev"] ?: 0))
        val st = try { Protocol.parseState(fake) } catch (e: Exception) { return false }
        if (st.spots != null) { layoutRev = (m["layoutRev"] as? Number)?.toLong() ?: layoutRev; spots = st.spots; rooms = HouseData.rooms.map { Room(it.id, st.roomNames[it.id] ?: it.name, it.icon) } }
        return true
    }
    private fun spotCall(p: Map<String, Any?>, cb: (String?) -> Unit) {
        call("spots", p) { r -> if (r.ok) { applyLayoutResult(r.data); cb(null); changed() } else cb(Net.friendlyError(r.error)) }
    }
    fun saveSpots(roomId: String, list: List<Spot>, cb: (String?) -> Unit) = spotCall(mapOf("op" to "save", "room" to roomId, "spots" to Protocol.spotsPayload(list)), cb)
    fun addSpot(roomId: String, name: String, cb: (String?) -> Unit) {
        val def = HouseData.rooms.firstOrNull { it.id == roomId }
        val have = spotsOf(roomId)
        if (have.size >= ImportPlanner.MAX_SPOTS_PER_ROOM) { cb("한 방에는 수납 위치를 ${ImportPlanner.MAX_SPOTS_PER_ROOM}개까지 만들 수 있어요."); return }
        val g = if (def != null) Protocol.newSpotRect(def, have.size) else intArrayOf(10, 10, 30, 20)
        saveSpots(roomId, have + Spot(newId(), roomId, name.trim().take(20), g[0], g[1], g[2], g[3]), cb)
    }
    fun renameSpot(roomId: String, spotId: String, name: String, cb: (String?) -> Unit) = saveSpots(roomId, spotsOf(roomId).map { if (it.id == spotId) it.copy(name = name.trim().take(20)) else it }, cb)
    fun deleteSpot(roomId: String, spot: Spot, targetId: String, cb: (String?) -> Unit) {
        val rest = spotsOf(roomId).filter { it.id != spot.id }
        if (rest.isEmpty()) { cb("방마다 수납 위치가 하나는 있어야 해요."); return }
        call("spots", mapOf("op" to "delete", "room" to roomId, "id" to spot.id, "target" to targetId, "name" to spot.name, "spots" to Protocol.spotsPayload(rest))) { r ->
            if (r.ok) { applyState(r.data); cb(null); changed() } else cb(Net.friendlyError(r.error))
        }
    }
    fun renameRoom(roomId: String, name: String, cb: (String?) -> Unit) = spotCall(mapOf("op" to "renameRoom", "room" to roomId, "name" to name.trim().take(12)), cb)

    // ---------- 엑셀 ----------
    fun exportXlsx(): ByteArray {
        val rows = ArrayList<List<String>>(); rows.add(ImportPlanner.HEAD)
        val roomOrd = HouseData.rooms.mapIndexed { i, r -> r.id to i }.toMap()
        for (i in items.sortedWith(compareBy<Item> { roomOrd[roomIdOf(it)] ?: 999 }.thenBy { it.name })) {
            val s = spot(i.spotId)
            rows.add(listOf(i.name, i.purpose, i.memo, if (s != null) roomName(s.roomId) else "", s?.name ?: "", i.qty.toString(), i.unit, i.expiry, cat(i.catId).label))
        }
        return Xlsx.write("물품", rows, listOf(26, 16, 24, 12, 16, 8, 8, 14, 14), mapOf(8 to cats.map { it.label }, 3 to rooms.map { it.name }))
    }
    fun planImport(bytes: ByteArray): ImportPlanner.Plan = ImportPlanner.plan(Xlsx.read(bytes), cats, rooms, spots, items, { newId() })

    // 새 수납 위치를 먼저 만들고(방마다 한 번에), 물품을 한꺼번에 올려요
    fun applyImport(plan: ImportPlanner.Plan, cb: (String?) -> Unit) {
        val byRoom = plan.newSpots.groupBy { it.roomId }.entries.toList()
        fun step(i: Int) {
            if (i < byRoom.size) { val (rid, add) = byRoom[i]; saveSpots(rid, spotsOf(rid) + add) { err -> if (err != null) cb("수납 위치를 저장하지 못했어요: $err") else step(i + 1) }; return }
            val list = (plan.updates + plan.adds).map { Protocol.itemPayload(it, userName, false).toMutableMap<String, Any?>().also { m -> m.remove("image"); if (plan.updates.contains(it)) m["id"] = it.id } }
            if (list.isEmpty()) { cb(null); return }
            write("bulkAdd", mapOf("items" to list), cb)
        }
        step(0)
    }

    // ---------- 카카오톡 알림 (서버 기능) ----------
    @Suppress("UNCHECKED_CAST")
    fun loadKakao(cb: (String?) -> Unit) { call("settings", null) { r -> if (r.ok) { kakao = r.data as? Map<String, Any?>; cb(null) } else cb(Net.friendlyError(r.error)) } }
    private fun kakaoWrite(action: String, p: Map<String, Any?>?, cb: (String?, Map<String, Any?>?) -> Unit) {
        call(action, p) { r -> if (r.ok) { @Suppress("UNCHECKED_CAST") val m = r.data as? Map<String, Any?>; if (m != null && m.containsKey("recipients")) kakao = m; cb(null, m) } else cb(Net.friendlyError(r.error), null) }
    }
    fun setRecipient(uuid: String, on: Boolean, cb: (String?) -> Unit) = kakaoWrite("setRecipient", mapOf("uuid" to uuid, "on" to on)) { e, _ -> cb(e) }
    fun refreshFriends(cb: (String?) -> Unit) = kakaoWrite("refreshFriends", null) { e, _ -> cb(e) }
    fun testKakao(cb: (String?, Int) -> Unit) = kakaoWrite("testKakao", null) { e, m -> val ok = ((m?.get("sent") as? Map<*, *>)?.get("ok") as? Number)?.toInt() ?: 0; cb(e, ok) }
    fun saveAlertDays(days: Int, cb: (String?) -> Unit) = kakaoWrite("saveSettings", mapOf("days" to days)) { e, _ -> if (e == null) alertDays = days.coerceIn(0, 60); cb(e) }
    fun kakaoStart(cb: (String?, String, String) -> Unit) = kakaoWrite("kakaoStart", null) { e, m -> cb(e, (m?.get("url") as? String) ?: "", (m?.get("state") as? String) ?: "") }
    fun kakaoResult(state: String, cb: (String?, Map<String, Any?>?) -> Unit) = kakaoWrite("kakaoResult", mapOf("state" to state), cb)

    // ---------- 사진으로 읽기 · 제품 검색 ----------
    val hasGemini: Boolean get() = ((kakao?.get("geminiKeyMasked") as? String) ?: "").isNotEmpty()
    fun scanLabel(base64: String, cb: (String?, Protocol.ScanResult?) -> Unit) {
        call("scanLabel", mapOf("image" to base64)) { r ->
            if (!r.ok) cb(Net.friendlyError(r.error), null)
            else { val s = try { Protocol.parseScan(r.data) } catch (e: Exception) { null }; if (s == null) cb("서버 응답을 읽지 못했어요.", null) else cb(null, s) }
        }
    }
    fun productSearch(q: String, cb: (String?, Protocol.SearchResult?) -> Unit) {
        call("productSearch", mapOf("q" to q)) { r ->
            if (!r.ok) cb(Net.friendlyError(r.error), null)
            else { val s = try { Protocol.parseSearch(r.data) } catch (e: Exception) { null }; if (s == null) cb("서버 응답을 읽지 못했어요.", null) else cb(null, s) }
        }
    }
    fun photoSearch(q: String, cb: (String?, List<Protocol.PhotoCand>?) -> Unit) {
        call("photoSearch", mapOf("q" to q)) { r -> if (r.ok) cb(null, Protocol.parsePhotos((r.data as? Map<*, *>)?.get("photos"))) else cb(Net.friendlyError(r.error), null) }
    }
    // 고른 사진을 서버가 가져오고, 앱이 목록용 작은 사진(data URL)으로 줄여서 돌려줘요
    fun productImage(url: String, cb: (String?, String?) -> Unit) {
        call("productImage", mapOf("url" to url)) { r ->
            val d = (r.data as? Map<*, *>)?.get("dataUrl") as? String
            if (!r.ok || d == null) cb(Net.friendlyError(r.error.ifEmpty { "사진을 가져오지 못했어요." }), null) else cb(null, d)
        }
    }
    fun saveGeminiKey(key: String, cb: (String?) -> Unit) = kakaoWrite("saveSettings", mapOf("geminiKey" to key)) { e, _ -> cb(e) }
    fun clearGeminiKey(cb: (String?) -> Unit) = kakaoWrite("saveSettings", mapOf("clearGemini" to true)) { e, _ -> cb(e) }

    // ---------- 연결 ----------
    fun connect(newUrl: String, newPin: String, name: String, cb: (String?) -> Unit) {
        val oldUrl = url; val oldPin = pin
        busy++; changed()
        io.execute {
            val r = Net.post(newUrl, "check", newPin, null)
            main.post {
                busy--
                if (!r.ok) { cb(Net.friendlyError(r.error)); changed(); return@post }
                if (newUrl != oldUrl) clearData()
                url = newUrl; pin = newPin; userName = name
                refresh { err -> cb(err) }
            }
        }
    }
    fun disconnect() { url = ""; pin = ""; userName = ""; clearData(); changed() }
    private fun clearData() { items = emptyList(); logs = emptyList(); loaded = false; try { cacheFile.delete() } catch (e: Exception) { } }
    fun resetServerLogin() { pin = ""; changed() }
}
