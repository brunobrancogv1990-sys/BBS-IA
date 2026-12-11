// Teste real do backend da BBS IA com provedor simulado (mock local).
import { createServer } from "node:http";
import { spawn } from "node:child_process";
import { mkdtempSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

let passed = 0, failed = 0;
function check(name, cond, extra = "") {
  if (cond) { passed++; console.log("OK  " + name); }
  else { failed++; console.log("FALHOU  " + name + " " + extra); }
}

// --- Provedor simulado (Gemini compatível com OpenAI) ---
let lastAuth = null;
const mock = createServer((req, res) => {
  lastAuth = req.headers.authorization || null;
  let body = "";
  req.on("data", (c) => (body += c));
  req.on("end", () => {
    if (req.url === "/v1beta/openai/models") {
      res.writeHead(200, { "Content-Type": "application/json" });
      return res.end(JSON.stringify({ data: [{ id: "gemini-2.5-flash" }] }));
    }
    const payload = JSON.parse(body || "{}");
    const last = payload.messages?.[payload.messages.length - 1];
    if (payload.stream) {
      res.writeHead(200, { "Content-Type": "text/event-stream" });
      res.write('data: {"choices":[{"delta":{"content":"Oi"}}]}\n\n');
      res.write('data: {"choices":[{"delta":{"content":"!"}}]}\n\n');
      return res.end("data: [DONE]\n\n");
    }
    // Missão do servidor: pede ferramenta uma vez, depois conclui.
    if (payload.tools && last?.role === "user") {
      res.writeHead(200, { "Content-Type": "application/json" });
      return res.end(JSON.stringify({ choices: [{ message: {
        role: "assistant", content: null,
        tool_calls: [{ id: "c1", type: "function",
          function: { name: "salvar_memoria",
            arguments: JSON.stringify({ chave: "teste", valor: "funcionou" }) } }],
      }, finish_reason: "tool_calls" }] }));
    }
    res.writeHead(200, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ choices: [{ message: {
      role: "assistant",
      content: "Resposta do provedor simulado.",
    }, finish_reason: "stop" }] }));
  });
});
await new Promise((r) => mock.listen(0, r));
const mockPort = mock.address().port;

const dataFile = join(mkdtempSync(join(tmpdir(), "bbs-")), "data.json");
const TOKEN = "token-pessoal-de-teste-123456";
const KEY = "chave-gemini-de-teste-abcdef";
function startBackend(port) {
  return spawn("node", ["server.js"], {
    cwd: new URL(".", import.meta.url).pathname,
    env: { ...process.env, PORT: String(port),
      GEMINI_API_KEY: KEY, BBS_ACCESS_TOKEN: TOKEN,
      BBS_AI_BASE_URL: `http://127.0.0.1:${mockPort}/v1beta/openai`,
      BBS_DATA_FILE: dataFile },
    stdio: ["ignore", "pipe", "pipe"],
  });
}
const PORT = 18099;
let backend = startBackend(PORT);
const base = `http://127.0.0.1:${PORT}`;
const auth = { Authorization: "Bearer " + TOKEN, "Content-Type": "application/json" };
async function waitHealth() {
  for (let i = 0; i < 50; i++) {
    try { const r = await fetch(base + "/health"); if (r.ok) return r; } catch {}
    await new Promise((r) => setTimeout(r, 100));
  }
  throw new Error("backend não subiu");
}

const health = await (await waitHealth()).json();
check("health público ok", health.ok === true && health.hasApiKey && health.hasAccessToken);
check("health não vaza segredos", !JSON.stringify(health).includes(KEY) && !JSON.stringify(health).includes(TOKEN));

let r = await fetch(base + "/v1/chat/completions", { method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify({ messages: [{ role: "user", content: "oi" }] }) });
check("chat sem token = 401", r.status === 401, "status=" + r.status);

r = await fetch(base + "/missions", { headers: { Authorization: "Bearer errado-errado-errado-x" } });
check("token errado = 401", r.status === 401);

r = await fetch(base + "/v1/chat/completions", { method: "POST", headers: auth,
  body: JSON.stringify({ model: "gemini-2.5-flash",
    messages: [{ role: "user", content: "oi" }],
    tools: [{ type: "function", function: { name: "x", parameters: { type: "object" } } }] }) });
const chat = await r.json();
check("proxy chat 200 + tool calling repassado", r.status === 200 && chat.choices[0].message.tool_calls[0].function.name === "salvar_memoria");
check("proxy injetou a chave do Gemini (não o token)", lastAuth === "Bearer " + KEY, String(lastAuth));

r = await fetch(base + "/v1/chat/completions", { method: "POST", headers: auth,
  body: JSON.stringify({ stream: true, messages: [{ role: "user", content: "oi" }] }) });
const sse = await r.text();
check("streaming SSE repassado", r.status === 200 && sse.includes("[DONE]") && sse.includes("Oi"));

r = await fetch(base + "/v1/models", { headers: auth });
check("proxy /v1/models", r.status === 200 && (await r.json()).data[0].id === "gemini-2.5-flash");

r = await fetch(base + "/v1/chat/completions", { method: "POST", headers: auth,
  body: JSON.stringify({ messages: [] }) });
check("chat sem mensagens = 400", r.status === 400);

// Missão no servidor (usa ferramenta salvar_memoria via mock)
r = await fetch(base + "/missions", { method: "POST", headers: auth,
  body: JSON.stringify({ objective: "Guarde que o teste funcionou" }) });
const mission = await r.json();
check("criar missão 201", r.status === 201 && mission.id.startsWith("srv-"));
let done = null;
for (let i = 0; i < 50; i++) {
  const m = await (await fetch(base + "/missions/" + mission.id, { headers: auth })).json();
  if (["concluida", "falhou"].includes(m.status)) { done = m; break; }
  await new Promise((res) => setTimeout(res, 100));
}
check("missão executou e concluiu no servidor", done?.status === "concluida", JSON.stringify(done));
check("etapa da ferramenta registrada", done?.steps?.[0]?.description === "salvar_memoria" && done.steps[0].status === "ok");
const mem = await (await fetch(base + "/memory", { headers: auth })).json();
check("memória do servidor gravada", mem.memory.teste === "funcionou");

// Sync vindo do app + pause/resume/cancel
r = await fetch(base + "/missions/42/sync", { method: "POST", headers: auth,
  body: JSON.stringify({ objective: "Missão do app", status: "executando", steps: [] }) });
check("sync do app", r.status === 200 && (await r.json()).source === "android");
r = await fetch(base + "/missions/app-42/pause", { method: "POST", headers: auth });
check("pause", (await r.json()).status === "pausada");
r = await fetch(base + "/missions/app-42/cancel", { method: "POST", headers: auth });
check("cancel", (await r.json()).status === "cancelada");

// Rate limit do chat (IP separado via x-forwarded-for): 30 ok, 31ª = 429
let lastStatus = 0;
for (let i = 0; i < 31; i++) {
  const rr = await fetch(base + "/v1/chat/completions", { method: "POST",
    headers: { ...auth, "x-forwarded-for": "203.0.113.7" },
    body: JSON.stringify({ messages: [{ role: "user", content: "oi" }] }) });
  lastStatus = rr.status; await rr.text();
}
check("rate limit chat 30/min -> 429", lastStatus === 429, "status=" + lastStatus);

// Persistência: reinicia e os dados continuam
backend.kill(); await new Promise((res) => setTimeout(res, 300));
backend = startBackend(PORT);
await waitHealth();
const after = await (await fetch(base + "/missions", { headers: auth })).json();
check("persistência após reiniciar", after.missions.length >= 2);
const mem2 = await (await fetch(base + "/memory", { headers: auth })).json();
check("memória após reiniciar", mem2.memory.teste === "funcionou");

backend.kill(); mock.close();
console.log(`\n${passed} aprovados, ${failed} falharam`);
process.exit(failed ? 1 : 0);
