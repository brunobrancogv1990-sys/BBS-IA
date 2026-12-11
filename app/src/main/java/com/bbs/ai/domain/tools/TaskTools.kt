package com.bbs.ai.domain.tools

import com.bbs.ai.data.repository.TaskRepository
import org.json.JSONObject

/** Ferramentas de gerenciamento de tarefas (trabalhos com andamento salvo). */

class CreateTaskTool(
    private val tasks: TaskRepository,
    private val conversationIdProvider: () -> Long?
) : AiTool {
    override val name = "criar_tarefa"
    override val description =
        "Cria uma tarefa para acompanhar um trabalho com várias etapas (ex.: criar uma loja, " +
            "montar um documento, pesquisar e configurar algo). O andamento fica salvo e " +
            "pode ser retomado depois. Devolve o número (id) da tarefa."
    override val parametersSchema = """
        {"type":"object","properties":{
          "titulo":{"type":"string","description":"Título curto do trabalho."},
          "descricao":{"type":"string","description":"O objetivo completo e o resultado esperado."}
        },"required":["titulo","descricao"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Criar tarefa: ${arguments.optString("titulo")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val title = arguments.requireString("titulo")
        val description = arguments.requireString("descricao")
        val id = tasks.createTask(title, description, conversationIdProvider())
        return ToolResult.ok("Tarefa criada com id $id: $title (status: em andamento).")
    }
}

class UpdateTaskTool(private val tasks: TaskRepository) : AiTool {
    override val name = "atualizar_tarefa"
    override val description =
        "Atualiza o andamento de uma tarefa: status (pendente, em_andamento, concluida, " +
            "bloqueada, cancelada) e uma nota do que já foi feito e do que falta. " +
            "Use a cada etapa importante e ao concluir ou travar."
    override val parametersSchema = """
        {"type":"object","properties":{
          "id":{"type":"integer","description":"Número (id) da tarefa."},
          "status":{"type":"string",
            "enum":["pendente","em_andamento","concluida","bloqueada","cancelada"],
            "description":"Novo status da tarefa."},
          "andamento":{"type":"string",
            "description":"O que já foi feito e o que falta (nota de progresso)."}
        },"required":["id","status","andamento"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Atualizar tarefa ${arguments.optLong("id")} para ${arguments.optString("status")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val id = arguments.optLong("id", -1)
        if (id <= 0) return ToolResult.error("Informe o id numérico da tarefa.")
        val status = arguments.requireString("status")
        val progress = arguments.requireString("andamento")
        val updated = tasks.updateTask(id, status, progress)
        return if (updated) {
            ToolResult.ok("Tarefa $id atualizada: status=$status, andamento registrado.")
        } else {
            ToolResult.error("Tarefa $id não encontrada. Use listar_tarefas para ver os ids.")
        }
    }
}

class ListTasksTool(private val tasks: TaskRepository) : AiTool {
    override val name = "listar_tarefas"
    override val description =
        "Lista as tarefas em andamento, pendentes e bloqueadas, com o andamento de cada uma. " +
            "Use para retomar trabalhos e responder o que está em curso."
    override val parametersSchema = """
        {"type":"object","properties":{}}
    """.trimIndent()
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String = "Listar tarefas em andamento"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val active = tasks.activeTasks(limit = 20)
        if (active.isEmpty()) {
            return ToolResult.ok("Nenhuma tarefa em andamento no momento.")
        }
        val text = active.joinToString("\n") { task ->
            "- #${task.id} [${task.statusLabel}] ${task.title}\n" +
                "  Objetivo: ${task.description.take(160)}\n" +
                "  Andamento: ${task.progress.take(200)}"
        }
        return ToolResult.ok("Tarefas ativas:\n$text")
    }
}
