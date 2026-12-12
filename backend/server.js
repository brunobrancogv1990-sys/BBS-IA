// BBS IA — servidor (backend) para hospedagem gratuita (Render)
//
// Serviço sem dependências externas (só Node.js >= 18):
// - PROXY de chat compatível com OpenAI: POST /v1/chat/completions
//   injeta a chave do Gemini (que fica SÓ aqui, nunca no APK) e
//   repassa ao provedor, incluindo tool calling e streaming;
// - autenticação por token pessoal (BBS_ACCESS_TOKEN): sem token, 401;
// - rate limit simples por IP e logs de operações sem segredos;
// - fila de missões em segundo plano no servidor (agente com
//   ferramentas web/memória), memória e sincronização com o app;
// - persistência em arquivo JSON + retomada após reinício.
//
// Variáveis de ambiente (ver backend/README.md):
//   PORT              porta HTTP (o Render injeta; padrão 3000)
//   GEMINI_API_KEY    chave do Google Gemini — OBRIGATÓRIA, só aqui
//   BBS_ACCESS_TOKEN  token pessoal do Bruno — OBRIGATÓRIO
//   BBS_AI_BASE_URL   provedor (padrão: Gemini compatível com OpenAI)
//   BBS_AI_MODEL      modelo das missões no servidor
//   BBS_DATA_FILE     arquivo de persistência (padrão ./data.json)
// Legado aceito: BBS_AI_API_KEY no lugar de GEMINI_API_KEY.
//
// ATENÇÃO (plano gratuito do Render): o disco é EFÊMERO — o arquivo
// JSON pode ser apagado em reinícios/implantações. A memória principal
// e o histórico ficam no celular (Room); o servidor guarda fila e
// estado operacional das missões. Ver README para backup/recuperação.

import { createServer } from "node:http";
import { readFileSync, writeFileSync, existsSync } from "node:fs";
import { timingSafeEqual } from "node:crypto";
import { Readable } from "node:stream";

const PORT = Number(process.env.PORT || 3000);
const BASE_URL = (process.env.BBS_AI_BASE_URL ||
  "https://generativelanguage.googleapis.com/v1beta/openai").replace(/\/$/, "");
const MODEL = process.env.BBS_AI_MODEL || "gemini-3.5-flash-lite";
const API_KEY = process.env.GEMINI_API_KEY || process.env.BBS_AI_API_KEY || "";
const ACCESS_TOKEN = process.env.BBS_ACCESS_TOKEN || "";
const DATA_FILE = process.env.BBS_DATA_FILE ||
  (process.env.VERCEL ? "/tmp/bbs-ia-data.json"
    : new URL("./data.json", import.meta.url).pathname);
const MAX_BODY_BYTES = 12 * 1024 * 1024; // imagens de visão em base64

// ---------------------------------------------------------------------------
// Logs de operações (nunca registram segredos, corpos ou cabeçalhos)
// ---------------------------------------------------------------------------

function logOperation(method, path, status, startedAt, ip) {
  const ms = Date.now() - startedAt;
  console.log(`${new Date().toISOString()} ${method} ${path} ${status} ${ms}ms ip=${ip}`);
}

// ---------------------------------------------------------------------------
// Autenticação por token pessoal + rate limit simples por IP
// ---------------------------------------------------------------------------

function isAuthorized(req) {
  if (!ACCESS_TOKEN) return false; // sem token configurado: fecha tudo
  const header = req.headers.authorization || "";
  const presented = header.startsWith("Bearer ") ? header.slice(7) : "";
  if (!presented || presented.length !== ACCESS_TOKEN.length) return false;
  return timingSafeEqual(Buffer.from(presented), Buffer.from(ACCESS_TOKEN));
}

const RATE_WINDOW_MS = 60_000;
const RATE_LIMITS = { chat: 30, geral: 180 }; // requisições por minuto/IP
const rateBuckets = new Map(); // ip -> { chat: [ts], geral: [ts] }

function rateLimited(ip, kind) {
  const now = Date.now();
  let bucket = rateBuckets.get(ip);
  if (!bucket) {
    bucket = { chat: [], geral: [] };
    rateBuckets.set(ip, bucket);
  }
  for (const key of Object.keys(bucket)) {
    bucket[key] = bucket[key].filter((ts) => now - ts < RATE_WINDOW_MS);
  }
  if (bucket[kind].length >= RATE_LIMITS[kind]) return true;
  bucket[kind].push(now);
  if (kind === "chat") bucket.geral.push(now);
  return false;
}

// ---------------------------------------------------------------------------
// Persistência simples em arquivo JSON (missões + memória operacional)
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
  // Gravação imediata: se o servidor cair, nenhuma etapa se perde
  // (dentro dos limites do disco efêmero do plano gratuito).
  try {
    writeFileSync(DATA_FILE, JSON.stringify(store, null, 2));
  } catch {
    // Hospedagem serverless (Vercel): disco efêmero/somente leitura.
    // O estado vive na instância; a memória principal fica no celular.
  }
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
      signal: AbortSignal.timeout(20000),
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
      signal: AbortSignal.timeout(20000),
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
      signal: AbortSignal.timeout(50000),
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
      "O servidor está sem a chave do Gemini (variável GEMINI_API_KEY). " +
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
// HTTP: utilidades
// ---------------------------------------------------------------------------

function sendJson(res, status, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  res.end(body);
  return status;
}

function readRawBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on("data", (chunk) => {
      size += chunk.length;
      if (size > MAX_BODY_BYTES) {
        reject(Object.assign(new Error("Corpo grande demais."), { status: 413 }));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => resolve(Buffer.concat(chunks).toString("utf8")));
    req.on("error", reject);
  });
}

async function readJsonBody(req) {
  const raw = await readRawBody(req);
  try { return raw ? JSON.parse(raw) : {}; } catch { return {}; }
}

// ---------------------------------------------------------------------------
// Proxy de chat: a chave do Gemini é injetada aqui e nunca sai do servidor
// ---------------------------------------------------------------------------

async function proxyChatCompletions(req, res) {
  if (!API_KEY) {
    return sendJson(res, 503, {
      error: { message: "Servidor sem a chave do Gemini (GEMINI_API_KEY). Configure na hospedagem." },
    });
  }
  const raw = await readRawBody(req);
  let payload;
  try { payload = JSON.parse(raw || "{}"); } catch {
    return sendJson(res, 400, { error: { message: "JSON inválido." } });
  }
  if (!Array.isArray(payload.messages) || payload.messages.length === 0) {
    return sendJson(res, 400, { error: { message: "Informe as mensagens (messages)." } });
  }
  // O modelo pode vir do app; sem modelo, usa o padrão do servidor.
  if (!payload.model) payload.model = MODEL;

  const upstream = await fetch(BASE_URL + "/chat/completions", {
      signal: AbortSignal.timeout(50000),
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: "Bearer " + API_KEY,
    },
    body: JSON.stringify(payload),
  });

  if (payload.stream === true && upstream.ok && upstream.body) {
    // Streaming (SSE) repassado sem buffer, sem dependências.
    res.writeHead(200, {
      "Content-Type": "text/event-stream; charset=utf-8",
      "Cache-Control": "no-cache",
      Connection: "keep-alive",
    });
    await new Promise((resolve, reject) => {
      const stream = Readable.fromWeb(upstream.body);
      stream.on("error", reject);
      res.on("close", () => { stream.destroy(); resolve(); });
      stream.pipe(res);
      stream.on("end", resolve);
    });
    return 200;
  }

  const text = await upstream.text();
  res.writeHead(upstream.status, {
    "Content-Type": upstream.headers.get("content-type") || "application/json; charset=utf-8",
  });
  res.end(text);
  return upstream.status;
}

async function proxyModels(res) {
  if (!API_KEY) {
    return sendJson(res, 503, {
      error: { message: "Servidor sem a chave do Gemini (GEMINI_API_KEY). Configure na hospedagem." },
    });
  }
  const upstream = await fetch(BASE_URL + "/models", {
      signal: AbortSignal.timeout(50000),
    headers: { Authorization: "Bearer " + API_KEY },
  });
  const text = await upstream.text();
  res.writeHead(upstream.status, {
    "Content-Type": upstream.headers.get("content-type") || "application/json; charset=utf-8",
  });
  res.end(text);
  return upstream.status;
}

// ---------------------------------------------------------------------------
// API REST
// ---------------------------------------------------------------------------

async function requestHandler(req, res) {
  const startedAt = Date.now();
  const ip = (req.headers["x-forwarded-for"] || req.socket?.remoteAddress || "?")
    .toString().split(",")[0].trim();
  const url = new URL(req.url, "http://localhost");
  // Na Vercel, o rewrite entrega a rota original em ?__path=/rota.
  const path = url.searchParams.get("__path") || url.pathname;
  let status = 500;
  try {
    status = await handle(req, res, path, ip);
  } catch (error) {
    status = error.status || 500;
    if (!res.headersSent) {
      sendJson(res, status, { error: { message: "Erro no servidor: " + error.message } });
    } else {
      res.end();
    }
  } finally {
    logOperation(req.method, path, status, startedAt, ip);
  }
}

// Vercel (serverless): a função em api/index.js usa este handler.
export default requestHandler;

async function handle(req, res, path, ip) {
  // Saúde pública mínima (para o Render e para testar se acordou):
  // não expõe segredo algum.
  if (req.method === "GET" && path === "/health") {
    return sendJson(res, 200, {
      ok: true,
      service: "bbs-ia-backend",
      model: MODEL,
      hasApiKey: Boolean(API_KEY),
      hasAccessToken: Boolean(ACCESS_TOKEN),
      missions: Object.keys(store.missions).length,
    });
  }

  // Daqui em diante: só com o token pessoal do Bruno.
  if (!isAuthorized(req)) {
    return sendJson(res, 401, {
      error: { message: "Não autorizado: token pessoal ausente ou inválido." },
    });
  }
  const isChat = req.method === "POST" && path === "/v1/chat/completions";
  if (rateLimited(ip, isChat ? "chat" : "geral")) {
    return sendJson(res, 429, {
      error: { message: "Muitas requisições. Aguarde um minuto e tente novamente." },
    });
  }

  if (isChat) return proxyChatCompletions(req, res);
  if (req.method === "GET" && path === "/v1/models") return proxyModels(res);

  if (req.method === "GET" && path === "/missions") {
    return sendJson(res, 200, { missions: Object.values(store.missions) });
  }

  if (req.method === "POST" && path === "/missions") {
    const body = await readJsonBody(req);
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
    const body = await readJsonBody(req);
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
}

if (!process.env.VERCEL) {
  createServer(requestHandler).listen(PORT, () => {
    console.log("BBS IA backend ouvindo na porta " + PORT +
    " (chave do Gemini: " + (API_KEY ? "configurada" : "AUSENTE") +
      "; token pessoal: " + (ACCESS_TOKEN ? "configurado" : "AUSENTE") + ")");
    // Retoma missões pendentes após reinício.
    for (const mission of Object.values(store.missions)) {
      if (mission.status === "pendente" && mission.source !== "android") {
        enqueue(mission.id);
      }
    }
  });
}
