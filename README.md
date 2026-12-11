# BBS AI

Assistente pessoal de inteligência artificial do projeto BBS — aplicativo Android
nativo em Kotlin, em português brasileiro.

> **Versão 1.0.0** — conversa por texto com um provedor de IA configurável
> (padrão OpenAI Chat Completions), histórico de conversas salvo no aparelho
> e tela de configurações. Nada de chave de API fixada no código: você digita
> a sua chave dentro do aplicativo.

## O que o aplicativo faz

- **Conversar** em português, com respostas da IA configurada.
- **Gerenciar conversas**: criar, abrir, excluir; o histórico fica salvo no aparelho (Room).
- **Configurar o provedor**: endereço base (base URL), modelo e chave de API.
- **Testar a conexão** antes de usar.
- **Tratar erros** com mensagens claras em português (sem internet, chave inválida, modelo errado, servidor fora do ar etc.).
- **Arquitetura modular** preparada para evoluir: memória de longo prazo,
  ferramentas, agentes especializados, voz, imagens e documentos
  (interfaces em `domain/memory`, `domain/tools` e `domain/agents`).

## Instalar o APK no celular

1. Baixe o arquivo **app-debug.apk** (veja "Como obter o APK" abaixo).
2. No celular, toque no arquivo para instalar.
3. Se o Android perguntar, permita **"Instalar apps desconhecidos"** para o
   aplicativo que está abrindo o arquivo (Arquivos ou navegador).
4. Abra o **BBS AI**.

Requisito: Android 8.0 (API 26) ou superior. Testado para Android 15.

## Configurar o aplicativo (primeiro uso)

1. Abra o BBS AI e toque no ícone de **engrenagem** (Configurações).
2. Preencha:
   - **Endereço do provedor (base URL)**: ex. `https://api.openai.com/v1`
     (para outros provedores compatíveis, use o endereço deles, ex. Groq,
     Together, DeepSeek, OpenRouter ou um servidor local como o LM Studio).
   - **Modelo**: ex. `gpt-4o-mini` (use o nome exato do modelo do provedor).
   - **Chave de API**: cole a sua chave. Ela fica guardada apenas no
     aparelho, criptografada.
3. Toque em **Testar conexão**. Se aparecer "Conexão funcionando!", toque em
   **Salvar** e volte para conversar.

### Onde conseguir uma chave de API

Cada provedor tem a sua. Exemplos:

- **OpenAI**: https://platform.openai.com/api-keys (é preciso criar conta e
  adicionar créditos — o uso é cobrado pelo provedor, conforme o modelo).
- **Groq** (tem plano gratuito): https://console.groq.com/keys
- **Google AI Studio (Gemini)** — compatível via OpenAI? Não diretamente;
  prefira provedores compatíveis com o padrão OpenAI Chat Completions.

O BBS AI não vende nem fornece chave de API: a chave é sua, do provedor
que você escolher.

## Compilar a partir do código-fonte

Pré-requisitos: JDK 17, Android SDK (API 35) e Gradle 8.7 (o wrapper baixa
sozinho).

```bash
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew assembleDebug
# APK em: app/build/outputs/apk/debug/app-debug.apk
```

Ou use o fluxo do GitHub Actions (`.github/workflows/build-apk.yml`): a cada
push na branch `main` o APK é compilado e publicado como artefato
**bbs-ai-apk**.

## Segurança

- A chave de API é salva com `EncryptedSharedPreferences` (AndroidX Security)
  e nunca sai do aparelho, exceto para o provedor configurado.
- Nenhuma credencial existe no código-fonte nem no repositório.
- O aplicativo só usa HTTPS (`usesCleartextTraffic=false`).
- Funções que executarem ações externas no futuro exigirão autorização do
  usuário.

## Estrutura do projeto

```
bbs-ai/
├── app/
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/bbs/ai/
│       │   ├── MainActivity.kt          # Tela principal (Compose)
│       │   ├── BbsAiApp.kt              # Application: monta as dependências
│       │   ├── data/
│       │   │   ├── api/                 # Cliente OpenAI Chat Completions (OkHttp)
│       │   │   ├── db/                  # Room: conversas e mensagens
│       │   │   ├── prefs/               # Configurações (chave criptografada)
│       │   │   └── repository/          # Repositório de conversas
│       │   ├── domain/
│       │   │   ├── model/               # Modelos de domínio
│       │   │   ├── memory/              # Interface: memória de longo prazo (futuro)
│       │   │   ├── tools/               # Interface: ferramentas (futuro)
│       │   │   └── agents/              # Interface: agentes (futuro)
│       │   └── ui/
│       │       ├── ChatViewModel.kt     # Lógica da conversa
│       │       ├── theme/               # Tema Material 3
│       │       └── screens/             # Telas: Chat, Conversas, Configurações
│       └── res/                         # Strings (pt-BR), tema, ícone
├── .github/workflows/build-apk.yml      # Compilação automática do APK
├── BUILD_REPORT.md                      # Testes realizados e o que funciona
└── README.md
```

## Licença

Projeto pessoal BBS. Todos os direitos reservados.
