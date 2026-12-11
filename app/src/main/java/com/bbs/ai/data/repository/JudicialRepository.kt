package com.bbs.ai.data.repository

import com.bbs.ai.data.db.AppDatabase
import com.bbs.ai.data.db.MonitoredProcessEntity
import com.bbs.ai.data.judicial.DataJudClient
import com.bbs.ai.domain.judicial.CnjNumber
import com.bbs.ai.domain.judicial.ProcessoResumo
import com.bbs.ai.domain.judicial.queryPorNumero
import com.bbs.ai.domain.judicial.relatorioProcesso
import com.bbs.ai.domain.judicial.tribunalDoNumero
import com.bbs.ai.domain.model.MonitoredProcess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Resultado de uma verificação de monitoramento. */
data class ProcessCheckResult(
    val process: MonitoredProcess,
    val hasNewMovement: Boolean,
    val summary: String
)

/**
 * Processos judiciais públicos monitorados: salva no Room, verifica
 * periodicamente na API pública DataJud e detecta movimentação nova
 * comparando a assinatura da última movimentação conhecida.
 */
class JudicialRepository(
    private val db: AppDatabase,
    private val client: DataJudClient = DataJudClient()
) {
    fun observeProcesses(): Flow<List<MonitoredProcess>> =
        db.monitoredProcessDao().observeAll()
            .map { list -> list.map { it.toDomain() } }

    /**
     * Começa a monitorar um processo pelo número CNJ. Consulta a fonte
     * oficial já na entrada para guardar a situação atual.
     */
    suspend fun startMonitoring(
        numeroRaw: String,
        apelido: String,
        datajudApiKey: String
    ): MonitoredProcess {
        val cnj = CnjNumber.parse(numeroRaw)
            ?: throw IllegalArgumentException(
                "Número de processo inválido: o padrão CNJ tem 20 dígitos " +
                    "(NNNNNNN-DD.AAAA.J.TR.OOOO). Confira o número."
            )
        val tribunal = tribunalDoNumero(cnj)
            ?: throw IllegalArgumentException(
                "Não identifiquei um índice público do CNJ para o segmento " +
                    "${cnj.segmento}/tribunal ${cnj.tribunal} deste número. " +
                    "Use a consulta oficial do tribunal no navegador."
            )
        val found = client.search(tribunal.alias, queryPorNumero(cnj.digitos), datajudApiKey)
        val now = System.currentTimeMillis()
        val existing = db.monitoredProcessDao().byNumero(cnj.digitos)
        val resumo = found.firstOrNull()
        val entity = MonitoredProcessEntity(
            id = existing?.id ?: 0,
            numero = cnj.digitos,
            tribunalAlias = tribunal.alias,
            tribunalNome = tribunal.nome,
            apelido = apelido.ifBlank { "Processo ${cnj.formatado}" },
            ultimaMovimentacao = resumo?.assinaturaUltimaMovimentacao ?: "",
            ultimoResumo = resumo?.let { relatorioProcesso(it, tribunal.nome) }
                ?: "Processo ainda não encontrado na base pública do CNJ. " +
                "O monitoramento continua: aviso quando aparecer/movimentar.",
            ativo = true,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            lastCheckedAt = now
        )
        val id = db.monitoredProcessDao().upsert(entity)
        return entity.copy(id = if (entity.id != 0L) entity.id else id).toDomain()
    }

    /** Verifica todos os processos ativos; devolve só os com novidade. */
    suspend fun checkAll(datajudApiKey: String): List<ProcessCheckResult> {
        val results = mutableListOf<ProcessCheckResult>()
        for (entity in db.monitoredProcessDao().active()) {
            try {
                val found = client.search(
                    entity.tribunalAlias, queryPorNumero(entity.numero), datajudApiKey
                )
                val resumo: ProcessoResumo? = found.firstOrNull()
                val now = System.currentTimeMillis()
                val newSignature = resumo?.assinaturaUltimaMovimentacao ?: ""
                val hasNew = newSignature.isNotBlank() &&
                    newSignature != entity.ultimaMovimentacao
                val summary = resumo?.let { relatorioProcesso(it, entity.tribunalNome) }
                    ?: entity.ultimoResumo
                db.monitoredProcessDao().updateCheck(
                    id = entity.id,
                    assinatura = newSignature.ifBlank { entity.ultimaMovimentacao },
                    resumo = summary,
                    updatedAt = now,
                    checkedAt = now
                )
                if (hasNew) {
                    results.add(
                        ProcessCheckResult(entity.toDomain(), true, summary)
                    )
                }
            } catch (e: Exception) {
                // Uma falha de rede num processo não derruba os demais;
                // a próxima verificação periódica tenta de novo.
            }
        }
        return results
    }

    suspend fun setAtivo(id: Long, ativo: Boolean) {
        db.monitoredProcessDao().setAtivo(id, ativo, System.currentTimeMillis())
    }

    suspend fun delete(id: Long) {
        db.monitoredProcessDao().deleteById(id)
    }

    private fun MonitoredProcessEntity.toDomain() = MonitoredProcess(
        id = id,
        numero = numero,
        tribunalAlias = tribunalAlias,
        tribunalNome = tribunalNome,
        apelido = apelido,
        ultimaMovimentacao = ultimaMovimentacao,
        ultimoResumo = ultimoResumo,
        ativo = ativo,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastCheckedAt = lastCheckedAt
    )
}
