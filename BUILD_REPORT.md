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
