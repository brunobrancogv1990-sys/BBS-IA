package com.bbs.ai.data.offline

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

/**
 * Modo offline/online (v4).
 *
 * - [isOnline]: há internet utilizável agora?
 * - [registerReconnectCallback]: avisa quando a internet volta, para
 *   retomar missões que estavam aguardando conexão.
 *
 * O que funciona SEM internet: abrir o app, histórico, memória,
 * tarefas, missões salvas, arquivos, analisador 99, planilhas e
 * documentos locais. O que depende de internet: falar com o modelo de
 * IA, pesquisar na web, DataJud, mercado e gerar imagem. Modelo de IA
 * local (offline) NÃO está implementado — classificado no relatório.
 */
object ConnectivityMonitor {

    fun isOnline(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Registra um retorno chamado quando uma rede com internet fica
     * disponível. Devolve o callback para poder desregistrar.
     */
    fun registerReconnectCallback(
        context: Context,
        onReconnect: () -> Unit
    ): ConnectivityManager.NetworkCallback? {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return null
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onReconnect()
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        return try {
            manager.registerNetworkCallback(request, callback)
            callback
        } catch (e: Exception) {
            null
        }
    }

    fun unregister(context: Context, callback: ConnectivityManager.NetworkCallback?) {
        if (callback == null) return
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return
        try {
            manager.unregisterNetworkCallback(callback)
        } catch (e: Exception) {
            // Já desregistrado; nada a fazer.
        }
    }

    /** Aviso claro, em português, de que a tarefa depende de internet. */
    const val OFFLINE_NOTICE =
        "Sem internet agora. O que é local continua funcionando (histórico, " +
            "memória, tarefas, arquivos e cálculos). Falar com a IA, pesquisar " +
            "na web, consultar processo/mercado e gerar imagem dependem de " +
            "internet: missões ficam aguardando e retomam sozinhas quando a " +
            "conexão voltar."
}
