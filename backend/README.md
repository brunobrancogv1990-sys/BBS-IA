# BBS IA — servidor (backend)

Servidor da BBS IA em Node.js **sem dependências externas** (só Node ≥ 18).
É aqui — e **somente aqui** — que a chave do Google Gemini fica guardada.
O aplicativo (APK) nunca contém a chave: ele fala com este servidor usando
um **token pessoal** do Bruno.

O que o servidor faz:

- **Proxy de chat** compatível com OpenAI (`POST /v1/chat/completions`):
  injeta a chave do Gemini e repassa ao provedor, incluindo *tool calling*
  (ferramentas dos 20 agentes) e *streaming* (SSE). Também `GET /v1/models`.
- **Autenticação** por token pessoal (`BBS_ACCESS_TOKEN`): sem token ou com
  token errado, a resposta é **401**. Comparação em tempo constante.
- **Rate limit** simples por IP: 30 requisições de chat/minuto e
  180 requisições gerais/minuto (acima disso, **429**).
- **Logs de operações** (data, método, rota, status, duração, IP) —
  nunca registram segredos, cabeçalhos ou corpos.
- **Fila de missões** em segundo plano no servidor (agente com busca/leitura
  web e memória), **sincronização** com o aplicativo e **retomada** após
  reinício, com persistência em arquivo JSON.

## Implantação gratuita no Render (passo a passo)

Pré-requisitos: conta gratuita no [Render](https://render.com) (login com o
GitHub do Bruno) e o repositório `BBS-IA` no GitHub com o arquivo
`render.yaml` na raiz (já está neste projeto).

1. No Render: **New → Blueprint**.
2. Conecte o repositório **BBS-IA**. O Render lê o `render.yaml` e propõe o
   serviço **bbs-ia-backend** (plano **free**, pasta `backend`,
   `node server.js`).
3. Na tela de variáveis, o Render pede os dois segredos marcados
   `sync: false`:
   - `GEMINI_API_KEY` — a chave gratuita do Gemini (Google AI Studio).
   - `BBS_ACCESS_TOKEN` — um token longo e aleatório criado para o Bruno
     (é a senha pessoal do servidor; o mesmo valor vai no aplicativo).
4. Clique em **Apply/Deploy** e aguarde o serviço ficar **Live**.
5. Teste no navegador: `https://bbs-ia-backend.onrender.com/health`
   (o endereço exato aparece no painel do Render). Deve responder
   `{"ok":true,...,"hasApiKey":true,"hasAccessToken":true}`.
6. No aplicativo: **Configurações → Servidor da BBS IA** = o endereço do
   Render; **Token pessoal do servidor** = o mesmo `BBS_ACCESS_TOKEN`.
   Toque em **Salvar** e **Testar conexão**.

Nenhum cartão é necessário no plano gratuito e nada é cobrado
automaticamente. Não contrate plano pago sem autorização expressa do Bruno.

## Limites honestos do plano gratuito do Render

- **Hibernação:** sem uso por alguns minutos, o serviço dorme. A primeira
  requisição depois disso pode demorar **dezenas de segundos** para acordar
  (o aplicativo pode mostrar espera na primeira mensagem do dia). Isso é
  normal no plano free.
- **Disco efêmero:** o arquivo JSON (`data.json`) pode ser apagado em
  reinícios e novas implantações. Por isso a **memória principal, o
  histórico e as missões ficam no celular** (banco Room do aplicativo);
  o servidor guarda apenas a **fila e o estado operacional** das missões
  que rodam nele. Se o servidor reiniciar, missões do servidor podem
  precisar ser recriadas — nada do celular se perde.
- **Cota gratuita mensal** de horas do Render e **limites gratuitos do
  Gemini** (requisições por minuto/dia) continuam valendo; ao estourar, o
  provedor responde erro (ex.: 429) e a BBS IA avisa com clareza.
- Sem domínio próprio nem disco persistente no free (são recursos pagos —
  ver relatório de custos no `BUILD_REPORT.md` da raiz).

## Variáveis de ambiente

| Variável | Obrigatória | Para quê |
|---|---|---|
| `GEMINI_API_KEY` | **Sim** | Chave do Google Gemini. Só no servidor. |
| `BBS_ACCESS_TOKEN` | **Sim** | Token pessoal que o aplicativo apresenta. Sem ele, tudo responde 401. |
| `PORT` | Não | Porta HTTP. O Render injeta a dele; localmente o padrão é 3000. |
| `BBS_AI_MODEL` | Não | Modelo das missões no servidor (padrão `gemini-3.5-flash-lite`). |
| `BBS_AI_BASE_URL` | Não | Provedor compatível com OpenAI (padrão: Gemini). Trocar aqui migra de provedor sem mexer no app. |
| `BBS_DATA_FILE` | Não | Arquivo JSON de persistência (padrão `./data.json`). |

Legado: `BBS_AI_API_KEY` ainda é aceita no lugar de `GEMINI_API_KEY`.

## API (todas exigem `Authorization: Bearer <BBS_ACCESS_TOKEN>`, exceto `/health`)

| Rota | O que faz |
|---|---|
| `GET /health` | Saúde pública mínima (sem segredos). |
| `POST /v1/chat/completions` | Proxy de chat (tool calling + streaming). |
| `GET /v1/models` | Proxy da lista de modelos. |
| `POST /missions` | Cria missão na fila do servidor. |
| `GET /missions` / `GET /missions/:id` | Lista / detalhe das missões. |
| `POST /missions/:id/sync` | Espelho do estado vindo do aplicativo. |
| `POST /missions/:id/pause\|resume\|cancel` | Pausar / retomar / cancelar. |
| `GET /memory` | Memória operacional do servidor. |

## Rodar e testar localmente

```bash
cd backend
GEMINI_API_KEY=<chave> BBS_ACCESS_TOKEN=<token> node server.js
# teste automatizado com provedor simulado (19 verificações):
node test-local.mjs
```

O teste sobe um provedor falso local e verifica: health sem vazar segredos,
401 sem token/com token errado, proxy injetando a chave do Gemini (não o
token), tool calling, streaming, missão executando com ferramenta, sync,
pause/cancel, rate limit 429 e persistência após reiniciar.

## Backup, atualização e recuperação

- **Backup:** o que importa está no celular (histórico, memória, missões) e
  no GitHub (código). Os segredos ficam no painel do Render
  (**Environment**) — guarde cópia do token em local seguro. O `data.json`
  do servidor é operacional e descartável por desenho.
- **Atualização:** push na branch `main` do GitHub → o Render implanta a
  nova versão automaticamente (se o *auto-deploy* estiver ligado) e o
  GitHub Actions compila o APK. Variáveis e segredos não são apagados.
- **Recuperação:** se o serviço cair ou o disco for limpo, basta
  **Manual Deploy → Deploy latest commit** no Render; confira `/health` e
  teste a conexão no aplicativo. Se o token vazar, troque
  `BBS_ACCESS_TOKEN` no Render **e** no aplicativo (o antigo para de valer
  na hora). Se a chave do Gemini vazar, gere outra no AI Studio e troque
  `GEMINI_API_KEY` no Render — o aplicativo não muda.
- **Migração:** o servidor é Node puro, sem dependências e sem amarra com o
  Render: roda igual em qualquer hospedagem Node (Oracle/Google free tier,
  VPS etc.) só com as variáveis acima. Trocar de provedor de IA é trocar
  `BBS_AI_BASE_URL`/`BBS_AI_MODEL`/`GEMINI_API_KEY`.
