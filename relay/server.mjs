// Molecule Bench relay: POST /ask {molecule, question} -> {answer, atoms, label}.
// The Anthropic API key is read from the environment (ANTHROPIC_API_KEY on the host); it is never sent
// to the app and never written in this repository.
import http from "node:http";
import { readFileSync } from "node:fs";
import Anthropic from "@anthropic-ai/sdk";
import { z } from "zod";
import { zodOutputFormat } from "@anthropic-ai/sdk/helpers/zod";
import { SYSTEM, describe, sanitize } from "./prompt.mjs";

const MOLECULES = new Map(
  JSON.parse(readFileSync(new URL("./molecules.json", import.meta.url))).molecules.map((m) => [m.id, m]),
);
const PORT = Number(process.env.PORT ?? 8790);
const PER_IP_PER_DAY = Number(process.env.PER_IP_PER_DAY ?? 40);
const GLOBAL_PER_DAY = Number(process.env.GLOBAL_PER_DAY ?? 1500);

const AnswerSchema = z.object({
  answer: z.string(),
  atoms: z.array(z.number().int()),
  label: z.string(),
});

const client = new Anthropic(); // reads ANTHROPIC_API_KEY
let day = "";
let globalCount = 0;
const perIp = new Map();

function allow(ip) {
  const today = new Date().toISOString().slice(0, 10);
  if (today !== day) {
    day = today;
    globalCount = 0;
    perIp.clear();
  }
  const used = perIp.get(ip) ?? 0;
  if (used >= PER_IP_PER_DAY || globalCount >= GLOBAL_PER_DAY) return false;
  perIp.set(ip, used + 1);
  globalCount += 1;
  return true;
}

async function ask(molecule, question) {
  const response = await client.beta.messages.create({
    model: "claude-opus-5-5",
    max_tokens: 4000,
    betas: ["server-side-fallback-2026-07-01"],
    fallbacks: "default",
    output_config: { effort: "low", format: zodOutputFormat(AnswerSchema) },
    system: [{ type: "text", text: SYSTEM }, { type: "text", text: describe(molecule), cache_control: { type: "ephemeral" } }],
    messages: [{ role: "user", content: question }],
  });
  if (response.stop_reason === "refusal") {
    return { answer: "I can't help with that here. For anything about health, ask a pharmacist or a doctor.", atoms: [], label: "" };
  }
  const text = response.content.filter((b) => b.type === "text").map((b) => b.text).join("");
  const parsed = AnswerSchema.safeParse(JSON.parse(text));
  if (!parsed.success) throw new Error("unexpected answer shape");
  return sanitize(parsed.data, molecule);
}

function send(res, status, body) {
  res.writeHead(status, { "Content-Type": "application/json", "Cache-Control": "no-store" });
  res.end(JSON.stringify(body));
}

const server = http.createServer(async (req, res) => {
  if (req.method === "GET" && req.url === "/health") return send(res, 200, { ok: true, molecules: MOLECULES.size });
  if (req.method !== "POST" || req.url !== "/ask") return send(res, 404, { error: "not found" });
  let raw = "";
  for await (const chunk of req) {
    raw += chunk;
    if (raw.length > 4000) return send(res, 413, { error: "too large" });
  }
  let body;
  try {
    body = JSON.parse(raw);
  } catch {
    return send(res, 400, { error: "invalid JSON" });
  }
  const molecule = MOLECULES.get(String(body.molecule ?? ""));
  const question = String(body.question ?? "").trim().slice(0, 300);
  if (!molecule || !question) return send(res, 400, { error: "unknown molecule or empty question" });
  const ip = String(req.headers["x-forwarded-for"] ?? req.socket.remoteAddress ?? "?").split(",")[0].trim();
  if (!allow(ip)) return send(res, 429, { error: "daily limit reached" });
  try {
    send(res, 200, await ask(molecule, question));
  } catch (error) {
    console.error("ask failed:", error?.status ?? "", error?.message ?? error);
    send(res, 502, { error: "the model is not available right now" });
  }
});

server.listen(PORT, () => console.log(`molecule-bench relay on :${PORT}, ${MOLECULES.size} molecules`));
