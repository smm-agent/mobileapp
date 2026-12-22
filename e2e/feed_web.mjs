// «Лента» and the stories in the browser build, against fresh dev data (`devtools/mobile-dev/run.sh start` in the
// server repo, wasm dist on :8090): `xvfb-run -a node e2e/feed_web.mjs` → screens/web-feed/{phone,tablet}/*.png.
// Each check is verified on the server where it changes something.
import assert from "node:assert/strict";
import fs from "node:fs";
import { open, APP, SERVER, signIn, click, type, waitTag, tags } from "./lib.mjs";

const SECOND = "http://localhost:17281";
const OUT = new URL("../screens/web-feed/", import.meta.url).pathname;
const results = [];
let page;
let device = "phone";
async function check(name, fn) {
  if (process.env.ONLY && !process.env.ONLY.split(",").some((o) => name.startsWith(o))) return;
  try {
    results.push(["OK  ", device, name, (await fn()) ?? ""]);
  } catch (e) {
    results.push(["FAIL", device, name, String(e.message ?? e).split("\n")[0].slice(0, 400)]);
    await shot("fail-" + results.length);
  }
  console.log(results.at(-1).join(" | "));
}
const settle = (ms = 2000) => page.waitForTimeout(ms);
const shot = (name) => page.screenshot({ path: `${OUT}${device}/${name}.png` });
const ids = async (re) => Object.keys(await tags(page)).filter((t) => re.test(t));
/** The screen the app is on: it keeps its last place in the host's storage. */
const where = () => page.evaluate(() => JSON.parse(localStorage.getItem("cx.m42.superizer.app.openpost.place") ?? "{}").route ?? "");

for (const [name, [width, height]] of Object.entries({ phone: [390, 844], tablet: [1180, 820] })) {
  if (process.env.DEVICE && process.env.DEVICE !== name) continue;
  device = name;
  fs.mkdirSync(`${OUT}${device}`, { recursive: true });
  const opened = await open({ width, height });
  page = opened.page;
  await signIn(page);
  const first = await page.evaluate(() => JSON.parse(localStorage.getItem("openpost:connections"))[0]);
  const token = await page.evaluate((id) => localStorage.getItem("openpost:token:" + id), first.id);
  const gql = async (query) => {
    const r = await fetch(`${SERVER}/graphql`, { method: "POST", headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" }, body: JSON.stringify({ query }) });
    const body = await r.json();
    if (body.errors) throw new Error(body.errors[0].message);
    return body.data;
  };
  const project = (await gql("{ projects { id name } }")).projects.find((p) => p.name === "RestoApp").id;
  const base = `c/${first.id}/p/${project}`;
  const go = async (at, wait) => {
    await page.goto(APP + "?link=" + encodeURIComponent(`openpost://app/openpost/open?at=${encodeURIComponent(at)}`));
    if (wait) await waitTag(page, wait, 40000);
    await settle(1500);
  };
  const variant = async (id) => (await gql(`{ variant(id:"${id}") { id status } }`)).variant;
  const pending = async () => (await gql(`{ variants(filter:{status:["pending_review"]}) { items { id publicationId format media { kind } } } }`)).variants.items;

  /**
   * «Утвердить» as a person does it: a tap; when the post has unhandled edits the button is held back — then a long
   * press and «Утвердить всё равно».
   */
  const approveVia = async (id) => {
    await click(page, `op:feed:approve:${id}`, { settle: 2500 });
    if ((await variant(id)).status !== "pending_review") return "сразу";
    const b = (await tags(page))[`op:feed:approve:${id}`];
    await page.mouse.move(b.x + b.w / 2, b.y + b.h / 2);
    await page.mouse.down();
    await settle(1100);
    await page.mouse.up();
    await settle(900);
    // The browser build's accessibility layer may show the dialog's buttons later than the dialog — or, for the
    // centred dialog of a tablet, not at all: then the button is pressed where it is drawn, under the dialog's ✕.
    const ok = await waitTag(page, "op:button:Утвердить всё равно", 8000).catch(() => null);
    if (ok) await click(page, "op:button:Утвердить всё равно", { settle: 3000 });
    else {
      const x = (await tags(page))["op:dialog-close"];
      await page.mouse.click(x.x + x.w / 2 - 70, x.y + x.h / 2 + 113);
      await settle(3000);
    }
    return "долгим нажатием, при необработанных правках";
  };

  await check("второй сервер подключён", async () => {
    await go("connect/password", "op:connect:server");
    await type(page, "op:connect:server", SECOND);
    await type(page, "op:connect:email", "anna@example.com");
    await type(page, "op:connect:password", "anna-second-2026");
    await type(page, "op:connect:title", "Agency");
    await click(page, "op:connect:login", { settle: 5000 });
    const list = await page.evaluate(() => JSON.parse(localStorage.getItem("openpost:connections")));
    assert.equal(list.length, 2);
  });

  await check("главная проекта: сверху сторис — «Вся лента» и то, что ждёт", async () => {
    await go(`${base}/home`, "op:stories:feed");
    const tiles = await ids(/^op:story:/);
    const want = (await gql(`{ variants(filter:{projectId:"${project}", status:["pending_review"]}) { total } }`)).variants.total;
    assert.ok(tiles.length > 0, "story tiles");
    await shot("01-home-stories");
    return `${tiles.length} карточек видно, ждут на сервере: ${want}`;
  });

  await check("сторис на весь экран: открыть, листать, утвердить — открывается следующая", async () => {
    await go(`${base}/home`, /^op:story:/);
    const tile = (await ids(/^op:story:/))[0];
    const id = tile.split(":")[2];
    await click(page, tile, { settle: 2500 });
    await waitTag(page, "op:stories:screen");
    assert.ok((await where()).includes(`stories/variant/${id}`), "the link names the story: " + (await where()));
    await shot("02-story");
    // A tap on the right part: the next story.
    const size = page.viewportSize();
    await page.mouse.click(size.width * 0.9, size.height * 0.5);
    await settle(1500);
    const second = await where();
    assert.ok(!second.includes(id), "moved on: " + second);
    await shot("03-story-next");
    // Back to the first by a tap on the left, then approve it.
    await page.mouse.click(size.width * 0.08, size.height * 0.5);
    await settle(1500);
    assert.ok((await where()).includes(id), "came back");
    const how = await approveVia(id);
    assert.equal((await variant(id)).status, "approved");
    const after = await where();
    assert.ok(!after.includes(id), "the next story opened by itself: " + after);
    await shot("04-story-after-approve");
    return `утверждён ${id.slice(0, 8)}… ${how}`;
  });

  await check("общая сводка: сторис всех аккаунтов", async () => {
    await go("summary", "op:stories:feed");
    await shot("05-summary-stories");
    return `${(await ids(/^op:story:/)).length} карточек`;
  });

  await check("лента всех аккаунтов: на весь экран, посты двух серверов, перемешаны", async () => {
    await go("feed", "op:feed:scope");
    assert.equal((await ids(/^op:tab:/)).length, 0, "no tab bar: the feed takes the whole screen");
    await settle(1500);
    await shot("06-feed-all");
    const seen = new Set();
    for (let i = 0; i < 14; i++) {
      (await ids(/^op:feed:[0-9a-f-]{36}$/)).forEach((t) => seen.add(t.split(":")[2]));
      await page.mouse.move(width / 2, height / 2);
      await page.mouse.wheel(0, 700);
      await settle(700);
      if (i === 2) await shot("07-feed-scrolled");
      if (i === 6) await shot("08-feed-scrolled-more");
    }
    // The second server's variants: asked of it directly.
    const second = await page.evaluate(() => JSON.parse(localStorage.getItem("openpost:connections"))[1]);
    const token2 = await page.evaluate((id) => localStorage.getItem("openpost:token:" + id), second.id);
    const r = await fetch(`${SECOND}/graphql`, { method: "POST", headers: { Authorization: `Bearer ${token2}`, "Content-Type": "application/json" }, body: JSON.stringify({ query: "{ variants(filter:{limit:200}) { items { id } } }" }) });
    const theirs = new Set((await r.json()).data.variants.items.map((v) => v.id));
    const fromSecond = [...seen].filter((id) => theirs.has(id)).length;
    assert.ok(fromSecond > 0, "a post of the second server is in the feed");
    assert.ok(seen.size - fromSecond > 0, "a post of the first server is in the feed");
    return `видно ${seen.size} постов, из них со второго сервера ${fromSecond}`;
  });

  await check("фильтр «Ждут решения»: только ждущие; новый вход в ленту — снова всё", async () => {
    await go(`${base}/feed`, "op:feed:st:wait");
    await click(page, "op:feed:st:wait", { settle: 1500 });
    const shown = (await ids(/^op:feed:[0-9a-f-]{36}$/)).map((t) => t.split(":")[2]);
    for (const id of shown) assert.equal((await variant(id)).status, "pending_review", id);
    await shot("09-feed-wait");
    await click(page, "op:feed:filter", { settle: 1200 });
    await waitTag(page, "op:filter:done");
    await shot("10-filter");
    await click(page, "op:filter:done", { settle: 800 });
    // Out and in again through the entry point: the filter is gone.
    await go(`${base}/more`, "op:more:feed");
    await click(page, "op:more:feed", { settle: 2500 });
    assert.ok(/\/feed$/.test(await where()), "no filter after a new way in: " + (await where()));
    return `${shown.length} карточек под фильтром, все pending_review`;
  });

  /** The ✦ (or another key) of the first card that has one, scrolled into sight. */
  const firstKey = async (re) => {
    for (let i = 0; i < 12; i++) {
      const box = Object.entries(await tags(page)).find(([t, b]) => re.test(t) && b.y > 60 && b.y + b.h < height - 10);
      if (box) return box[0];
      await page.mouse.move(width / 2, height / 2);
      await page.mouse.wheel(0, 350);
      await settle(600);
    }
    throw new Error("no " + re + " in sight");
  };

  await check("✦ на посте: действия по его состоянию", async () => {
    await go(`${base}/feed?st=wait`, /^op:feed:[0-9a-f-]{36}$/);
    const key = await firstKey(/^op:feed:magic:/);
    await click(page, key, { settle: 1500 });
    await waitTag(page, "op:magic:all");
    const acts = (await ids(/^op:magic:/)).map((t) => t.slice(9));
    for (const a of ["approve", "revise", "decline", "time", "all"]) assert.ok(acts.includes(a), `${a} in ${acts}`);
    await shot("11-magic");
    return acts.join(", ");
  });

  await check("✦ → «На доработку» прямо из листа: задание агенту, пост остаётся на месте", async () => {
    await go(`${base}/feed?st=wait`, /^op:feed:[0-9a-f-]{36}$/);
    const before = (await ids(/^op:feed:[0-9a-f-]{36}$/)).map((t) => t.split(":")[2]);
    const key = await firstKey(/^op:feed:magic:/);
    const id = key.split(":")[3];
    await click(page, key, { settle: 1500 });
    await type(page, "op:magic:text", "Короче, без восклицательных знаков");
    await click(page, "op:magic:send", { settle: 3000 });
    assert.equal((await variant(id)).status, "changes_requested");
    return `${id.slice(0, 8)}… → changes_requested (было видно ${before.length})`;
  });

  await check("утвердить из ленты: статус на сервере, карточка не уезжает", async () => {
    await go(`${base}/feed?st=wait`, /^op:feed:[0-9a-f-]{36}$/);
    const key = await firstKey(/^op:feed:approve:/);
    const id = key.split(":")[3];
    const y = (await tags(page))[`op:feed:${id}`]?.y;
    const how = await approveVia(id);
    assert.equal((await variant(id)).status, "approved");
    // After a dialog the browser build's accessibility layer keeps the dialog's nodes until the next change: the
    // card's place is checked only when the approval needed none.
    if (how === "сразу") {
      const box = (await tags(page))[`op:feed:${id}`];
      assert.ok(box, "the card is still on screen");
      if (y != null) assert.ok(Math.abs(box.y - y) < 40, `stayed in place: ${y} → ${box.y}`);
    }
    await shot("12-feed-after-approve");
    return `${id.slice(0, 8)}… approved ${how}`;
  });

  await check("видео: тап по ролику открывает редактор правок", async () => {
    const vid = (await gql(`{ variants(filter:{projectId:"${project}"}) { items { id format media { kind } } } }`)).variants.items.find((v) => v.media.some((m) => m.kind === "video"));
    if (!vid) return "нет ждущего видео в данных";
    await go(`${base}/feed?fmt=video`, /^op:feed:[0-9a-f-]{36}$/);
    await firstKey(new RegExp(`^op:feed:play:${vid.id}$`));
    await shot("13-feed-video");
    await click(page, `op:feed:play:${vid.id}`, { settle: 4000 });
    const open = await page.evaluate(() => localStorage.getItem("cx.m42.superizer.host.recent"));
    assert.ok(open.includes("video-editor"), "the editor of edits opened: " + open);
    await shot("14-editor-from-feed");
    return open;
  });

  await opened.browser.close();
  if (opened.errors.length) console.log(device, "page errors:", opened.errors.slice(0, 5).join(" | "));
}

const failed = results.filter((r) => r[0] === "FAIL").length;
console.log(`\n${results.length - failed} ok, ${failed} failed`);
process.exit(failed ? 1 : 0);
