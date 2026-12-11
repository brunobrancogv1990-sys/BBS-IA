package com.bbs.ai.data.api

/** Uma mensagem no formato do padrão OpenAI Chat Completions. */
data class ApiMessage(val role: String, val content: String)

/** Erro já traduzido para o usuário (pt-BR). */
class ApiException(message: String) : Exception(message)
