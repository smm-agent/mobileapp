// Stage 2: the jumps between OpenPost and the video editor, on the local server. `xvfb-run -a node stage2.mjs`.
import assert from "node:assert/strict";
import { open, APP, SERVER, signIn, click, waitTag, reveal, tags, shot, video } from "./lib.mjs";

const { browser, page, errors } = await open();
const results = [];
async function check(name, fn) {
  try {
    const note = await fn();
    results.push(["OK  ", name, note ?? ""]);
  } catch (e) {
    results.push(["FAIL", name, String(e.message ?? e).split("\n")[0].slice(0, 400)]);
    await shot(page, "fail-" + results.length);
  }
}
// The editor shows no ids: its list of edits is compared with the server's notes of the variant it was given.
// In a tab of its own: Compose's accessibility layer on the web keeps a closed dialog's elements.
const listed = async () => {
  const tab = await page.context().newPage();
  const q = `conn=otherdevice&project=${ids.project}&pub=${ids.pub}&net=${ids.net}&view=list`;
  await tab.goto(APP + "?link=" + encodeURIComponent(`openpost://app/video-editor/edits?${q}`));
  await waitTag(tab, /^op:editor:note-/, 40000);
  await tab.waitForTimeout(1200);
  const found = Object.keys(await tags(tab)).filter((t) => t.startsWith("op:editor:note-")).map((t) => t.slice("op:editor:note-".length));
  await tab.close();
  return found.sort();
};
const openNotes = async (variant) => (await gql(`{ videoNotes(variantId:"${variant}") { id status } }`)).videoNotes.filter((n) => n.status === "open").map((n) => n.id).sort();
const clock = async () => (await waitTag(page, "op:editor:time")).text;
const gql = (query) => page.evaluate(async ([server, query]) => {
  const conn = JSON.parse(localStorage.getItem("openpost:connections"))[0];
  const r = await fetch(`${server}/graphql`, { method: "POST", headers: { Authorization: `Bearer ${localStorage.getItem("openpost:token:" + conn.id)}`, "Content-Type": "application/json" }, body: JSON.stringify({ query }) });
  return (await r.json()).data;
}, [SERVER, query]);
const has = async (tag) => Object.keys(await tags(page)).some((t) => (tag instanceof RegExp ? tag.test(t) : t === tag));
const settle = (ms = 2000) => page.waitForTimeout(ms);

await check("1. чистый запуск открывает OpenPost, не домашний экран", async () => {
  await page.goto(APP);
  await waitTag(page, "op:connect:login", 40000);
  assert.equal(await has(/^home:/), false);
  await shot(page, "s2-1-clean-start");
});

await signIn(page);
let variantId, ids;
await check("2. «Правки видео» открывает редактор того же варианта", async () => {
  await click(page, "op:tab:Review", { settle: 2500 });
  await click(page, "op:f:video");
  const card = await waitTag(page, /^op:queue:/);
  variantId = card.id.split(":")[2];
  const v = (await gql(`{ variant(id:"${variantId}") { publicationId publication { projectId } } }`)).variant;
  ids = { net: variantId, pub: v.publicationId, project: v.publication.projectId };
  await page.mouse.click(card.x + 80, card.y + 90);
  await settle(1500);
  await click(page, "op:open-edits", { settle: 5000 });
  assert.equal((await video(page)).ready, 4);
  const expected = await openNotes(variantId);
  assert.ok(expected.length > 0);
  await shot(page, "s2-2-editor");
  assert.ok((await tags(page))["op:editor:tool-list"].text.includes(String(expected.length)), "the editor counts this variant's edits");
  return `правок: ${expected.length}`;
});

await check("плеер: пуск и перемотка", async () => {
  await click(page, "op:editor:play", { settle: 2000 });
  const playing = await video(page);
  assert.ok(playing.t > 0.5 && !playing.paused, JSON.stringify(playing));
  await click(page, "op:editor:play", { settle: 500 });
  const line = await waitTag(page, "op:editor:timeline");
  const from = (await video(page)).t;
  await page.mouse.move(line.x + line.w * 0.8, line.y + line.h * 0.5);
  await page.mouse.down();
  await page.mouse.move(line.x + line.w * 0.2, line.y + line.h * 0.5, { steps: 10 });
  await page.mouse.up();
  await settle(1200);
  const sought = await video(page);
  assert.ok(sought.t > from + 3, `drag of the timeline: ${from} → ${sought.t}`);
  return `пуск ${playing.t} с; перетаскивание ${from} → ${sought.t}`;
});

const onSamePublication = async () => {
  await waitTag(page, "op:key:link");
  await reveal(page, "op:open-edits");
  assert.equal(await has("op:f:video"), false, "the list, not the publication");
  assert.equal(await has("op:editor:close"), false);
};

await check("3. «Готово» возвращает на ту же публикацию", async () => {
  await click(page, "op:editor:close", { settle: 3000 });
  await onSamePublication();
  await shot(page, "s2-3-after-done");
  await click(page, "op:open-edits", { settle: 4000 });
});

await check("5a. «Назад» браузера из редактора — на публикацию", async () => {
  await page.goBack();
  await settle(3000);
  await onSamePublication();
});

await check("5b. ещё «Назад» — в очередь, потом на главную проекта, приложение не теряется", async () => {
  await page.goBack();
  await settle(2000);
  assert.ok(await has("op:f:video"), "the queue: " + Object.keys(await tags(page)).join(" "));
  await page.goBack();
  await settle(2000);
  assert.equal(await has("op:f:video"), false);
  assert.ok(await has("op:tab:Home"));
  assert.ok(page.url().startsWith(APP), page.url());
});

await check("2б. в редакторе список правок именно этого варианта", async () => {
  assert.deepEqual(await listed(), await openNotes(variantId));
});

await check("6a. перезапуск на публикации — та же публикация", async () => {
  await click(page, "op:tab:Review", { settle: 2000 });
  const card = await waitTag(page, `op:queue:${variantId}`);
  await page.mouse.click(card.x + 80, card.y + 90);
  await settle(1500);
  await page.reload();
  await waitTag(page, "op:key:link", 40000);
  await reveal(page, "op:open-edits");
});

await check("6b. перезапуск в редакторе — редактор на том же месте, «×» на публикацию", async () => {
  await click(page, "op:open-edits", { settle: 4000 });
  await click(page, "op:editor:next", { settle: 1500 });
  const before = await clock();
  await page.reload();
  await waitTag(page, "op:editor:time", 40000);
  await settle(4000);
  assert.equal(await clock(), before);
  await click(page, "op:editor:close", { settle: 3000 });
  await onSamePublication();
  await shot(page, "s2-6-restart-done");
  return before;
});

const link = (l) => APP + "?link=" + encodeURIComponent(l);
await check("4a. ссылка сразу открывает редактор (чужой conn находится по проекту), «×» — на публикацию", async () => {
  const q = `conn=otherdevice&project=${ids.project}&pub=${ids.pub}&net=${ids.net}&t=7`;
  await page.goto(link(`openpost://app/video-editor/edits?${q}`));
  await waitTag(page, "op:editor:time", 40000);
  await settle(4500);
  assert.ok((await clock()).startsWith("00:07"), "opened at t=7: " + (await clock()));
  await shot(page, "s2-4-link-editor");
  await click(page, "op:editor:close", { settle: 3500 });
  await onSamePublication();
  assert.ok(!page.url().includes("link="), "the link left the address");
});

await check("4b. «Назад» после этого не возвращает в редактор", async () => {
  await page.goBack();
  await settle(2500);
  assert.equal(await has("op:editor:close"), false);
});

await check("4c. ссылка открывает конкретную публикацию в OpenPost", async () => {
  const at = `c/otherdevice/p/${ids.project}/pub/${ids.pub}/${ids.net}`;
  await page.goto(link(`openpost://app/openpost/open?at=${encodeURIComponent(at)}`));
  await waitTag(page, "op:key:link", 40000);
  await reveal(page, "op:open-edits");
  await shot(page, "s2-4-link-pub");
  await page.goto(APP);
});

await check("7. домашний экран Superizer: из OpenPost на него не попасть", async () => {
  await page.goto(APP);
  await waitTag(page, "openpost:root", 40000);
  assert.equal(await has(/^home:|^shell:/), false);
  const recent = await page.evaluate(() => localStorage.getItem("cx.m42.superizer.host.recent"));
  return "ряд «Недавние» в памяти: " + recent;
});

for (const r of results) console.log(r.join(" | "));
console.log("page errors:", errors);
await browser.close();
process.exit(results.some((r) => r[0] === "FAIL") ? 1 : 0);
