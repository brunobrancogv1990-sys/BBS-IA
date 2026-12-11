# BBS IA

IA pessoal autônoma e executora do projeto BBS — aplicativo Android nativo
em Kotlin, em português brasileiro.

> **Versão 3.0.0** — a BBS IA não é só um chat: ela recebe ordens em
> português, planeja, **executa tarefas de verdade com ferramentas** e
> **continua trabalhando em segundo plano mesmo com o aplicativo
> fechado** (missões persistentes), com notificações de progresso,
> conclusão e pedidos de autorização. Também enxerga a tela (com a sua
> autorização), navega em sites dentro do aplicativo, analisa corridas
> e pode ensinar passo a passo no modo professora.

## O que ela faz

### Missões em segundo plano (novo na v3)
- Peça no chat ou toque em **"Missão em segundo plano"**: o trabalho vira
  uma **missão persistente** (objetivo, plano, etapas com resultado e
  estado) executada pelo WorkManager com serviço em primeiro plano e
  notificação visível.
- **Continua com a interface fechada**, com a tela bloqueada e retoma
  depois de interrupções e de reiniciar o aparelho — sempre do ponto
  salvo, sem refazer o que já deu certo.
- Cada etapa é classificada: **pode rodar em segundo plano** (pesquisa,
  leitura, cálculo, documentos), **precisa do aparelho** (tela via
  acessibilidade), **pode pausar e retomar** ou **precisa de você**
  (navegador visível, captura de tela, compartilhar, autorização).
- Ação sensível sem a sua decisão **pausa a missão** em "aguardando
  autorização" e notifica. Na tela de **Missões** (ícone de foguete)
  você vê plano, etapas e relatório, e pode pausar, retomar, cancelar,
  autorizar ou recusar.
- **Limites configuráveis** de ações e minutos por missão
  (Configurações), para controlar custo e tempo.
- Limites honestos: "parada forçada" do aplicativo impede qualquer
  execução local até abrir o app de novo; sem internet, a missão espera
  a conexão; a MIUI pode restringir segundo plano se a bateria não for
  liberada (a tela de Permissões explica o passo a passo do Xiaomi).

### Núcleo inteligente
- **Conversa** em português, com histórico salvo no aparelho (Room).
- **Ciclo de agente com ferramentas** (function calling no padrão OpenAI):
  o modelo decide qual ferramenta usar, vê o resultado e continua até
  concluir ou travar — sem você precisar clicar em cada etapa.
- **Painel de execução** na tela: plano, o que está executando,
  resultados, problemas e o que precisa da sua autorização. Botão
  **Parar** interrompe a qualquer momento.
- **Memória persistente** e **gerenciador de tarefas**, com registro de
  execução gravado para continuidade entre sessões.
- **Modo professora** (Configurações): explica em linguagem simples o
  que está fazendo e por quê, enquanto executa.

### Ferramentas de execução (31 no total)
- **Internet**: buscar na web (DuckDuckGo, grátis e sem chave) e ler o
  conteúdo de páginas; abrir links.
- **Navegador no aplicativo** (novo): abrir sites, ler a página, clicar
  em botões/links e preencher formulários — sempre com você vendo.
  Campos de senha são recusados e CAPTCHA nunca é contornado: a etapa
  para e pede para você resolver na tela.
- **Visão de tela** (novo): captura a tela somente com a autorização que
  o Android pede a você na hora e analisa a imagem com o modelo de
  visão configurado. Sem autorização, nada é capturado.
- **Analisador de corridas** (novo): ferramenta e tela própria (ícone de
  carro). Com valor, km, minutos, preço do combustível e consumo,
  calcula custo, lucro, lucro por hora/km e recomenda aceitar ou não.
  Só usa os números que você informar — nenhum acesso ao app 99.
- **Arquivos e documentos**: listar, ler e escrever texto/Markdown na
  pasta do app; **criar PDF**; compartilhar (com a sua confirmação).
- **Aplicativos**: listar e abrir apps pelo nome, abrir o discador com
  número preenchido (ela nunca liga sozinha).
- **Memória, tarefas e missões**: salvar/buscar/apagar memórias; criar,
  atualizar e listar tarefas; criar missões em segundo plano.
- **Verificação e recuperação**: se uma ferramenta falha, o erro volta
  para o modelo, que tenta outro caminho; após falhas seguidas ela para
  e relata onde travou, sem inventar resultado.

### Android: voz e controle do aparelho
- **Comando de voz** em português e **resposta por voz** opcional.
- **Controle da tela via Acessibilidade** (opcional, desligado por
  padrão): depois que **você** ativar em Configurações do Android >
  Acessibilidade > "BBS IA — controle do aparelho", ela lê a tela e,
  com a sua confirmação, toca, digita e rola em outros aplicativos.
- **Tela de Permissões** (escudo): acessibilidade, microfone,
  notificações, bateria/segundo plano no Xiaomi e captura de tela, com
  explicação simples, estado atual e atalhos.

### Segurança e autorização
Antes de ações sensíveis — tocar/digitar na tela, clicar/preencher no
navegador, compartilhar, apagar memória, sobrescrever arquivo — o
aplicativo **para e pede a sua confirmação** (no chat) ou **pausa a
missão e notifica** (em segundo plano). Pagamentos, contratações,
gastos, exclusões importantes e compartilhamento de dados privados
nunca são feitos sem você autorizar. Senhas, códigos e dados bancários
**nunca** são pedidos nem digitados pela BBS IA.

## Configurar o cérebro (provedor de IA)

Qualquer serviço compatível com o padrão OpenAI Chat Completions
funciona. Para ela **executar** tarefas, o modelo precisa suportar
ferramentas (function calling); se não suportar, ela avisa e responde
só com conversa. O padrão é a **Groq (grátis)**,
`llama-3.3-70b-versatile`, com modelo de visão
`meta-llama/llama-4-scout-17b-16e-instruct`.

**Chave pré-configurada:** se o APK foi compilado com o segredo
`BBS_GROQ_API_KEY` do GitHub Actions, a chave já vem embutida na
compilação (nunca no código-fonte) e o aplicativo funciona logo após
instalar. Colar outra chave em **Configurações** troca a chave na hora.
Sem chave embutida, cole a sua chave (grátis em console.groq.com),
toque em **Testar conexão** e **Salvar**.

Outras opções gratuitas ou baratas:

| Provedor | Endereço base (base URL) | Modelo sugerido |
|---|---|---|
| **Groq** (grátis) | `https://api.groq.com/openai/v1` | `llama-3.3-70b-versatile` |
| **Google Gemini** (grátis no AI Studio) | `https://generativelanguage.googleapis.com/v1beta/openai/` | `gemini-2.5-flash` |
| **OpenRouter** (modelos `:free`) | `https://openrouter.ai/api/v1` | `meta-llama/llama-3.3-70b-instruct:free` |
| **Cerebras** (grátis) | `https://api.cerebras.ai/v1` | `llama-3.3-70b` |
| **OpenAI** (pago) | `https://api.openai.com/v1` | `gpt-4o-mini` |

## Instalar o aplicativo

O APK é gerado automaticamente pelo GitHub Actions a cada envio para a
branch `main` (artefato **bbs-ai-apk**). Baixe o APK, abra no celular e
autorize a instalação quando o Android perguntar. Requer Android 8.0 ou
mais novo (referência: Xiaomi 12S, Android 15).

Ao abrir pela primeira vez:
1. Autorize as **notificações** quando o Android pedir (avisos das missões).
2. Se a chave não veio pré-configurada, cole a sua em **Configurações**.
3. Dê uma ordem ou crie uma missão, por exemplo: *"pesquise opções de
   loja virtual e continue trabalhando mesmo se eu fechar o app"*.
4. Em **Permissões**, libere a bateria (sem restrições) e o início
   automático no Xiaomi para as missões não serem interrompidas.
5. Para ela controlar outros aplicativos, ative a acessibilidade pelo
   passo a passo da tela de Permissões.

## Servidor opcional (backend)

A pasta [`backend/`](backend/) traz um serviço Node.js sem dependências
(fila de missões, agente, memória, sincronização), **pronto mas não
hospedado**. Hospedar exige conta/aprovação do dono; depois é só colar
o endereço em **Configurações > Servidor da BBS IA**. Sem servidor, tudo
roda localmente em segundo plano no aparelho. Detalhes e opções de
hospedagem: [`backend/README.md`](backend/README.md).

Notificações push via Firebase (FCM) **não** estão implementadas:
exigem um projeto Firebase do dono. As notificações locais cobrem o
uso atual.

## Compilar a partir do código-fonte

Pré-requisitos: JDK 17, Android SDK (API 35) e Gradle 8.7 (o wrapper
baixa sozinho).

```bash
export ANDROID_HOME=$HOME/Android/Sdk
# Opcional: chave Groq pré-configurada no APK (nunca commite a chave)
export BBS_GROQ_API_KEY="sua-chave"
./gradlew assembleDebug
# APK em: app/build/outputs/apk/debug/app-debug.apk
```

## Segurança

- A chave digitada nas Configurações é salva com
  `EncryptedSharedPreferences` e só é enviada ao provedor configurado.
- Nenhuma credencial existe no código-fonte nem no repositório; a chave
  pré-configurada entra somente na compilação, via segredo/variável de
  ambiente.
- O aplicativo só usa HTTPS (`usesCleartextTraffic=false`).
- Ações sensíveis exigem a confirmação do dono antes de executar.
- Controle da tela e captura de tela só funcionam com autorização
  explícita do dono (acessibilidade ativada manualmente; consentimento
  do Android a cada captura).

## Estrutura do projeto

```
app/src/main/java/com/bbs/ai/
  MainActivity.kt          Telas: conversa, conversas, tarefas, missões,
                           corridas, permissões, configurações
  BbsAiApp.kt              Monta as peças (banco, agente, ferramentas, voz)
  accessibility/           Serviço de acessibilidade (controle da tela, opt-in)
  browser/                 Navegador WebView automatizável + scripts
  missions/                Worker, agendador, executor, notificações, boot
  vision/                  Captura de tela com consentimento (MediaProjection)
  data/
    api/                   Cliente OpenAI-compatível (ferramentas + visão)
    backend/               Sincronização opcional com o servidor
    db/                    Room: conversas, memórias, tarefas, missões, registro
    memory/                Memória persistente sobre o Room
    prefs/                 Configurações + chave criptografada + limites
    repository/            Conversas, tarefas, missões
  domain/
    agents/                Ciclo do agente, eventos, prompt do sistema
    missions/              Lógica de missões (estados, classificação, retomada)
    ride/                  Analisador de corridas (cálculo puro)
    tools/                 31 ferramentas reais
    model/                 Modelos de domínio
  ui/                      Compose: conversa, missões, corridas, permissões,
                           configurações
  voice/                   Reconhecimento de fala e síntese de voz (pt-BR)
backend/                   Servidor opcional (Node, sem dependências)
```

## Limitações honestas

- Missões em segundo plano executam no aparelho: sem internet elas
  esperam; "parada forçada" e restrições agressivas de bateria da MIUI
  podem interromper até você reabrir/liberar. Etapas de tela precisam
  do aparelho ativo e, no navegador/captura, de você presente.
- O servidor na nuvem é código entregue, **não hospedado**: missões só
  rodam fora do aparelho depois que o dono hospedar o backend.
- O controle da tela depende da acessibilidade ativada; alguns
  aplicativos bloqueiam leitura/toque por segurança (bancos, por exemplo).
- A busca na web usa o DuckDuckGo sem chave: gratuita, mas pode falhar
  ou limitar em uso intenso. Páginas com login ou muito JavaScript
  podem vir incompletas na leitura simples; o navegador no aplicativo
  cobre parte desses casos, com você acompanhando.
- A análise de tela depende de o provedor/modelo de visão aceitar
  imagens; se não aceitar, a BBS IA avisa e sugere a leitura por
  acessibilidade.
- Modelos gratuitos variam em qualidade de planejamento e ferramentas.
- O PDF gerado é simples (título + texto paginado), sem imagens/tabelas.

Detalhes de construção e validação: ver `BUILD_REPORT.md`.

## Licença

Projeto pessoal BBS. Todos os direitos reservados.
