# BBS IA

IA pessoal autônoma e executora do projeto BBS — aplicativo Android nativo
em Kotlin, em português brasileiro.

> **Versão 2.0.0** — a BBS IA não é só um chat: ela recebe ordens em
> português, planeja, **executa tarefas de verdade com ferramentas**
> (internet, arquivos, aplicativos, memória, tarefas e — se você ativar —
> o controle da tela do aparelho), mostra cada passo num painel de
> execução e pede a sua autorização antes de qualquer ação sensível.
> Nada de chave de API fixada no código: você digita a sua chave dentro
> do aplicativo, e ela fica criptografada no aparelho.

## O que ela faz

### Núcleo inteligente (Etapa 1)
- **Conversa** em português, com histórico salvo no aparelho (Room).
- **Ciclo de agente com ferramentas** (function calling no padrão OpenAI):
  o modelo decide qual ferramenta usar, vê o resultado e continua até
  concluir ou travar — sem você precisar clicar em cada etapa.
- **Painel de execução** na tela: o que ela entendeu, o plano, o que está
  executando, resultados, problemas e o que precisa da sua autorização.
  Botão **Parar** interrompe a execução a qualquer momento.
- **Memória persistente**: projetos, decisões, preferências e fatos ficam
  salvos e são recuperados nas próximas conversas.
- **Gerenciador de tarefas**: trabalhos registrados com status
  (pendente, em andamento, concluída, bloqueada, cancelada) e andamento,
  na tela de tarefas (ícone de lista no topo).
- **Registro de execução**: cada passo fica gravado no banco do aparelho,
  para continuidade entre sessões.

### Ferramentas de execução (Etapa 2)
- **Internet**: buscar na web (DuckDuckGo, grátis e sem chave) e ler o
  conteúdo de páginas; abrir links no navegador.
- **Arquivos e documentos**: listar, ler e escrever arquivos de texto/Markdown
  na pasta própria do app; **criar PDF** formatado; compartilhar arquivo
  ou texto (sempre com a sua confirmação).
- **Aplicativos**: listar os apps instalados, abrir aplicativo pelo nome,
  abrir o discador com um número preenchido (ela nunca liga sozinha).
- **Memória e tarefas**: salvar/buscar/apagar memórias; criar, atualizar
  e listar tarefas.
- **Verificação e recuperação**: se uma ferramenta falha, o erro volta
  para o modelo, que tenta outro caminho; após falhas seguidas ela para
  e relata onde travou, sem inventar resultado.

### Android: voz e controle do aparelho (Etapa 3)
- **Comando de voz** em português (botão de microfone): o texto reconhecido
  aparece no campo para você conferir antes de enviar.
- **Resposta por voz** opcional (Configurações) e botão de ouvir em cada
  resposta.
- **Controle da tela via Acessibilidade** (opcional, desligado por padrão):
  depois que **você** ativar em Configurações do Android > Acessibilidade >
  "BBS IA — controle do aparelho", ela consegue ler o que está na tela e,
  com a sua confirmação, tocar, digitar e rolar em outros aplicativos.
  A tela de **Permissões** (ícone de escudo no topo) explica tudo e mostra
  o estado atual.
- **Tela de permissões**: acessibilidade, microfone e chave de API,
  com explicação simples e atalhos para as configurações certas.

### Segurança e autorização
Antes de ações sensíveis — tocar/digitar na tela, compartilhar conteúdo,
apagar memória, sobrescrever arquivo — o aplicativo **para e pede a sua
confirmação**, com três opções: confirmar uma vez, permitir durante
aquela tarefa, ou cancelar. Pagamentos, contratações, gastos, exclusões
importantes e compartilhamento de dados privados nunca são feitos sem
você autorizar. Senhas, códigos e dados bancários **nunca** são pedidos
nem digitados pela BBS IA.

## Configurar o cérebro (provedor de IA)

A BBS IA pensa usando o provedor que você configurar em **Configurações**
(ícone de engrenagem). Qualquer serviço compatível com o padrão OpenAI
Chat Completions funciona. Para ela **executar** tarefas, o modelo precisa
suportar ferramentas (function calling); se não suportar, ela avisa e
responde só com conversa.

Opções gratuitas ou baratas (crie a conta e pegue a chave no site do provedor):

| Provedor | Endereço base (base URL) | Modelo sugerido | Chave |
|---|---|---|---|
| **Groq** (grátis) | `https://api.groq.com/openai/v1` | `llama-3.3-70b-versatile` | console.groq.com |
| **Google Gemini** (grátis no AI Studio) | `https://generativelanguage.googleapis.com/v1beta/openai/` | `gemini-2.5-flash` | aistudio.google.com |
| **OpenRouter** (modelos `:free`) | `https://openrouter.ai/api/v1` | `meta-llama/llama-3.3-70b-instruct:free` | openrouter.ai |
| **Cerebras** (grátis) | `https://api.cerebras.ai/v1` | `llama-3.3-70b` | cloud.cerebras.ai |
| **OpenAI** (pago) | `https://api.openai.com/v1` | `gpt-4o-mini` | platform.openai.com |

O padrão já vem preenchido com a Groq (grátis): basta colar a sua chave e
tocar em **Testar conexão**, depois **Salvar**. Planos gratuitos têm limites
de uso; se o limite acabar, a BBS IA mostra o erro em português e você pode
trocar de provedor nas Configurações.

## Instalar o aplicativo

O APK é gerado automaticamente pelo GitHub Actions a cada envio para a
branch `main` (artefato **bbs-ai-apk**). Baixe o APK, abra no celular e
autorize a instalação quando o Android perguntar. Requer Android 8.0 ou
mais novo (testado para o Xiaomi 12S, Android 15).

Ao abrir pela primeira vez:
1. Vá em **Configurações** (engrenagem), cole a chave de API e salve.
2. Volte à conversa e dê uma ordem, por exemplo: *"pesquise o preço do
   dólar hoje e salve um resumo em arquivo"*.
3. Para comando de voz, toque no microfone e autorize.
4. Para ela controlar outros aplicativos, abra **Permissões** (escudo) e
   siga o passo a passo da acessibilidade.

## Compilar a partir do código-fonte

Pré-requisitos: JDK 17, Android SDK (API 35) e Gradle 8.7 (o wrapper baixa
sozinho).

```bash
export ANDROID_HOME=$HOME/Android/Sdk
./gradlew assembleDebug
# APK em: app/build/outputs/apk/debug/app-debug.apk
```

## Segurança

- A chave de API é salva com `EncryptedSharedPreferences` (AndroidX Security)
  e nunca sai do aparelho, exceto para o provedor configurado.
- Nenhuma credencial existe no código-fonte nem no repositório.
- O aplicativo só usa HTTPS (`usesCleartextTraffic=false`).
- Ações sensíveis exigem a confirmação do dono na tela, antes de executar.
- O controle da tela (acessibilidade) vem desligado e só funciona se o
  dono ativar manualmente nas configurações do Android.

## Estrutura do projeto

```
app/src/main/java/com/bbs/ai/
  MainActivity.kt          Telas: conversa, conversas, tarefas, permissões, configurações
  BbsAiApp.kt              Monta as peças (banco, agente, ferramentas, voz)
  accessibility/           Serviço de acessibilidade (controle da tela, opt-in)
  data/
    api/                   Cliente OpenAI-compatível com ferramentas (OkHttp)
    db/                    Room: conversas, mensagens, memórias, tarefas, registro
    memory/                Memória persistente sobre o Room
    prefs/                 Configurações + chave criptografada
    repository/            Conversas e tarefas/registro
  domain/
    agents/                Ciclo do agente, eventos, prompt do sistema
    memory/                Interface de memória
    tools/                 Ferramentas: web, arquivos/PDF, apps, memória,
                           tarefas, tela (acessibilidade)
    model/                 Modelos de domínio
  ui/                      Compose: conversa + painel de execução, tarefas,
                           permissões, configurações
  voice/                   Reconhecimento de fala e síntese de voz (pt-BR)
```

## Limitações honestas

- O controle da tela só existe depois que você ativa a acessibilidade, e
  alguns aplicativos bloqueiam leitura/toque por segurança (bancos, por
  exemplo). A BBS IA relata quando não consegue, sem fingir que fez.
- A busca na web usa o DuckDuckGo sem chave: é gratuita, mas pode falhar
  ou limitar em uso intenso. A leitura de páginas extrai o texto principal;
  páginas que exigem login ou muito JavaScript podem vir incompletas.
- Não há navegador automatizado embutido: para agir dentro de sites, ela
  usa a leitura de páginas e, com acessibilidade ativada, o navegador do
  aparelho.
- Modelos gratuitos variam em qualidade de planejamento e uso de
  ferramentas; modelos maiores executam melhor.
- O PDF gerado é simples (título + texto paginado), sem imagens ou tabelas.

## Próximos passos planejados

- Agentes especializados (pesquisa, conteúdo, programação, negócios).
- Navegador automatizado embutido para tarefas web mais profundas.
- Imagens e documentos anexados à conversa.
- Integrações oficiais (e-mail, calendário, redes sociais) com autorização.

Detalhes de construção e validação: ver `BUILD_REPORT.md`.

## Licença

Projeto pessoal BBS. Todos os direitos reservados.
