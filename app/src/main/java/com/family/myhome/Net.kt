package com.family.myhome

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

class Res(val ok: Boolean, val data: Any?, val error: String) {
    val isAuth: Boolean get() = !ok && (error == "AUTH" || error == "LOCKED")
}

// 구글 Apps Script 웹 앱 주소로 요청을 보내고 결과를 받아요.
// 웹 앱은 POST를 받으면 다른 주소로 한 번 넘겨(302) 결과를 주기 때문에, 넘어간 주소를 GET으로 다시 읽어요.
object Net {
    fun friendlyError(code: String): String = when (code) {
        "AUTH" -> "가족 비밀번호가 맞지 않아요."
        "LOCKED" -> "비밀번호가 여러 번 틀려서 10분 동안 잠겼어요. 잠시 후 다시 시도해 주세요."
        else -> code.removePrefix("Error: ")
    }

    // 제품 사진 후보(작은 그림)를 내려받아요. 기본은 https 만 허용하고, 크기도 제한해요.
    fun fetchBytes(url: String, maxBytes: Int = 600_000, allowHttp: Boolean = false): ByteArray? {
        try {
            if (!(url.startsWith("https://") || (allowHttp && url.startsWith("http://")))) return null
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 15000; c.instanceFollowRedirects = true; c.setRequestProperty("User-Agent", "Mozilla/5.0")
            if (c.responseCode != 200) { c.disconnect(); return null }
            val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192)
            c.inputStream.use { s -> while (true) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > maxBytes) { c.disconnect(); return null } } }
            c.disconnect(); return out.toByteArray()
        } catch (e: Exception) { return null }
    }

    fun post(url: String, action: String, pin: String, payload: Any?, connectMs: Int = 15000, readMs: Int = 60000): Res {
        try {
            val body = Json.encode(linkedMapOf("action" to action, "pin" to pin, "payload" to payload)).toByteArray(Charsets.UTF_8)
            var target = url; var method = "POST"; var hops = 0
            while (true) {
                val c = URL(target).openConnection() as HttpURLConnection
                c.connectTimeout = connectMs; c.readTimeout = readMs; c.instanceFollowRedirects = false; c.requestMethod = method
                c.setRequestProperty("Accept", "application/json")
                if (method == "POST") { c.doOutput = true; c.setRequestProperty("Content-Type", "text/plain;charset=utf-8"); c.outputStream.use { it.write(body) } }
                val code = c.responseCode
                if (code in 300..399 && hops < 6) {
                    val loc = c.getHeaderField("Location"); c.disconnect()
                    if (loc.isNullOrEmpty()) return Res(false, null, "서버 응답을 읽지 못했어요.")
                    target = URL(URL(target), loc).toString(); method = "GET"; hops++; continue
                }
                val text = (if (code in 200..299) c.inputStream else (c.errorStream ?: c.inputStream)).use { String(it.readBytes(), Charsets.UTF_8) }
                c.disconnect()
                val parsed = try { Json.parse(text) } catch (e: Exception) { null }
                val m = parsed as? Map<*, *>
                if (m == null || !m.containsKey("ok")) return Res(false, null, "서버 응답을 읽지 못했어요. 서버 주소가 맞는지, 배포 설정이 '모든 사용자'인지 확인해 주세요.")
                return if (m["ok"] == true) Res(true, m["result"], "") else Res(false, null, (m["error"] as? String) ?: "요청을 처리하지 못했어요.")
            }
        } catch (e: UnknownHostException) { return Res(false, null, "인터넷에 연결되어 있지 않아요.")
        } catch (e: SocketTimeoutException) { return Res(false, null, "서버 응답이 너무 늦어요. 잠시 후 다시 해 주세요.")
        } catch (e: IOException) { return Res(false, null, "인터넷 연결을 확인해 주세요.")
        } catch (e: Exception) { return Res(false, null, "요청을 보내지 못했어요. 서버 주소를 확인해 주세요.") }
    }
}
