package com.bbs.ai.domain.tools

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Ferramentas de arquivos e documentos.
 *
 * Tudo fica dentro da pasta privada do aplicativo (files/bbs_ia):
 * a BBS IA não mexe em arquivos fora daí. Sobrescrever um arquivo
 * existente e compartilhar arquivo pedem confirmação do Bruno.
 */

class FileWorkspace(context: Context) {
    val root: File = File(context.filesDir, "bbs_ia").apply { mkdirs() }

    /**
     * Resolve um nome simples dentro da pasta de trabalho.
     * Rejeita caminhos com pastas ou ".." para nunca sair da área segura.
     */
    fun resolve(name: String): File {
        val clean = name.trim()
        require(clean.isNotBlank()) { "Informe o nome do arquivo." }
        require(!clean.contains('/') && !clean.contains('\\') && !clean.contains("..")) {
            "Use apenas o nome do arquivo, sem pastas. Ex.: relatorio.txt"
        }
        val file = File(root, clean)
        require(file.canonicalPath.startsWith(root.canonicalPath)) {
            "Nome de arquivo inválido."
        }
        return file
    }

    /** Subpasta da área de trabalho (imagens, vídeos, projetos...). */
    fun subdir(name: String): File {
        require(name.isNotBlank() && !name.contains('/') && !name.contains("..")) {
            "Subpasta inválida."
        }
        return File(root, name).apply { mkdirs() }
    }

    /**
     * Resolve um caminho relativo com subpastas (ex.: projetos/loja/index.html)
     * garantindo que continua dentro da área segura do aplicativo.
     */
    fun resolvePath(relativePath: String): File {
        val clean = relativePath.trim().replace('\\', '/').trimStart('/')
        require(clean.isNotBlank()) { "Informe o caminho do arquivo." }
        require(!clean.split('/').any { it == ".." || it.isBlank() }) {
            "Caminho inválido: não use ".." nem trechos vazios."
        }
        val file = File(root, clean)
        require(file.canonicalPath.startsWith(root.canonicalPath)) {
            "Caminho fora da pasta de trabalho não é permitido."
        }
        return file
    }

    /** Todos os arquivos da área de trabalho, inclusive subpastas. */
    fun listAll(): List<File> =
        root.walkTopDown().filter { it.isFile }.toList()
            .sortedByDescending { it.lastModified() }

    /** Caminho relativo à área de trabalho (para mostrar ao Bruno/modelo). */
    fun relativePath(file: File): String =
        file.canonicalPath.removePrefix(root.canonicalPath).trimStart('/')
}

class ListFilesTool(private val workspace: FileWorkspace) : AiTool {
    override val name = "listar_arquivos"
    override val description =
        "Lista os arquivos que a BBS IA já criou na pasta de trabalho do aplicativo " +
            "(documentos, textos, PDFs), com tamanho e data."
    override val parametersSchema = """{"type":"object","properties":{}}"""
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String = "Listar arquivos da BBS IA"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.IO) {
            val files = workspace.root.listFiles()
                ?.filter { it.isFile }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
            if (files.isEmpty()) {
                ToolResult.ok("A pasta de trabalho está vazia. Nenhum arquivo criado ainda.")
            } else {
                val text = files.joinToString("\n") { file ->
                    "- ${file.name} (${formatSize(file.length())})"
                }
                ToolResult.ok("Arquivos na pasta de trabalho:\n$text")
            }
        }
}

class ReadFileTool(private val workspace: FileWorkspace) : AiTool {
    override val name = "ler_arquivo"
    override val description =
        "Lê o conteúdo de um arquivo de texto (.txt ou .md) da pasta de trabalho."
    override val parametersSchema = """
        {"type":"object","properties":{
          "nome":{"type":"string","description":"Nome do arquivo, ex.: relatorio.txt"}
        },"required":["nome"]}
    """.trimIndent()
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Ler o arquivo ${arguments.optString("nome")}"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.IO) {
            val file = try {
                workspace.resolve(arguments.requireString("nome"))
            } catch (e: IllegalArgumentException) {
                return@withContext ToolResult.error(e.message ?: "Nome inválido.")
            }
            when {
                !file.exists() ->
                    ToolResult.error("Arquivo \"${file.name}\" não encontrado. Use listar_arquivos.")
                file.extension.lowercase() == "pdf" ->
                    ToolResult.error("Não consigo ler o texto de um PDF. Posso compartilhar o arquivo se você autorizar.")
                file.length() > 300_000 ->
                    ToolResult.error("O arquivo é grande demais para ler de uma vez (${formatSize(file.length())}).")
                else -> {
                    val content = file.readText(Charsets.UTF_8)
                    val shown = if (content.length > 8000) {
                        content.take(8000) + "\n\n[Texto cortado no limite de leitura.]"
                    } else {
                        content
                    }
                    ToolResult.ok("Conteúdo de ${file.name}:\n\n$shown")
                }
            }
        }
}

class WriteFileTool(private val workspace: FileWorkspace) : AiTool {
    override val name = "escrever_arquivo"
    override val description =
        "Cria ou atualiza um arquivo de texto (.txt ou .md) na pasta de trabalho: " +
            "relatórios, textos, listas, páginas de vendas em texto, anotações. " +
            "Se o arquivo já existir, pede confirmação antes de sobrescrever."
    override val parametersSchema = """
        {"type":"object","properties":{
          "nome":{"type":"string","description":"Nome do arquivo com extensão .txt ou .md."},
          "conteudo":{"type":"string","description":"Texto completo do arquivo."}
        },"required":["nome","conteudo"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun requiresConfirmation(arguments: JSONObject): Boolean {
        val name = arguments.optStringOrNull("nome") ?: return false
        return try {
            workspace.resolve(name).exists()
        } catch (e: Exception) {
            false
        }
    }

    override fun describeAction(arguments: JSONObject): String {
        val name = arguments.optString("nome")
        val exists = try {
            workspace.resolve(name).exists()
        } catch (e: Exception) {
            false
        }
        return if (exists) {
            "Sobrescrever o arquivo \"$name\" (o conteúdo atual será substituído)."
        } else {
            "Criar o arquivo \"$name\"."
        }
    }

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.IO) {
            val file = try {
                workspace.resolve(arguments.requireString("nome"))
            } catch (e: IllegalArgumentException) {
                return@withContext ToolResult.error(e.message ?: "Nome inválido.")
            }
            val ext = file.extension.lowercase()
            if (ext != "txt" && ext != "md") {
                return@withContext ToolResult.error(
                    "Só crio arquivos .txt ou .md com esta ferramenta. Para PDF, use criar_pdf."
                )
            }
            val content = arguments.requireString("conteudo")
            file.writeText(content, Charsets.UTF_8)
            ToolResult.ok(
                "Arquivo \"${file.name}\" salvo (${formatSize(file.length())}, " +
                    "${content.lines().size} linhas)."
            )
        }
}

class CreatePdfTool(private val workspace: FileWorkspace) : AiTool {
    override val name = "criar_pdf"
    override val description =
        "Cria um documento PDF profissional (A4) na pasta de trabalho, com título e texto. " +
            "Use para relatórios, propostas, materiais de divulgação e documentos para enviar."
    override val parametersSchema = """
        {"type":"object","properties":{
          "nome":{"type":"string","description":"Nome do arquivo, terminando em .pdf."},
          "titulo":{"type":"string","description":"Título do documento."},
          "conteudo":{"type":"string","description":"Texto completo do documento (parágrafos separados por linha em branco)."}
        },"required":["nome","titulo","conteudo"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun requiresConfirmation(arguments: JSONObject): Boolean {
        val name = arguments.optStringOrNull("nome") ?: return false
        return try {
            workspace.resolve(ensurePdfName(name)).exists()
        } catch (e: Exception) {
            false
        }
    }

    override fun describeAction(arguments: JSONObject): String =
        "Criar o PDF \"${ensurePdfName(arguments.optString("nome"))}\" — ${arguments.optString("titulo").take(60)}"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.IO) {
            val file = try {
                workspace.resolve(ensurePdfName(arguments.requireString("nome")))
            } catch (e: IllegalArgumentException) {
                return@withContext ToolResult.error(e.message ?: "Nome inválido.")
            }
            val title = arguments.requireString("titulo")
            val content = arguments.requireString("conteudo")
            try {
                val pages = writePdf(file, title, content)
                ToolResult.ok(
                    "PDF criado: \"${file.name}\" ($pages página(s), ${formatSize(file.length())}). " +
                        "Posso compartilhar com compartilhar_arquivo, se você autorizar."
                )
            } catch (e: Exception) {
                ToolResult.error("Falha ao criar o PDF: ${e.message ?: "erro inesperado"}")
            }
        }

    private fun ensurePdfName(name: String): String {
        val clean = name.trim()
        return if (clean.lowercase().endsWith(".pdf")) clean else "$clean.pdf"
    }

    /**
     * Gera o PDF com PdfDocument: título em destaque e corpo com quebra
     * de linha automática (StaticLayout), paginando conforme necessário.
     * Devolve a quantidade de páginas.
     */
    private fun writePdf(file: File, title: String, content: String): Int {
        val pageWidth = 595   // A4 em pontos (72 dpi)
        val pageHeight = 842
        val margin = 48
        val textWidth = pageWidth - margin * 2

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 20f
            isFakeBoldText = true
            color = 0xFF0B1F3A.toInt()
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12f
            color = 0xFF1A1A1A.toInt()
        }
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9f
            color = 0xFF666666.toInt()
        }

        val titleLayout = StaticLayout.Builder
            .obtain(title, 0, title.length, titlePaint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.15f)
            .build()
        val safeContent = content.ifBlank { " " }
        val bodyLayout = StaticLayout.Builder
            .obtain(safeContent, 0, safeContent.length, bodyPaint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.35f)
            .build()

        val document = PdfDocument()
        try {
            var pageNumber = 1
            var bodyLine = 0
            val totalBodyLines = bodyLayout.lineCount
            var firstPage = true
            while (firstPage || bodyLine < totalBodyLines) {
                val pageInfo = PdfDocument.PageInfo
                    .Builder(pageWidth, pageHeight, pageNumber)
                    .create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas
                var y = margin.toFloat()
                if (firstPage) {
                    canvas.save()
                    canvas.translate(margin.toFloat(), y)
                    titleLayout.draw(canvas)
                    canvas.restore()
                    y += titleLayout.height + 24f
                }
                // Desenha as linhas do corpo que cabem nesta página.
                val bottomLimit = pageHeight - margin - 18
                canvas.save()
                canvas.clipRect(
                    margin.toFloat(), y,
                    (pageWidth - margin).toFloat(), bottomLimit.toFloat()
                )
                canvas.translate(margin.toFloat(), y - bodyLayout.getLineTop(bodyLine))
                bodyLayout.draw(canvas)
                canvas.restore()
                while (bodyLine < totalBodyLines &&
                    y + (bodyLayout.getLineBottom(bodyLine) - bodyLayout.getLineTop(bodyLine)) <= bottomLimit
                ) {
                    y += bodyLayout.getLineBottom(bodyLine) - bodyLayout.getLineTop(bodyLine)
                    bodyLine++
                }
                // Rodapé com número da página.
                canvas.drawText(
                    "BBS IA — página $pageNumber",
                    margin.toFloat(),
                    (pageHeight - margin + 6).toFloat(),
                    footerPaint
                )
                document.finishPage(page)
                pageNumber++
                firstPage = false
                if (pageNumber > 200) break // trava de segurança
            }
            FileOutputStream(file).use { out -> document.writeTo(out) }
            return pageNumber - 1
        } finally {
            document.close()
        }
    }
}

class ShareFileTool(
    private val context: Context,
    private val workspace: FileWorkspace
) : AiTool {
    override val name = "compartilhar_arquivo"
    override val description =
        "Abre a tela de compartilhamento do Android para enviar um arquivo da pasta de " +
            "trabalho (PDF, texto) para outro aplicativo (WhatsApp, e-mail etc.). " +
            "Ação sensível: pede confirmação do Bruno, e ele escolhe o destino."
    override val parametersSchema = """
        {"type":"object","properties":{
          "nome":{"type":"string","description":"Nome do arquivo a compartilhar."}
        },"required":["nome"]}
    """.trimIndent()
    override val category = ToolCategory.SENSIVEL

    override fun describeAction(arguments: JSONObject): String =
        "Compartilhar o arquivo \"${arguments.optString("nome")}\" (você escolhe para onde enviar)."

    override suspend fun execute(arguments: JSONObject): ToolResult {
        if (com.bbs.ai.domain.missions.ExecutionContext.backgroundMode) {
            throw com.bbs.ai.domain.missions.MissionPauseException(
                "Compartilhar precisa de você escolhendo o destino na tela. " +
                    "A missão pausou aqui; o conteúdo já preparado está salvo."
            )
        }
        return withContext(Dispatchers.Main) {
            val file = try {
                workspace.resolvePath(arguments.requireString("nome"))
            } catch (e: IllegalArgumentException) {
                return@withContext ToolResult.error(e.message ?: "Nome inválido.")
            }
            if (!file.exists()) {
                return@withContext ToolResult.error(
                    "Arquivo \"${file.name}\" não encontrado. Use listar_arquivos."
                )
            }
            try {
                val uri = FileProvider.getUriForFile(
                    context, "com.bbs.ai.fileprovider", file
                )
                val mime = when (file.extension.lowercase()) {
                    "pdf" -> "application/pdf"
                    "md", "txt", "csv" -> "text/plain"
                    "png" -> "image/png"
                    "jpg", "jpeg" -> "image/jpeg"
                    "mp4" -> "video/mp4"
                    "wav" -> "audio/wav"
                    "zip" -> "application/zip"
                    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    else -> "*/*"
                }
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(intent, "Compartilhar ${file.name}")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)
                ToolResult.ok(
                    "Tela de compartilhamento aberta para \"${file.name}\". " +
                        "O Bruno escolhe o aplicativo de destino."
                )
            } catch (e: Exception) {
                ToolResult.error("Não consegui abrir o compartilhamento: ${e.message}")
            }
        }
    }
}

fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
