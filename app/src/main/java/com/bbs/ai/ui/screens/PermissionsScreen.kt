package com.bbs.ai.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.bbs.ai.accessibility.AccessibilityController

/**
 * Tela de permissões da BBS IA.
 *
 * Explica em português simples o que cada permissão faz, mostra o estado
 * atual e leva o Bruno ao lugar certo das configurações do Android.
 * Nada é ativado escondido: o controle do aparelho só existe se ele
 * ligar manualmente em Configurações > Acessibilidade.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(onOpenSettings: () -> Unit) {
    val context = LocalContext.current
    var refreshKey by remember { mutableIntStateOf(0) }

    // Atualiza os estados quando o Bruno volta das configurações do Android.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refreshKey++
    }

    val micGranted = remember(refreshKey) {
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }
    val accessibilityEnabled = remember(refreshKey) {
        AccessibilityController.isEnabledInSettings(context)
    }
    val accessibilityRunning = remember(refreshKey) {
        AccessibilityController.isRunning()
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshKey++ }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Permissões da BBS IA",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "A BBS IA só usa o que você autorizar. Aqui você vê o que está " +
                "ligado e pode mudar quando quiser.",
            style = MaterialTheme.typography.bodyMedium
        )

        // ---------------------------------------------------------------
        // Controle do aparelho (acessibilidade)
        // ---------------------------------------------------------------
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Controle do aparelho (ler e tocar na tela)",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Estado: " + when {
                        accessibilityRunning -> "ATIVADO e funcionando."
                        accessibilityEnabled -> "ativado nas configurações, aguardando o Android conectar."
                        else -> "DESLIGADO."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Com essa permissão, quando você der uma ordem, a BBS IA consegue " +
                        "ler o que está na tela e tocar, digitar e rolar em outros " +
                        "aplicativos por você — por exemplo, abrir uma conversa, preencher " +
                        "um formulário ou navegar num site.\n\n" +
                        "Segurança: cada ação aparece no painel de execução; tocar e digitar " +
                        "pedem a sua confirmação antes; senhas e códigos nunca são digitados " +
                        "por ela. Você pode desligar a qualquer momento.\n\n" +
                        "Como ativar: toque no botão abaixo, procure \"BBS IA — controle do " +
                        "aparelho\" na lista de acessibilidade e ligue a chave.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (accessibilityEnabled) {
                            "Abrir configurações de acessibilidade"
                        } else {
                            "Ativar controle do aparelho"
                        }
                    )
                }
            }
        }

        // ---------------------------------------------------------------
        // Microfone (comando de voz)
        // ---------------------------------------------------------------
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Microfone (comando de voz)",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Estado: " +
                        if (micGranted) "autorizado." else "não autorizado.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Serve para você falar a ordem em vez de digitar. O microfone " +
                        "só liga quando você toca no botão de voz, e o texto reconhecido " +
                        "aparece no campo para você conferir antes de enviar.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (!micGranted) {
                    Button(
                        onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Autorizar microfone") }
                } else {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Gerenciar nas configurações do Android") }
                }
            }
        }

        // ---------------------------------------------------------------
        // Cérebro de IA (chave de API)
        // ---------------------------------------------------------------
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Cérebro de IA (chave de API)",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "A BBS IA pensa usando o provedor de IA que você configura " +
                        "(existe opção gratuita). A chave fica criptografada neste " +
                        "aparelho e só é enviada para o provedor escolhido.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Configurar provedor e chave") }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = { refreshKey++ }) {
                Text("Verificar de novo")
            }
        }
    }
}
