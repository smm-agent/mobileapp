// The player probe: review → the video variant → «Правки видео» → play and seek → «Готово».
import { open, signIn, click, waitTag, shot, video, tags } from "./lib.mjs";

const headless = process.env.HEADED !== "1";
const { browser, page, errors } = await open({ headless });
await signIn(page);
await click(page, "op:tab:Review", { settle: 2500 });
const all = await tags(page);
console.log("tags on review:", Object.keys(all).filter((t) => t.startsWith("op:")).join(" "));
await click(page, "op:f:video");
const card = await waitTag(page, /^op:queue:/);
await page.mouse.click(card.x + 80, card.y + 90);
await click(page, "op:open-edits", { settle: 5000 });
console.log("video:", JSON.stringify(await video(page)));
await shot(page, headless ? "player-headless" : "player-headed");
console.log("errors:", errors);
await browser.close();
