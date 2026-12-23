package op.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** The JVM build exists for tests only: a black box stands for the picture. */
@Composable
actual fun VideoSurface(url: String?, controller: PlayerController, modifier: Modifier, covered: Boolean, marks: List<FrameMark>, story: Boolean) {
    Box(modifier.background(Color.Black))
}

actual val drawsOverVideo: Boolean = true
