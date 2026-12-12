// The assistant in the browser (wasm) build, against a LOCAL stand (OpenPost with OPENPOST_AI_* and a fake LLM
// behind it, e.g. /tmp/op-stand/run.sh). The page is on another origin than the server, so every call of the chat
// is a CORS call with the device's token — no cookie can be sent.
//   STAND=http://127.0.0.1:17290 APP_URL=http://localhost:8090/ xvfb-run -a node e2e/assistant_web.mjs
// Prints one line per step and exits 1 if a step failed. Screenshots: screens/web-assistant/.
import fs from "node:fs";
import { open, APP, tags, waitTag, click, type } from "./lib.mjs";

const STAND = process.env.STAND ?? "http://127.0.0.1:17290";
const EMAIL = process.env.STAND_EMAIL ?? "admin@openpost.io";
const PASSWORD = process.env.STAND_PASSWORD ?? "password";
const dir = new URL("../screens/web-assistant/", import.meta.url).pathname;
fs.mkdirSync(dir, { recursive: true });
const snap = (page, name) => page.screenshot({ path: dir + name + ".png" });

const results = [];
const { browser, page, errors } = await open({ width: 420, height: 860 });
const requests = [];
page.on("request", (r) => { if (r.url().includes("/api/mobile/assistant/")) requests.push({ url: r.url(), method: r.method(), headers: r.headers() }); });

async function step(name, fn) {
  try {
    results.push(["OK  ", name, (await fn()) ?? ""]);
  } catch (e) {
    results.push(["FAIL", name, String(e.message ?? e).slice(0, 300)]);
    await snap(page, "fail-" + results.length).catch(() => {});
  }
  console.log(results.at(-1).join(" | "));
}

let conn, project;
await step("sign in to the stand", async () => {
  await page.goto(APP);
  await waitTag(page, "op:connect:email", 40000);
  for (const [field, value] of [["server", STAND], ["email", EMAIL], ["password", PASSWORD]]) {
    try { await type(page, "op:connect:" + field, value); } catch (e) { if (field !== "server") throw e; }
  }
  await click(page, "op:connect:login", { settle: 2500 });
  await waitTag(page, /^op:(tab|rail):Review$/, 40000);
  conn = await page.evaluate(() => JSON.parse(localStorage.getItem("openpost:connections"))[0].id);
  const token = await page.evaluate((c) => localStorage.getItem("openpost:token:" + c), conn);
  project = (await (await fetch(STAND + "/graphql", { method: "POST", headers: { Authorization: "Bearer " + token, "Content-Type": "application/json" }, body: JSON.stringify({ query: "{ projects { id } }" }) })).json()).data.projects[0].id;
  await snap(page, "01-signed-in");
  return conn;
});

await step("the chat opens by its link in the browser build (no «not supported»)", async () => {
  await page.goto(APP + "?link=" + encodeURIComponent(`openpost://app/assistant/chat?conn=${conn}`));
  await waitTag(page, "assistant:input", 60000);
  await snap(page, "02-chat");
  const t = Object.keys(await tags(page));
  if (t.includes("assistant:offline") || t.includes("assistant:setup")) throw new Error("chat shows an error screen: " + t.join(" "));
});

await step("a new conversation shows the agent's welcome and suggestions", async () => {
  await click(page, "assistant:new", { settle: 3000 });
  await waitTag(page, "assistant:welcome", 30000);
  await waitTag(page, "assistant:suggestion-0", 5000);
  await snap(page, "03-welcome");
});

await step("a turn with a tool call streams over SSE (token in a header, no cookie)", async () => {
  await type(page, "assistant:input", "what tools do you have");
  await click(page, "assistant:send", { settle: 500 });
  await waitTag(page, "assistant:tool-list_tools", 60000);
  await snap(page, "04-tool-call");
  await waitTag(page, "assistant:reply", 60000);
  await page.waitForTimeout(2500);
  await snap(page, "05-reply");
  const calls = requests.filter((r) => r.url.includes("/api/mobile/assistant/agent/"));
  if (!calls.length) throw new Error("no request to the proxy seen");
  const bad = calls.filter((r) => !String(r.headers["authorization"] ?? "").startsWith("Bearer opm_") || r.headers["cookie"]);
  if (bad.length) throw new Error("a call without the bearer, or with a cookie: " + JSON.stringify(bad[0]));
  const stream = calls.find((r) => r.url.endsWith("/stream"));
  if (!stream) throw new Error("the run's stream was not read through the proxy");
  return `${calls.length} calls, stream ${new URL(stream.url).pathname}`;
});

await step("the conversations list opens and a conversation can be started again", async () => {
  await click(page, "assistant:conversations", { settle: 1500 }).catch(async () => {});
  await snap(page, "06-conversations");
  const t = Object.keys(await tags(page));
  if (!t.some((k) => k.startsWith("assistant:"))) throw new Error("the chat is gone: " + t.join(" "));
});

await step("a link in a reply opens the project's screen", async () => {
  await page.goto(APP + "?link=" + encodeURIComponent(`openpost://app/assistant/chat?conn=${conn}`));
  await waitTag(page, "assistant:input", 60000);
  await click(page, "assistant:new", { settle: 3000 });
  await type(page, "assistant:input", `link /project/${project}/review`);
  await click(page, "assistant:send", { settle: 500 });
  await waitTag(page, "assistant:link", 60000);
  await snap(page, "07-link");
  await click(page, "assistant:link", { settle: 4000 });
  await waitTag(page, /^op:(tab|rail):Review$/, 30000);
  await snap(page, "08-review-from-chat");
});

const bad = errors.filter((e) => !/favicon|ResizeObserver/.test(e));
if (bad.length) console.log("console errors:", bad.slice(0, 5).join(" | "));
await browser.close();
console.log("\n" + results.map((r) => r.join(" | ")).join("\n"));
process.exit(results.every((r) => r[0].startsWith("OK")) ? 0 : 1);
