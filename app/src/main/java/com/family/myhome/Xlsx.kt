package com.family.myhome

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

// 엑셀(.xlsx) 파일을 외부 라이브러리 없이 읽고 써요. 첫 번째 시트만 다뤄요.
object Xlsx {
    private const val MAX_ENTRY = 40_000_000

    fun colName(i: Int): String { var n = i; val sb = StringBuilder(); do { sb.insert(0, ('A' + n % 26)); n = n / 26 - 1 } while (n >= 0); return sb.toString() }
    fun colIndex(ref: String): Int { var n = 0; for (c in ref) { if (c in 'A'..'Z') n = n * 26 + (c - 'A' + 1) else if (c in 'a'..'z') n = n * 26 + (c - 'a' + 1) else break }; return n - 1 }

    private fun esc(s: String): String {
        val sb = StringBuilder()
        for (c in s) when {
            c == '&' -> sb.append("&amp;"); c == '<' -> sb.append("&lt;"); c == '>' -> sb.append("&gt;"); c == '"' -> sb.append("&quot;")
            c.code < 32 && c != '\n' && c != '\t' && c != '\r' -> {}
            else -> sb.append(c)
        }
        return sb.toString()
    }

    // rows[0] 은 머리글이에요. dropdown: 열 번호 → 고를 수 있는 값 목록
    fun write(sheetName: String, rows: List<List<String>>, widths: List<Int>, dropdown: Map<Int, List<String>> = emptyMap()): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray(Charsets.UTF_8)); z.closeEntry() }
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>""")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            put("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="${esc(sheetName)}" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            put("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""")
            put("xl/styles.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="11"/><name val="Malgun Gothic"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Malgun Gothic"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FF0E7C70"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="center"/></xf></cellXfs></styleSheet>""")
            val sb = StringBuilder()
            sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><sheetFormatPr defaultRowHeight="18"/>""")
            if (widths.isNotEmpty()) { sb.append("<cols>"); widths.forEachIndexed { i, w -> sb.append("""<col min="${i + 1}" max="${i + 1}" width="$w" customWidth="1"/>""") }; sb.append("</cols>") }
            sb.append("<sheetData>")
            rows.forEachIndexed { r, row ->
                sb.append("""<row r="${r + 1}">""")
                row.forEachIndexed { c, v ->
                    if (v.isNotEmpty()) sb.append("""<c r="${colName(c)}${r + 1}" t="inlineStr"${if (r == 0) " s=\"1\"" else ""}><is><t xml:space="preserve">${esc(v)}</t></is></c>""")
                    else if (r == 0) sb.append("""<c r="${colName(c)}1" s="1"/>""")
                }
                sb.append("</row>")
            }
            sb.append("</sheetData>")
            val dv = dropdown.filter { it.value.isNotEmpty() && it.value.joinToString(",").length < 250 }
            if (dv.isNotEmpty()) {
                sb.append("""<dataValidations count="${dv.size}">""")
                for ((c, vals) in dv) sb.append("""<dataValidation type="list" allowBlank="1" showInputMessage="1" showErrorMessage="0" sqref="${colName(c)}2:${colName(c)}1000"><formula1>"${esc(vals.joinToString(","))}"</formula1></dataValidation>""")
                sb.append("</dataValidations>")
            }
            sb.append("</worksheet>")
            put("xl/worksheets/sheet1.xml", sb.toString())
        }
        return out.toByteArray()
    }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val m = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            var e = z.nextEntry
            var total = 0L
            while (e != null) {
                if (!e.isDirectory) {
                    val buf = ByteArrayOutputStream(); val tmp = ByteArray(8192)
                    while (true) { val n = z.read(tmp); if (n < 0) break; buf.write(tmp, 0, n); total += n; if (total > MAX_ENTRY) throw IllegalArgumentException("파일이 너무 커요") }
                    m[e.name] = buf.toByteArray()
                }
                e = z.nextEntry
            }
        }
        return m
    }

    private fun dom(bytes: ByteArray): Element {
        val f = DocumentBuilderFactory.newInstance()
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (e: Exception) { }
        return f.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
    }

    private fun kids(n: Node, name: String): List<Element> {
        val out = ArrayList<Element>(); var c = n.firstChild
        while (c != null) { if (c is Element && (c.tagName == name || c.tagName.substringAfter(':') == name)) out.add(c); c = c.nextSibling }
        return out
    }

    private fun textOf(n: Node): String {
        // <t> 안의 글자만 모아요 (루비/발음 표기 rPh 는 빼요)
        val sb = StringBuilder()
        fun walk(x: Node) {
            var c = x.firstChild
            while (c != null) {
                if (c is Element) {
                    val tn = c.tagName.substringAfter(':')
                    if (tn == "t") sb.append(c.textContent) else if (tn != "rPh" && tn != "phoneticPr") walk(c)
                }
                c = c.nextSibling
            }
        }
        walk(n)
        return sb.toString()
    }

    fun read(bytes: ByteArray): List<List<String>> {
        val files = try { unzip(bytes) } catch (e: java.util.zip.ZipException) { throw IllegalArgumentException("엑셀(.xlsx) 파일이 아니에요. .xls 파일이면 엑셀에서 .xlsx로 저장한 뒤 올려 주세요.") }
        val sheetPath = firstSheetPath(files) ?: throw IllegalArgumentException("엑셀 안에서 시트를 찾지 못했어요.")
        val sheetBytes = files[sheetPath] ?: throw IllegalArgumentException("엑셀 시트를 읽지 못했어요.")
        val shared = ArrayList<String>()
        files["xl/sharedStrings.xml"]?.let { b -> kids(dom(b), "si").forEach { shared.add(textOf(it)) } }
        val root = dom(sheetBytes)
        val data = kids(root, "sheetData").firstOrNull() ?: return emptyList()
        val rows = ArrayList<MutableList<String>>()
        var rowNo = 0
        for (r in kids(data, "row")) {
            val idx = r.getAttribute("r").toIntOrNull()?.minus(1) ?: rowNo
            rowNo = idx + 1
            while (rows.size <= idx) rows.add(ArrayList())
            val row = rows[idx]
            var colNo = 0
            for (c in kids(r, "c")) {
                val ref = c.getAttribute("r")
                val ci = if (ref.isNotEmpty()) colIndex(ref) else colNo
                colNo = ci + 1
                val t = c.getAttribute("t")
                val v = kids(c, "v").firstOrNull()?.textContent ?: ""
                val text = when (t) {
                    "s" -> shared.getOrNull(v.trim().toIntOrNull() ?: -1) ?: ""
                    "inlineStr" -> kids(c, "is").firstOrNull()?.let { textOf(it) } ?: ""
                    "b" -> if (v.trim() == "1") "TRUE" else "FALSE"
                    "e" -> ""
                    else -> v
                }
                while (row.size <= ci) row.add("")
                row[ci] = text
            }
        }
        while (rows.isNotEmpty() && rows.last().all { it.isBlank() }) rows.removeAt(rows.size - 1)
        return rows
    }

    private fun firstSheetPath(files: Map<String, ByteArray>): String? {
        try {
            val wb = files["xl/workbook.xml"]
            val rels = files["xl/_rels/workbook.xml.rels"]
            if (wb != null && rels != null) {
                val sheets = kids(dom(wb), "sheets").firstOrNull()?.let { kids(it, "sheet") } ?: emptyList()
                val first = sheets.firstOrNull()
                val rid = first?.getAttribute("r:id")?.ifEmpty { null }
                if (rid != null) {
                    val rel = kids(dom(rels), "Relationship").firstOrNull { it.getAttribute("Id") == rid }
                    val target = rel?.getAttribute("Target")
                    if (target != null) {
                        val p = if (target.startsWith("/")) target.substring(1) else "xl/" + target
                        if (files.containsKey(p)) return p
                    }
                }
            }
        } catch (e: Exception) { }
        return files.keys.filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }.sorted().firstOrNull()
    }
}
