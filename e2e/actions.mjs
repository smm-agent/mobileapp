// Every action of the app, checked on the server (and, for review, in the web). Needs fresh dev data:
// `devtools/mobile-dev/run.sh start`, then `xvfb-run -a node actions.mjs`.
import assert from "node:assert/strict";
import { open, APP, SERVER, signIn, click, type, waitTag, reveal, tags, shot } from "./lib.mjs";

const SECOND = "http://localhost:17281";
const { browser, page, errors } = await open();
const results = [];
async function check(name, fn) {
  if (process.env.ONLY && !process.env.ONLY.split(",").some((o) => name.startsWith(o))) return;
  try {
    results.push(["OK  ", name, (await fn()) ?? ""]);
  } catch (e) {
    results.push(["FAIL", name, String(e.message ?? e).split("\n")[0].slice(0, 400)]);
    await shot(page, "fail-actions-" + results.length);
  }
  console.log(results.at(-1).join(" | "));
}
const settle = (ms = 2500) => page.waitForTimeout(ms);
const has = async (tag) => Object.keys(await tags(page)).some((t) => (tag instanceof RegExp ? tag.test(t) : t === tag));

await signIn(page);
const connection = await page.evaluate(() => JSON.parse(localStorage.getItem("openpost:connections"))[0]);
const token = await page.evaluate((id) => localStorage.getItem("openpost:token:" + id), connection.id);
const gql = async (query, variables) => {
  const r = await fetch(`${SERVER}/graphql`, { method: "POST", headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" }, body: JSON.stringify({ query, variables }) });
  const body = await r.json();
  if (body.errors) throw new Error(body.errors[0].message);
  return body.data;
};
const project = (await gql("{ projects { id name } }")).projects.find((p) => p.name === "RestoApp").id;
const base = `c/${connection.id}/p/${project}`;
const go = async (at, wait) => {
  await page.goto(APP + "?link=" + encodeURIComponent(`openpost://app/openpost/open?at=${encodeURIComponent(at)}`));
  if (wait) await waitTag(page, wait, 40000);
  await settle(1200);
};
const queue = async () => (await gql(`{ reviewQueue(projectId:"${project}") { total groups { publication { id name } variants { id status format currentRevisionNumber media { kind } } } } }`)).reviewQueue.groups.flatMap((g) => g.variants.map((v) => ({ ...v, pub: g.publication.id, name: g.publication.name })));
const status = async (id) => (await gql(`{ variant(id:"${id}") { status approvedRevisionId currentRevisionId currentRevisionNumber content events { action comment actorType } } }`)).variant;

const start = await queue();
const video = start.find((v) => v.media.some((m) => m.kind === "video"));
const pictures = start.filter((v) => v.id !== video.id);

await check("согласовать из очереди → статус в базе approved и виден в вебе", async () => {
  const v = pictures[0];
  await go(`${base}/review`, `op:approve:${v.id}`);
  await click(page, `op:approve:${v.id}`, { settle: 3000 });
  const s = await status(v.id);
  assert.equal(s.status, "approved");
  assert.equal(s.approvedRevisionId, s.currentRevisionId, "the revision that was on screen");
  assert.ok(s.events.some((e) => e.action === "approved" && e.actorType === "user"));
  assert.equal(await has(`op:approve:${v.id}`), false, "left the queue");
  const web = await browser.newContext({ viewport: { width: 1280, height: 900 } });
  const w = await web.newPage();
  await w.goto(`${SERVER}/profile`);
  await w.locator("input:not([type=hidden]):not([type=password])").first().fill("anna@example.com");
  await w.locator("input[type=password]").fill("anna-dev-2026");
  await w.locator("button[type=submit], input[type=submit]").first().click();
  await w.waitForTimeout(6000);
  const r = await w.request.post(`${SERVER}/graphql`, { data: { query: `{ variant(id:"${v.id}") { status } }` } });
  assert.equal((await r.json()).data.variant.status, "approved", "the web session sees it");
  await w.goto(`${SERVER}/project/${project}/review`);
  await w.waitForTimeout(6000);
  await w.screenshot({ path: new URL("../screens/web/web-review-after-approve.png", import.meta.url).pathname });
  await web.close();
  return `${v.name}: approved`;
});

await check("на доработку с комментарием → changes_requested, комментарий на сервере", async () => {
  const v = pictures[1];
  await go(`${base}/pub/${v.pub}/${v.id}`, "op:revise");
  await click(page, "op:revise", { settle: 1200 });
  await type(page, "op:revise-text", "Shorter please");
  await click(page, /Отправить на доработку|op:dialog-confirm/, { settle: 200 }).catch(async () => {
    const t = await tags(page);
    const box = t["op:revise-text"];
    await page.mouse.click(box.x + box.w / 2, box.y + box.h + 70);
  });
  await settle(3000);
  const s = await status(v.id);
  assert.equal(s.status, "changes_requested", JSON.stringify(Object.keys(await tags(page))));
  assert.ok(s.events.some((e) => e.action === "changes_requested" && (e.comment || "").includes("Shorter")));
});

await check("отклонить → rejected", async () => {
  const other = (await gql("{ projects { id name } }")).projects.find((p) => p.name === "Доставка").id;
  const v = (await gql(`{ reviewQueue(projectId:"${other}") { groups { publication { id } variants { id } } } }`)).reviewQueue.groups[0];
  await go(`c/${connection.id}/p/${other}/pub/${v.publication.id}/${v.variants[0].id}?view=decline`, "op:decline-text");
  const box = (await tags(page))["op:decline-text"];
  await page.mouse.click(box.x + box.w / 2, box.y + box.h + 38);
  await settle(3000);
  assert.equal((await status(v.variants[0].id)).status, "rejected");
});

await check("ответ на вопрос агента → вопрос answered", async () => {
  const q = (await gql(`{ taskQuestions(projectId:"${project}") { id taskId options { label } } }`)).taskQuestions[0];
  await go(`${base}/tasks/${q.taskId}`, "op:question-text");
  await click(page, `op:option:${q.options[1].label}`);
  await click(page, "op:answer-send", { settle: 3000 });
  const after = (await gql(`{ task(id:"${q.taskId}") { questions { id status answer { selected } } } }`)).task.questions.find((x) => x.id === q.id);
  assert.equal(after.status, "answered");
  assert.deepEqual(after.answer.selected, [q.options[1].label]);
});

await check("правка текста → новая версия", async () => {
  const v = (await queue()).find((x) => x.id === video.id);
  await go(`${base}/pub/${video.pub}/${video.id}?view=edit`, "op:text-input");
  await type(page, "op:text-input", "New text from the phone");
  await click(page, "op:text-save", { settle: 3000 });
  const s = await status(video.id);
  assert.equal(s.content, "New text from the phone");
  assert.equal(s.currentRevisionNumber, v.currentRevisionNumber + 1);
});

const edits = (extra = "") => APP + "?link=" + encodeURIComponent(`openpost://app/video-editor/edits?conn=${connection.id}&project=${project}&pub=${video.pub}&net=${video.id}${extra}`);
const notes = async () => (await gql(`{ videoNotes(variantId:"${video.id}") { id kind status startSec endSec text props } }`)).videoNotes;

await check("редактор: правка с отрезком и областью сохраняется на сервере", async () => {
  await page.goto(edits("&t=3"));
  await waitTag(page, "op:editor:tool-note", 40000);
  await settle(3000);
  await click(page, "op:editor:tool-note");
  await type(page, "op:editor:text", "Cut the blur here");
  await click(page, "op:editor:area");
  const frame = await waitTag(page, "op:editor:frame");
  await page.mouse.move(frame.x + frame.w * 0.3, frame.y + frame.h * 0.3);
  await page.mouse.down();
  await page.mouse.move(frame.x + frame.w * 0.6, frame.y + frame.h * 0.5, { steps: 8 });
  await page.mouse.up();
  await settle(800);
  await click(page, "op:editor:hint-done");
  await click(page, "op:editor:save", { settle: 3500 });
  const n = (await notes()).find((x) => x.text === "Cut the blur here");
  assert.ok(n, "saved");
  assert.ok(Math.abs(n.startSec - 3) < 0.3, "at t=3: " + n.startSec);
  assert.ok(Math.abs(n.props.x - 45) < 4 && Math.abs(n.props.y - 40) < 4 && Math.abs(n.props.w - 30) < 4, JSON.stringify(n.props));
  await shot(page, "a-editor-added");
  return JSON.stringify(n.props);
});

await check("редактор: удалить новую правку и отменить; решить и открыть снова", async () => {
  const mine = async () => (await notes()).find((x) => x.text === "Cut the blur here");
  const id = (await mine()).id;
  await page.goto(edits(`&note=${id}`));
  await waitTag(page, "op:editor:note-delete", 40000);
  await settle(2500);
  await click(page, "op:editor:note-delete", { settle: 3000 });
  assert.equal(await mine(), undefined, "deleted");
  await click(page, "op:editor:undo", { settle: 3500 });
  assert.ok(await mine(), "undone: it is back");
  await page.goto(edits(`&note=${(await mine()).id}`));
  await waitTag(page, "op:editor:note-done", 40000);
  await settle(2500);
  await click(page, "op:editor:note-done", { settle: 3000 });
  assert.equal((await mine()).status, "done");
  await click(page, "op:editor:note-reopen", { settle: 3000 });
  assert.equal((await mine()).status, "open");
});

await check("редактор: «Отправить агенту» → вариант на доработке с открытыми правками", async () => {
  await page.goto(edits("&view=send"));
  await waitTag(page, "op:editor:send-confirm", 40000);
  await settle(3000);
  await click(page, "op:editor:send-confirm", { settle: 3500 });
  assert.equal((await status(video.id)).status, "changes_requested");
});

await check("фоторедактор: метка-область на картинке → пометка на сервере, решено", async () => {
  const found = (await gql(`{ variants(filter:{projectId:"${project}", status:["changes_requested","approved","draft","pending_review"]}) { items { id publicationId media { kind } } } }`)).variants.items.find((x) => x.media.length && x.media.every((m) => m.kind === "image"));
  const v = { id: found.id, pub: found.publicationId };
  const marks = async () => (await gql(`{ videoNotes(variantId:"${v.id}") { id mediaKind status text props } }`)).videoNotes;
  await page.goto(APP + "?link=" + encodeURIComponent(`openpost://app/photo-editor/marks?conn=${connection.id}&project=${project}&pub=${v.pub}&net=${v.id}`));
  await waitTag(page, "op:marks:picture", 40000);
  await settle(2500);
  const pic = await waitTag(page, "op:marks:picture");
  await page.mouse.move(pic.x + pic.w * 0.2, pic.y + pic.h * 0.2);
  await page.mouse.down();
  await page.mouse.move(pic.x + pic.w * 0.5, pic.y + pic.h * 0.6, { steps: 10 });
  await page.mouse.up();
  await settle(800);
  await type(page, "op:marks:text", "Bigger logo here");
  await click(page, "op:marks:save", { settle: 3500 });
  const n = (await marks()).find((x) => x.text === "Bigger logo here");
  assert.ok(n, "saved");
  assert.equal(n.mediaKind, "image");
  assert.ok(Math.abs(n.props.x - 35) < 3 && Math.abs(n.props.w - 30) < 3, JSON.stringify(n.props));
  await shot(page, "a-photo-marked");
  await click(page, "op:marks:done", { settle: 3000 });
  assert.equal((await marks()).find((x) => x.id === n.id).status, "done");
  return JSON.stringify(n.props);
});

await check("новое задание с площадкой-прототипом → задание на сервере", async () => {
  await go(`${base}/tasks/new`, "op:task-text");
  await type(page, "op:task-text", "Post about delivery from the phone");
  await click(page, /^op:platform:/);
  await click(page, "op:task-create", { settle: 3500 });
  const t = (await gql(`{ tasks(filter:{projectId:"${project}", limit:100}) { items { title status } } }`)).tasks.items.find((x) => x.title.startsWith("Post about delivery"));
  assert.ok(t);
  return t.status;
});

await check("новая тема → тема на сервере", async () => {
  await go(`${base}/s/themes/new`, "op:topic-name");
  await type(page, "op:topic-name", "Phone topic");
  const box = (await tags(page))["op:topic-result"];
  await page.mouse.click(box.x + box.w / 2, box.y + box.h + 38);
  await settle(3000);
  assert.ok((await gql(`{ topics(projectId:"${project}") { name } }`)).topics.some((t) => t.name === "Phone topic"));
});

await check("план: выключить → isActive=false", async () => {
  const plan = (await gql(`{ contentPlans(projectId:"${project}") { id isActive } }`)).contentPlans.find((p) => p.isActive);
  await go(`${base}/plans`, `op:plan-on:${plan.id}`);
  await click(page, `op:plan-on:${plan.id}`, { settle: 3000 });
  assert.equal((await gql(`{ contentPlan(id:"${plan.id}") { isActive } }`)).contentPlan.isActive, false);
});

await check("медиа: загрузить картинку и удалить", async () => {
  const total = async () => (await gql(`{ media(projectId:"${project}") { total } }`)).media.total;
  const before = await total();
  await go(`${base}/media`, "op:upload");
  const png = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==", "base64");
  const chooser = page.waitForEvent("filechooser", { timeout: 15000 });
  await click(page, "op:upload", { settle: 100 });
  await (await chooser).setFiles({ name: "from-phone.png", mimeType: "image/png", buffer: png });
  await settle(4000);
  assert.equal(await total(), before + 1);
  const item = (await gql(`{ media(projectId:"${project}") { items { id name } } }`)).media.items.find((m) => m.name.includes("from-phone"));
  await go(`${base}/media?item=${item.id}`, "op:media-delete");
  await click(page, "op:media-delete", { settle: 1200 });
  const t = await tags(page);
  await shot(page, "a-media-confirm");
  const confirm = Object.entries(t).find(([id]) => /confirm|dialog-ok/i.test(id));
  if (confirm) await page.mouse.click(confirm[1].x + confirm[1].w / 2, confirm[1].y + confirm[1].h / 2);
  else await page.mouse.click(195, 740);
  await settle(3000);
  assert.equal(await total(), before, "deleted");
});

await check("живое обновление: изменение на сервере видно без перезагрузки", async () => {
  await go(`${base}/home`, "op:tile:waiting");
  const read = async () => (await tags(page))["op:tile:waiting"].text;
  const before = await read();
  const draft = (await gql(`{ variants(filter:{projectId:"${project}", status:["draft"]}) { items { id } } }`)).variants.items[0];
  await gql(`mutation { submitVariant(variantId:"${draft.id}") { id } }`);
  for (let i = 0; i < 20 && (await read()) === before; i++) await settle(500);
  assert.notEqual(await read(), before);
  return `«${before}» → «${await read()}»`;
});

await check("второй сервер: два подключения, общая сводка и общие уведомления", async () => {
  await go("connect/password", "op:connect:server");
  await type(page, "op:connect:server", SECOND);
  await type(page, "op:connect:email", "anna@example.com");
  await type(page, "op:connect:password", "anna-second-2026");
  await type(page, "op:connect:title", "Agency");
  await click(page, "op:connect:login", { settle: 5000 });
  const list = await page.evaluate(() => JSON.parse(localStorage.getItem("openpost:connections")));
  assert.equal(list.length, 2);
  await go("summary", /^op:sum-project:/);
  const ids = Object.keys(await tags(page));
  await shot(page, "a-summary-two");
  await page.mouse.move(195, 500);
  await page.mouse.wheel(0, 1500);
  await settle(800);
  const lower = Object.keys(await tags(page));
  const owners = new Set([...ids, ...lower].filter((t) => t.startsWith("op:sum-project:")).map((t) => t.split(":")[2]));
  assert.equal(owners.size, 2, "projects of both: " + [...owners]);
  await go("notifications", `op:f:${list[1].id}`);
  await shot(page, "a-notifications-two");
});

await check("подключение по коду из веба, затем «Отключить» в вебе → «Нужен вход»", async () => {
  const web = await browser.newContext({ viewport: { width: 1180, height: 900 } });
  const w = await web.newPage();
  await w.goto(`${SERVER}/profile/app`);
  await w.waitForTimeout(3000);
  await w.locator("input:not([type=hidden]):not([type=password])").first().fill("bob@example.com");
  await w.locator("input[type=password]").fill("bob-dev-2026");
  await w.locator("button[type=submit], input[type=submit]").first().click();
  await w.waitForTimeout(5000);
  if (!w.url().includes("/profile/app")) await w.goto(`${SERVER}/profile/app`);
  const code = (await w.getByTestId("pairing-code").textContent({ timeout: 20000 })).trim();
  const link = `openpost://connect?v=1&server=${encodeURIComponent(SERVER)}&code=${code}&name=Bob`;
  await page.goto(APP + "?link=" + encodeURIComponent(link));
  await waitTag(page, "op:connect:code", 40000);
  await settle(1500);
  await shot(page, "a-pair-confirm");
  await click(page, "op:connect:login", { settle: 5000 });
  let list = await page.evaluate(() => JSON.parse(localStorage.getItem("openpost:connections")));
  const bob = list.find((c) => c.userEmail === "bob@example.com");
  assert.ok(bob, "paired: " + list.map((c) => c.userEmail));
  await w.waitForTimeout(4000);
  await w.screenshot({ path: new URL("../screens/web/web-devices.png", import.meta.url).pathname, fullPage: true });
  await w.getByRole("button", { name: "Отключить" }).first().click();
  await w.getByRole("alertdialog").getByRole("button", { name: "Отключить" }).click();
  await w.waitForTimeout(2000);
  await web.close();
  await go("connections", `op:connection:${bob.id}`);
  await settle(4000);
  list = await page.evaluate(() => JSON.parse(localStorage.getItem("openpost:connections")));
  assert.equal(list.find((c) => c.id === bob.id).signedIn, false, "shown as «Нужен вход»");
  assert.equal(list.filter((c) => c.signedIn !== false).length, list.length - 1, "the others stay signed in: " + JSON.stringify(list.map((c) => [c.userEmail, c.server.slice(-5), c.signedIn])));
  await shot(page, "a-connections-signed-out");
  return `код ${code}`;
});

const failed = results.filter((r) => r[0] === "FAIL").length;
console.log(`\n${results.length - failed}/${results.length} passed`);
console.log("page errors:", errors.filter((e) => !/wasm streaming|falling back/.test(e)).slice(0, 8));
await browser.close();
process.exit(failed ? 1 : 0);
