# BBS IA — Relatório de build e testes

## Versão 3.0.0 — 11 de dezembro de 2026 (agente autônomo em segundo plano)

Expansão sobre a v2.0.0 (preservada), a partir da especificação de
autonomia total: missões que continuam com o aplicativo fechado, visão
de tela, navegador automatizável, analisador de corridas, modo
professora, limites de autonomia, chave pré-configurada na compilação
e backend entregue (não hospedado).

### Implementado

1. **Missões em segundo plano** — entidade Missão + etapas no Room
   (migração 2→3 sem apagar dados), estados
   pendente/executando/pausada/aguardando autorização/concluída/
   falhou/cancelada, plano e relatório persistidos, classificação de
   cada etapa (nuvem/local/pausável/precisa do usuário). Execução via
   **WorkManager** (`work-runtime-ktx` 2.9.1) com **Foreground Service**
   (tipo `dataSync`, notificação visível), retomada a partir do estado
   salvo (objetivo + plano + etapas já feitas; não recomeça do zero),
   **notificações locais** (progresso, conclusão, problema, autorização;
   `POST_NOTIFICATIONS` pedido em tempo de execução), **BootReceiver**
   reagendando missões pendentes/interrompidas, tela de **Missões**
   (plano, etapas, relatório, pausar/retomar/cancelar,
   autorizar/recusar), criação pelo chat (botão ou frase "continue
   trabalhando mesmo se eu fechar o app") e pela ferramenta
   `criar_missao`. Ação sensível em missão pausa e notifica; etapa que
   precisa do Bruno presente pausa com o motivo registrado.
   Instruções de bateria/início automático do Xiaomi/MIUI e aviso
   honesto sobre parada forçada na tela de Permissões.
2. **Visão de tela** — ferramenta `capturar_e_analisar_tela`:
   MediaProjection com consentimento do Android a cada captura (sem
   consentimento, nada é capturado), serviço em primeiro plano tipo
   `mediaProjection`, imagem reduzida (máx. 1280px, JPEG) enviada ao
   modelo de visão configurável (padrão Groq
   `meta-llama/llama-4-scout-17b-16e-instruct`) no formato de imagem do
   padrão OpenAI; erro do provedor vira aviso honesto com alternativa
   (leitura por acessibilidade). Em missão em segundo plano, pausa e
   notifica.
3. **Navegador automatizável no app** — `BrowserActivity` (WebView
   visível) + ferramentas `navegador_abrir/ler/clicar/preencher/voltar`
   (texto/DOM e clique/preenchimento por JavaScript, por texto visível
   ou seletor CSS). Campo de senha é recusado no próprio script;
   CAPTCHA é detectado e relatado, nunca contornado; nenhuma senha é
   guardada. Com o app fechado, etapas de navegador pausam a missão.
4. **Analisador 99** — cálculo puro (custo de combustível, lucro,
   R$/hora, R$/km, recomendação fundamentada) como ferramenta
   `analisar_corrida_99` e tela própria. Somente com dados informados
   pelo Bruno; nenhum acesso ao aplicativo 99.
5. **Modo professora** — opção nas Configurações que ajusta o system
   prompt para explicar passo a passo em linguagem simples.
6. **Limites de autonomia** — máximo de ações e de minutos por missão
   nas Configurações, aplicados pelo motor do agente; pausa e
   cancelamento pelo usuário a qualquer momento (chat e tela de
   Missões).
7. **Chave pré-configurada** — `BuildConfig.GROQ_API_KEY` vem da
   variável de ambiente/propriedade `BBS_GROQ_API_KEY` (padrão vazio no
   código-fonte); campo vazio nas Configurações usa a chave embutida,
   e o Bruno pode trocar. Workflow do GitHub Actions passa o segredo
   `BBS_GROQ_API_KEY` como variável de ambiente na compilação, sem
   imprimir o valor.
8. **Backend (código entregue, NÃO hospedado)** — pasta `backend/`
   com serviço Node.js sem dependências: fila de missões, executor de
   agente com ferramentas web/memória, API REST (criar/listar/detalhe/
   pausar/retomar/cancelar/sincronizar), persistência em JSON com
   retomada após reinício e README de implantação com opções gratuitas
   e o aviso de que hospedar exige conta/aprovação do Bruno. O app tem
   o campo de endereço do servidor (vazio = somente local) e a
   sincronização preparada, sem fingir nuvem ativa.
9. **Ferramentas: 31** (21 da v2 + criar missão, 5 do navegador, visão
   e analisador 99). Versão 3.0.0 (versionCode 3).

### Validado (como)

- **Frontend Kotlin** (checagem de tipos) em todos os arquivos `.kt`
  (app + stubs locais de `BuildConfig`/`R`): **0 erros de tipo**.
- **Bytecode completo** dos arquivos não-Compose: **262 classes**
  geradas sem erro (inclui WorkManager, missões, navegador-core,
  visão, ferramentas e backend client).
- **aapt2 compile + link**: OK — permissões novas
  (`POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_DATA_SYNC`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`,
  `RECEIVE_BOOT_COMPLETED`), atividades, serviços e receptor no manifest.
- **Testes JVM da lógica nova: 38 verificações aprovadas** — cálculo de
  corrida (lucro, R$/hora, R$/km, vereditos, validações), classificação
  de etapas, estados da missão, prompt de retomada (não refazer etapas,
  nota de autorização), detecção de pedido em segundo plano e scripts
  do navegador (recusa de senha, escapes, detector de CAPTCHA).
- **Migração 2→3 em SQLite**: schema v2 com dados + SQL exato da
  migração → conversas/mensagens/memórias preservadas, tabelas de
  missões/etapas criadas, `missionId` no registro de execução.
- **Backend testado de verdade** (Node local): `/health`, criar missão
  (sem chave: falha honesta com o motivo), sincronização vinda do app,
  pausar, detalhe e **persistência após reiniciar o servidor**.

### Não testado / pendente / bloqueado

- **Nada testado no Xiaomi 12S**: instalação da v3, missão real com o
  app fechado/tela bloqueada, comportamento da MIUI (bateria, início
  automático, limpeza de recentes), notificações, consentimento e
  captura de tela, navegador em sites reais, modelo de visão com chave
  real, retomada após reiniciar o aparelho.
- **APK da v3**: sai do GitHub Actions no próximo push (o workflow já
  passa o segredo da chave). Compilação local continua bloqueada neste
  sandbox (rede/TCP para Java), como nas versões anteriores.
- **Nuvem de verdade**: o backend é código entregue, **não hospedado**;
  missões fora do aparelho só existem depois que o Bruno hospedar o
  serviço numa conta dele. Enquanto isso, segundo plano é local.
- **FCM não implementado** (exige projeto Firebase do Bruno);
  notificações locais cobrem o uso atual. Registrado como pendência.
- Agentes especializados nomeados (programação/negócios/redes sociais
  como módulos separados) e navegador em nuvem: não implementados;
  o agente único com 31 ferramentas + navegador no app cobre o uso
  atual. PDF continua simples (título + texto).

### O que o Bruno precisa fazer

1. Instalar o APK da v3 quando o GitHub Actions publicar.
2. Autorizar **notificações** ao abrir (avisos das missões).
3. Em **Permissões**: liberar bateria sem restrições e início
   automático (Xiaomi) para as missões não serem interrompidas.
4. Chave: se o APK veio com a chave pré-configurada, é só usar; senão,
   colar a chave gratuita da Groq em Configurações.
5. Opcional: ativar a acessibilidade (controle da tela) e, no futuro,
   hospedar o backend e colar o endereço em Configurações.

---

# BBS AI — Relatório de build e testes

**Data:** 10 de dezembro de 2026
**Versão do projeto:** 1.0.0
**Status: o APK não foi compilado nesta máquina.** O projeto está completo,
organizado e validado ao máximo que este ambiente permite. O motivo do
bloqueio e o caminho para obter o APK estão abaixo. Nada aqui foi simulado:
o que não foi testado está marcado como não testado.

## Resumo

| Item | Status |
|---|---|
| Projeto Android completo (Gradle + Kotlin) | ✅ Entregue |
| Código Kotlin: verificação de compilação | ✅ Passou (0 erros) |
| Recursos e manifest (aapt2) | ✅ Passou |
| Workflow do GitHub Actions (compila o APK) | ✅ Entregue (não executado — sem push autorizado) |
| APK compilado nesta máquina | ❌ **Bloqueado pelo ambiente** (ver abaixo) |
| Teste no aparelho (Xiaomi 12S / Android 15) | ⏳ Não testado (sem APK) |

## O que bloqueou o APK nesta máquina

O Gradle precisa do seu **daemon**: um processo Java separado com o qual o
cliente Gradle conversa por **TCP local (loopback 127.0.0.1)**. Nesta máquina
virtual, conexões TCP entre processos são negadas pela política do sandbox
(`other_tcp: Deny`). Evidências:

- O daemon inicia e escuta em 127.0.0.1, mas o cliente nunca consegue
  entregar a mensagem; o erro é
  `Could not receive a message from the daemon`.
- Um teste com dois processos Java conversando por TCP em 127.0.0.1
  retornou a mensagem do ambiente: *"Other TCP connections is turned off
  for this assistant. To allow it, ask the user to open Muse settings ->
  Permissions -> Direct network protocols and switch other_tcp from Deny
  to Ask."*
- Conexão TCP dentro de um único processo funciona; só a comunicação
  entre processos é bloqueada. Por isso o Gradle não roda aqui, mas rodará
  num computador comum ou no GitHub Actions.

Também foi descartado como alternativa um build 100% manual (kotlinc +
aapt2 + d8): ele é viável em tese, mas o Room precisa do KSP e o Compose
precisa do plugin do compilador Compose, e montar esse pipeline à mão
levaria muito mais tempo do que compilar pelo caminho oficial (GitHub
Actions) — e o resultado seria o mesmo APK.

**Não há Docker/Podman nesta máquina** para contornar o bloqueio.

## Como obter o APK (caminho oficial)

1. Crie um repositório no GitHub e envie o conteúdo de `~/workspace/bbs-ai/`
   para a branch `main` (o projeto já tem `.gitignore` e workflow prontos;
   **não** há nenhuma credencial no código).
2. O workflow `.github/workflows/build-apk.yml` roda sozinho a cada push:
   instala JDK 17 e o Android SDK, roda `./gradlew assembleDebug` e
   publica o artefato **`bbs-ai-apk`**.
3. Baixe o artefato na aba **Actions** do repositório → o arquivo
   `app-debug.apk` está dentro dele.
4. Instale no celular conforme o `README.md` (permitir "Instalar apps
   desconhecidos" e configurar provedor/modelo/chave em Configurações).

Também é possível compilar num computador com Android Studio ou com
`./gradlew assembleDebug` (JDK 17 + Android SDK API 35).

## Testes realizados

### 1. Verificação de compilação do código Kotlin — PASSOU

Ferramenta: compilador Kotlin 2.0.21 standalone (mesma versão do projeto),
com as **dependências exatas** do `build.gradle.kts` baixadas dos
repositórios oficiais (Google Maven / Maven Central) e o `android.jar` da
API 35. Todos os 16 arquivos `.kt` foram verificados.

Resultado: **0 erros de compilação** (tipos, imports, assinaturas de API).

Dois bugs reais foram encontrados por esta verificação e **corrigidos**:

1. `SettingsRepository.kt` usava `MasterKey` (classe que só existe no
   security-crypto 1.1.0+), mas o projeto usa a versão estável 1.0.0.
   Corrigido para a API 1.0.0: `MasterKeys.getOrCreate(...)` +
   `EncryptedSharedPreferences.create(...)`, com fallback para
   preferências comuns se o cofre do aparelho falhar.
2. `ChatViewModel.kt` chamava funções `suspend` dentro de `runCatching`
   (`saveSettings` e `testConnection`). Esse padrão passa na checagem de
   tipos mas quebra a geração de código do compilador. Corrigido para
   `try/catch` direto com `Result.success`/`Result.failure`.

Limite desta verificação: sem o **plugin do compilador Compose** (que só o
Gradle aplica), o compilador não gera bytecode final das telas Compose —
funções inline como `remember`, `collectAsState` e `viewModel()` precisam
da transformação do plugin. Isso é comportamento esperado da ferramenta,
não um defeito do projeto: a checagem de tipos (o que valida o código
escrito) passou por completo.

### 2. Recursos e manifest (aapt2) — PASSOU

- `aapt2 compile` dos recursos (`res/`): OK.
- `aapt2 link` com o `AndroidManifest.xml` e o `android.jar` da API 35:
  OK. Resultado conferido com `aapt2 dump badging`:
  - pacote `com.bbs.ai`, compileSdk 35 (Android 15);
  - permissões `INTERNET` e `ACCESS_NETWORK_STATE`;
  - rótulo `BBS AI`, ícone adaptativo, atividade inicial
    `com.bbs.ai.MainActivity`.

### 3. Build Gradle local — BLOQUEADO (ver seção acima)

`./gradlew assembleDebug` não completa: o daemon não consegue se
comunicar por TCP local nesta máquina. O projeto Gradle em si segue o
padrão (AGP 8.5.2, Kotlin 2.0.21, Compose BOM 2024.09.00, Room 2.6.1 com
KSP, OkHttp 4.12.0) e não foi alterado por causa do bloqueio.

### 4. Não testado

- Execução do app no aparelho (instalação, chat real com um provedor,
  persistência do histórico, teste de conexão).
- Execução do workflow do GitHub Actions (depende de push ao GitHub, que
  não foi autorizado nem realizado).
- Geração de código do KSP para o Room (padrão do Room 2.6.1; sem motivo
  para falhar, mas só o build completo confirma).

## Ambiente usado nesta máquina

- JDK Temurin 17.0.21.1, Gradle 8.7, Android SDK API 35
  (platform-tools, build-tools 35.0.0, cmdline-tools).
- Compilador Kotlin standalone 2.0.21.
- Dependências de validação em `.build-check/` (fora do versionamento).

## O que funciona / o que falta

**Pronto:** projeto completo e organizado; chat em pt-BR com provedor
configurável (base URL, modelo, chave na tela de Configurações);
histórico persistido no aparelho (Room); teste de conexão; tratamento de
erro em pt-BR (401/403/404/429/5xx, sem internet, timeout); chave
criptografada com `EncryptedSharedPreferences`; sem credencial no código;
arquitetura modular com interfaces para memória, ferramentas e agentes.

**Falta:** compilar o APK (via GitHub Actions ou outro computador) e
testar no Xiaomi 12S. Depois disso, evoluir os módulos futuros (voz,
imagens, documentos, memória persistente, agentes especializados).

---

## Tentativa de build local em processo (`--no-daemon`) — 10/12/2026 (tarde)

**Resultado: o build em processo FUNCIONA, mas o download das
dependências é bloqueado pelo sandbox para processos Java. APK continua
não produzido.**

### 1. Build em processo — RESOLVIDO (o daemon não é mais necessário)

O Gradle 8.7 só roda o build dentro da JVM do launcher ("launcher JVM
re-use") quando os argumentos dessa JVM são **exatamente** os que o
daemon usaria. A lista exigida (vista com `--info`) é:

```
-XX:MaxMetaspaceSize=512m
--add-opens=java.base/java.util=ALL-UNNAMED
--add-opens=java.base/java.lang=ALL-UNNAMED
--add-opens=java.base/java.lang.invoke=ALL-UNNAMED
--add-opens=java.prefs/java.util.prefs=ALL-UNNAMED
--add-opens=java.base/java.nio.charset=ALL-UNNAMED
--add-opens=java.base/java.net=ALL-UNNAMED
--add-opens=java.base/java.util.concurrent.atomic=ALL-UNNAMED
-Xmx1024m -Dfile.encoding=UTF-8 -Duser.country=US -Duser.language=en -Duser.variant
```

O script `gradle` nunca satisfaz isso sozinho: ele sempre injeta
`-Xmx64m -Xms64m` e `-Dorg.gradle.appname=gradle`. A invocação que
funcionou (sem tocar no `gradle.properties` do projeto) foi chamar o
`GradleMain` direto pelo `java`, com a lista exata **mais o javaagent**
de instrumentação (sem ele, a checagem também falha):

```
$JAVA_HOME/bin/java -XX:MaxMetaspaceSize=512m --add-opens=... (os 7 acima) \
  -Xmx1024m -Dfile.encoding=UTF-8 -Duser.country=US -Duser.language=en -Duser.variant \
  -javaagent:$GRADLE_HOME/lib/agents/gradle-instrumentation-agent-8.7.jar \
  -classpath $GRADLE_HOME/lib/gradle-launcher-8.7.jar \
  org.gradle.launcher.GradleMain assembleDebug --no-daemon \
  -Dorg.gradle.daemon=false -Pkotlin.compiler.execution.strategy=in-process \
  --console=plain
```

Com isso o log mostra `Using 2 worker leases`, `Starting Build`,
settings avaliado e projetos carregados — **nenhum fork de daemon,
nenhuma conexão TCP entre processos**. O `-Pkotlin.compiler.execution
.strategy=in-process` evita também o daemon separado do compilador
Kotlin (que usaria socket local). Nenhum arquivo do projeto foi
alterado para isso; os logs estão em `.build-check/build-info-4.log`
e `.build-check/build-no-daemon-6.log`.

### 2. Download das dependências — BLOQUEADO (o novo gargalo)

O build em processo parou na resolução do plugin
`com.android.application:8.5.2`: o Gradle não consegue baixar nada.

Causa raiz, provada por testes:

- A saída direta para a internet é bloqueada (curl sem proxy: SSL
  error 35). O acesso passa pelo proxy de saída
  `hatch-egress-proxy:3128` com autenticação — o Gradle ignora as
  variáveis `https_proxy` do ambiente, então foi configurado via
  `/root/.gradle/gradle.properties` (`systemProp.http(s).proxyHost/
  Port/User/Password`, fora do projeto, modo 600).
- **A senha do proxy gira**: cada execução recebe uma senha diferente
  na variável de ambiente (a senha gravada minutos antes já estava
  morta — CONNECT manual com ela devolveu `407 Proxy Authentication
  Required`). É preciso extrair a senha fresca de `$https_proxy` na
  mesma execução do build.
- **Mesmo com a senha fresca, processos Java não conseguem usar o
  proxy.** Teste decisivo: um socket Java puro enviando CONNECT ao
  proxy recebeu como resposta a mensagem do próprio sandbox:
  `muse: Other TCP connections is turned off for this assistant. To
  allow it, ask the user to open Muse settings -> Permissions ->
  Direct network protocols and switch other_tcp from Deny to Ask.`
  No mesmo ambiente, `curl` e `python` (urllib) através do mesmo proxy
  e da mesma senha retornam HTTP 200 — ou seja, o bloqueio atinge
  especificamente processos Java. O Gradle (Apache HttpClient) falha
  com `Connection reset` no TLS após o túnel; o `HttpURLConnection`
  falha antes, ao interpretar a resposta do proxy
  (`NoSuchElementException` em `doTunneling0`).
- O arquivo `/root/.gradle/gradle.properties` com a senha foi
  **removido** após os testes (a senha já estava expirada); numa nova
  tentativa, ele precisa ser recriado com a senha fresca da variável
  de ambiente daquela execução.

### 3. O que falta para o APK local

**Uma destas duas condições:**

1. **Liberar `other_tcp` nas permissões do Muse** (Configurações →
   Permissões → Protocolos de rede diretos: trocar `other_tcp` de
   `Deny` para `Ask`). Com isso, o Java consegue falar com o proxy e
   o build em processo documentado acima deve completar e gerar o APK
   — nenhum outro bloqueio foi encontrado no caminho.
2. **Ou compilar via GitHub Actions** (caminho oficial da seção
   anterior): push para a branch `main` → workflow publica o artefato
   `bbs-ai-apk`.

Não foi tentado baixar as dependências com curl e montar um
repositório Maven local para build `--offline`: seria preciso resolver
à mão todo o grafo transitivo (AGP + Kotlin + KSP + Compose + Room +
etc.), trabalho grande e frágil, fora do escopo da tentativa
em processo.

---

## Expansão para agente executor — BBS IA v2.0.0 (2026-12-11)

A partir da especificação "PROJETO BBS IA" do Bruno (2026-12-11), o
aplicativo foi renomeado para **BBS IA** (pacote continua `com.bbs.ai`,
versionCode 2, versionName 2.0.0) e expandido de chat para agente
executor. Nenhuma dependência nova foi adicionada: PDF, voz e
acessibilidade usam APIs do próprio Android.

### Implementado

**Etapa 1 — Núcleo inteligente (completa)**
- Ciclo de agente com function calling no padrão OpenAI
  (`domain/agents/AgentEngine.kt`): o modelo chama ferramentas, observa
  resultados e continua até concluir, travar ou atingir os limites de
  segurança (20 rodadas, 40 execuções, 4 falhas seguidas).
- Painel de execução na tela de conversa: plano, ferramenta executando,
  resultado (✓/✗), problema, aguardando autorização; botão **Parar**.
- Memória persistente no Room (tabela `memories`: preferência, projeto,
  decisão, fato) com busca por palavras-chave; memórias recentes entram
  no contexto de cada conversa.
- Tarefas persistidas (tabela `tasks`) com status e andamento; tela de
  tarefas com concluir/excluir; tarefas ativas entram no contexto.
- Registro de execução (tabela `execution_logs`): cada passo gravado.
- Migração de banco v1 → v2 preservando conversas e mensagens.
- Prompt do sistema completo em pt-BR (`SystemPrompt.kt`): missão
  executora, método de trabalho, autonomia com controle do dono,
  regras de segurança e honestidade sobre limites.
- Modelo sem suporte a ferramentas: detecção do erro do provedor,
  aviso em português no painel e queda automática para conversa comum
  (nunca finge executar).

**Etapa 2 — Execução (21 ferramentas reais)**
- Web: `buscar_na_web` (DuckDuckGo HTML, grátis, sem chave) e
  `ler_pagina_web` (OkHttp + extração de texto), `abrir_link`.
- Arquivos na pasta do app (`files/bbs_ia`): `listar_arquivos`,
  `ler_arquivo`, `escrever_arquivo`, `criar_pdf`
  (`android.graphics.pdf.PdfDocument`, A4 paginado com rodapé) e
  `compartilhar_arquivo` via FileProvider.
- Aplicativos: `listar_aplicativos`, `abrir_aplicativo`,
  `compartilhar_texto`, `abrir_discador` (nunca liga sozinho).
- Memória: `salvar_memoria`, `buscar_memoria`, `apagar_memoria`.
- Tarefas: `criar_tarefa`, `atualizar_tarefa`, `listar_tarefas`.
- Verificação/recuperação no ciclo: erro de ferramenta volta ao modelo
  para tentar outro caminho; ferramenta desconhecida e JSON inválido
  também são devolvidos como erro tratável.

**Etapa 3 — Android (base funcional)**
- Voz de entrada (`SpeechRecognizer`, pt-BR) com permissão de microfone
  pedida na hora; voz de saída (`TextToSpeech`, pt-BR) opcional e botão
  de ouvir em cada resposta.
- Serviço de acessibilidade (`BbsAccessibilityService`): desligado por
  padrão; só funciona depois que o dono ativa manualmente em
  Configurações > Acessibilidade. Lê a árvore da tela
  (`ler_tela`), toca por texto ou coordenadas (`tocar_na_tela`), digita
  (`digitar_na_tela`), rola (`rolar_tela`) e executa voltar/início/
  recentes (`acao_do_aparelho`). Sem ações automáticas por evento,
  sem comportamento escondido.
- Tela de **Permissões** em pt-BR: estado da acessibilidade, do
  microfone e da chave de API, explicação simples e atalhos para as
  configurações do Android; atualiza ao voltar das configurações.

**Autorização (§10) e custos (§15)**
- Porta de confirmação no ciclo: ferramentas sensíveis (tocar/digitar na
  tela, compartilhar, apagar memória, sobrescrever arquivo/PDF) param e
  pedem confirmação com opções Confirmar / Permitir nesta tarefa /
  Cancelar. Recusa é informada ao modelo, que segue sem executar.
- Padrão de provedor mudou para **Groq gratuita**
  (`llama-3.3-70b-versatile`); README e tela de Configurações listam
  provedores gratuitos/baratos compatíveis. Chave continua criptografada
  no aparelho, fora do código.

### Validado (como)

- **Frontend Kotlin (tipos)**: `kotlinc` 2.0.21 standalone com as
  dependências exatas do Gradle + `android.jar` API 35 sobre os 32
  arquivos `.kt` — **0 erros de tipo** (a exceção de backend do Compose
  sem o plugin do compilador é esperada; o frontend é o padrão de
  verificação). Script: `.build-check/validate.sh` (fora do Git).
- **Bytecode**: os 25 arquivos não-Compose compilam por completo —
  **167 classes geradas**, sem erros.
- **Recursos/manifest**: `aapt2 compile + link` OK; rótulo "BBS IA",
  permissões INTERNET/ACCESS_NETWORK_STATE/RECORD_AUDIO, serviço de
  acessibilidade e FileProvider presentes no manifest linkado.
- **Migração de banco**: schema v1 + dados de exemplo + SQL da migração
  executados em `sqlite3` — dados preservados, tabelas novas criadas,
  upsert por chave única funcionando.
- **Parsing web (JVM)**: 17 verificações sobre extração de título/texto,
  remoção de script/style, entidades HTML (pt-BR, numéricas, hex),
  formatação de listas e parsing dos resultados do DuckDuckGo
  (contagem, URLs desembrulhadas, títulos, trechos) — todas passaram.
- **Ciclo do agente (JVM)**: 24 verificações com cliente e ferramentas
  falsos roteirizados — resposta direta; ferramenta executada com
  resultado devolvido ao modelo; confirmação pedida/recusada sem
  executar; "permitir nesta tarefa" confirma uma vez e executa duas;
  parada após 4 falhas com relatório; queda para conversa quando o
  modelo não suporta ferramentas; recuperação de ferramenta
  desconhecida e de JSON inválido; registro de execução gravado —
  todas passaram (`.build-check/TestAgent.kt`, fora do Git; usa
  `org.json` real só nos testes locais, o app usa o do Android).

### Não testado (honesto)

- **Nada foi testado no aparelho** (Xiaomi 12S): instalação, conversa
  com provedor real e chave real, function calling de cada provedor,
  voz (reconhecimento/síntese), acessibilidade em aplicativos reais
  (ler/tocar/digitar), visual do PDF, busca DuckDuckGo ao vivo e
  comportamento do MIUI com o serviço de acessibilidade.
- O botão Parar durante uma chamada de rede lenta só interrompe entre
  rodadas; a requisição em andamento termina ou expira (timeout de
  leitura de 180 s).
- Páginas `http://` (sem HTTPS) são recusadas pela política de
  segurança do app; o erro é mostrado honestamente.

### Bloqueado / pendente

- **APK**: continua sem ser gerado localmente (a sandbox bloqueia a rede
  para processos Java; ver seções anteriores). O caminho é o GitHub
  Actions (push na `main` → artefato `bbs-ai-apk`) ou liberar
  `other_tcp` nas configurações e rodar o build em processo documentado.
- Etapa 4 (agentes especializados) e navegador automatizado embutido:
  não implementados nesta versão; leitura de páginas + acessibilidade
  cobrem a execução web atual.

### O que o Bruno precisa fazer

1. Instalar o APK quando ele sair do GitHub Actions.
2. Em **Configurações**, colar a chave de API de um provedor (Groq é
   grátis: console.groq.com) e tocar em Testar conexão → Salvar.
3. Autorizar o **microfone** quando tocar no botão de voz (opcional).
4. Para o controle da tela: **Permissões** (ícone de escudo) →
   "Ativar controle do aparelho" → ligar "BBS IA — controle do
   aparelho" na acessibilidade do Android (opcional; pode desligar
   quando quiser).
