package openpost.data

/**
 * Solves the server's sign-in captcha: adminizer's `crypto-puzzle`, a time-lock puzzle. The task is
 * `[len n][n][len a][a][len t][t][len Ck][Ck][sealed answer]`; the key is `Ck - a^(2^t) mod n`, and the answer is
 * sealed with it (PBKDF2-SHA256, AES-256-GCM). Seconds of arithmetic, off the screen's way.
 */
internal expect suspend fun solveCaptcha(task: ByteArray): String
