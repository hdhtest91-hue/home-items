package com.family.myhome

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class MainActivity : Activity() {
    lateinit var repo: Repo
    private lateinit var content: FrameLayout
    private lateinit var progress: ProgressBar
    private lateinit var gateLayer: ScrollView
    private val handler = Handler(Looper.getMainLooper())
    private val screens = arrayOfNulls<Screen>(4)
    private var tab = 0
    private val navIcons = ArrayList<IconView>(); private val navLabels = ArrayList<TextView>(); private val navPills = ArrayList<FrameLayout>()
    private var photoCb: ((String?) -> Unit)? = null
    private var scanCb: ((String?) -> Unit)? = null
    private val urlCache = android.util.LruCache<String, android.graphics.Bitmap>(6 * 1024 * 1024)
    private var pendingBytes: ByteArray? = null
    private var joinState = ""
    private var senderOpened = false
    private var daysRunnable: Runnable? = null
    private val changeListener: () -> Unit = { progress.visibility = if (repo.busy > 0) View.VISIBLE else View.GONE; screens[tab]?.refresh() }
    private val tick = object : Runnable { override fun run() { if (repo.connected && repo.busy == 0 && gateLayer.visibility != View.VISIBLE) repo.refresh(); handler.postDelayed(this, 30000) } }

    companion object {
        const val REQ_SCAN_CAMERA = 17; const val REQ_SCAN_GALLERY = 18
        const val REQ_CAMERA = 11; const val REQ_GALLERY = 12; const val REQ_SAVE = 13; const val REQ_IMPORT_XLSX = 14; const val REQ_NOTIFY = 16
        const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        private const val MAX_FILE = 30L * 1024 * 1024
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        repo = Repo.get(this)
        window.statusBarColor = C.BG; window.navigationBarColor = C.SURFACE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContentView(buildRoot())
        Notifier.ensureChannel(this); Notifier.schedule(this)
        repo.onChange(changeListener)
        repo.onAuthFail = { msg -> repo.resetServerLogin(); showGate(msg) }
        show(0)
        if (!repo.connected) showGate("") else { gateLayer.visibility = View.GONE; repo.refresh { err -> if (err != null && !repo.loaded) toast(this, err) } }
        if (!repo.askedNotify) { repo.askedNotify = true; if (repo.alertOn && !Notifier.canNotify(this)) askNotifyPermission() }
    }

    override fun onDestroy() { repo.offChange(changeListener); repo.onAuthFail = null; super.onDestroy() }

    override fun onResume() {
        super.onResume()
        screens[tab]?.refresh() // 날짜가 바뀌었을 수 있어요
        handler.removeCallbacks(tick); handler.postDelayed(tick, 30000)
        if (repo.connected && gateLayer.visibility != View.VISIBLE) repo.refresh()
        if (repo.connected && repo.kakao == null) repo.loadKakao { }
        if (joinState.isNotEmpty()) pollJoin(0)
        if (senderOpened) { senderOpened = false; repo.loadKakao { screens[3]?.refresh() } }
    }
    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (gateLayer.visibility == View.VISIBLE) { if (repo.connected) gateLayer.visibility = View.GONE else super.onBackPressed(); return }
        if (tab != 0) show(0) else super.onBackPressed()
    }

    // ---------- 화면 틀 ----------
    private fun buildRoot(): View {
        val frame = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        val root = vbox().apply { setBackgroundColor(C.BG) }
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(View(this).apply { setBackgroundColor(C.LINE) }, LinearLayout.LayoutParams(MATCH, 1))
        val nav = hbox(false).apply { setBackgroundColor(C.SURFACE); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        val defs = listOf(Triple(Ic.HOME, "홈", 0), Triple(Ic.BOX, "물품", 1), Triple(Ic.PIN, "위치", 2), Triple(Ic.SLIDERS, "더보기", 3))
        for ((ic, name, idx) in defs) {
            val item = vbox().apply { gravity = Gravity.CENTER; setOnClickListener { show(idx) }; isClickable = true }
            val pill = FrameLayout(this)
            val icon = IconView(this, ic, C.MUTED).apply { layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER) }
            pill.addView(icon)
            item.addView(pill, LinearLayout.LayoutParams(dp(60), dp(32)))
            val label = tv(name, 11.5f, C.MUTED, 1).apply { gravity = Gravity.CENTER }
            item.addView(label, lp(WRAP, WRAP, 0f, 0, 3, 0, 0))
            nav.addView(item, LinearLayout.LayoutParams(0, WRAP, 1f))
            navIcons.add(icon); navLabels.add(label); navPills.add(pill)
        }
        root.addView(nav, LinearLayout.LayoutParams(MATCH, WRAP))
        frame.addView(root, FrameLayout.LayoutParams(MATCH, MATCH))
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true; indeterminateTintList = ColorStateList.valueOf(C.PRIMARY); visibility = View.GONE }
        frame.addView(progress, FrameLayout.LayoutParams(MATCH, dp(4), Gravity.TOP).also { it.topMargin = -dp(1) })
        gateLayer = buildGate(); frame.addView(gateLayer, FrameLayout.LayoutParams(MATCH, MATCH))
        return frame
    }

    private fun updateNav() {
        for (i in navIcons.indices) {
            val sel = i == tab
            navIcons[i].color = if (sel) C.PRIMARY_DARK else C.MUTED; navIcons[i].invalidate()
            navLabels[i].setTextColor(if (sel) C.PRIMARY_DARK else C.MUTED)
            navPills[i].fill(if (sel) C.PRIMARY_SOFT else 0, 16)
        }
    }

    fun show(i: Int) {
        tab = i
        val s = screens[i] ?: when (i) { 0 -> HomeScreen(this); 1 -> ItemsScreen(this); 2 -> PlacesScreen(this); else -> SettingsScreen(this) }.also { screens[i] = it }
        s.refresh(); s.onShow()
        content.removeAllViews(); content.addView(s.view, FrameLayout.LayoutParams(MATCH, MATCH))
        updateNav()
    }

    fun showItems(status: Status?) { ItemFilter.reset(); ItemFilter.status = status; show(1) }
    fun showPlace(roomId: String, spotId: String) { ItemFilter.reset(); ItemFilter.roomId = roomId; ItemFilter.spotId = spotId; show(1) }
    fun openEditor(item: Item?, preSpot: String = "", preCat: String = "") { ItemEditor(this).show(item, preSpot, preCat) }
    fun versionText(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (e: Exception) { "" }

    // ---------- 동기화 ----------
    fun syncText(): String {
        if (!repo.loaded) return ""
        val s = (System.currentTimeMillis() - repo.lastSync) / 1000
        val ago = when { s < 60 -> "방금"; s < 3600 -> "${s / 60}분 전"; s < 86400 -> "${s / 3600}시간 전"; else -> "${s / 86400}일 전" }
        return if (repo.offline) "오프라인 · 저장된 목록이에요 ($ago)" else "서버와 동기화됨 · $ago"
    }
    fun syncNow() { repo.refresh { err -> toast(this, err ?: "최신 목록을 가져왔어요.") } }
    fun saveDays(d: Int) {
        daysRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable { repo.saveAlertDays(d) { err -> if (err != null) toast(this, err) } }
        daysRunnable = r; handler.postDelayed(r, 700)
    }

    // ---------- 처음 연결 화면 ----------
    private fun buildGate(): ScrollView {
        val sv = ScrollView(this).apply { setBackgroundColor(C.BG); isFillViewport = true }
        sv.tag = "gate"
        return sv
    }

    fun showGate(msg: String) {
        val sv = gateLayer
        val col = vbox(24).apply { gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(tv("🏠", 44f), lp(WRAP, WRAP, 0f, 0, 28, 0, 8))
        col.addView(tv("우리집 물품관리", 25f, C.INK, 2), lp(WRAP, WRAP, 0f, 0, 0, 0, 6))
        col.addView(tv("가족이 함께 쓰는 구글 시트에 연결해요.\n처음 한 번만 입력하면 돼요.", 14f, C.MUTED).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f) }, lp(MATCH, WRAP, 0f, 0, 0, 0, 20))
        val card = card(18)
        val etUrl = input("https://script.google.com/macros/s/…/exec", repo.url).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; setSingleLine(false); maxLines = 3 }
        val etPin = input("가족 비밀번호", repo.pin).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val etName = input("예: 엄마", repo.userName, max = 20)
        card.addView(label("서버 주소 (구글 Apps Script 웹 앱 주소)")); card.addView(etUrl, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))
        card.addView(label("가족 비밀번호")); card.addView(etPin, lp(MATCH, WRAP, 0f, 0, 0, 0, 14))
        card.addView(label("내 이름 (기록에 표시돼요)")); card.addView(etName, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        val err = tv(msg, 13.5f, C.DANGER, 1).apply { setLineSpacing(0f, 1.2f); visibility = if (msg.isEmpty()) View.GONE else View.VISIBLE }
        card.addView(err, lp(MATCH, WRAP, 0f, 0, 0, 0, 10))
        val go = button("시작하기") {}
        var working = false
        go.setOnClickListener {
            if (working) return@setOnClickListener
            val u = etUrl.text.toString().trim().replace("\n", "").replace(" ", ""); val p = etPin.text.toString().trim(); val n = etName.text.toString().trim()
            fun fail(t: String) { err.text = t; err.visibility = View.VISIBLE }
            if (!Repo.URL_RE.matches(u)) { fail("서버 주소가 올바르지 않아요. https://script.google.com/macros/s/…/exec 모양이어야 해요."); return@setOnClickListener }
            if (n.isEmpty()) { fail("기록에 남길 이름을 입력해 주세요."); return@setOnClickListener }
            working = true; go.text = "연결하는 중…"; go.alpha = 0.6f; err.visibility = View.GONE
            repo.connect(u, p, n) { e ->
                working = false; go.text = "시작하기"; go.alpha = 1f
                if (e != null) fail(e) else { sv.visibility = View.GONE; show(0); toast(this, "연결했어요.") }
            }
        }
        card.addView(go, lp(MATCH, WRAP))
        col.addView(card, lp(MATCH, WRAP))
        col.addView(tv("서버 주소는 구글 시트에서 확장 프로그램 → Apps Script → 배포 → 배포 관리의 '웹 앱 URL'이에요. 가족에게 받은 주소를 그대로 붙여넣어 주세요.", 12.5f, C.MUTED).apply { setLineSpacing(0f, 1.3f) }, lp(MATCH, WRAP, 0f, 4, 16, 4, 20))
        sv.removeAllViews(); sv.addView(col, FrameLayout.LayoutParams(MATCH, WRAP))
        sv.visibility = View.VISIBLE
    }

    // ---------- 수량 ----------
    fun bump(item: Item, delta: Int) { repo.bump(item.id, delta) { err -> toast(this, err) } }
    // 수량 -1. 마지막 1개면 어떻게 할지 물어봐요
    fun useOne(item: Item) {
        if (item.qty > 1) { bump(item, -1); return }
        if (item.qty <= 0) { toast(this, "이미 0개예요."); return }
        val s = Sheet(this, "마지막 1개예요")
        s.body.addView(tv("'${item.name}'을(를) 다 쓰셨나요?", 15f, C.MUTED))
        s.footer.addView(button("0개로 두기", false) { s.dismiss(); bump(item, -1) }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.rightMargin = dp(10) })
        s.footer.addView(button("다 썼어요 (지우기)") { s.dismiss(); repo.useUp(item.id) { err -> toast(this, err ?: "다 쓴 물품으로 기록했어요.") } }, LinearLayout.LayoutParams(0, WRAP, 1f))
        s.show()
    }

    // ---------- 사진 ----------
    fun pickPhoto(camera: Boolean, cb: (String?) -> Unit) {
        photoCb = cb
        try {
            if (camera) {
                java.io.File(PhotoProvider.dir(this), "capture.jpg").delete()
                val uri = PhotoProvider.uriFor("capture.jpg")
                val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                i.clipData = ClipData.newRawUri("", uri)
                startActivityForResult(i, REQ_CAMERA)
            } else startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_GALLERY)
        } catch (e: Exception) { photoCb = null; toast(this, if (camera) "카메라를 열 수 없어요." else "사진을 고를 수 없어요.") }
    }
    private fun photoAsync(uri: Uri, deleteAfter: Boolean) {
        val cb = photoCb; photoCb = null
        Thread {
            val data = Photos.toDataUrl(this, uri)
            if (deleteAfter) java.io.File(PhotoProvider.dir(this), "capture.jpg").delete()
            runOnUiThread { cb?.invoke(data) }
        }.start()
    }

    // ---------- 라벨 사진으로 읽기 ----------
    fun pickScanPhoto(camera: Boolean, cb: (String?) -> Unit) {
        scanCb = cb
        try {
            if (camera) {
                java.io.File(PhotoProvider.dir(this), "capture.jpg").delete()
                val uri = PhotoProvider.uriFor("capture.jpg")
                val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                i.clipData = ClipData.newRawUri("", uri)
                startActivityForResult(i, REQ_SCAN_CAMERA)
            } else startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_SCAN_GALLERY)
        } catch (e: Exception) { scanCb = null; toast(this, if (camera) "카메라를 열 수 없어요." else "사진을 고를 수 없어요.") }
    }
    private fun scanAsync(uri: Uri, deleteAfter: Boolean) {
        val cb = scanCb; scanCb = null
        Thread {
            val b64 = Photos.scanJpeg(this, uri)
            if (deleteAfter) java.io.File(PhotoProvider.dir(this), "capture.jpg").delete()
            runOnUiThread { cb?.invoke(b64) }
        }.start()
    }
    // 인터넷에 있는 제품 사진 후보(작은 그림)를 내려받아 화면에 보여 줘요
    fun loadThumb(url: String, view: android.widget.ImageView) {
        view.tag = url
        urlCache.get(url)?.let { view.setImageBitmap(it); return }
        Thread {
            val bytes = Net.fetchBytes(url)
            val bmp = bytes?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
            if (bmp != null) { urlCache.put(url, bmp); runOnUiThread { if (view.tag == url) view.setImageBitmap(bmp) } }
        }.start()
    }

    // ---------- 엑셀 ----------
    private fun stamp(): String = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"))
    fun exportXlsx() {
        pendingBytes = repo.exportXlsx()
        try { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(XLSX).putExtra(Intent.EXTRA_TITLE, "우리집물품_${stamp()}.xlsx"), REQ_SAVE) }
        catch (e: Exception) { pendingBytes = null; toast(this, "파일을 저장할 앱을 찾지 못했어요.") }
    }
    fun importXlsx() {
        try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT_XLSX) }
        catch (e: Exception) { toast(this, "파일을 고를 앱을 찾지 못했어요.") }
    }
    private fun readBytes(uri: Uri, then: (ByteArray?) -> Unit) {
        Thread {
            val b = try { contentResolver.openInputStream(uri)?.use { s -> val o = java.io.ByteArrayOutputStream(); val t = ByteArray(16384); var total = 0L; while (true) { val n = s.read(t); if (n < 0) break; total += n; if (total > MAX_FILE) throw java.io.IOException("too big"); o.write(t, 0, n) }; o.toByteArray() } } catch (e: Exception) { null }
            runOnUiThread { then(b) }
        }.start()
    }

    // ---------- 카카오톡 알림 ----------
    private fun openUrl(url: String) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { toast(this, "브라우저를 열 수 없어요.") } }
    fun startKakaoJoin() {
        repo.kakaoStart { err, url, state ->
            if (err != null || url.isEmpty()) toast(this, err ?: "카카오 연결 주소를 받지 못했어요.")
            else { joinState = state; openUrl(url); toast(this, "카카오 화면에서 동의를 마치고 앱으로 돌아와 주세요.") }
        }
    }
    fun openSenderPage() {
        if (repo.appUrl.isEmpty()) { toast(this, "서버 주소를 아직 받지 못했어요. 새로고침 후 다시 눌러 주세요."); return }
        senderOpened = true; openUrl(repo.appUrl + "?kakao=sender")
    }
    private fun pollJoin(n: Int) {
        val st = joinState; if (st.isEmpty()) return
        repo.kakaoResult(st) { err, m ->
            if (joinState != st) return@kakaoResult
            if (err != null) { joinState = ""; toast(this, err) }
            else if (m?.get("done") == true) { joinState = ""; toast(this, (m["message"] as? String) ?: "알림 등록을 마쳤어요."); repo.loadKakao { screens[3]?.refresh() } }
            else if (n < 3) handler.postDelayed({ pollJoin(n + 1) }, 1200)
            else toast(this, "아직 동의가 끝나지 않았어요. 카카오 화면에서 동의를 마치고 돌아와 주세요.")
        }
    }

    // ---------- 알림 권한 ----------
    fun askNotifyPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !Notifier.canNotify(this)) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), REQ_NOTIFY)
        else toast(this, "알림은 이미 허용돼 있어요.")
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFY) {
            val ok = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            toast(this, if (ok) "알림을 받을 수 있어요." else "알림이 꺼져 있어요. 폰 설정에서 이 앱의 알림을 켜 주세요.")
            screens[3]?.refresh()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data
        when (req) {
            REQ_CAMERA -> if (res == RESULT_OK) photoAsync(PhotoProvider.uriFor("capture.jpg"), true) else photoCb = null
            REQ_GALLERY -> if (res == RESULT_OK && uri != null) photoAsync(uri, false) else photoCb = null
            REQ_SCAN_CAMERA -> if (res == RESULT_OK) scanAsync(PhotoProvider.uriFor("capture.jpg"), true) else scanCb = null
            REQ_SCAN_GALLERY -> if (res == RESULT_OK && uri != null) scanAsync(uri, false) else scanCb = null
            REQ_SAVE -> {
                val bytes = pendingBytes; pendingBytes = null
                if (res == RESULT_OK && uri != null && bytes != null) {
                    try { contentResolver.openOutputStream(uri)?.use { it.write(bytes) }; toast(this, "저장했어요.") } catch (e: Exception) { toast(this, "저장하지 못했어요.") }
                }
            }
            REQ_IMPORT_XLSX -> if (res == RESULT_OK && uri != null) readBytes(uri) { b ->
                if (b == null) toast(this, "파일을 읽지 못했어요.")
                else try { ImportSheet.show(this, repo.planImport(b)) } catch (e: Exception) { toast(this, e.message ?: "엑셀을 읽지 못했어요.") }
            }
        }
    }
}
