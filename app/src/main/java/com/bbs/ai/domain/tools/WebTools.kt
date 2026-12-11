package com.bbs.ai.domain.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Ferramentas de internet: ler o conteúdo de uma página e buscar na web.
 *
 * A busca usa a interface HTML pública do DuckDuckGo, que não exige chave
 * nem conta (grátis). É um caminho de melhor esforço: se o serviço
 * bloquear ou mudar o formato, a ferramenta devolve o erro com clareza
 * para o agente tentar outra alternativa — nunca inventa resultados.
 */

private const val BROWSER_UA =
    "Mozilla/5.0 (Linux; Android 15; Xiaomi 12S) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

private fun webHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

class ReadWebPageTool : AiTool {
    override val name = "ler_pagina_web"
    override val description =
        "Abre uma página da internet pelo endereço (URL) e devolve o texto dela, " +
            "para pesquisar, comparar opções, ler preços, regras e informações. " +
            "Use depois de buscar_na_web para aprofundar nos resultados."
    override val parametersSchema = """
        {"type":"object","properties":{
          "url":{"type":"string","description":"Endereço completo da página (https://...)."}
        },"required":["url"]}
    """.trimIndent()
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Ler a página ${arguments.optString("url")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val url = arguments.requireString("url").trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return ToolResult.error("Endereço inválido: informe uma URL completa começando com https://")
        }
        return try {
            val html = fetchHtml(url)
            val title = extractTitle(html)
            val text = htmlToText(html)
            if (text.isBlank()) {
                ToolResult.error(
                    "A página $url não retornou texto legível (pode exigir JavaScript ou login)."
                )
            } else {
                val header = if (title != null) "Título: $title\nFonte: $url\n\n" else "Fonte: $url\n\n"
                ToolResult.ok(header + truncate(text, 8000))
            }
        } catch (e: Exception) {
            ToolResult.error("Não consegui ler $url: ${friendlyWebError(e)}")
        }
    }
}

class WebSearchTool : AiTool {
    override val name = "buscar_na_web"
    override val description =
        "Busca na internet (grátis, sem chave) e devolve os principais resultados com " +
            "título, endereço e trecho. Use para pesquisar serviços, preços, plataformas " +
            "e informações atuais antes de decidir. Depois aprofunde com ler_pagina_web."
    override val parametersSchema = """
        {"type":"object","properties":{
          "consulta":{"type":"string","description":"O que pesquisar, em português."}
        },"required":["consulta"]}
    """.trimIndent()
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Buscar na web: ${arguments.optString("consulta")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val query = arguments.requireString("consulta").trim()
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://html.duckduckgo.com/html/?q=$encoded&kl=br-pt"
        return try {
            val html = fetchHtml(url)
            val results = parseDuckDuckGoResults(html)
            if (results.isEmpty()) {
                ToolResult.error(
                    "A busca não retornou resultados legíveis para \"$query\" " +
                        "(o serviço gratuito pode ter bloqueado a consulta). " +
                        "Tente reformular a consulta ou ler uma página conhecida com ler_pagina_web."
                )
            } else {
                val text = results.take(8).mapIndexed { index, result ->
                    "${index + 1}. ${result.title}\n   ${result.url}" +
                        if (result.snippet.isNotBlank()) "\n   ${result.snippet}" else ""
                }.joinToString("\n")
                ToolResult.ok("Resultados da busca por \"$query\":\n$text")
            }
        } catch (e: Exception) {
            ToolResult.error("Falha na busca por \"$query\": ${friendlyWebError(e)}")
        }
    }
}

private suspend fun fetchHtml(url: String): String = withContext(Dispatchers.IO) {
    val request = Request.Builder()
        .url(url)
        .header("User-Agent", BROWSER_UA)
        .header("Accept-Language", "pt-BR,pt;q=0.9,en;q=0.5")
        .get()
        .build()
    webHttpClient().newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
            throw IOException("o site respondeu HTTP ${response.code}")
        }
        val body = response.body ?: throw IOException("resposta vazia do site")
        // Limita a leitura para não estourar a memória com páginas enormes.
        val bytes = body.byteStream().readNBytesCompat(1_500_000)
        String(bytes, Charsets.UTF_8)
    }
}

/** readNBytes existe no Android a partir da API 33; aqui lemos manualmente. */
private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val buffer = java.io.ByteArrayOutputStream()
    val chunk = ByteArray(16_384)
    var total = 0
    while (total < max) {
        val read = read(chunk, 0, minOf(chunk.size, max - total))
        if (read <= 0) break
        buffer.write(chunk, 0, read)
        total += read
    }
    return buffer.toByteArray()
}

private fun friendlyWebError(e: Exception): String = when (e) {
    is UnknownHostException -> "sem conexão com a internet ou endereço inválido."
    is SocketTimeoutException -> "o site demorou demais para responder."
    is IOException -> e.message ?: "falha de conexão."
    else -> e.message ?: "erro inesperado."
}

private fun truncate(text: String, max: Int): String =
    if (text.length <= max) text
    else text.take(max) + "\n\n[Texto cortado: a página é maior que o limite de leitura.]"

// ---------------------------------------------------------------------------
// Funções puras de parsing (testáveis fora do Android)
// ---------------------------------------------------------------------------

data class SearchResult(val title: String, val url: String, val snippet: String)

/** Extrai o título (<title>) de um HTML, se houver. */
fun extractTitle(html: String): String? {
    val match = Regex("(?is)<title[^>]*>(.*?)</title>").find(html) ?: return null
    val title = decodeHtmlEntities(stripTags(match.groupValues[1])).trim()
    return title.takeIf { it.isNotBlank() }
}

/**
 * Converte HTML em texto legível: remove scripts/estilos, transforma
 * blocos em quebras de linha, tira as tags e decodifica entidades.
 */
fun htmlToText(html: String): String {
    var text = html
    text = Regex("(?is)<script\\b[^>]*>.*?</script>").replace(text, " ")
    text = Regex("(?is)<style\\b[^>]*>.*?</style>").replace(text, " ")
    text = Regex("(?is)<noscript\\b[^>]*>.*?</noscript>").replace(text, " ")
    text = Regex("(?is)<!--.*?-->").replace(text, " ")
    // Quebras de linha para elementos de bloco e itens de lista.
    text = Regex("(?i)<br\\s*/?>").replace(text, "\n")
    text = Regex("(?i)</(p|div|section|article|header|footer|main|li|tr|h[1-6]|blockquote)>")
        .replace(text, "\n")
    text = Regex("(?i)<li\\b[^>]*>").replace(text, "\n- ")
    text = stripTags(text)
    text = decodeHtmlEntities(text)
    // Limpeza de espaços: no máximo uma linha em branco seguida.
    text = text.lines()
        .map { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
        .joinToString("\n")
    text = Regex("\n{3,}").replace(text, "\n\n")
    return text.trim()
}

fun stripTags(html: String): String =
    Regex("(?s)<[^>]+>").replace(html, " ")

fun decodeHtmlEntities(text: String): String {
    var result = text
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
    // Entidades numéricas decimais e hexadecimais (ex.: &#231; &#xE7;).
    result = Regex("&#(\\d+);").replace(result) { match ->
        val code = match.groupValues[1].toIntOrNull()
        if (code != null && code in 32..0x10FFFF) String(Character.toChars(code)) else ""
    }
    result = Regex("&#[xX]([0-9a-fA-F]+);").replace(result) { match ->
        val code = match.groupValues[1].toIntOrNull(16)
        if (code != null && code in 32..0x10FFFF) String(Character.toChars(code)) else ""
    }
    // Entidades nomeadas comuns em português.
    val named = mapOf(
        "&aacute;" to "á", "&eacute;" to "é", "&iacute;" to "í",
        "&oacute;" to "ó", "&uacute;" to "ú", "&agrave;" to "à",
        "&acirc;" to "â", "&ecirc;" to "ê", "&ocirc;" to "ô",
        "&atilde;" to "ã", "&otilde;" to "õ", "&ccedil;" to "ç",
        "&Aacute;" to "Á", "&Eacute;" to "É", "&Iacute;" to "Í",
        "&Oacute;" to "Ó", "&Uacute;" to "Ú", "&Agrave;" to "À",
        "&Acirc;" to "Â", "&Ecirc;" to "Ê", "&Ocirc;" to "Ô",
        "&Atilde;" to "Ã", "&Otilde;" to "Õ", "&Ccedil;" to "Ç"
    )
    for ((entity, char) in named) {
        result = result.replace(entity, char)
    }
    return result
}

/**
 * Lê os resultados da interface HTML do DuckDuckGo
 * (links com classe result__a e trechos com classe result__snippet).
 */
fun parseDuckDuckGoResults(html: String): List<SearchResult> {
    val linkRegex = Regex(
        "(?is)<a[^>]*class=\"[^\"]*result__a[^\"]*\"[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>"
    )
    val snippetRegex = Regex(
        "(?is)<a[^>]*class=\"[^\"]*result__snippet[^\"]*\"[^>]*>(.*?)</a>"
    )
    val snippets = snippetRegex.findAll(html)
        .map { decodeHtmlEntities(stripTags(it.groupValues[1])).trim() }
        .toList()
    val results = mutableListOf<SearchResult>()
    for ((index, match) in linkRegex.findAll(html).withIndex()) {
        val rawHref = decodeHtmlEntities(match.groupValues[1])
        val url = unwrapDuckDuckGoUrl(rawHref) ?: continue
        val title = decodeHtmlEntities(stripTags(match.groupValues[2]))
            .replace(Regex("\\s+"), " ")
            .trim()
        if (title.isBlank()) continue
        results.add(
            SearchResult(
                title = title,
                url = url,
                snippet = snippets.getOrNull(index)
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    .orEmpty()
            )
        )
    }
    return results
}

/** Desembrulha o redirecionamento //duckduckgo.com/l/?uddg=<url codificada>. */
fun unwrapDuckDuckGoUrl(href: String): String? {
    val trimmed = href.trim()
    if (trimmed.isBlank()) return null
    val uddg = Regex("[?&]uddg=([^&]+)").find(trimmed)?.groupValues?.get(1)
    if (uddg != null) {
        return try {
            URLDecoder.decode(uddg, "UTF-8")
        } catch (e: Exception) {
            null
        }
    }
    return when {
        trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        else -> null
    }
}
