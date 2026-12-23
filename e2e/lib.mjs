// Browser walk-throughs of the wasm build against the LOCAL dev servers. Compose draws on a canvas, so the
// walk finds elements by the accessibility layer's ids (test tags: `op:<name>`, `<appId>:<element>`).
import { createRequire } from "node:module";

const require = createRequire(process.env.PLAYWRIGHT_FROM ?? "/home/dev0/.npm/_npx/9833c18b2d85bc59/node_modules/package.json");
export const { chromium } = require("playwright");

export const APP = process.env.APP_URL ?? "http://localhost:8090/";
export const SERVER = process.env.SERVER_URL ?? "http://localhost:17280";
export const SHOTS = new URL("../screens/web/", import.meta.url).pathname;

export async function open({ width = 390, height = 844, headless = false, args = [] } = {}) {
  // Run headed under Xvfb with Mesa (`xvfb-run -a node …`): headless Chromium draws WebGL with SwiftShader,
  // whose compositor loses the canvas around an HTML <video> in screenshots.
  if (!headless) args = ["--use-gl=angle", "--use-angle=gl", "--ignore-gpu-blocklist", ...args];
  const browser = await chromium.launch({ headless, executablePath: process.env.CHROMIUM ?? "/usr/bin/chromium", args });
  const context = await browser.newContext({ viewport: { width, height }, locale: "ru-RU" });
  const page = await context.newPage();
  const errors = [];
  page.on("pageerror", (e) => errors.push(String(e).slice(0, 300)));
  page.on("console", (m) => { if (m.type() === "error" && !m.text().includes("404")) errors.push(m.text().slice(0, 300)); });
  return { browser, context, page, errors };
}

/** The boxes of every element with a test tag: the semantics layer lays one div over each. */
export async function tags(page) {
  return page.evaluate(() => {
    const out = {};
    const walk = (root) => {
      for (const el of root.querySelectorAll("*")) {
        if (el.id && el.id.includes(":")) {
          const r = el.getBoundingClientRect();
          if (r.width > 0 && r.height > 0) out[el.id] = { x: r.x, y: r.y, w: r.width, h: r.height, text: el.textContent };
        }
        if (el.shadowRoot) walk(el.shadowRoot);
      }
    };
    walk(document);
    return out;
  });
}

export async function waitTag(page, tag, timeout = 20000) {
  const until = Date.now() + timeout;
  for (;;) {
    const found = Object.entries(await tags(page)).find(([id]) => (tag instanceof RegExp ? tag.test(id) : id === tag));
    if (found) return { id: found[0], ...found[1] };
    if (Date.now() > until) throw new Error(`no element ${tag}; have: ${Object.keys(await tags(page)).join(" ")}`);
    await page.waitForTimeout(200);
  }
}

/** The element, scrolling the page down to it when it is below the fold (only what is drawn has a box). */
export async function reveal(page, tag, timeout = 20000) {
  const size = page.viewportSize();
  const until = Date.now() + timeout;
  let scrolled = 0;
  for (;;) {
    const found = Object.entries(await tags(page)).find(([id]) => (tag instanceof RegExp ? tag.test(id) : id === tag));
    const fixed = found && /(approve|revise|decline|unapprove|retry|submit|tab:|:done|:close|:play)/.test(found[0]);
    if (found && (fixed || (found[1].h >= 16 && found[1].y + found[1].h / 2 < size.height - 90))) return { id: found[0], ...found[1] };
    if (Date.now() > until) return waitTag(page, tag, 0);
    await page.waitForTimeout(300);
    // Give a screen time to load before looking for the element further down.
    if (Date.now() > until - timeout + 1500 && scrolled < 10) {
      await page.mouse.move(size.width / 2, size.height / 2);
      await page.mouse.wheel(0, 260);
      await page.waitForTimeout(250);
      scrolled++;
    }
  }
}

export async function click(page, tag, { settle = 800 } = {}) {
  const box = await reveal(page, tag);
  await page.mouse.click(box.x + box.w / 2, box.y + box.h / 2);
  await page.waitForTimeout(settle);
  return box;
}

export async function type(page, tag, text) {
  await click(page, tag, { settle: 300 });
  await page.keyboard.press("Control+A");
  await page.keyboard.type(text, { delay: 10 });
  await page.waitForTimeout(200);
}

export async function shot(page, name) {
  await page.screenshot({ path: `${SHOTS}${name}.png` });
}

export async function video(page) {
  return page.evaluate(() => {
    const find = (root) => {
      const x = root.querySelector("video");
      if (x) return x;
      for (const el of root.querySelectorAll("*")) if (el.shadowRoot) { const y = find(el.shadowRoot); if (y) return y; }
      return null;
    };
    const v = find(document);
    return v && { w: v.videoWidth, h: v.videoHeight, duration: v.duration, t: +v.currentTime.toFixed(2), paused: v.paused, muted: v.muted, ready: v.readyState, src: v.currentSrc };
  });
}

export async function signIn(page, email = "anna@example.com", password = "anna-dev-2026") {
  await page.goto(APP);
  await waitTag(page, "op:connect:email", 40000);
  // Another server than the build's own default (`localhost:17280`).
  if (process.env.SERVER_URL) await type(page, "op:connect:server", SERVER);
  await type(page, "op:connect:email", email);
  await type(page, "op:connect:password", password);
  await click(page, "op:connect:login", { settle: 1500 });
  await waitTag(page, /^op:(tab|rail):Review$/, 30000);
  await page.waitForTimeout(1000);
}
