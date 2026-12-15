// Opens every screen of OpenPost and the editors by its own link, on a phone and a tablet, and takes a picture.
// `xvfb-run -a node screens.mjs` → screens/web/{phone,tablet}/*.png
import fs from "node:fs";
import { open, APP, SERVER, SHOTS, signIn, tags } from "./lib.mjs";

const only = process.env.ONLY;
const sizes = { phone: [390, 844], tablet: [1180, 820] };
const report = [];

for (const [device, [width, height]] of Object.entries(sizes)) {
  if (process.env.DEVICE && process.env.DEVICE !== device) continue;
  const { browser, page, errors } = await open({ width, height });
  fs.mkdirSync(`${SHOTS}${device}`, { recursive: true });
  await signIn(page);
  const gql = (query) => page.evaluate(async ([server, query]) => {
    const conn = JSON.parse(localStorage.getItem("openpost:connections"))[0];
    const r = await fetch(`${server}/graphql`, { method: "POST", headers: { Authorization: `Bearer ${localStorage.getItem("openpost:token:" + conn.id)}`, "Content-Type": "application/json" }, body: JSON.stringify({ query }) });
    const body = await r.json();
    if (body.errors) throw new Error(body.errors[0].message);
    return body.data;
  }, [SERVER, query]);
  const conn = await page.evaluate(() => JSON.parse(localStorage.getItem("openpost:connections"))[0].id);
  const p = (await gql("{ projects { id name } }")).projects.find((x) => x.name === "RestoApp").id;
  const queue = (await gql(`{ reviewQueue(projectId:"${p}") { groups { publication { id } variants { id format media { id kind } } } } }`)).reviewQueue.groups;
  const all = queue.flatMap((g) => g.variants.map((v) => ({ ...v, pub: g.publication.id })));
  const video = all.find((v) => v.media.some((m) => m.kind === "video"));
  const picture = all.find((v) => v.media.some((m) => m.kind === "image"));
  const task = (await gql(`{ taskQuestions(projectId:"${p}") { taskId } }`)).taskQuestions[0].taskId;
  const plan = (await gql(`{ contentPlans(projectId:"${p}") { id } }`)).contentPlans[0].id;
  const media = (await gql(`{ media(projectId:"${p}", kind:"video") { items { id } } }`)).media.items[0].id;
  const chunk = (await gql(`{ chunks(projectId:"${p}") { id } }`)).chunks[0].id;
  const note = (await gql(`{ videoNotes(variantId:"${video.id}") { id status text } }`)).videoNotes.find((n) => n.status === "open" && n.text).id;
  const base = `c/${conn}/p/${p}`;
  const app = (at) => `openpost://app/openpost/open?at=${encodeURIComponent(at)}`;
  const edits = (extra) => `openpost://app/video-editor/edits?conn=${conn}&project=${p}&pub=${video.pub}&net=${video.id}${extra}`;
  const screens = {
    summary: app("summary"), projects: app("projects"),
    home: app(`${base}/home`), review: app(`${base}/review`), "review-revise": app(`${base}/review?revise=${picture.id}`),
    pub: app(`${base}/pub/${picture.pub}/${picture.id}`), "pub-preview": app(`${base}/pub/${video.pub}/${video.id}?view=preview`),
    "pub-history": app(`${base}/pub/${video.pub}/${video.id}?view=history`), "pub-time": app(`${base}/pub/${picture.pub}/${picture.id}?view=time`),
    "pub-decline": app(`${base}/pub/${picture.pub}/${picture.id}?view=decline`),
    tasks: app(`${base}/tasks`), "tasks-board": app(`${base}/tasks?view=board`), task: app(`${base}/tasks/${task}`), "task-new": app(`${base}/tasks/new`),
    "pubs-calendar": app(`${base}/tasks?view=calendar`), "pubs-calendar-day": app(`${base}/tasks?view=calendar&day=1`), "pubs-help": app(`${base}/tasks?pf=help`), "pubs-out": app(`${base}/tasks?pf=out`),
    plans: app(`${base}/plans`), plan: app(`${base}/plans/${plan}`), media: app(`${base}/media`), "media-item": app(`${base}/media?item=${media}`),
    more: app(`${base}/more`), platforms: app(`${base}/s/platforms`), audiences: app(`${base}/s/audiences`), "post-types": app(`${base}/s/post-types`),
    themes: app(`${base}/s/themes`), chunks: app(`${base}/s/chunks`), chunk: app(`${base}/s/chunks/${chunk}`), agents: app(`${base}/s/agents`),
    settings: app(`${base}/s/settings`), profile: app(`${base}/s/profile`),
    notifications: app("notifications"), "notify-settings": app("notifications/settings"), connections: app("connections"), connect: app("connect/manual"),
    editor: edits(""), "editor-note": edits(`&note=${note}`), "editor-list": edits("&view=list"), "editor-send": edits("&view=send"), "editor-versions": edits("&view=versions"),
  };
  for (const [name, link] of Object.entries(screens)) {
    if (only && !name.startsWith(only)) continue;
    const before = errors.length;
    await page.goto(APP + "?link=" + encodeURIComponent(link));
    await page.waitForTimeout(name.startsWith("editor") || name === "media-item" ? 6500 : 3800);
    await page.screenshot({ path: `${SHOTS}${device}/${name}.png` });
    const t = Object.keys(await tags(page));
    report.push(`${device} ${name}: ${t.length} tags${errors.length > before ? " ERRORS " + errors.slice(before).join(" | ").slice(0, 300) : ""}`);
  }
  await browser.close();
}
console.log(report.join("\n"));
