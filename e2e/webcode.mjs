// Prints a pairing code as the web's «Подключить приложение» shows it (signed in as Bob).
import { chromium, SERVER } from "./lib.mjs";

const browser = await chromium.launch({ executablePath: "/usr/bin/chromium" });
const page = await browser.newPage();
await page.goto(`${SERVER}/profile/app`);
await page.waitForTimeout(3000);
await page.locator("input:not([type=hidden]):not([type=password])").first().fill("bob@example.com");
await page.locator("input[type=password]").fill("bob-dev-2026");
await page.locator("button[type=submit], input[type=submit]").first().click();
await page.waitForTimeout(5000);
if (!page.url().includes("/profile/app")) await page.goto(`${SERVER}/profile/app`);
console.log("CODE", (await page.getByTestId("pairing-code").textContent({ timeout: 20000 })).trim());
await browser.close();
