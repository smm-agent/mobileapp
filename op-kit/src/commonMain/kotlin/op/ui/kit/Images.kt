package op.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Size
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Lucide
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Kit

/**
 * How a picture of a server is fetched: the loader (its HTTP client adds the connection's token) and how a
 * server's relative `/media/…` becomes an absolute URL. Provided by each app at its root.
 */
class Pictures(val loader: ImageLoader, val absolute: (conn: String, url: String) -> String)

val LocalPictures = staticCompositionLocalOf<Pictures?> { null }

/**
 * A picture of connection [conn]'s server; a quiet placeholder while there is none.
 * [original] decodes it at the file's own size, not the size on screen, so that it stays sharp when zoomed in;
 * [onSize] tells that size once the picture is here.
 */
@Composable
fun RemoteImage(
    conn: String,
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    description: String? = null,
    original: Boolean = false,
    onSize: ((Size) -> Unit)? = null,
) {
    val pictures = LocalPictures.current
    if (url.isNullOrBlank() || pictures == null) {
        Box(modifier.background(Kit.colors.muted), contentAlignment = Alignment.Center) {
            Icon(Lucide.Image, null, tint = Kit.colors.mutedForeground.copy(alpha = 0.6f))
        }
        return
    }
    val address = pictures.absolute(conn, url)
    val context = LocalPlatformContext.current
    AsyncImage(
        model = if (original) ImageRequest.Builder(context).data(address).size(coil3.size.Size.ORIGINAL).build() else address,
        onSuccess = onSize?.let { tell -> { tell(it.painter.intrinsicSize) } },
        contentDescription = description,
        imageLoader = pictures.loader,
        modifier = modifier.background(Color.Black.copy(alpha = 0.04f)),
        contentScale = contentScale,
    )
}
