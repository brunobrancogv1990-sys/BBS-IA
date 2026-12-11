package com.bbs.ai.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Controle do aparelho da BBS IA (Etapa 3 da especificação).
 *
 * REGRAS DE SEGURANÇA — sem exceção:
 * - O serviço só existe se o Bruno ativar manualmente em
 *   Configurações > Acessibilidade > BBS IA. O aplicativo não consegue
 *   se autoativar nem contornar essa permissão do Android.
 * - Nada é feito escondido: cada ação é comandada pela BBS IA durante
 *   uma tarefa, aparece no painel de execução e fica registrada.
 * - Tocar e digitar pedem confirmação do Bruno antes (portão de
 *   autorização no ciclo do agente).
 * - O Bruno pode desligar a qualquer momento nas configurações do Android.
 */
object AccessibilityController {
    @Volatile
    var service: BbsAccessibilityService? = null
        internal set

    /** O serviço está rodando agora (ativado e conectado)? */
    fun isRunning(): Boolean = service != null

    /** O Bruno ativou o serviço nas configurações do Android? */
    fun isEnabledInSettings(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val component = ComponentName(context, BbsAccessibilityService::class.java)
        return enabled.split(':').any { entry ->
            entry.equals(component.flattenToString(), ignoreCase = true) ||
                entry.equals(component.flattenToShortString(), ignoreCase = true)
        }
    }
}

data class ScreenActionResult(val success: Boolean, val message: String)

class BbsAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityController.service = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Nenhuma ação automática: a BBS IA só age sob comando do Bruno,
        // durante uma tarefa, com registro no painel de execução.
    }

    override fun onInterrupt() {
        // Nada a interromper: não há feedback contínuo.
    }

    override fun onDestroy() {
        if (AccessibilityController.service === this) {
            AccessibilityController.service = null
        }
        super.onDestroy()
    }

    fun currentPackage(): String? = rootInActiveWindow?.packageName?.toString()

    /**
     * Lê a tela atual e devolve um resumo em texto: aplicativo aberto e
     * os elementos visíveis (texto, tipo, se é clicável/editável e a
     * posição central), para o agente decidir o próximo passo.
     */
    fun readScreen(maxElements: Int = 140): ScreenActionResult {
        val root = rootInActiveWindow
            ?: return ScreenActionResult(
                false,
                "Não consegui ler a tela agora (nenhuma janela ativa). " +
                    "Desbloqueie o celular e tente de novo."
            )
        val lines = mutableListOf<String>()
        lines.add("Aplicativo aberto: ${root.packageName ?: "desconhecido"}")
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && lines.size <= maxElements && visited < 600) {
            val node = queue.removeFirst()
            visited++
            describeNode(node)?.let { lines.add(it) }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        if (lines.size == 1) {
            lines.add("(Nenhum texto ou botão legível nesta tela.)")
        }
        val text = lines.joinToString("\n")
        return ScreenActionResult(
            true,
            if (text.length > 6000) text.take(6000) + "\n[Tela cortada no limite de leitura.]"
            else text
        )
    }

    private fun describeNode(node: AccessibilityNodeInfo): String? {
        val label = node.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
            ?: node.contentDescription?.toString()?.trim()?.takeIf { it.isNotBlank() }
        val interesting = label != null || node.isClickable || node.isEditable || node.isScrollable
        if (!interesting || !node.isVisibleToUser) return null
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() <= 0 || bounds.height() <= 0) return null
        val kinds = mutableListOf<String>()
        if (node.isEditable) kinds.add("campo de texto")
        if (node.isClickable) kinds.add("clicável")
        if (node.isScrollable) kinds.add("rolável")
        if (node.isCheckable) kinds.add(if (node.isChecked) "marcado" else "desmarcado")
        if (node.isFocused) kinds.add("em foco")
        val kindText = if (kinds.isEmpty()) "texto" else kinds.joinToString(", ")
        val shownLabel = label?.replace("\n", " ")?.take(90) ?: "(sem texto)"
        return "- [$kindText] \"$shownLabel\" (x=${bounds.centerX()}, y=${bounds.centerY()})"
    }

    /** Toca no primeiro elemento visível com o texto/descrição procurado. */
    suspend fun tapByText(text: String): ScreenActionResult {
        val root = rootInActiveWindow
            ?: return ScreenActionResult(false, "Nenhuma janela ativa para tocar.")
        val target = findNodeByText(root, text)
            ?: return ScreenActionResult(
                false,
                "Não encontrei \"$text\" na tela atual. Leia a tela com ler_tela para ver o que existe."
            )
        // Tenta o clique de acessibilidade no elemento ou num ancestral clicável.
        var node: AccessibilityNodeInfo? = target
        while (node != null) {
            if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return ScreenActionResult(true, "Toquei em \"$text\".")
            }
            node = node.parent
        }
        // Alternativa: toque por gesto no centro do elemento.
        val bounds = Rect()
        target.getBoundsInScreen(bounds)
        return if (tapAt(bounds.centerX(), bounds.centerY())) {
            ScreenActionResult(true, "Toquei em \"$text\" (gesto na posição do elemento).")
        } else {
            ScreenActionResult(false, "Encontrei \"$text\", mas o toque não foi aceito pelo aparelho.")
        }
    }

    private fun findNodeByText(
        root: AccessibilityNodeInfo,
        text: String
    ): AccessibilityNodeInfo? {
        // Busca oficial do Android primeiro.
        val official = try {
            root.findAccessibilityNodeInfosByText(text)
        } catch (e: Exception) {
            emptyList()
        }
        official.firstOrNull { it.isVisibleToUser }?.let { return it }
        // Busca manual por trecho (sem diferenciar maiúsculas).
        val needle = text.trim().lowercase()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 600) {
            val node = queue.removeFirst()
            visited++
            val label = node.text?.toString() ?: node.contentDescription?.toString()
            if (node.isVisibleToUser && label != null &&
                label.lowercase().contains(needle)
            ) {
                return node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    /** Toque por gesto numa posição da tela. */
    suspend fun tapAt(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return dispatchGestureSuspend(gesture)
    }

    /** Digita texto no campo em foco (ou no primeiro campo editável). */
    fun typeText(text: String): ScreenActionResult {
        val root = rootInActiveWindow
            ?: return ScreenActionResult(false, "Nenhuma janela ativa para digitar.")
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?.takeIf { it.isEditable }
            ?: findFirstEditable(root)
            ?: return ScreenActionResult(
                false,
                "Não encontrei um campo de texto nesta tela. Toque no campo primeiro."
            )
        if (!field.isFocused) {
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (field.isClickable) {
                field.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
        }
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text
            )
        }
        val ok = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (ok) {
            ScreenActionResult(true, "Texto digitado no campo: \"${text.take(80)}\"")
        } else {
            ScreenActionResult(
                false,
                "O aplicativo não aceitou a digitação automática neste campo."
            )
        }
    }

    private fun findFirstEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 600) {
            val node = queue.removeFirst()
            visited++
            if (node.isEditable && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    /** Rola a tela para baixo (forward=true) ou para cima. */
    suspend fun scroll(forward: Boolean): ScreenActionResult {
        val root = rootInActiveWindow
            ?: return ScreenActionResult(false, "Nenhuma janela ativa para rolar.")
        val scrollable = findScrollable(root)
        if (scrollable != null) {
            val action = if (forward) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            if (scrollable.performAction(action)) {
                return ScreenActionResult(
                    true,
                    if (forward) "Rolei a tela para baixo." else "Rolei a tela para cima."
                )
            }
        }
        // Alternativa: gesto de arrastar no centro da tela.
        val bounds = Rect()
        root.getBoundsInScreen(bounds)
        val cx = bounds.centerX().toFloat()
        val startY = if (forward) bounds.height() * 0.75f else bounds.height() * 0.25f
        val endY = if (forward) bounds.height() * 0.25f else bounds.height() * 0.75f
        val path = Path().apply {
            moveTo(cx, startY)
            lineTo(cx, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 350))
            .build()
        return if (dispatchGestureSuspend(gesture)) {
            ScreenActionResult(
                true,
                if (forward) "Rolei a tela para baixo (gesto)." else "Rolei a tela para cima (gesto)."
            )
        } else {
            ScreenActionResult(false, "Não consegui rolar esta tela.")
        }
    }

    private fun findScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 600) {
            val node = queue.removeFirst()
            visited++
            if (node.isScrollable && node.isVisibleToUser) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                val area = bounds.width() * bounds.height()
                if (area > bestArea) {
                    bestArea = area
                    best = node
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return best
    }

    /** Ações globais: voltar, início, aplicativos recentes. */
    fun globalAction(action: Int): ScreenActionResult {
        val ok = performGlobalAction(action)
        val name = when (action) {
            GLOBAL_ACTION_BACK -> "voltar"
            GLOBAL_ACTION_HOME -> "início"
            GLOBAL_ACTION_RECENTS -> "aplicativos recentes"
            else -> "ação do sistema"
        }
        return if (ok) {
            ScreenActionResult(true, "Ação executada: $name.")
        } else {
            ScreenActionResult(false, "O aparelho não executou a ação: $name.")
        }
    }

    private suspend fun dispatchGestureSuspend(gesture: GestureDescription): Boolean =
        suspendCancellableCoroutine { continuation ->
            val callback = object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    if (continuation.isActive) continuation.resume(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    if (continuation.isActive) continuation.resume(false)
                }
            }
            val dispatched = dispatchGesture(
                gesture,
                callback,
                Handler(Looper.getMainLooper())
            )
            if (!dispatched && continuation.isActive) {
                continuation.resume(false)
            }
        }
}
