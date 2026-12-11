# BBS IA

IA pessoal autônoma e executora do projeto BBS — aplicativo Android nativo
em Kotlin, em português brasileiro.

> **Versão 4.0.0** — a BBS IA não é só um chat: ela recebe ordens em
> português, planeja, **executa tarefas de verdade com 45 ferramentas**,
> comanda **20 agentes especializados**, pesquisa **processos judiciais
> públicos** (DataJud/CNJ) com monitoramento, cria **imagens, vídeos e
> narrações**, trabalha com **documentos e planilhas**, consulta
> **mercado** (dólar e B3), **aprende com os resultados**, funciona
> **offline no que é local** (e retoma sozinha quando a internet volta)
> e **continua trabalhando em segundo plano mesmo com o aplicativo
> fechado** (missões persistentes), com notificações de progresso,
> conclusão e pedidos de autorização.

Navegação principal (barra inferior): **Chat · Missões · Agentes ·
Judicial · Arquivos**. No topo: nova conversa, conversas, tarefas,
analisador de corridas, permissões e configurações.

## O que ela faz


### Agentes especializados (novo na v4)
- **20 agentes** (pesquisador, jurídico, financeiro, investidor,
  programador, desenvolvedor Android, marketing, comercial,
  administrativo, documentos, automação, navegação, criação de imagens,
  produção de vídeos, análise de dados, segurança digital,
  produtividade, planejamento, atendimento, auditoria), cada um com
  instrução própria e só as ferramentas da especialidade dele.
- O agente principal **delega** com `delegar_para_agente`: o especialista
  executa de verdade (mesmo motor, mesmo portão de autorização, mesmo
  painel) e o resultado volta para verificação. Delegação dentro de
  delegação é bloqueada. Tela **Agentes** lista os 20.

### Judicial — BBS Judicial Intelligence (novo na v4)
- Pesquisa de **processos públicos** na **API pública DataJud do CNJ**
  (tribunais estaduais, federais, do trabalho, eleitorais, superiores e
  militares), por **número CNJ** (dígito verificador conferido, tribunal
  identificado pelo próprio número) ou por **nome da parte + tribunal**.
- Relatório em linguagem simples: número, tribunal, vara/órgão, classe,
  assunto, distribuição, situação e últimas movimentações — separando
  **fato confirmado** de **interpretação**.
- **Monitoramento**: processos salvos são verificados periodicamente
  (6h, com internet) e você é **notificado quando houver movimentação
  nova**. Tela **Judicial** com busca e monitorados.
- Autenticação pela **chave pública oficial do CNJ** (publicada pelo
  próprio CNJ, igual para todos; campo em Configurações se o CNJ
  trocar). Limites: só dados públicos (nada de sigiloso nem contorno de
  login), a base nem sempre traz nomes das partes, busca por nome pode
  trazer **homônimos** e o resultado **não é certidão oficial**.

### Multimídia (novo na v4)
- **Gerar imagem** (`gerar_imagem`): serviço gratuito sem chave
  (Pollinations), salva em `imagens/`. Se o serviço falhar, erro honesto.
- **Vídeo de apresentação** (`criar_video_apresentacao`): MP4 vertical
  540x960 gerado **no próprio aparelho** (MediaCodec), imagens das cenas
  + legendas em português. Apresentação em vídeo — não é filmagem nem
  vídeo de serviço pago.
- **Narração** (`exportar_narracao`): áudio `.wav` em português (voz do
  Android) em `audios/`.

### Documentos, planilhas e projetos (novo na v4)
- **Planilha** (`criar_planilha`): `.xlsx` válido (números somáveis) ou
  `.csv`, sem biblioteca externa.
- **Ler documento** (`ler_documento`): txt, md, csv, **docx**, **xlsx** e
  **pdf** (renderizado + modelo de visão).
- **Organizar arquivos** (`organizar_arquivos`) e tela **Arquivos**
  (central de tudo que a BBS IA criou, com compartilhar/apagar).
- **Criar projeto** (`criar_projeto`): estrutura completa em
  `projetos/<nome>/` + **ZIP compartilhável**. Compilar APK dentro do
  celular não é viável: o projeto sai pronto para compilar fora
  (ex.: GitHub Actions), dito com clareza.

### Finanças (novo na v4)
- **Consultar mercado** (`consultar_mercado`): dólar (AwesomeAPI) e
  ações/ETFs da B3 (brapi), fontes gratuitas sem chave, variação do dia
  e médias com histórico. Fonte fora do ar/exigindo token = erro
  honesto, nenhum número inventado. Sem promessa de lucro; operação
  real é na corretora do dono, com a decisão dele.

### Aprendizado contínuo (novo na v4)
- Missões, delegações e trabalhos geram **registro de resultado**
  (sucesso/falha/parcial + motivo + **lição**). As lições entram na
  memória e no contexto das próximas execuções. Estatísticas na tela de
  **Missões**; ferramentas `registrar_aprendizado`/`consultar_aprendizado`.

### Modo offline/online (novo na v4)
- **Sem internet**: histórico, memória, tarefas, missões salvas,
  arquivos, planilhas, documentos locais e analisador de corridas
  funcionam. Ordens no chat entram na **fila como missão** e retomam
  sozinhas quando a conexão voltar. Aviso claro do que depende de rede.
- **Modelo de IA local (offline) não está implementado** — falar com a
  IA, web, DataJud, mercado e imagem dependem de internet.

### Missões em segundo plano (v3, preservado)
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

### Ferramentas de execução (45 no total)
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
- **Arquivos e documentos**: listar, ler e escrever texto/Markdown;
  **criar PDF**; **planilhas xlsx/csv**; **ler docx/xlsx/pdf**;
  organizar e criar projetos em ZIP; compartilhar (com confirmação).
- **Judicial, multimídia, mercado, aprendizado e agentes**: ver seções
  da v4 acima.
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

## Manual simples de instalação e utilização (para o Bruno)

### 1. Instalar o aplicativo

1. Baixe o arquivo **`app-debug.apk`** da **Release v4.0.0** deste
   repositório no GitHub (link direto de download). Requer Android 8.0 ou
   mais novo (referência: Xiaomi 12S, Android 15).
2. Abra o arquivo baixado e autorize a instalação quando o Android
   perguntar ("permitir desta fonte", se aparecer).
3. Abra a **BBS IA** e autorize as **notificações** quando pedir — são os
   avisos de progresso, conclusão e pedidos de autorização das missões.

### 2. Ligar o cérebro (servidor — a chave nunca fica no aplicativo)

A chave do Gemini fica **guardada no servidor** da BBS IA (hospedagem
gratuita no Render), nunca dentro do APK. O aplicativo só guarda o seu
**token pessoal** de acesso ao servidor.

1. Toque no ícone de **Configurações** (engrenagem).
2. Em **Servidor da BBS IA**, confira o endereço do servidor
   (ex.: `https://bbs-ia-backend.onrender.com`).
3. Em **Token pessoal do servidor**, cole o token criado na implantação.
4. Toque em **Salvar** e depois em **Testar conexão**. Se responder
   "Conexão funcionando!", está pronto.
5. Sem servidor e sem chave manual, a BBS IA avisa com clareza e não
   finge trabalhar. A **chave de API manual** nas Configurações é só uma
   alternativa para quem não usa o servidor.

> **Primeira mensagem do dia pode demorar:** no plano gratuito, o
> servidor "dorme" sem uso e leva algumas dezenas de segundos para
> acordar. É normal; espere a resposta.

### 3. Permissões no Xiaomi (importante para segundo plano)

Na tela de **Permissões** (ícone de escudo) há o passo a passo. O
essencial:

- **Bateria:** Configurações do Android → Aplicativos → BBS IA → Bateria →
  **Sem restrições**.
- **Início automático:** ative para a BBS IA (para retomar missões após
  reiniciar o aparelho).
- **Microfone:** só se for usar comando de voz (o Android pede na hora).
- **Acessibilidade** (opcional, desligada por padrão): só ative se quiser
  que ela leia/toque na tela de outros aplicativos — sempre com a sua
  confirmação antes de agir.

### 4. Como usar

- **Chat:** dê a ordem em português, por texto ou voz. Exemplos:
  *"pesquise o preço deste produto e compare"*, *"crie uma planilha dos
  meus gastos do mês"*, *"gere uma imagem de um logotipo"*. O painel
  mostra o plano, o que está executando e o resultado.
- **Missões em segundo plano:** peça *"continue trabalhando mesmo se eu
  fechar o app"* ou toque em **Missão em segundo plano**. Pode fechar o
  aplicativo: ela continua, avisa por notificação e o andamento fica
  salvo. Na tela **Missões** você pausa, retoma, cancela, autoriza ou
  recusa ações sensíveis.
- **Agentes:** a tela **Agentes** lista os 20 especialistas. Você não
  precisa escolher: peça o trabalho e o agente principal delega sozinho
  (ex.: *"peça ao agente jurídico para pesquisar este processo"*).
- **Judicial:** na tela **Judicial**, busque por número do processo ou
  nome + tribunal e toque em **monitorar** para ser avisado quando houver
  movimentação nova. É consulta pública (DataJud/CNJ), **não é certidão
  oficial**; nome igual pode ser homônimo.
- **Arquivos:** tudo que ela cria (documentos, planilhas, imagens,
  vídeos, projetos) fica na tela **Arquivos**, com compartilhar/apagar.
- **Corridas:** o ícone de carro abre o analisador: informe valor, km,
  minutos, combustível e consumo para saber se a corrida vale a pena.
- **Modo professora** (Configurações): ela explica passo a passo, em
  linguagem simples, enquanto executa.

### 5. O que depende de internet/servidor

- **Depende de internet:** falar com a IA (chat, agentes, missões),
  pesquisa web, navegador, consulta judicial, mercado, geração de
  imagem e análise de tela/PDF.
- **Funciona offline:** histórico, memória, tarefas, arquivos e
  documentos já salvos, planilhas locais e o analisador de corridas.
  Ordens dadas sem internet entram na **fila** e retomam sozinhas quando
  a conexão voltar — sem executar duas vezes.
- **Servidor:** com ele, a chave fica protegida fora do celular e as
  missões do servidor continuam mesmo com o aplicativo fechado. A
  memória principal e o histórico ficam **no seu celular**.

### 6. Segurança (resumo)

- Nenhuma chave de API dentro do APK; a do Gemini mora só no servidor.
- Token e chave manual ficam criptografados no aparelho.
- Pagamento, publicação, exclusão importante e compartilhamento de
  dados privados **sempre** pedem a sua autorização antes.
- Senhas, códigos e dados bancários nunca são pedidos nem digitados
  pela BBS IA. CAPTCHA nunca é contornado.

## Servidor (backend) e hospedagem gratuita

A pasta [`backend/`](backend/) traz o servidor Node.js sem dependências:
proxy do Gemini (chave só lá), token pessoal, rate limit, logs sem
segredos, fila de missões, memória operacional e sincronização. O arquivo
[`render.yaml`](render.yaml) na raiz implanta tudo no **plano gratuito do
Render** (passo a passo, limites do free — hibernação e disco efêmero —,
backup/atualização/recuperação em [`backend/README.md`](backend/README.md)).

Notificações push via Firebase (FCM) **não** estão implementadas: exigem
um projeto Firebase do dono. As notificações locais cobrem o uso atual.

## Compilar a partir do código-fonte

Pré-requisitos: JDK 17, Android SDK (API 35) e Gradle 8.7 (o wrapper
baixa sozinho). **Nenhuma chave entra na compilação.**

```bash
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew assembleDebug
# APK em: app/build/outputs/apk/debug/app-debug.apk
```

No GitHub, o Actions compila a cada push na `main` e publica o APK na
**Release v4.0.0** (e como artefato **bbs-ai-apk**), sem receber segredo
algum.

## Segurança

- A chave do Gemini fica **somente no servidor** (variável de ambiente da
  hospedagem). O APK não contém chave alguma — verificado no código e no
  workflow de compilação.
- Token do servidor e chave manual (opcional) são salvos com
  `EncryptedSharedPreferences` e só enviados ao servidor/provedor
  configurado. O servidor exige o token (401 sem ele), limita
  requisições por IP e registra operações sem segredos.
- Nenhuma credencial pessoal existe no código-fonte nem no repositório.
  A única chave no código é a **chave pública oficial do DataJud**,
  publicada pelo CNJ para todos (não é credencial de ninguém).
- O aplicativo só usa HTTPS (`usesCleartextTraffic=false`).
- Ações sensíveis exigem a confirmação do dono antes de executar.
- Controle da tela e captura de tela só funcionam com autorização
  explícita do dono (acessibilidade ativada manualmente; consentimento
  do Android a cada captura).

## Estrutura do projeto

```
app/src/main/java/com/bbs/ai/
  MainActivity.kt          Chat, Missões, Agentes, Judicial, Arquivos +
                           conversas/tarefas/corridas/permissões/config.
  BbsAiApp.kt              Monta as peças (banco, agente, ferramentas, voz)
  accessibility/           Serviço de acessibilidade (controle da tela, opt-in)
  browser/                 Navegador WebView automatizável + scripts
  missions/                Missões (worker/executor/notificações/boot) +
                           monitoramento judicial periódico
  vision/                  Captura de tela com consentimento (MediaProjection)
  data/
    api/                   Cliente OpenAI-compatível (ferramentas + visão)
    backend/               Comunicação com o servidor (token pessoal)
    db/                    Room v4: + processos monitorados e aprendizado
    judicial/              Cliente DataJud (CNJ)
    offline/               Conectividade e retomada ao reconectar
    memory/                Memória persistente sobre o Room
    prefs/                 Configurações criptografadas + limites
    repository/            Conversas, tarefas, missões, judicial, aprendizado
  domain/
    agents/                Motor do agente, prompt, 20 especialistas
    judicial/              CNJ, tribunais, parser DataJud, relatório
    docs/                  CSV/XLSX/DOCX/ZIP sem biblioteca nova
    finance/               Dólar/B3: leitura e médias
    learning/              Estatísticas e lições
    missions/              Lógica de missões (estados, classificação, retomada)
    ride/                  Analisador de corridas (cálculo puro)
    tools/                 45 ferramentas reais
    model/                 Modelos de domínio
  ui/                      Compose: chat, missões, agentes, judicial,
                           arquivos, corridas, permissões, configurações
  voice/                   Fala, síntese e exportação de narração (pt-BR)
backend/                   Servidor (Node, sem dependências) + teste local
render.yaml                Implantação gratuita no Render (Blueprint)
```

## Limitações honestas

- Missões em segundo plano executam no aparelho: sem internet elas
  esperam; "parada forçada" e restrições agressivas de bateria da MIUI
  podem interromper até você reabrir/liberar. Etapas de tela precisam
  do aparelho ativo e, no navegador/captura, de você presente.
- O servidor está pronto para o Render gratuito, mas só existe de
  verdade **depois da implantação na conta do dono**; no plano free ele
  hiberna sem uso (primeira resposta lenta) e o disco é efêmero (a
  memória principal fica no celular). FCM não implementado; **modelo de
  IA offline não implementado**.
- Judicial: só metadados públicos do DataJud (pode estar desatualizado,
  nem sempre traz partes, não é certidão oficial; termo da API pública:
  fins legais e não comerciais).
- Imagem depende de serviço gratuito de terceiros; vídeo é apresentação
  com imagens+legendas gerada no aparelho. Mercado depende de fontes
  gratuitas que podem limitar/exigir token. Compilar APK no celular não
  é viável (projetos saem em ZIP).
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

Classificação completa, capacidade por capacidade, com evidências:
ver `BUILD_REPORT.md`.

## Licença

Projeto pessoal BBS. Todos os direitos reservados.
