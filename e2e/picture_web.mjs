// A tap on the picture of a post's preview opens it on the whole screen, a double tap looks closer, «Закрыть»
// returns to the post. Reads the stand only. `xvfb-run -a node picture_web.mjs` → screens/web-picture/*.png
import fs from "node:fs";
import { open, APP, SERVER, signIn, tags, waitTag, click } from "./lib.mjs";

const SHOTS = new URL("../screens/web-picture/", import.meta.url).pathname;
fs.mkdirSync(SHOTS, { recursive: true });

for (const [device, width, height] of [["phone", 390, 844], ["tablet", 1180, 820]]) {
  const { browser, page, errors } = await open({ width, height });
  await signIn(page);
  const gql = (query) => page.evaluate(async ([server, query]) => {
    const conn = JSON.parse(localStorage.getItem("openpost:connections"))[0];
    const r = await fetch(`${server}/graphql`, { method: "POST", headers: { Authorization: `Bearer ${localStorage.getItem("openpost:token:" + conn.id)}`, "Content-Type": "application/json" }, body: JSON.stringify({ query }) });
    const body = await r.json();
    if (body.errors) throw new Error(body.errors[0].message);
    return body.data;
  }, [SERVER, query]);
  const conn = await page.evaluate(() => JSON.parse(localStorage.getItem("openpost:connections"))[0].id);
  const projects = (await gql("{ projects { id name } }")).projects;
  // Discord first; VK is drawn by the same layout when the stand has no Discord post with a picture.
  let found;
  for (const net of ["discord", "vk", "telegram"]) {
    for (const p of projects) {
      const items = (await gql(`{ variants(filter:{projectId:"${p.id}", status:["pending_review","changes_requested","approved","draft"]}) { items { id publicationId account { socialNetwork } format media { kind } } } }`)).variants.items;
      const v = items.find((x) => x.account?.socialNetwork === net && x.media.some((m) => m.kind === "image") && !x.media.some((m) => m.kind === "video"));
      if (v) { found = { ...v, project: p.id }; break; }
    }
    if (found) break;
  }
  if (!found) throw new Error("no post with a picture on the stand");
  const at = `c/${conn}/p/${found.project}/pub/${found.publicationId}/${found.id}`;
  await page.goto(APP + "?link=" + encodeURIComponent(`openpost://app/openpost/open?at=${encodeURIComponent(at)}`));
  await waitTag(page, "op:picture", 30000);
  await page.waitForTimeout(2500);
  await page.screenshot({ path: `${SHOTS}${device}-1-post.png` });
  await click(page, "op:picture", { settle: 3000 });
  await waitTag(page, "op:viewer");
  await page.screenshot({ path: `${SHOTS}${device}-2-whole.png` });
  const box = await waitTag(page, "op:viewer:whole");
  // Two taps a moment apart: Compose ignores a second one that follows faster than a finger could.
  await page.mouse.click(box.x + box.w / 2, box.y + box.h / 2);
  await page.waitForTimeout(120);
  await page.mouse.click(box.x + box.w / 2, box.y + box.h / 2);
  await waitTag(page, "op:viewer:zoomed", 8000);
  await page.waitForTimeout(1200);
  await page.screenshot({ path: `${SHOTS}${device}-3-zoomed.png` });
  await click(page, "op:viewer:close", { settle: 2000 });
  await waitTag(page, "op:picture");
  const left = Object.keys(await tags(page)).filter((t) => t.startsWith("op:viewer"));
  console.log(device, found.account.socialNetwork, found.format, "viewer left after close:", left.length);
  // Into the marks' editor and back: the viewer is still there.
  await click(page, "op:picture", { settle: 2500 });
  await click(page, "op:viewer:editor", { settle: 3500 });
  await waitTag(page, /marks:picture$/);
  await click(page, /marks:close$/, { settle: 3500 });
  await waitTag(page, "op:viewer");
  console.log(device, "back from the editor to the viewer");
  // Every platform side by side: the picture opens, «Закрыть» returns to the comparison.
  const link = (path) => APP + "?link=" + encodeURIComponent(`openpost://app/openpost/open?at=${encodeURIComponent(path)}`);
  await page.goto(link(`${at}?view=preview`));
  await waitTag(page, "op:picture", 30000);
  await page.waitForTimeout(2000);
  await click(page, "op:picture", { settle: 2500 });
  await waitTag(page, "op:viewer");
  await click(page, "op:viewer:close", { settle: 2000 });
  await waitTag(page, "op:picture");
  console.log(device, "side by side -> viewer -> side by side");
  // A picture of the library.
  const file = (await gql(`{ media(projectId:"${found.project}", kind:"image") { items { id } } }`)).media.items[0].id;
  await page.goto(link(`c/${conn}/p/${found.project}/media?item=${file}`));
  await waitTag(page, "op:media-picture", 30000);
  await page.waitForTimeout(2000);
  // The web build's accessibility layer keeps a closed dialog's elements, so here the screen itself is looked at:
  // the viewer's «Закрыть» sits in the top left corner.
  await click(page, "op:media-picture", { settle: 2500 });
  await page.screenshot({ path: `${SHOTS}${device}-4-library.png` });
  await page.mouse.click(32, 28);
  await page.waitForTimeout(2000);
  await page.screenshot({ path: `${SHOTS}${device}-5-library-closed.png` });
  console.log(device, "library walked; errors:", errors.slice(0, 5));
  await browser.close();
}
