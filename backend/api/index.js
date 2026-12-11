// BBS IA — entrada serverless da Vercel.
// Todas as rotas (/health, /v1/..., /missions...) chegam aqui pelo
// rewrite do vercel.json, com a rota original em ?__path=.
import handler from "../server.js";

export default handler;
