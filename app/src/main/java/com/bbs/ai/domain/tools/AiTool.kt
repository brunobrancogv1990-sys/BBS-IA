package com.bbs.ai.domain.tools

import org.json.JSONObject

/**
 * Categoria de risco de uma ferramenta.
 *
 * - [LEITURA]: só consulta informações (web, arquivos, tela, memória).
 * - [ESCRITA]: cria ou altera dados do próprio aparelho (arquivos,
 *   tarefas, memória) ou abre aplicativos/links. Roda sem pedir
 *   confirmação, mas aparece no painel de execução.
 * - [SENSIVEL]: pode envolver pagamento, contratação, gasto, publicação,
 *   exclusão de dados importantes, compartilhamento de informações ou
 *   ação irreversível. Exige confirmação do Bruno antes de executar
 *   (regra de autonomia com controle do proprietário).
 */
enum class ToolCategory {
    LEITURA,
    ESCRITA,
    SENSIVEL
}

/** Resultado de uma ferramenta, devolvido ao modelo para ele verificar. */
data class ToolResult(
    val success: Boolean,
    val output: String
) {
    companion object {
        fun ok(output: String) = ToolResult(true, output)
        fun error(message: String) = ToolResult(false, message)
    }
}

/**
 * Contrato de uma ferramenta real que a BBS IA pode acionar pelo ciclo
 * de function calling. Nada de botão decorativo: cada ferramenta
 * implementa uma ação de verdade e devolve o resultado (ou o erro)
 * para o modelo verificar e, se precisar, tentar outra alternativa.
 */
interface AiTool {
    /** Nome técnico usado pelo modelo (sem espaços). */
    val name: String

    /** Descrição para o modelo decidir quando usar (em português). */
    val description: String

    /** JSON Schema dos parâmetros, em texto. */
    val parametersSchema: String

    val category: ToolCategory

    /**
     * Se esta chamada específica exige confirmação do Bruno.
     * Por padrão, ferramentas [ToolCategory.SENSIVEL] exigem; algumas
     * ferramentas decidem conforme os argumentos (ex.: sobrescrever
     * um arquivo que já existe).
     */
    fun requiresConfirmation(arguments: JSONObject): Boolean =
        category == ToolCategory.SENSIVEL

    /** Resumo em português do que vai acontecer (painel + confirmação). */
    fun describeAction(arguments: JSONObject): String

    /** Executa a ferramenta e devolve o resultado. */
    suspend fun execute(arguments: JSONObject): ToolResult
}

/** Atalhos para ler argumentos com segurança. */
fun JSONObject.optStringOrNull(key: String): String? =
    optString(key).takeIf { it.isNotBlank() && it != "null" }

fun JSONObject.requireString(key: String): String =
    optStringOrNull(key)
        ?: throw IllegalArgumentException("Faltou o parâmetro obrigatório \"$key\".")
