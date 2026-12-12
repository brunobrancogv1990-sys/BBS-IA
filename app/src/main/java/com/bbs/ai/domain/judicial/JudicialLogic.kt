package com.bbs.ai.domain.judicial

import org.json.JSONArray
import org.json.JSONObject

/**
 * BBS Judicial Intelligence — lógica pura (sem Android).
 *
 * Fonte primária: API pública DataJud do Conselho Nacional de Justiça
 * (https://api-publica.datajud.cnj.jus.br), que publica metadados e
 * movimentações de processos públicos. A autenticação usa uma CHAVE
 * PÚBLICA oficial, publicada pelo próprio CNJ na wiki do DataJud
 * (https://datajud-wiki.cnj.jus.br/api-publica/acesso) e reproduzida
 * nos portais dos tribunais — ela é pública por design, igual para
 * todos, e pode ser trocada pelo CNJ a qualquer momento (por isso há
 * campo configurável nas Configurações). Não é credencial do Bruno.
 *
 * Limites honestos:
 * - Só processos PÚBLICOS; nada de sigiloso, nada de contornar login.
 * - A base pública nem sempre traz nomes das partes: busca por nome
 *   pode voltar vazia mesmo existindo processo.
 * - Resultado NÃO é certidão oficial e pode estar desatualizado
 *   (a própria API é beta, sem garantia de atualidade).
 * - Homônimos existem: nome igual não prova que é a mesma pessoa.
 */
object DataJud {
    const val BASE_URL = "https://api-publica.datajud.cnj.jus.br"

    /**
     * Chave pública oficial do DataJud (publicada pelo CNJ/tribunais).
     * Pública por design — não é segredo nem credencial pessoal.
     * Se o CNJ trocar, o Bruno cola a nova em Configurações.
     */
    const val PUBLIC_API_KEY = "TXpyMllLSUJIOW84aDU4bldtY2M6ZnQxaTN0WkxRcENaanQzWU9aRGw2dw=="

    const val WIKI_ACESSO = "https://datajud-wiki.cnj.jus.br/api-publica/acesso"
}

/** Número único CNJ decomposto: NNNNNNN-DD.AAAA.J.TR.OOOO. */
data class CnjNumber(
    val sequencial: String,
    val digitoVerificador: String,
    val ano: String,
    /** Segmento do Judiciário (1 STF, 3 STJ, 4 Federal, 5 Trabalho, 6 Eleitoral, 8 Estadual...). */
    val segmento: String,
    /** Tribunal dentro do segmento. */
    val tribunal: String,
    val origem: String
) {
    val digitos: String
        get() = sequencial + digitoVerificador + ano + segmento + tribunal + origem

    val formatado: String
        get() = "$sequencial-$digitoVerificador.$ano.$segmento.$tribunal.$origem"

    /** Confere o dígito verificador (módulo 97, padrão CNJ). */
    fun digitoConfere(): Boolean =
        digitoVerificador == computeCheckDigit(sequencial, ano, segmento, tribunal, origem)

    companion object {
        /** Aceita com ou sem pontuação; devolve null se não tiver 20 dígitos. */
        fun parse(raw: String): CnjNumber? {
            val digits = raw.filter { it.isDigit() }
            if (digits.length != 20) return null
            return CnjNumber(
                sequencial = digits.substring(0, 7),
                digitoVerificador = digits.substring(7, 9),
                ano = digits.substring(9, 13),
                segmento = digits.substring(13, 14),
                tribunal = digits.substring(14, 16),
                origem = digits.substring(16, 20)
            )
        }

        /** DD = 98 - ((NNNNNNN AAAA J TR OOOO + "00") mod 97). */
        fun computeCheckDigit(
            sequencial: String, ano: String, segmento: String,
            tribunal: String, origem: String
        ): String {
            val base = sequencial + ano + segmento + tribunal + origem + "00"
            var resto = 0
            for (c in base) resto = (resto * 10 + (c - '0')) % 97
            return (98 - resto).toString().padStart(2, '0')
        }
    }
}

/** Tribunal identificado a partir do número CNJ. */
data class TribunalInfo(val alias: String, val nome: String)

/** Códigos de tribunal estadual (J=8) por UF, padrão CNJ. */
private val TJ_POR_CODIGO = mapOf(
    "01" to "ac", "02" to "al", "03" to "ap", "04" to "am", "05" to "ba",
    "06" to "ce", "07" to "dft", "08" to "es", "09" to "go", "10" to "ma",
    "11" to "mt", "12" to "ms", "13" to "mg", "14" to "pa", "15" to "pb",
    "16" to "pr", "17" to "pe", "18" to "pi", "19" to "rj", "20" to "rn",
    "21" to "rs", "22" to "ro", "23" to "rr", "24" to "sc", "25" to "sp",
    "26" to "se", "27" to "to"
)

/**
 * Descobre o endpoint (alias) do DataJud pelo segmento/tribunal do
 * número CNJ. Devolve null para segmentos sem índice público conhecido
 * (ex.: STF/CNJ) — nesse caso a ferramenta usa o fallback honesto.
 */
fun tribunalDoNumero(cnj: CnjNumber): TribunalInfo? {
    val tr = cnj.tribunal
    val trInt = tr.toIntOrNull() ?: return null
    return when (cnj.segmento) {
        "3" -> TribunalInfo("api_publica_stj", "Superior Tribunal de Justiça (STJ)")
        "4" -> if (trInt in 1..6) {
            TribunalInfo("api_publica_trf$trInt", "Tribunal Regional Federal da ${trInt}ª Região (TRF$trInt)")
        } else null
        "5" -> when {
            trInt == 0 -> TribunalInfo("api_publica_tst", "Tribunal Superior do Trabalho (TST)")
            trInt in 1..24 -> TribunalInfo(
                "api_publica_trt$trInt",
                "Tribunal Regional do Trabalho da ${trInt}ª Região (TRT$trInt)"
            )
            else -> null
        }
        "6" -> when {
            trInt == 0 -> TribunalInfo("api_publica_tse", "Tribunal Superior Eleitoral (TSE)")
            TJ_POR_CODIGO.containsKey(tr) -> {
                val uf = TJ_POR_CODIGO.getValue(tr).removeSuffix("t").uppercase()
                TribunalInfo("api_publica_tre-${uf.lowercase()}", "Tribunal Regional Eleitoral ($uf)")
            }
            else -> null
        }
        "7" -> TribunalInfo("api_publica_stm", "Superior Tribunal Militar (STM)")
        "8" -> TJ_POR_CODIGO[tr]?.let { uf ->
            TribunalInfo(
                "api_publica_tj$uf",
                if (uf == "dft") "Tribunal de Justiça do Distrito Federal e Territórios (TJDFT)"
                else "Tribunal de Justiça (${uf.uppercase()})"
            )
        }
        "9" -> when (tr) {
            "13" -> TribunalInfo("api_publica_tjmmg", "Tribunal de Justiça Militar de MG")
            "21" -> TribunalInfo("api_publica_tjmrs", "Tribunal de Justiça Militar do RS")
            "25" -> TribunalInfo("api_publica_tjmsp", "Tribunal de Justiça Militar de SP")
            else -> null
        }
        else -> null
    }
}

/** Consulta DataJud por número do processo (match exato nos dígitos). */
fun queryPorNumero(digitos: String): String = JSONObject()
    .put("query", JSONObject().put("match", JSONObject().put("numeroProcesso", digitos)))
    .put("size", 10)
    .toString()

/**
 * Consulta por nome de parte. A base pública nem sempre indexa partes;
 * se voltar vazia, NÃO prova que não existe processo.
 */
fun queryPorNome(nome: String): String = JSONObject()
    .put(
        "query", JSONObject().put(
            "bool", JSONObject().put(
                "should", JSONArray()
                    .put(JSONObject().put("match", JSONObject().put("partes.nome", nome)))
                    .put(JSONObject().put("match_phrase", JSONObject().put("partes.nome", nome)))
            ).put("minimum_should_match", 1)
        )
    )
    .put("size", 20)
    .toString()

/** Uma movimentação pública do processo. */
data class Movimentacao(val nome: String, val dataHora: String)

/** Resumo estruturado de um processo público (metadados DataJud). */
data class ProcessoResumo(
    val numero: String,
    val tribunal: String,
    val grau: String,
    val classe: String,
    val assuntos: List<String>,
    val orgaoJulgador: String,
    val dataAjuizamento: String,
    val ultimaAtualizacao: String,
    val nivelSigilo: Int,
    val movimentacoes: List<Movimentacao>
) {
    /** Assinatura da última movimentação (para detectar novidade). */
    val assinaturaUltimaMovimentacao: String
        get() = movimentacoes.maxByOrNull { it.dataHora }
            ?.let { "${it.dataHora}|${it.nome}" } ?: ""
}

/** Extrai os processos da resposta Elasticsearch do DataJud. */
fun parseDataJudResponse(json: String): List<ProcessoResumo> {
    val root = JSONObject(json)
    val hits = root.optJSONObject("hits")?.optJSONArray("hits") ?: return emptyList()
    val result = mutableListOf<ProcessoResumo>()
    for (i in 0 until hits.length()) {
        val source = hits.optJSONObject(i)?.optJSONObject("_source") ?: continue
        result.add(parseProcesso(source))
    }
    return result
}

private fun parseProcesso(source: JSONObject): ProcessoResumo {
    val assuntos = mutableListOf<String>()
    source.optJSONArray("assuntos")?.let { arr ->
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.optString("nome")?.takeIf { it.isNotBlank() }
                ?.let { assuntos.add(it) }
        }
    }
    val movimentacoes = mutableListOf<Movimentacao>()
    source.optJSONArray("movimentos")?.let { arr ->
        for (i in 0 until arr.length()) {
            val mov = arr.optJSONObject(i) ?: continue
            val nome = mov.optString("nome").ifBlank { "Movimentação" }
            movimentacoes.add(Movimentacao(nome, mov.optString("dataHora")))
        }
    }
    return ProcessoResumo(
        numero = source.optString("numeroProcesso"),
        tribunal = source.optString("tribunal"),
        grau = source.optString("grau"),
        classe = source.optJSONObject("classe")?.optString("nome").orEmpty(),
        assuntos = assuntos,
        orgaoJulgador = source.optJSONObject("orgaoJulgador")?.optString("nome").orEmpty(),
        dataAjuizamento = source.optString("dataAjuizamento"),
        ultimaAtualizacao = source.optString("dataHoraUltimaAtualizacao"),
        nivelSigilo = source.optInt("nivelSigilo", 0),
        movimentacoes = movimentacoes.sortedByDescending { it.dataHora }
    )
}

/** Formata data ISO do DataJud para dd/MM/aaaa (ou devolve o original). */
fun formatarDataJud(iso: String): String {
    if (iso.length < 10) return iso
    val date = iso.take(10).split("-")
    if (date.size != 3) return iso
    val hora = if (iso.length >= 16) " às " + iso.substring(11, 16) else ""
    return "${date[2]}/${date[1]}/${date[0]}$hora"
}

/**
 * Relatório judicial estruturado em linguagem simples, separando fato
 * confirmado (o que a fonte oficial devolveu) de interpretação.
 */
fun relatorioProcesso(processo: ProcessoResumo, tribunalNome: String): String {
    val numero = CnjNumber.parse(processo.numero)?.formatado ?: processo.numero
    val builder = StringBuilder()
    builder.append("PROCESSO $numero\n")
    builder.append("Fonte: API pública DataJud (CNJ) — metadados públicos.\n\n")
    builder.append("FATOS CONFIRMADOS NA FONTE OFICIAL:\n")
    builder.append("- Tribunal: ${tribunalNome.ifBlank { processo.tribunal }}\n")
    if (processo.orgaoJulgador.isNotBlank()) {
        builder.append("- Vara/órgão julgador: ${processo.orgaoJulgador}\n")
    }
    if (processo.classe.isNotBlank()) builder.append("- Classe: ${processo.classe}\n")
    if (processo.assuntos.isNotEmpty()) {
        builder.append("- Assunto(s): ${processo.assuntos.joinToString("; ")}\n")
    }
    if (processo.grau.isNotBlank()) builder.append("- Grau: ${processo.grau}\n")
    if (processo.dataAjuizamento.isNotBlank()) {
        builder.append("- Distribuição/ajuizamento: ${formatarDataJud(processo.dataAjuizamento)}\n")
    }
    if (processo.ultimaAtualizacao.isNotBlank()) {
        builder.append("- Última atualização na base: ${formatarDataJud(processo.ultimaAtualizacao)}\n")
    }
    builder.append("\nÚLTIMAS MOVIMENTAÇÕES PÚBLICAS (${processo.movimentacoes.size} no total):\n")
    if (processo.movimentacoes.isEmpty()) {
        builder.append("- Nenhuma movimentação pública na base.\n")
    } else {
        processo.movimentacoes.take(10).forEach { mov ->
            builder.append("- ${formatarDataJud(mov.dataHora)}: ${mov.nome}\n")
        }
    }
    builder.append(
        "\nINTERPRETAÇÃO (não é fato): a situação atual deve ser lida pela " +
            "movimentação mais recente acima. Sem ler as decisões no tribunal, " +
            "não dá para afirmar quem ganhou, valores ou prazos.\n"
    )
    builder.append(
        "\nAVISOS: isto NÃO é certidão oficial; a base pública pode estar " +
            "desatualizada e não mostra processos sigilosos nem, em geral, os " +
            "nomes das partes. Para valer juridicamente, confirme na consulta " +
            "oficial do tribunal."
    )
    return builder.toString()
}

const val AVISO_HOMONIMOS =
    "ATENÇÃO — HOMÔNIMOS: pessoas diferentes podem ter o mesmo nome. " +
        "Um processo encontrado pelo nome NÃO prova que é da pessoa procurada. " +
        "Confira número, tribunal, cidade e outros dados antes de concluir qualquer coisa."

const val AVISO_NAO_CERTIDAO =
    "Esta consulta usa a base pública do CNJ (DataJud) e NÃO é certidão oficial. " +
        "Ela não acessa processos sigilosos e pode estar desatualizada."
