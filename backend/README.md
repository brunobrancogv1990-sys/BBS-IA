# BBS IA — servidor de missões (backend)

Serviço opcional que executa missões **na nuvem**: fila de missões,
agente com ferramentas de internet, memória persistente, progresso,
retomada após reinício e API REST para o aplicativo Android sincronizar.

## Situação atual (honesta)

Este código está **pronto e testado localmente, mas NÃO está hospedado**.
Nenhuma nuvem está ativa agora. Para funcionar de verdade, o Bruno
precisa hospedar este serviço numa conta dele e colar o endereço em
**Configurações > Servidor da BBS IA** no aplicativo. Sem isso, as
missões rodam somente no aparelho, em segundo plano (WorkManager) —
o que já cobre fechar o aplicativo, bloquear a tela e reiniciar.

## Como rodar localmente (teste)

Requer Node.js 18 ou mais novo. Sem dependências para instalar.

```bash
cd backend
BBS_AI_API_KEY=sua-chave-groq node server.js
# BBS IA backend ouvindo na porta 3000
curl http://localhost:3000/health
```

## Variáveis de ambiente

| Variável | Padrão | Descrição |
|---|---|---|
| `PORT` | `3000` | Porta HTTP |
| `BBS_AI_BASE_URL` | `https://api.groq.com/openai/v1` | Provedor compatível com OpenAI |
| `BBS_AI_MODEL` | `llama-3.3-70b-versatile` | Modelo com suporte a ferramentas |
| `BBS_AI_API_KEY` | *(vazia)* | Chave do provedor — obrigatória para executar missões |
| `BBS_DATA_FILE` | `./data.json` | Arquivo de persistência (missões + memória) |

A chave fica **somente** nas variáveis de ambiente da hospedagem.
Nunca coloque a chave no código nem no repositório.

## API

| Método e rota | O que faz |
|---|---|
| `GET /health` | Estado do serviço |
| `GET /missions` | Lista as missões |
| `POST /missions` `{objective}` | Cria missão e coloca na fila |
| `GET /missions/:id` | Detalhe de uma missão |
| `POST /missions/:id/pause` | Pausa |
| `POST /missions/:id/resume` | Retoma |
| `POST /missions/:id/cancel` | Cancela |
| `POST /missions/:id/sync` | Espelho do estado vindo do aplicativo Android |
| `GET /memory` | Memória guardada no servidor |

## Opções de hospedagem (avaliar na hora de contratar)

- **Render / Railway / Fly.io**: planos gratuitos ou baratos para um
  serviço Node pequeno; atenção: planos gratuitos podem "dormir" sem
  uso e o disco pode não ser persistente (o `data.json` pode zerar).
- **Oracle Cloud (Always Free)**: máquina virtual gratuita mais
  estável, porém exige cadastro com cartão e mais configuração.
- **Um computador sempre ligado em casa**: custo zero, mas depende da
  energia/internet da casa e de expor o serviço com segurança.

Qualquer contratação exige conta e aprovação do Bruno. Nada foi
contratado automaticamente.

## Limites

- O servidor executa somente etapas que não dependem do aparelho
  (pesquisa, leitura, memória, relatório). Tela, navegador visível,
  captura e compartilhamento continuam no celular.
- A persistência em arquivo JSON é suficiente para uso pessoal;
  para uso maior, trocar por banco de dados de verdade.
- Sem autenticação nesta versão mínima: hospede com endereço não
  divulgado ou atrás de proteção, e não exponha dados sensíveis.
