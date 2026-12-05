@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package openpost.data

import kotlin.js.Promise
import kotlinx.coroutines.await

/** In the browser: BigInt for the squarings, in slices so the page keeps drawing, WebCrypto for the rest. */
internal actual suspend fun solveCaptcha(task: ByteArray): String =
    solveInBrowser(task.joinToString(",") { (it.toInt() and 0xff).toString() }).await<JsString>().toString()

private fun solveInBrowser(csv: String): Promise<JsString> = js(
    """(async () => {
        const task = Uint8Array.from(csv.split(',').map(Number));
        let at = 0;
        const big = (bytes) => bytes.reduce((acc, v) => (acc << 8n) | BigInt(v), 0n);
        const int = (from) => task.slice(from, from + 4).reduce((acc, v) => acc * 256 + v, 0);
        const number = () => { const len = int(at); const v = big(task.slice(at + 4, at + 4 + len)); at += 4 + len; return v; };
        const n = number(), a = number(), t = number(), ck = number();
        const sealed = task.slice(at);
        let x = a % n;
        for (let left = Number(t); left > 0; ) {
            const slice = Math.min(left, 100000);
            for (let i = 0; i < slice; i++) x = (x * x) % n;
            left -= slice;
            await new Promise((r) => setTimeout(r, 0));
        }
        let k = ck - x;
        const key = [];
        while (k > 0n) { key.unshift(Number(k & 255n)); k >>= 8n; }
        if (sealed[0] !== 1) throw new Error('unsupported captcha version');
        const salt = sealed.slice(1, 33);
        const rounds = sealed.slice(33, 37).reduce((acc, v) => acc * 256 + v, 0);
        const iv = sealed.slice(37, 53);
        const base = await crypto.subtle.importKey('raw', Uint8Array.from(key), 'PBKDF2', false, ['deriveBits']);
        const raw = await crypto.subtle.deriveBits({ name: 'PBKDF2', salt, iterations: rounds, hash: 'SHA-256' }, base, 256);
        const aes = await crypto.subtle.importKey('raw', raw, 'AES-GCM', false, ['decrypt']);
        const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv, tagLength: 128 }, aes, sealed.slice(53));
        return new TextDecoder().decode(plain);
    })()""",
)
