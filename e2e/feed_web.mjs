// «Лента» and the stories in the browser build, against fresh dev data (`devtools/mobile-dev/run.sh start` in the
// server repo, wasm dist on :8090): `xvfb-run -a node e2e/feed_web.mjs` → screens/web-feed/{phone,tablet}/*.png.
// Each check is verified on the server where it changes something.
import assert from "node:assert/strict";
import fs from "node:fs";
import { open, APP, SERVER, signIn, click, type, waitTag, reveal, tags, video } from "./lib.mjs";

const SECOND = process.env.SECOND_URL ?? "http://localhost:17281";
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
/** What [probe] finds, asked for until it does. */
async function until(probe, ms, what) {
  for (const end = Date.now() + ms; ;) {
    const got = await probe();
    if (got) return got;
    if (Date.now() > end) throw new Error("not in time: " + what);
    await page.waitForTimeout(100);
  }
}
/** To the next page ([by] 1) or the one before, as a swipe does on a phone. */
async function swipe(by) {
  const { width, height } = page.viewportSize();
  await page.mouse.move(width / 2, height * 0.4);
  await page.mouse.wheel(0, by * height * 0.7);
  await settle(1800);
}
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
    // The next story: the wheel, as a swipe up on a phone; and back by the key.
    await swipe(1);
    const second = await where();
    assert.ok(!second.includes(id), "moved on: " + second);
    await shot("03-story-next");
    await page.keyboard.press("ArrowUp");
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

  await check("фильтр «Ждут решения»: только ждущие; новый вход в ленту — «Входящие»", async () => {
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

  await check("запланированные и опубликованные посты видны по своим фильтрам", async () => {
    const cards = /^op:feed:[0-9a-f-]{36}$/;
    const planned = ["approved", "scheduled", "publishing"];
    const checkStatuses = async (allowed) => {
      await waitTag(page, cards);
      const shown = await ids(cards);
      for (const tag of shown) assert.ok(allowed.includes((await variant(tag.split(":")[2])).status), tag);
      return shown.length;
    };
    await go(`${base}/feed`, cards);
    const inbox = ["pending_review", "changes_requested", "generating", "draft", "failed"];
    await checkStatuses(inbox);
    if (width < 620) {
      const chip = await waitTag(page, "op:feed:st:inbox");
      await page.mouse.move(chip.x + chip.w / 2, chip.y + chip.h / 2);
      await page.mouse.wheel(360, 0);
      await settle(400);
    }
    await click(page, "op:feed:st:out");
    assert.match(await where(), /\?st=out$/, "the published filter opens");
    const published = await checkStatuses(["published"]);
    await click(page, "op:feed:st:plan");
    assert.match(await where(), /\?st=plan$/, "the scheduled filter opens");
    const scheduled = await checkStatuses(planned);
    await go(`${base}/more`, "op:more:feed");
    await click(page, "op:more:feed");
    assert.equal(await where(), `${base}/feed`);
    await checkStatuses(inbox);
    return `${scheduled} запланированных и ${published} опубликованных карточек по фильтрам`;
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

  await check("утвердить из ленты: карточка уходит из «Входящих»", async () => {
    await go(`${base}/feed`, /^op:feed:[0-9a-f-]{36}$/);
    const inboxRoute = await where();
    const key = await firstKey(/^op:feed:approve:/);
    const id = key.split(":")[3];
    try {
      const how = await approveVia(id);
      await until(async () => (await variant(id)).status === "approved", 8000, `${id} is approved on the server`);
      await until(async () => !(await tags(page))[`op:feed:${id}`], 8000, "the approved card leaves the inbox");
      assert.equal(await where(), inboxRoute, "approval leaves the current feed open");
      await shot("12-feed-after-approve");
      await go(`${base}/feed?st=plan`, /^op:feed:[0-9a-f-]{36}$/);
      await reveal(page, `op:feed:${id}`);
      return `${id.slice(0, 8)}… утверждён ${how}, карточка перешла в «Запланировано»`;
    } finally {
      if ((await variant(id)).status === "approved") await gql(`mutation { revokeApproval(variantId:"${id}") { id } }`);
    }
  });

  await check("видео: тап по ролику — на весь экран, играет сразу; правки — отдельной кнопкой", async () => {
    await go("feed?fmt=video", /^op:feed:[0-9a-f-]{36}$/);
    const card = await firstKey(/^op:feed:play:/);
    const id = card.split(":")[3];
    await shot("13-feed-video");
    await click(page, card, { settle: 300 });
    await waitTag(page, "op:stories:screen", 8000);
    const playing = await until(async () => { const v = await video(page); return v && !v.paused && v.t > 0.3 ? v : null; }, 8000, "the video plays by itself");
    assert.ok((await where()).includes(`stories/variant/${id}`) || (await where()).includes(`variant/${id}`), "the link names the video: " + (await where()));
    assert.ok((await where()).includes("src=feed"), "opened from the feed");
    await shot("14-video");
    // A tap stops it and a tap goes on.
    const area = (await tags(page))[`op:stories:video:${id}`];
    const tap = () => page.mouse.click(area.x + area.w / 2, area.y + area.h / 2);
    await tap();
    await settle(600);
    const stopped = await video(page);
    assert.ok(stopped.paused, "a tap stops it");
    await tap();
    await settle(900);
    const on = await video(page);
    assert.ok(!on.paused && on.t !== stopped.t, "a second tap goes on");
    // The sound, by its key and back.
    const loud = on.muted;
    await click(page, "op:stories:sound", { settle: 400 });
    assert.equal((await video(page)).muted, !loud, "the sound key");
    await click(page, "op:stories:sound", { settle: 400 });
    // The line of the video seeks.
    const line = (await tags(page))["op:stories:seek"];
    await page.mouse.click(line.x + line.w * 0.7, line.y + line.h / 2);
    await settle(500);
    const sought = await video(page);
    assert.ok(Math.abs(sought.t / sought.duration - 0.72) < 0.12, `sought to ${sought.t} of ${sought.duration}`);
    // Halfway through a swipe: no other page's video hangs over this one.
    const count = () => page.evaluate(() => { let n = 0; const walk = (r) => { n += r.querySelectorAll("video").length; for (const e of r.querySelectorAll("*")) if (e.shadowRoot) walk(e.shadowRoot); }; walk(document); return n; });
    assert.equal(await count(), 1, "one video on the page");
    await swipe(1);
    const next = await until(async () => { const v = await video(page); return v && !v.paused && v.t > 0.3 && v.src !== playing.src ? v : null; }, 8000, "the next video plays");
    const after = await where();
    assert.ok(!after.includes(id), "the link moved on");
    assert.equal(await count(), 1, "still one video on the page");
    await shot("15-video-next");
    // The taps are this video's now, not the one's before.
    await tap();
    await settle(600);
    assert.ok((await video(page)).paused, "a tap stops the next video too");
    await tap();
    await settle(900);
    assert.ok(!(await video(page)).paused, "and goes on with it");
    // The editor of edits is a button of its own; the way back leads to the feed.
    await page.keyboard.press("ArrowUp");
    await settle(1800);
    await click(page, "op:stories:edits", { settle: 4000 });
    assert.ok((await page.evaluate(() => localStorage.getItem("cx.m42.superizer.host.recent"))).includes("video-editor"), "the editor opened");
    await shot("16-editor-from-video");
    // The editor is an app of its own: back from it, the same video and the same one after it.
    await click(page, "op:editor:close", { settle: 2500 });
    await waitTag(page, "op:stories:screen", 8000);
    assert.ok((await where()).includes(id) && (await where()).includes("fmt=video"), "back to the same video: " + (await where()));
    await swipe(1);
    assert.equal(await where(), after, "the next one is the same as before the editor");
    await click(page, "op:stories:close", { settle: 1200 });
    assert.equal(await where(), "feed?fmt=video", "back in the feed under its filter");
    return `старт на ${playing.t} с, ${/\/preview\?/.test(playing.src) ? "лёгкая копия" : "оригинал"}; следующее: ${next.duration} с`;
  });

  await opened.browser.close();
  if (opened.errors.length) console.log(device, "page errors:", opened.errors.slice(0, 5).join(" | "));
}

const failed = results.filter((r) => r[0] === "FAIL").length;
console.log(`\n${results.length - failed} ok, ${failed} failed`);
process.exit(failed ? 1 : 0);
