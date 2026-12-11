package com.bbs.ai.domain.tools

import android.content.Context
import com.bbs.ai.data.judicial.DataJudClient
import com.bbs.ai.data.judicial.JudicialException
import com.bbs.ai.data.prefs.AiSettings
import com.bbs.ai.data.repository.JudicialRepository
import com.bbs.ai.domain.judicial.AVISO_HOMONIMOS
import com.bbs.ai.domain.judicial.AVISO_NAO_CERTIDAO
import com.bbs.ai.domain.judicial.CnjNumber
import com.bbs.ai.domain.judicial.queryPorNome
import com.bbs.ai.domain.judicial.queryPorNumero
import com.bbs.ai.domain.judicial.relatorioProcesso
import com.bbs.ai.domain.judicial.tribunalDoNumero
import com.bbs.ai.missions.JudicialMonitorScheduler
import org.json.JSONObject

/**
 * Ferramentas do módulo BBS Judicial Intelligence.
 *
 * Fonte: API pública DataJud (CNJ) — metadados e movimentações de
 * processos PÚBLICOS. Nada de processo sigiloso, nada de contornar
 * autenticação de tribunal. Resultado nunca é apresentado como
 * certidão oficial; busca por nome carrega aviso de homônimos.
 */
class SearchProcessTool(
    private val client: DataJudClient,
    private val settingsProvider: suspend () -> AiSettings
) : AiTool {
    override val name = "pesquisar_processo"
    override val description =
        "Pesquisa processo judicial PÚBLICO na API oficial DataJud do CNJ. " +
            "Informe o número CNJ completo (melhor) OU nome da parte + tribunal " +
            "(alias, ex.: api_publica_tjes para TJ-ES). Devolve tribunal, vara, " +
            "classe, assunto, distribuição e últimas movimentações. Não é " +
            "certidão oficial; nome pode ter homônimos."
    override val parametersSchema = """
        {"type":"object","properties":{
          "numero":{"type":"string","description":"Número CNJ completo do processo (com ou sem pontuação)."},
          "nome":{"type":"string","description":"Nome completo da parte (busca pode voltar vazia: a base pública nem sempre traz partes)."},
          "tribunal_alias":{"type":"string","description":"Índice do tribunal para busca por nome, ex.: api_publica_tjes, api_publica_trt17, api_publica_stj."}
        }}
    """.trimIndent()
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String {
        val numero = arguments.optStringOrNull("numero")
        val nome = arguments.optStringOrNull("nome")
        return when {
            numero != null -> "Pesquisar processo $numero no DataJud (CNJ)"
            nome != null -> "Pesquisar processos pelo nome \"$nome\" no DataJud (CNJ)"
            else -> "Pesquisar processo no DataJud (CNJ)"
        }
    }

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val settings = settingsProvider()
        val numeroRaw = arguments.optStringOrNull("numero")
        val nome = arguments.optStringOrNull("nome")
        return try {
            when {
                numeroRaw != null -> searchByNumber(numeroRaw, settings)
                nome != null -> searchByName(
                    nome,
                    arguments.optStringOrNull("tribunal_alias"),
                    settings
                )
                else -> ToolResult.error(
                    "Informe o número CNJ do processo ou o nome da parte " +
                        "(com o tribunal). Sem isso não há o que pesquisar."
                )
            }
        } catch (e: JudicialException) {
            ToolResult.error(e.message ?: "Falha na consulta judicial.")
        }
    }

    private suspend fun searchByNumber(numeroRaw: String, settings: AiSettings): ToolResult {
        val cnj = CnjNumber.parse(numeroRaw)
            ?: return ToolResult.error(
                "Número inválido: o padrão CNJ tem 20 dígitos " +
                    "(NNNNNNN-DD.AAAA.J.TR.OOOO). Confira o número com o Bruno."
            )
        val tribunal = tribunalDoNumero(cnj)
            ?: return ToolResult.error(
                "Não identifiquei índice público do CNJ para o segmento " +
                    "${cnj.segmento}/tribunal ${cnj.tribunal}. Abra a consulta " +
                    "oficial do tribunal no navegador (navegador_abrir) ou pesquise " +
                    "na web pelo número ${cnj.formatado}."
            )
        val digitWarning = if (!cnj.digitoConfere()) {
            "\n\nATENÇÃO: o dígito verificador deste número não confere " +
                "(pode haver erro de digitação). Confira o número."
        } else {
            ""
        }
        val found = client.search(
            tribunal.alias, queryPorNumero(cnj.digitos), settings.datajudApiKey
        )
        if (found.isEmpty()) {
            return ToolResult.ok(
                "O processo ${cnj.formatado} NÃO foi encontrado na base pública " +
                    "do CNJ (${tribunal.nome}). Isso pode significar: número errado, " +
                    "processo sigiloso, processo muito recente ou tribunal que ainda " +
                    "não enviou os dados. Não prova que o processo não existe. " +
                    "Confirme na consulta oficial do tribunal.$digitWarning\n\n" +
                    AVISO_NAO_CERTIDAO
            )
        }
        val reports = found.joinToString("\n\n---\n\n") {
            relatorioProcesso(it, tribunal.nome)
        }
        return ToolResult.ok(reports + digitWarning)
    }

    private suspend fun searchByName(
        nome: String,
        alias: String?,
        settings: AiSettings
    ): ToolResult {
        if (alias.isNullOrBlank()) {
            return ToolResult.error(
                "Para buscar por nome preciso saber o tribunal (ex.: Espírito " +
                    "Santo = api_publica_tjes; TRT 17ª Região = api_publica_trt17; " +
                    "STJ = api_publica_stj). Pergunte ao Bruno em qual tribunal/estado " +
                    "o processo tramita, ou peça o número CNJ."
            )
        }
        val found = client.search(alias, queryPorNome(nome), settings.datajudApiKey)
        if (found.isEmpty()) {
            return ToolResult.ok(
                "Nenhum processo público encontrado para \"$nome\" no índice $alias. " +
                    "A base pública do CNJ nem sempre traz os nomes das partes, " +
                    "então isso NÃO prova que não existe processo. Tente pelo " +
                    "número CNJ ou na consulta oficial do tribunal.\n\n" +
                    AVISO_HOMONIMOS + "\n\n" + AVISO_NAO_CERTIDAO
            )
        }
        val reports = found.take(10).joinToString("\n\n---\n\n") {
            relatorioProcesso(it, alias)
        }
        return ToolResult.ok(
            "Encontrados ${found.size} processo(s) público(s) para \"$nome\" " +
                "em $alias (mostrando até 10):\n\n$reports\n\n" +
                AVISO_HOMONIMOS + "\n\n" + AVISO_NAO_CERTIDAO
        )
    }
}

/** Começa a monitorar um processo e agenda a verificação periódica. */
class MonitorProcessTool(
    private val context: Context,
    private val judicial: JudicialRepository,
    private val settingsProvider: suspend () -> AiSettings
) : AiTool {
    override val name = "monitorar_processo"
    override val description =
        "Monitora um processo judicial público pelo número CNJ: salva no " +
            "aplicativo, verifica periodicamente na base do CNJ e notifica o " +
            "Bruno quando houver movimentação nova."
    override val parametersSchema = """
        {"type":"object","properties":{
          "numero":{"type":"string","description":"Número CNJ completo do processo."},
          "apelido":{"type":"string","description":"Apelido para reconhecer o processo (opcional)."}
        },"required":["numero"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Monitorar o processo ${arguments.optString("numero")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val settings = settingsProvider()
        return try {
            val process = judicial.startMonitoring(
                numeroRaw = arguments.requireString("numero"),
                apelido = arguments.optStringOrNull("apelido") ?: "",
                datajudApiKey = settings.datajudApiKey
            )
            JudicialMonitorScheduler.schedule(context)
            ToolResult.ok(
                "Monitoramento ativo: \"${process.apelido}\" (${process.tribunalNome}). " +
                    "Verifico periodicamente na base pública do CNJ e notifico " +
                    "quando houver movimentação nova. Situação atual:\n\n" +
                    process.ultimoResumo + "\n\n" + AVISO_NAO_CERTIDAO
            )
        } catch (e: IllegalArgumentException) {
            ToolResult.error(e.message ?: "Número inválido.")
        } catch (e: JudicialException) {
            ToolResult.error(e.message ?: "Falha ao consultar o CNJ.")
        }
    }
}
