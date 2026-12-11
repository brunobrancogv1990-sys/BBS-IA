package com.bbs.ai.domain.docs

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Documentos sem biblioteca nova (lógica pura, testável na JVM):
 * - CSV: escrever e ler (separador ; padrão brasileiro, com aspas).
 * - XLSX: escrever planilha mínima VÁLIDA (ZIP + XML do padrão Office
 *   Open XML, textos inline e números) e ler de volta (sharedStrings
 *   ou inline), inclusive arquivos gerados por Excel/LibreOffice.
 * - DOCX: extrair o texto (word/document.xml).
 * - ZIP de projeto: empacotar estrutura de pastas/arquivos.
 */

// ---------------------------------------------------------------------------
// CSV
// ---------------------------------------------------------------------------

/** Escreve CSV com separador ";" e aspas quando necessário (Excel BR). */
fun writeCsv(rows: List<List<String>>): String =
    rows.joinToString("\r\n") { row ->
        row.joinToString(";") { cell ->
            val needsQuotes = cell.contains(';') || cell.contains('"') ||
                cell.contains('\n') || cell.contains('\r')
            if (needsQuotes) "\"" + cell.replace("\"", "\"\"") + "\"" else cell
        }
    } + "\r\n"

/** Lê CSV (separador ; ou , detectado na primeira linha), respeitando aspas. */
fun parseCsv(text: String): List<List<String>> {
    val firstLine = text.lineSequence().firstOrNull().orEmpty()
    val separator = if (firstLine.count { it == ';' } >= firstLine.count { it == ',' }) ';' else ','
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var inQuotes = false
    var i = 0
    fun endCell() {
        row.add(cell.toString())
        cell.clear()
    }
    fun endRow() {
        endCell()
        if (row.any { it.isNotEmpty() }) rows.add(row)
        row = mutableListOf()
    }
    while (i < text.length) {
        val c = text[i]
        when {
            inQuotes -> {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(c)
                }
            }
            c == '"' && cell.isEmpty() -> inQuotes = true
            c == separator -> endCell()
            c == '\r' -> Unit
            c == '\n' -> endRow()
            else -> cell.append(c)
        }
        i++
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
    return rows
}

// ---------------------------------------------------------------------------
// XLSX (Office Open XML mínimo, válido)
// ---------------------------------------------------------------------------

private fun xmlEscape(text: String): String = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private fun xmlUnescape(text: String): String = text
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&apos;", "'")
    .replace("&amp;", "&")

/** Referência de célula (A1, B2...) a partir de linha/coluna 0-based. */
fun cellReference(row: Int, col: Int): String {
    var c = col
    val letters = StringBuilder()
    do {
        letters.insert(0, ('A' + (c % 26)))
        c = c / 26 - 1
    } while (c >= 0)
    return "$letters${row + 1}"
}

/** A célula deve ser gravada como número? (aceita vírgula decimal BR) */
fun parseNumberCell(raw: String): Double? {
    val clean = raw.trim()
    if (clean.isEmpty()) return null
    // Não tratar códigos com zero à esquerda (ex.: 00123) como número.
    if (clean.length > 1 && clean.startsWith("0") && clean[1].isDigit()) return null
    val normalized = if (clean.contains(',')) {
        // Formato brasileiro: ponto separa milhar, vírgula é o decimal.
        clean.replace(".", "").replace(",", ".")
    } else {
        clean
    }
    return normalized.toDoubleOrNull()
        ?.takeIf { clean.any { ch -> ch.isDigit() } && clean.all { ch -> ch.isDigit() || ch in ".,-+ " } }
}

/**
 * Gera um .xlsx válido com uma aba. Textos vão como inlineStr e
 * números como valores numéricos (somáveis no Excel/LibreOffice).
 */
fun writeXlsx(rows: List<List<String>>, sheetName: String = "Planilha"): ByteArray {
    val safeSheet = sheetName.take(31).ifBlank { "Planilha" }
    val sheetRows = StringBuilder()
    rows.forEachIndexed { r, row ->
        sheetRows.append("<row r=\"${r + 1}\">")
        row.forEachIndexed { c, value ->
            val ref = cellReference(r, c)
            val number = parseNumberCell(value)
            if (number != null) {
                sheetRows.append("<c r=\"$ref\"><v>$number</v></c>")
            } else if (value.isNotEmpty()) {
                sheetRows.append(
                    "<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">" +
                        xmlEscape(value) + "</t></is></c>"
                )
            }
        }
        sheetRows.append("</row>")
    }
    val files = linkedMapOf(
        "[Content_Types].xml" to
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
            "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
            "</Types>",
        "_rels/.rels" to
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
            "</Relationships>",
        "xl/workbook.xml" to
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
            "<sheets><sheet name=\"${xmlEscape(safeSheet)}\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
        "xl/_rels/workbook.xml.rels" to
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
            "</Relationships>",
        "xl/worksheets/sheet1.xml" to
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
            "<sheetData>$sheetRows</sheetData></worksheet>"
    )
    return zipFiles(files.mapValues { it.value.toByteArray(Charsets.UTF_8) })
}

/** Lê a primeira aba de um .xlsx (inlineStr, sharedStrings ou números). */
fun readXlsx(bytes: ByteArray): List<List<String>> {
    val entries = unzipEntries(bytes)
    val shared = mutableListOf<String>()
    entries["xl/sharedStrings.xml"]?.let { xmlBytes ->
        val xml = xmlBytes.toString(Charsets.UTF_8)
        Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { si ->
            shared.add(extractXmlText(si.groupValues[1]))
        }
    }
    val sheetKey = entries.keys.firstOrNull {
        it.startsWith("xl/worksheets/") && it.endsWith(".xml")
    } ?: return emptyList()
    val sheetXml = entries.getValue(sheetKey).toString(Charsets.UTF_8)
    val rows = mutableListOf<List<String>>()
    Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL)
        .findAll(sheetXml).forEach { rowMatch ->
            val cells = mutableListOf<String>()
            Regex("<c\\b([^>]*)>(.*?)</c>|<c\\b([^>]*)/>", RegexOption.DOT_MATCHES_ALL)
                .findAll(rowMatch.groupValues[1]).forEach { cellMatch ->
                    val attrs = cellMatch.groupValues[1] + cellMatch.groupValues[3]
                    val inner = cellMatch.groupValues[2]
                    val value = when {
                        attrs.contains("t=\"inlineStr\"") -> extractXmlText(inner)
                        attrs.contains("t=\"s\"") -> {
                            val idx = Regex("<v>(.*?)</v>").find(inner)
                                ?.groupValues?.get(1)?.trim()?.toIntOrNull()
                            idx?.let { shared.getOrNull(it) } ?: ""
                        }
                        attrs.contains("t=\"str\"") ->
                            Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)
                                .find(inner)?.groupValues?.get(1)?.let { xmlUnescape(it) } ?: ""
                        else -> Regex("<v>(.*?)</v>")
                            .find(inner)?.groupValues?.get(1)?.trim() ?: ""
                    }
                    cells.add(value)
                }
            rows.add(cells)
        }
    return rows
}

/** Extrai texto de DOCX (word/document.xml), um parágrafo por linha. */
fun extractDocxText(bytes: ByteArray): String {
    val entries = unzipEntries(bytes)
    val document = entries["word/document.xml"]?.toString(Charsets.UTF_8)
        ?: return ""
    val withBreaks = document
        .replace(Regex("</w:p>"), "\n")
        .replace(Regex("<w:tab[^>]*/>"), "\t")
        .replace(Regex("<w:br[^>]*/>"), "\n")
    return extractXmlText(withBreaks)
        .lines().map { it.trim() }.filter { it.isNotEmpty() }
        .joinToString("\n")
}

/** Texto dentro de <t>...</t> (DOCX/XLSX), já desescapado. */
private fun extractXmlText(xml: String): String {
    val parts = Regex("<(?:[a-zA-Z0-9]+:)?t(?:\\s[^>]*)?>(.*?)</(?:[a-zA-Z0-9]+:)?t>",
        RegexOption.DOT_MATCHES_ALL)
        .findAll(xml).map { xmlUnescape(it.groupValues[1]) }.toList()
    if (parts.isNotEmpty()) {
        // Preserva quebras de parágrafo já inseridas como \n no XML.
        return if (xml.contains("\n")) {
            xml.split("\n").joinToString("\n") { chunk ->
                Regex("<(?:[a-zA-Z0-9]+:)?t(?:\\s[^>]*)?>(.*?)</(?:[a-zA-Z0-9]+:)?t>",
                    RegexOption.DOT_MATCHES_ALL)
                    .findAll(chunk).joinToString("") { xmlUnescape(it.groupValues[1]) }
            }
        } else {
            parts.joinToString("")
        }
    }
    return xmlUnescape(xml.replace(Regex("<[^>]+>"), ""))
}

// ---------------------------------------------------------------------------
// ZIP (projetos e pacotes)
// ---------------------------------------------------------------------------

/** Empacota arquivos (caminho -> bytes) num ZIP. */
fun zipFiles(files: Map<String, ByteArray>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        files.forEach { (path, bytes) ->
            zip.putNextEntry(ZipEntry(path))
            zip.write(bytes)
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

/** Lista e lê as entradas de um ZIP (com trava de tamanho). */
fun unzipEntries(bytes: ByteArray, maxEntryBytes: Int = 5_000_000): Map<String, ByteArray> {
    val result = linkedMapOf<String, ByteArray>()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            if (!entry.isDirectory) {
                val data = zip.readBytes()
                if (data.size <= maxEntryBytes) result[entry.name] = data
            }
            entry = zip.nextEntry
        }
    }
    return result
}

/** Valida caminho interno de projeto (sem sair da pasta, sem absoluto). */
fun isSafeProjectPath(path: String): Boolean {
    val clean = path.trim()
    if (clean.isBlank() || clean.startsWith("/") || clean.startsWith("\\")) return false
    if (clean.contains("..")) return false
    return clean.all { it.isLetterOrDigit() || it in "/._- " }
}
