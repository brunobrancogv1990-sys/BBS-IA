package com.bbs.ai.domain.tools

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.bbs.ai.data.api.ApiMessage
import com.bbs.ai.data.api.ChatCompletionsClient
import com.bbs.ai.data.prefs.AiSettings
import com.bbs.ai.domain.docs.extractDocxText
import com.bbs.ai.domain.docs.isSafeProjectPath
import com.bbs.ai.domain.docs.parseCsv
import com.bbs.ai.domain.docs.readXlsx
import com.bbs.ai.domain.docs.writeCsv
import com.bbs.ai.domain.docs.writeXlsx
import com.bbs.ai.domain.docs.zipFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Documentos e projetos (v4): planilha CSV/XLSX, leitura de documentos
 * (txt/md/csv/docx/xlsx e PDF via renderização + visão), organização
 * de arquivos e criação de projetos completos exportáveis em ZIP.
 */

class CreateSpreadsheetTool(private val workspace: FileWorkspace) : AiTool {
    override val name = "criar_planilha"
    override val description =
        "Cria uma planilha de verdade (.xlsx para Excel/LibreOffice ou .csv) " +
            "na pasta de trabalho, a partir de linhas e colunas. Números são " +
            "gravados como números (somáveis). Use para orçamento, controle, " +
            "catálogo, listas e relatórios em tabela."
    override val parametersSchema = """
        {"type":"object","properties":{
          "nome":{"type":"string","description":"Nome do arquivo (com .xlsx ou .csv)."},
          "linhas":{"type":"array","description":"Linhas da planilha; cada linha é uma lista de células (texto). A primeira linha é o cabeçalho.",
            "items":{"type":"array","items":{"type":"string"}}},
          "aba":{"type":"string","description":"Nome da aba (só xlsx, opcional)."}
        },"required":["nome","linhas"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun requiresConfirmation(arguments: JSONObject): Boolean {
        val name = arguments.optStringOrNull("nome") ?: return false
        return try {
            workspace.resolvePath(ensureSpreadsheetName(name)).exists()
        } catch (e: Exception) {
            false
        }
    }

    override fun describeAction(arguments: JSONObject): String =
        "Criar planilha \"${ensureSpreadsheetName(arguments.optString("nome"))}\""

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.IO) {
            val file = try {
                workspace.resolvePath(ensureSpreadsheetName(arguments.requireString("nome")))
            } catch (e: IllegalArgumentException) {
                return@withContext ToolResult.error(e.message ?: "Nome inválido.")
            }
            val rowsJson = arguments.optJSONArray("linhas")
                ?: return@withContext ToolResult.error("Informe as linhas da planilha.")
            val rows = mutableListOf<List<String>>()
            for (i in 0 until rowsJson.length()) {
                val rowJson = rowsJson.optJSONArray(i) ?: continue
                rows.add(List(rowJson.length()) { j -> rowJson.optString(j) })
            }
            if (rows.isEmpty()) {
                return@withContext ToolResult.error("A planilha precisa de pelo menos uma linha.")
            }
            try {
                file.parentFile?.mkdirs()
                if (file.extension.lowercase() == "csv") {
                    file.writeText(writeCsv(rows), Charsets.UTF_8)
                } else {
                    file.writeBytes(
                        writeXlsx(rows, arguments.optStringOrNull("aba") ?: "Planilha")
                    )
                }
                ToolResult.ok(
                    "Planilha criada: ${workspace.relativePath(file)} " +
                        "(${rows.size} linhas, ${formatSize(file.length())}). " +
                        "Posso compartilhar com compartilhar_arquivo, se autorizar."
                )
            } catch (e: Exception) {
                ToolResult.error("Falha ao criar a planilha: ${e.message ?: "erro inesperado"}")
            }
        }

    private fun ensureSpreadsheetName(name: String): String {
        val clean = name.trim()
        val lower = clean.lowercase()
        return if (lower.endsWith(".xlsx") || lower.endsWith(".csv")) clean else "$clean.xlsx"
    }
}

class ReadDocumentTool(
    private val workspace: FileWorkspace,
    private val apiClient: ChatCompletionsClient,
    private val settingsProvider: suspend () -> AiSettings
) : AiTool {
    override val name = "ler_documento"
    override val description =
        "Lê um documento da pasta de trabalho e devolve o texto: .txt, .md, " +
            ".csv, .docx, .xlsx e .pdf (PDF é renderizado e lido pelo modelo " +
            "de visão). Use para analisar documentos, planilhas e relatórios."
    override val parametersSchema = """
        {"type":"object","properties":{
          "nome":{"type":"string","description":"Nome/caminho do arquivo, ex.: relatorio.pdf ou projetos/loja/dados.xlsx."},
          "pergunta":{"type":"string","description":"Para PDF: o que extrair/responder do documento (opcional)."}
        },"required":["nome"]}
    """.trimIndent()
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Ler o documento ${arguments.optString("nome")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val file = try {
            workspace.resolvePath(arguments.requireString("nome"))
        } catch (e: IllegalArgumentException) {
            return ToolResult.error(e.message ?: "Nome inválido.")
        }
        if (!file.exists()) {
            return ToolResult.error(
                "Arquivo \"${arguments.optString("nome")}\" não encontrado. " +
                    "Use listar_arquivos ou organizar_arquivos (listar)."
            )
        }
        if (file.length() > 10_000_000) {
            return ToolResult.error("O documento é grande demais (${formatSize(file.length())}).")
        }
        val extension = file.extension.lowercase()
        return try {
            val text = when (extension) {
                "txt", "md", "json", "html", "xml", "kt", "js", "py" ->
                    withContext(Dispatchers.IO) { file.readText(Charsets.UTF_8) }
                "csv" -> withContext(Dispatchers.IO) {
                    val rows = parseCsv(file.readText(Charsets.UTF_8))
                    rows.joinToString("\n") { it.joinToString(" | ") }
                }
                "docx" -> withContext(Dispatchers.IO) {
                    extractDocxText(file.readBytes())
                }.ifBlank { return ToolResult.error("Não encontrei texto neste DOCX.") }
                "xlsx" -> withContext(Dispatchers.IO) {
                    readXlsx(file.readBytes())
                        .joinToString("\n") { it.joinToString(" | ") }
                }.ifBlank { return ToolResult.error("Não encontrei dados nesta planilha XLSX.") }
                "pdf" -> return readPdfWithVision(file, arguments.optStringOrNull("pergunta"))
                else -> return ToolResult.error(
                    "Formato .$extension não suportado para leitura. Suportados: " +
                        "txt, md, csv, docx, xlsx e pdf."
                )
            }
            val shown = if (text.length > 9000) {
                text.take(9000) + "\n\n[Texto cortado no limite de leitura.]"
            } else {
                text
            }
            ToolResult.ok("Conteúdo de ${workspace.relativePath(file)}:\n\n$shown")
        } catch (e: Exception) {
            ToolResult.error("Falha ao ler o documento: ${e.message ?: "erro inesperado"}")
        }
    }

    /**
     * PDF: renderiza as primeiras páginas (PdfRenderer) e pede ao
     * modelo de visão para transcrever/responder. Sem chave/modelo de
     * visão, erro honesto (nada de fingir que leu).
     */
    private suspend fun readPdfWithVision(file: File, question: String?): ToolResult {
        val settings = settingsProvider()
        if (settings.effectiveApiKey.isBlank()) {
            return ToolResult.error(
                "Para ler PDF uso o modelo de visão, mas não há servidor " +
                    "nem chave configurados. Configure em Configurações."
            )
        }
        val pageImages = withContext(Dispatchers.IO) {
            val images = mutableListOf<String>()
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    val pages = minOf(renderer.pageCount, 4)
                    for (i in 0 until pages) {
                        renderer.openPage(i).use { page ->
                            val scale = 1100f / page.width
                            val bitmap = Bitmap.createBitmap(
                                (page.width * scale).toInt(),
                                (page.height * scale).toInt(),
                                Bitmap.Config.ARGB_8888
                            )
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(
                                bitmap, null, null,
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                            )
                            val out = ByteArrayOutputStream()
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
                            images.add(
                                android.util.Base64.encodeToString(
                                    out.toByteArray(), android.util.Base64.NO_WRAP
                                )
                            )
                            bitmap.recycle()
                        }
                    }
                }
            }
            images
        }
        if (pageImages.isEmpty()) {
            return ToolResult.error("Este PDF não tem páginas legíveis.")
        }
        val prompt = question
            ?: "Transcreva o texto principal deste documento em português, " +
            "organizado por tópicos, sem inventar nada."
        val answers = mutableListOf<String>()
        pageImages.forEachIndexed { index, base64 ->
            val answer = apiClient.chat(
                baseUrl = settings.effectiveBaseUrl,
                apiKey = settings.effectiveApiKey,
                model = settings.visionModel,
                messages = listOf(
                    ApiMessage(
                        role = "user",
                        content = "Página ${index + 1} de um PDF do Bruno. $prompt",
                        imageBase64 = base64
                    )
                )
            )
            answers.add("— Página ${index + 1} —\n$answer")
        }
        return ToolResult.ok(
            "Leitura do PDF ${workspace.relativePath(file)} " +
                "(${pageImages.size} página(s) analisada(s) pelo modelo de visão):\n\n" +
                answers.joinToString("\n\n")
        )
    }
}

class OrganizeFilesTool(private val workspace: FileWorkspace) : AiTool {
    override val name = "organizar_arquivos"
    override val description =
        "Organiza a pasta de trabalho da BBS IA: listar (com subpastas), " +
            "renomear, mover para subpasta e apagar arquivo. Apagar pede " +
            "confirmação do Bruno."
    override val parametersSchema = """
        {"type":"object","properties":{
          "acao":{"type":"string","description":"listar, renomear, mover ou apagar."},
          "nome":{"type":"string","description":"Arquivo atual (caminho relativo)."},
          "novo_nome":{"type":"string","description":"Novo nome (renomear) ou destino (mover), caminho relativo."}
        },"required":["acao"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun requiresConfirmation(arguments: JSONObject): Boolean =
        arguments.optString("acao").lowercase() == "apagar"

    override fun describeAction(arguments: JSONObject): String =
        when (arguments.optString("acao").lowercase()) {
            "renomear" -> "Renomear ${arguments.optString("nome")} para ${arguments.optString("novo_nome")}"
            "mover" -> "Mover ${arguments.optString("nome")} para ${arguments.optString("novo_nome")}"
            "apagar" -> "Apagar o arquivo ${arguments.optString("nome")} (não tem volta)."
            else -> "Listar arquivos organizados por pasta"
        }

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.IO) {
            when (arguments.optString("acao").lowercase()) {
                "listar" -> {
                    val files = workspace.listAll()
                    if (files.isEmpty()) {
                        ToolResult.ok("A pasta de trabalho está vazia.")
                    } else {
                        val grouped = files.groupBy {
                            workspace.relativePath(it).substringBefore('/', "(raiz)")
                        }
                        val text = grouped.entries.joinToString("\n\n") { (folder, list) ->
                            "📁 $folder\n" + list.joinToString("\n") {
                                "- ${workspace.relativePath(it)} (${formatSize(it.length())})"
                            }
                        }
                        ToolResult.ok("Arquivos da BBS IA (${files.size}):\n\n$text")
                    }
                }
                "renomear", "mover" -> {
                    val source = try {
                        workspace.resolvePath(arguments.requireString("nome"))
                    } catch (e: IllegalArgumentException) {
                        return@withContext ToolResult.error(e.message ?: "Nome inválido.")
                    }
                    val target = try {
                        workspace.resolvePath(arguments.requireString("novo_nome"))
                    } catch (e: IllegalArgumentException) {
                        return@withContext ToolResult.error(e.message ?: "Destino inválido.")
                    }
                    when {
                        !source.exists() -> ToolResult.error(
                            "Arquivo \"${arguments.optString("nome")}\" não encontrado."
                        )
                        target.exists() -> ToolResult.error(
                            "Já existe \"${arguments.optString("novo_nome")}\". " +
                                "Escolha outro nome para não sobrescrever."
                        )
                        else -> {
                            target.parentFile?.mkdirs()
                            if (source.renameTo(target)) {
                                ToolResult.ok(
                                    "Pronto: agora é ${workspace.relativePath(target)}."
                                )
                            } else {
                                ToolResult.error("Não consegui renomear/mover o arquivo.")
                            }
                        }
                    }
                }
                "apagar" -> {
                    val file = try {
                        workspace.resolvePath(arguments.requireString("nome"))
                    } catch (e: IllegalArgumentException) {
                        return@withContext ToolResult.error(e.message ?: "Nome inválido.")
                    }
                    when {
                        !file.exists() -> ToolResult.error("Arquivo não encontrado.")
                        file.isDirectory -> ToolResult.error(
                            "Isso é uma pasta; apague os arquivos um a um."
                        )
                        file.delete() -> ToolResult.ok(
                            "Arquivo \"${arguments.optString("nome")}\" apagado."
                        )
                        else -> ToolResult.error("Não consegui apagar o arquivo.")
                    }
                }
                else -> ToolResult.error(
                    "Ação inválida. Use: listar, renomear, mover ou apagar."
                )
            }
        }
}

class CreateProjectTool(private val workspace: FileWorkspace) : AiTool {
    override val name = "criar_projeto"
    override val description =
        "Cria um projeto completo (site, aplicativo, sistema, loja) como " +
            "estrutura de pastas e arquivos em projetos/<nome>/ e gera um ZIP " +
            "compartilhável. Informe todos os arquivos com caminho e conteúdo. " +
            "Compilar APK dentro do celular não é viável: o projeto sai pronto " +
            "para compilar fora (ex.: GitHub Actions)."
    override val parametersSchema = """
        {"type":"object","properties":{
          "nome":{"type":"string","description":"Nome do projeto (sem espaços)."},
          "arquivos":{"type":"array","description":"Arquivos do projeto.",
            "items":{"type":"object","properties":{
              "caminho":{"type":"string","description":"Caminho relativo, ex.: src/Main.kt ou index.html."},
              "conteudo":{"type":"string","description":"Conteúdo completo do arquivo."}
            },"required":["caminho","conteudo"]}}
        },"required":["nome","arquivos"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Criar projeto \"${arguments.optString("nome")}\" com ZIP compartilhável"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.IO) {
            val projectName = slugifyFileName(arguments.requireString("nome"), "projeto")
            val filesJson = arguments.optJSONArray("arquivos")
                ?: return@withContext ToolResult.error("Informe os arquivos do projeto.")
            val files = linkedMapOf<String, ByteArray>()
            for (i in 0 until filesJson.length()) {
                val item = filesJson.optJSONObject(i) ?: continue
                val path = item.optString("caminho").trim()
                val content = item.optString("conteudo")
                if (!isSafeProjectPath(path)) {
                    return@withContext ToolResult.error(
                        "Caminho inválido no projeto: \"$path\". Use caminhos " +
                            "relativos simples, ex.: src/Main.kt."
                    )
                }
                files[path] = content.toByteArray(Charsets.UTF_8)
            }
            if (files.isEmpty()) {
                return@withContext ToolResult.error("O projeto precisa de pelo menos um arquivo.")
            }
            try {
                val projectDir = File(workspace.subdir("projetos"), projectName)
                files.forEach { (path, bytes) ->
                    val target = File(projectDir, path)
                    target.parentFile?.mkdirs()
                    target.writeBytes(bytes)
                }
                val zipFile = File(workspace.subdir("projetos"), "$projectName.zip")
                zipFile.writeBytes(
                    zipFiles(files.mapKeys { (path, _) -> "$projectName/$path" })
                )
                ToolResult.ok(
                    "Projeto \"$projectName\" criado com ${files.size} arquivo(s) em " +
                        "projetos/$projectName/ e ZIP em projetos/$projectName.zip " +
                        "(${formatSize(zipFile.length())}). Arquivos:\n" +
                        files.keys.joinToString("\n") { "- $it" } +
                        "\nPosso compartilhar o ZIP com compartilhar_arquivo " +
                        "(nome: projetos/$projectName.zip), se autorizar. " +
                        "Para virar APK/site no ar, compila-se fora do celular " +
                        "(ex.: GitHub Actions) — posso preparar o workflow no projeto."
                )
            } catch (e: Exception) {
                ToolResult.error("Falha ao criar o projeto: ${e.message ?: "erro inesperado"}")
            }
        }
}
