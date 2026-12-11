// BBS IA — servidor de missões (backend opcional)
//
// Serviço mínimo, sem dependências externas (só Node.js >= 18):
// - fila de missões com execução em segundo plano no servidor;
// - agente com ferramentas (busca/leitura web) via API compatível
//   com o padrão OpenAI Chat Completions;
// - memória e progresso persistidos em arquivo JSON;
// - retomada: missões interrompidas voltam para a fila ao reiniciar;
// - API REST para o aplicativo Android sincronizar e acompanhar.
//
// IMPORTANTE: este código é entregue pronto, mas NÃO está hospedado.
// Para a nuvem funcionar de verdade, o Bruno precisa hospedar este
// serviço numa conta dele (ver README.md desta pasta) e colar o
// endereço em Configurações > Servidor da BBS IA no aplicativo.
// Sem isso, o aplicativo trabalha somente local, em segundo plano
// no próprio aparelho — nenhuma nuvem é fingida.
//
// Variáveis de ambiente:
//   PORT            porta HTTP (padrão 3000)
//   BBS_AI_BASE_URL endereço do provedor (padrão Groq)
//   BBS_AI_MODEL    modelo (padrão llama-3.3-70b-versatile)
//   BBS_AI_API_KEY  chave do provedor (obrigatória para executar)
//   BBS_DATA_FILE   arquivo de persistência (padrão ./data.json)

import { createServer } from "node:http";
import { readFileSync, writeFileSync, existsSync } from "node:fs";

const PORT = Number(process.env.PORT || 3000);
const BASE_URL = (process.env.BBS_AI_BASE_URL || "https://api.groq.com/openai/v1").replace(/\/$/, "");
const MODEL = process.env.BBS_AI_MODEL || "llama-3.3-70b-versatile";
const API_KEY = process.env.BBS_AI_API_KEY || "";
const DATA_FILE = process.env.BBS_DATA_FILE || new URL("./data.json", import.meta.url).pathname;

// ---------------------------------------------------------------------------
// Persistência simples em arquivo JSON (missões + memória)
// ---------------------------------------------------------------------------

function loadStore() {
  if (existsSync(DATA_FILE)) {
    try {
      const parsed = JSON.parse(readFileSync(DATA_FILE, "utf8"));
      return { missions: parsed.missions || {}, memory: parsed.memory || {} };
    } catch {
      // arquivo corrompido: começa limpo sem derrubar o serviço
    }
  }
  return { missions: {}, memory: {} };
}

const store = loadStore();
function saveStore() {
  // Gravação imediata: se o servidor cair, nenhuma etapa se perde.
  writeFileSync(DATA_FILE, JSON.stringify(store, null, 2));
}

// Retomada: missão que estava executando quando o servidor parou
// volta para a fila (o andamento/etapas já feitos são preservados).
for (const mission of Object.values(store.missions)) {
  if (mission.status === "executando") {
    mission.status = "pendente";
    mission.progress = "Servidor reiniciado; retomando do ponto salvo.";
  }
}
saveStore();

// ---------------------------------------------------------------------------
// Ferramentas do agente no servidor (somente as que não dependem do aparelho)
// ---------------------------------------------------------------------------

const TOOLS = [
  {
    type: "function",
    function: {
      name: "buscar_na_web",
      description: "Busca na internet e devolve os principais resultados.",
      parameters: {
        type: "object",
        properties: { consulta: { type: "string" } },
        required: ["consulta"],
      },
    },
  },
  {
    type: "function",
    function: {
      name: "ler_pagina_web",
      description: "Abre uma página pelo endereço e devolve o texto dela.",
      parameters: {
        type: "object",
        properties: { url: { type: "string" } },
        required: ["url"],
      },
    },
  },
  {
    type: "function",
    function: {
      name: "salvar_memoria",
      description: "Guarda um fato durável (preferência, projeto, decisão).",
      parameters: {
        type: "object",
        properties: {
          chave: { type: "string" },
          valor: { type: "string" },
        },
        required: ["chave", "valor"],
      },
    },
  },
  {
    type: "function",
    function: {
      name: "buscar_memoria",
      description: "Consulta fatos guardados na memória.",
      parameters: {
        type: "object",
        properties: { termo: { type: "string" } },
        required: ["termo"],
      },
    },
  },
];

function htmlToText(html) {
  return html
    .replace(/<script[\s\S]*?<\/script>/gi, " ")
    .replace(/<style[\s\S]*?<\/style>/gi, " ")
    .replace(/<[^>]+>/g, " ")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&nbsp;/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

async function runTool(name, args) {
  if (name === "buscar_na_web") {
    const url = "https://html.duckduckgo.com/html/?q=" +
      encodeURIComponent(args.consulta || "") + "&kl=br-pt";
    const res = await fetch(url, {
      headers: { "User-Agent": "Mozilla/5.0 (BBS IA servidor)" },
    });
    if (!res.ok) throw new Error("Busca respondeu HTTP " + res.status);
    const html = await res.text();
    const results = [];
    const regex = /<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/g;
    let match;
    while ((match = regex.exec(html)) !== null && results.length < 8) {
      results.push("- " + htmlToText(match[2]) + "\n  " + match[1]);
    }
    return results.length
      ? "Resultados:\n" + results.join("\n")
      : "A busca não retornou resultados legíveis.";
  }
  if (name === "ler_pagina_web") {
    const target = String(args.url || "");
    if (!target.startsWith("https://") && !target.startsWith("http://")) {
      throw new Error("Endereço inválido.");
    }
    const res = await fetch(target, {
      headers: { "User-Agent": "Mozilla/5.0 (BBS IA servidor)" },
      redirect: "follow",
    });
    if (!res.ok) throw new Error("Página respondeu HTTP " + res.status);
    const text = htmlToText(await res.text());
    return ("Fonte: " + target + "\n\n" + text).slice(0, 8000);
  }
  if (name === "salvar_memoria") {
    store.memory[String(args.chave)] = String(args.valor);
    saveStore();
    return "Memória salva: " + args.chave;
  }
  if (name === "buscar_memoria") {
    const term = String(args.termo || "").toLowerCase();
    const found = Object.entries(store.memory)
      .filter(([k, v]) => k.toLowerCase().includes(term) || v.toLowerCase().includes(term))
      .map(([k, v]) => "- " + k + ": " + v);
    return found.length ? found.join("\n") : "Nada encontrado na memória.";
  }
  throw new Error("Ferramenta desconhecida: " + name);
}

// ---------------------------------------------------------------------------
// Executor de missões (fila sequencial)
// ---------------------------------------------------------------------------

const queue = [];
let running = false;

function enqueue(missionId) {
  if (!queue.includes(missionId)) queue.push(missionId);
  processQueue();
}

async function processQueue() {
  if (running) return;
  const missionId = queue.shift();
  if (!missionId) return;
  running = true;
  try {
    await executeMission(missionId);
  } catch (error) {
    const mission = store.missions[missionId];
    if (mission && mission.status === "executando") {
      mission.status = "falhou";
      mission.report = "Erro no servidor: " + error.message;
      mission.updatedAt = Date.now();
      saveStore();
    }
  } finally {
    running = false;
    processQueue();
  }
}

async function callModel(messages) {
  const res = await fetch(BASE_URL + "/chat/completions", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: "Bearer " + API_KEY,
    },
    body: JSON.stringify({
      model: MODEL,
      messages,
      tools: TOOLS,
      tool_choice: "auto",
      temperature: 0.7,
    }),
  });
  const body = await res.json().catch(() => ({}));
  if (!res.ok) {
    const message = body?.error?.message || ("HTTP " + res.status);
    throw new Error("Provedor de IA: " + message);
  }
  return body.choices?.[0]?.message || {};
}

async function executeMission(missionId) {
  const mission = store.missions[missionId];
  if (!mission) return;
  if (["concluida", "falhou", "cancelada", "pausada"].includes(mission.status)) return;

  if (!API_KEY) {
    mission.status = "falhou";
    mission.report =
      "O servidor está sem a chave do provedor (variável BBS_AI_API_KEY). " +
      "Configure a chave na hospedagem e retome a missão.";
    mission.updatedAt = Date.now();
    saveStore();
    return;
  }

  mission.status = "executando";
  mission.progress = "Executando no servidor…";
  mission.updatedAt = Date.now();
  saveStore();

  const doneSteps = (mission.steps || [])
    .map((s) => (s.status === "ok" ? "✓ " : "✗ ") + s.description + " — " + (s.result || ""))
    .join("\n");
  const messages = [
    {
      role: "system",
      content:
        "Você é a BBS IA executando uma missão no servidor, em português. " +
        "Planeje, use as ferramentas, verifique resultados e entregue o " +
        "relatório final. Etapas que exigem o celular do Bruno ou " +
        "autorização (pagamento, publicação, exclusão) devem ser relatadas " +
        "como pendentes, nunca executadas.",
    },
    {
      role: "user",
      content:
        "Objetivo: " + mission.objective +
        (doneSteps ? "\n\nEtapas já feitas (não refaça):\n" + doneSteps + "\n\nContinue daqui." : ""),
    },
  ];

  for (let round = 0; round < 20; round++) {
    if (mission.status === "cancelada" || mission.status === "pausada") {
      mission.progress = "Interrompida pelo usuário; andamento salvo.";
      mission.updatedAt = Date.now();
      saveStore();
      return;
    }
    const message = await callModel(messages);
    const toolCalls = message.tool_calls || [];
    if (!toolCalls.length) {
      mission.status = "concluida";
      mission.progress = "Missão concluída no servidor.";
      mission.report = message.content || "Concluída sem texto do provedor.";
      mission.updatedAt = Date.now();
      saveStore();
      return;
    }
    messages.push(message);
    for (const call of toolCalls) {
      const name = call.function?.name || "";
      let args = {};
      try { args = JSON.parse(call.function?.arguments || "{}"); } catch { /* mantém {} */ }
      let output;
      let ok = true;
      try {
        output = await runTool(name, args);
      } catch (error) {
        ok = false;
        output = "Erro: " + error.message;
      }
      mission.steps = mission.steps || [];
      mission.steps.push({
        description: name,
        kind: "nuvem",
        status: ok ? "ok" : "erro",
        result: String(output).slice(0, 500),
        timestamp: Date.now(),
      });
      mission.progress = "Etapa: " + name;
      mission.updatedAt = Date.now();
      saveStore();
      messages.push({
        role: "tool",
        tool_call_id: call.id,
        content: String(output).slice(0, 6000),
      });
    }
  }

  mission.status = "pausada";
  mission.progress = "Pausada no limite de etapas do servidor; andamento salvo.";
  mission.report = "A missão atingiu o limite de etapas no servidor e pode ser retomada.";
  mission.updatedAt = Date.now();
  saveStore();
}

// ---------------------------------------------------------------------------
// API REST
// ---------------------------------------------------------------------------

function sendJson(res, status, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  res.end(body);
}

function readBody(req) {
  return new Promise((resolve) => {
    let data = "";
    req.on("data", (chunk) => { data += chunk; });
    req.on("end", () => {
      try { resolve(data ? JSON.parse(data) : {}); }
      catch { resolve({}); }
    });
  });
}

const server = createServer(async (req, res) => {
  const url = new URL(req.url, "http://localhost");
  const path = url.pathname;

  if (req.method === "GET" && path === "/health") {
    return sendJson(res, 200, {
      ok: true,
      service: "bbs-ia-backend",
      model: MODEL,
      hasApiKey: Boolean(API_KEY),
      missions: Object.keys(store.missions).length,
    });
  }

  if (req.method === "GET" && path === "/missions") {
    return sendJson(res, 200, { missions: Object.values(store.missions) });
  }

  if (req.method === "POST" && path === "/missions") {
    const body = await readBody(req);
    const objective = String(body.objective || "").trim();
    if (!objective) return sendJson(res, 400, { error: "Informe o objetivo da missão." });
    const id = "srv-" + Date.now();
    store.missions[id] = {
      id,
      objective,
      plan: "",
      status: "pendente",
      progress: "Na fila do servidor.",
      report: "",
      steps: [],
      createdAt: Date.now(),
      updatedAt: Date.now(),
    };
    saveStore();
    enqueue(id);
    return sendJson(res, 201, store.missions[id]);
  }

  const syncMatch = path.match(/^\/missions\/([^/]+)\/sync$/);
  if (req.method === "POST" && syncMatch) {
    // Espelho vindo do aplicativo Android (estado local -> servidor).
    const body = await readBody(req);
    const id = "app-" + decodeURIComponent(syncMatch[1]);
    const existing = store.missions[id] || {};
    store.missions[id] = {
      ...existing,
      id,
      objective: body.objective ?? existing.objective ?? "",
      plan: body.plan ?? existing.plan ?? "",
      status: body.status ?? existing.status ?? "pendente",
      progress: body.progress ?? existing.progress ?? "",
      report: body.report ?? existing.report ?? "",
      steps: Array.isArray(body.steps) ? body.steps : existing.steps || [],
      createdAt: body.createdAt ?? existing.createdAt ?? Date.now(),
      updatedAt: Date.now(),
      source: "android",
    };
    saveStore();
    return sendJson(res, 200, store.missions[id]);
  }

  const missionMatch = path.match(/^\/missions\/([^/]+)$/);
  if (req.method === "GET" && missionMatch) {
    const mission = store.missions[decodeURIComponent(missionMatch[1])];
    if (!mission) return sendJson(res, 404, { error: "Missão não encontrada." });
    return sendJson(res, 200, mission);
  }

  const actionMatch = path.match(/^\/missions\/([^/]+)\/(pause|resume|cancel)$/);
  if (req.method === "POST" && actionMatch) {
    const mission = store.missions[decodeURIComponent(actionMatch[1])];
    if (!mission) return sendJson(res, 404, { error: "Missão não encontrada." });
    const action = actionMatch[2];
    if (action === "pause") mission.status = "pausada";
    if (action === "cancel") mission.status = "cancelada";
    if (action === "resume") {
      mission.status = "pendente";
      enqueue(mission.id);
    }
    mission.updatedAt = Date.now();
    saveStore();
    return sendJson(res, 200, mission);
  }

  if (req.method === "GET" && path === "/memory") {
    return sendJson(res, 200, { memory: store.memory });
  }

  return sendJson(res, 404, { error: "Rota não encontrada." });
});

server.listen(PORT, () => {
  console.log("BBS IA backend ouvindo na porta " + PORT);
  // Retoma missões pendentes após reinício.
  for (const mission of Object.values(store.missions)) {
    if (mission.status === "pendente" && mission.source !== "android") {
      enqueue(mission.id);
    }
  }
});
