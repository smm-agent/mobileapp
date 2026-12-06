package openpost.data

internal actual suspend fun solveCaptcha(task: ByteArray): String = PortablePuzzle.solve(task)
