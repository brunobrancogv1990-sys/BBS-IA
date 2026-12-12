package com.bbs.ai.domain.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Ferramentas de aplicativos e ações do aparelho via intents do Android
 * (mecanismo oficial): abrir link, abrir aplicativo, compartilhar texto
 * e abrir o discador. Nada aqui contorna permissões do sistema.
 */

class ListAppsTool(private val context: Context) : AiTool {
    override val name = "listar_aplicativos"
    override val description =
        "Lista os aplicativos instalados no celular que podem ser abertos " +
            "(nome e pacote). Use para saber o que existe antes de abrir um aplicativo."
    override val parametersSchema = """{"type":"object","properties":{}}"""
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Listar aplicativos instalados"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.IO) {
            val apps = launchableApps(context)
            if (apps.isEmpty()) {
                ToolResult.error("Não consegui listar os aplicativos instalados.")
            } else {
                val text = apps.take(100).joinToString("\n") { "- ${it.label} (${it.packageName})" }
                ToolResult.ok("Aplicativos instalados (${apps.size}):\n$text")
            }
        }
}

class OpenAppTool(private val context: Context) : AiTool {
    override val name = "abrir_aplicativo"
    override val description =
        "Abre um aplicativo instalado no celular pelo nome (ex.: WhatsApp, Instagram, " +
            "Gmail) ou pelo pacote (ex.: com.whatsapp)."
    override val parametersSchema = """
        {"type":"object","properties":{
          "nome":{"type":"string","description":"Nome do aplicativo ou pacote."}
        },"required":["nome"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Abrir o aplicativo ${arguments.optString("nome")}"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.Main) {
            val query = arguments.requireString("nome").trim()
            // Apelidos conhecidos: o nome falado nem sempre é o nome do
            // aplicativo na tela (ex.: "99" pode vir como "aplicativo 99").
            val apelidos = mapOf(
                "99" to "com.taxis99",
                "noventa e nove" to "com.taxis99",
                "99 motorista" to "com.taxis99.driver",
                "99 driver" to "com.taxis99.driver",
                "ifood" to "br.com.brainweb.ifood",
                "ifood entregador" to "br.com.ifood.driver.app",
                "entregador ifood" to "br.com.ifood.driver.app",
                "whatsapp" to "com.whatsapp",
                "instagram" to "com.instagram.android",
                "shopee" to "com.shopee.br",
                "tiktok" to "com.zhiliaoapp.musically",
                "youtube" to "com.google.android.youtube",
                "gmail" to "com.google.android.gm",
                "chrome" to "com.android.chrome",
                "mercado livre" to "com.mercadolibre",
                "mercado pago" to "com.mercadopago.wallet",
                "nubank" to "com.nu.production",
                "picpay" to "com.picpay",
                "uber" to "com.ubercab",
                "uber motorista" to "com.ubercab.driver",
                "facebook" to "com.facebook.katana",
                "telegram" to "org.telegram.messenger",
                "banco do brasil" to "br.com.bb.android",
                "caixa" to "br.com.gabba.Caixa",
                "bradesco" to "com.bradesco",
                "itau" to "com.itau",
                "santander" to "com.santander.app"
            )
            val normalizado = query.lowercase()
                .replace("aplicativo", "").replace("app", "")
                .replace(Regex("\\s+"), " ").trim()
            val pacoteConhecido = apelidos[normalizado]
                ?: apelidos.entries.firstOrNull {
                    normalizado.contains(it.key)
                }?.value
            if (pacoteConhecido != null) {
                val intentDireto = context.packageManager
                    .getLaunchIntentForPackage(pacoteConhecido)
                if (intentDireto != null) {
                    intentDireto.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intentDireto)
                    return@withContext ToolResult.ok(
                        "Aplicativo aberto: $query ($pacoteConhecido)."
                    )
                }
            }
            val apps = withContext(Dispatchers.IO) { launchableApps(context) }
            val match = apps.firstOrNull { it.packageName.equals(query, ignoreCase = true) }
                ?: apps.firstOrNull { it.label.equals(query, ignoreCase = true) }
                ?: apps.firstOrNull { it.label.contains(query, ignoreCase = true) }
                ?: apps.firstOrNull {
                    normalizado.isNotBlank() &&
                        (it.label.lowercase().contains(normalizado) ||
                            normalizado.contains(it.label.lowercase()))
                }
                ?: return@withContext ToolResult.error(
                    "Aplicativo \"$query\" não encontrado no celular. " +
                        "Use listar_aplicativos para ver os nomes exatos."
                )
            val intent = context.packageManager.getLaunchIntentForPackage(match.packageName)
                ?: return@withContext ToolResult.error(
                    "O aplicativo ${match.label} não tem tela de abertura."
                )
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolResult.ok("Aplicativo aberto: ${match.label} (${match.packageName}).")
        }
}

class OpenLinkTool(private val context: Context) : AiTool {
    override val name = "abrir_link"
    override val description =
        "Abre um endereço da internet no navegador do celular (ou no aplicativo " +
            "correspondente, como YouTube, Maps ou loja de aplicativos)."
    override val parametersSchema = """
        {"type":"object","properties":{
          "url":{"type":"string","description":"Endereço completo (https://...)."}
        },"required":["url"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Abrir o link ${arguments.optString("url")}"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.Main) {
            val url = arguments.requireString("url").trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                return@withContext ToolResult.error(
                    "Endereço inválido: informe uma URL completa começando com https://"
                )
            }
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                ToolResult.ok("Link aberto no aparelho: $url")
            } catch (e: Exception) {
                ToolResult.error("Não consegui abrir o link: ${e.message}")
            }
        }
}

class ShareTextTool(private val context: Context) : AiTool {
    override val name = "compartilhar_texto"
    override val description =
        "Abre a tela de compartilhamento do Android com um texto pronto para enviar " +
            "(WhatsApp, e-mail, redes sociais). Ação sensível: pede confirmação do Bruno, " +
            "e ele escolhe o destino e confirma o envio no aplicativo."
    override val parametersSchema = """
        {"type":"object","properties":{
          "texto":{"type":"string","description":"Texto completo a compartilhar."}
        },"required":["texto"]}
    """.trimIndent()
    override val category = ToolCategory.SENSIVEL

    override fun describeAction(arguments: JSONObject): String =
        "Compartilhar texto: \"${arguments.optString("texto").take(80)}\" (você escolhe o destino)."

    override suspend fun execute(arguments: JSONObject): ToolResult {
        if (com.bbs.ai.domain.missions.ExecutionContext.backgroundMode) {
            throw com.bbs.ai.domain.missions.MissionPauseException(
                "Compartilhar precisa de você escolhendo o destino na tela. " +
                    "A missão pausou aqui; o conteúdo já preparado está salvo."
            )
        }
        return withContext(Dispatchers.Main) {
            val text = arguments.requireString("texto")
            try {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                val chooser = Intent.createChooser(intent, "Compartilhar texto")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)
                ToolResult.ok(
                    "Tela de compartilhamento aberta com o texto. " +
                        "O Bruno escolhe o aplicativo e confirma o envio."
                )
            } catch (e: Exception) {
                ToolResult.error("Não consegui abrir o compartilhamento: ${e.message}")
            }
        }
    }
}

class DialTool(private val context: Context) : AiTool {
    override val name = "abrir_discador"
    override val description =
        "Abre o discador do celular com um número já preenchido. Não faz a ligação: " +
            "o Bruno confere e toca em ligar se quiser."
    override val parametersSchema = """
        {"type":"object","properties":{
          "numero":{"type":"string","description":"Número de telefone com DDD."}
        },"required":["numero"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Abrir o discador com o número ${arguments.optString("numero")}"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.Main) {
            val number = arguments.requireString("numero").trim()
            val digits = number.filter { it.isDigit() || it == '+' }
            if (digits.count { it.isDigit() } < 8) {
                return@withContext ToolResult.error("Número de telefone inválido: $number")
            }
            try {
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                ToolResult.ok("Discador aberto com o número $number (ligação não realizada).")
            } catch (e: Exception) {
                ToolResult.error("Não consegui abrir o discador: ${e.message}")
            }
        }
}

data class InstalledApp(val label: String, val packageName: String)

/** Aplicativos com tela inicial (visíveis graças ao <queries> do manifest). */
fun launchableApps(context: Context): List<InstalledApp> {
    val pm: PackageManager = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = try {
        pm.queryIntentActivities(intent, 0)
    } catch (e: Exception) {
        emptyList()
    }
    return resolved
        .map { info ->
            InstalledApp(
                label = info.loadLabel(pm).toString(),
                packageName = info.activityInfo.packageName
            )
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}
