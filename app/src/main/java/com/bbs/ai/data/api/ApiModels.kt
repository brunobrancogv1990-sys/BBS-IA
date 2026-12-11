package com.bbs.ai.data.api

/**
 * Uma mensagem no formato do padrão OpenAI Chat Completions.
 *
 * Além de texto simples, suporta o ciclo de ferramentas (function calling):
 * - mensagem do assistente com [toolCalls] (ele pede para executar ferramentas);
 * - mensagem com role "tool" e [toolCallId] (resultado de uma ferramenta).
 */
data class ApiMessage(
    val role: String,
    val content: String,
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
    /** Imagem JPEG em base64 (visão), enviada como image_url data URI. */
    val imageBase64: String? = null
)

/** Um pedido do modelo para executar uma ferramenta. */
data class ToolCall(
    val id: String,
    val name: String,
    /** Argumentos em JSON (texto), como o provedor devolve. */
    val argumentsJson: String,
    /**
     * Conteúdo extra do provedor (ex.: thought_signature do Gemini),
     * guardado e devolvido intacto na rodada seguinte — sem ele o
     * Gemini recusa a continuação do ciclo de ferramentas.
     */
    val extraContentJson: String? = null
)

/** Definição de uma ferramenta oferecida ao modelo. */
data class ToolDefinition(
    val name: String,
    val description: String,
    /** JSON Schema dos parâmetros, em texto. */
    val parametersSchemaJson: String
)

/** Resposta completa do provedor: texto e/ou pedidos de ferramenta. */
data class ChatResult(
    val content: String?,
    val toolCalls: List<ToolCall>,
    val finishReason: String?
)

/**
 * Erro já traduzido para o usuário (pt-BR).
 * [httpCode] e [providerMessage] guardam o detalhe técnico para o agente
 * decidir alternativas (ex.: modelo sem suporte a ferramentas).
 */
class ApiException(
    message: String,
    val httpCode: Int? = null,
    val providerMessage: String? = null
) : Exception(message)
