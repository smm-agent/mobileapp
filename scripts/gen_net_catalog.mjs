// Генерирует op-kit/.../NetCatalog.kt из таблиц сайта OpenPost (одна правда о площадках: название, цвет, значок).
// Запуск: node scripts/gen_net_catalog.mjs /prj/layers-fw/openpost/layers/app-openpost-web/web/src/v2
import { readFileSync, writeFileSync } from "node:fs";
const dir = process.argv[2];
if (!dir) { console.error("укажите папку web/src/v2"); process.exit(1); }
const nets = readFileSync(`${dir}/networks.ts`, "utf8");
const icons = readFileSync(`${dir}/networkIcons.ts`, "utf8");
const meta = [...nets.matchAll(/^  ([a-z_0-9]+): \{\s*\n\s*label: "([^"]+)",\s*\n\s*mark: "([^"]+)",\s*\n\s*color: "([^"]+)"/gm)]
  .map((m) => ({ id: m[1], label: m[2], mark: m[3], color: m[4] }));
const glyphs = [...icons.matchAll(/^  ([a-z_0-9]+):\s+\{ path: "([^"]+)", color: "(#[0-9A-Fa-f]{6})" \}/gm)]
  .map((m) => ({ id: m[1], path: m[2], color: m[3] }));
if (meta.length < 40 || glyphs.length < 20) { console.error("разбор не удался", meta.length, glyphs.length); process.exit(1); }
const k = (s) => s.replace(/\\/g, "\\\\").replace(/"/g, '\\"').replace(/\$/g, "\\$");
const hex = (c) => "0xFF" + c.replace("#", "").toUpperCase();
let out = `package op.ui.kit

import androidx.compose.ui.graphics.Color

/*
 * Площадки сайта OpenPost: название, цвет, значок. Сгенерировано scripts/gen_net_catalog.mjs из web/src/v2/networks.ts
 * и networkIcons.ts (значки — simple-icons, CC0; товарные знаки принадлежат площадкам и нужны только для обозначения
 * самой площадки). Не править руками: поменяйте таблицы сайта и запустите генератор заново.
 */

/** Площадки сайта: id, название, фирменный цвет, метка из двух букв. */
internal val SITE_NETS: List<NetInfo> = listOf(
`;
for (const m of meta) out += `    NetInfo("${m.id}", "${k(m.label)}", Color(${hex(m.color)}), "${k(m.mark.toLowerCase())}"),\n`;
out += `)\n\n/** Фирменные значки (контур 24×24) и цвет площадки. */\nclass NetGlyph(val path: String, val color: Color)\n\nval NET_GLYPHS: Map<String, NetGlyph> = mapOf(\n`;
for (const g of glyphs) out += `    "${g.id}" to NetGlyph("${k(g.path)}", Color(${hex(g.color)})),\n`;
out += `)\n`;
writeFileSync("op-kit/src/commonMain/kotlin/op/ui/kit/NetCatalog.kt", out);
console.log("площадок", meta.length, "значков", glyphs.length);
