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
const config = async () => Object.fromEntries((await waitTag(page, "video-editor:config")).text.split(" ").map((kv) => kv.split("=")));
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
await check("2. «Правки видео» открывает редактор с настоящими id", async () => {
  await click(page, "op:tab:Review", { settle: 2500 });
  await click(page, "op:f:video");
  const card = await waitTag(page, /^op:queue:/);
  variantId = card.id.split(":")[2];
  await page.mouse.click(card.x + 80, card.y + 90);
  await settle(1500);
  await click(page, "op:open-edits", { settle: 4000 });
  ids = await config();
  const v = (await gql(`{ variant(id:"${variantId}") { publicationId currentRevisionNumber publication { projectId } } }`)).variant;
  assert.equal(ids.net, variantId);
  assert.equal(ids.pub, v.publicationId);
  assert.equal(ids.project, v.publication.projectId);
  assert.equal(Number(ids.v), v.currentRevisionNumber);
  assert.ok(ids.conn.length > 0);
  assert.equal((await video(page)).ready, 4);
  await shot(page, "s2-2-editor");
  return `net=${ids.net.slice(-6)} v=${ids.v}`;
});

await check("плеер: пуск и перемотка", async () => {
  await click(page, "video-editor:play", { settle: 2000 });
  const playing = await video(page);
  assert.ok(playing.t > 0.5 && !playing.paused, JSON.stringify(playing));
  const seek = await waitTag(page, "video-editor:seek");
  await page.mouse.click(seek.x + seek.w * 0.8, seek.y + seek.h / 2);
  await settle(1200);
  const sought = await video(page);
  assert.ok(sought.t > 10, JSON.stringify(sought));
  return `t ${playing.t} → ${sought.t}`;
});

const onSamePublication = async () => {
  await waitTag(page, "op:key:link");
  await reveal(page, "op:open-edits");
  assert.equal(await has("op:f:video"), false, "the list, not the publication");
  assert.equal(await has("video-editor:done"), false);
};

await check("3. «Готово» возвращает на ту же публикацию", async () => {
  await click(page, "video-editor:done", { settle: 3000 });
  await onSamePublication();
  await shot(page, "s2-3-after-done");
  await click(page, "op:open-edits", { settle: 3500 });
  assert.equal((await config()).net, variantId, "the same variant was chosen");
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

await check("6a. перезапуск на публикации — та же публикация", async () => {
  await click(page, "op:tab:Review", { settle: 2000 });
  const card = await waitTag(page, `op:queue:${variantId}`);
  await page.mouse.click(card.x + 80, card.y + 90);
  await settle(1500);
  await page.reload();
  await waitTag(page, "op:key:link", 40000);
  await reveal(page, "op:open-edits");
});

await check("6b. перезапуск в редакторе — редактор с тем же конфигом, «Готово» на публикацию", async () => {
  await click(page, "op:open-edits", { settle: 3500 });
  const before = await config();
  await page.reload();
  await waitTag(page, "video-editor:config", 40000);
  assert.deepEqual(await config(), before);
  await click(page, "video-editor:done", { settle: 3000 });
  await onSamePublication();
  await shot(page, "s2-6-restart-done");
});

const link = (l) => APP + "?link=" + encodeURIComponent(l);
await check("4a. ссылка сразу открывает редактор (чужой conn находится по проекту), «Готово» — на публикацию", async () => {
  const q = `conn=otherdevice&project=${ids.project}&pub=${ids.pub}&net=${ids.net}&v=${ids.v}&t=7`;
  await page.goto(link(`openpost://app/video-editor/edits?${q}`));
  await waitTag(page, "video-editor:config", 40000);
  await settle(3500);
  const c = await config();
  assert.equal(c.net, ids.net);
  assert.equal(c.t, "7");
  const v = await video(page);
  assert.ok(Math.abs(v.t - 7) < 0.5, "opened at t=7: " + v.t);
  await shot(page, "s2-4-link-editor");
  await click(page, "video-editor:done", { settle: 3500 });
  await onSamePublication();
  assert.ok(!page.url().includes("link="), "the link left the address");
});

await check("4b. «Назад» после этого не возвращает в редактор", async () => {
  await page.goBack();
  await settle(2500);
  assert.equal(await has("video-editor:done"), false);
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
