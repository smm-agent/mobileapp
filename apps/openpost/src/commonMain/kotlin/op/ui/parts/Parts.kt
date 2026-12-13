package op.ui.parts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Instagram
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Youtube
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import op.ui.kit.NET_GLYPHS
import op.ui.kit.NetInfo
import op.theme.Type

/** OpenPost's mark: a «P» on the navy square, the word beside it when there is room. */
@Composable
fun OpLogo(size: Dp = 30.dp, word: Boolean = true, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(Color(0xFF0D264F)), contentAlignment = Alignment.Center) {
            Text("P", style = Type.bodyMedium.copy(fontWeight = FontWeight.Bold, fontSize = TextUnit(size.value * 0.56f, TextUnitType.Sp)), color = Color.White)
        }
        if (word) Text("OpenPost", style = Kit.typography.h4.copy(fontWeight = FontWeight.Bold), color = Kit.colors.foreground)
    }
}

/** A platform's face: its colour and its sign. */
@Composable
fun NetBadge(net: NetInfo, size: Dp = 28.dp, modifier: Modifier = Modifier) {
    val shape = if (net.id == "youtube") RoundedCornerShape(size * 0.28f) else CircleShape
    val fill = if (net.id == "instagram") Brush.linearGradient(listOf(Color(0xFFFEDA75), Color(0xFFD62976), Color(0xFF4F5BD5))) else Brush.linearGradient(listOf(net.color, net.color))
    Box(modifier.size(size).clip(shape).background(fill), contentAlignment = Alignment.Center) {
        val glyph = NET_GLYPHS[net.id]
        val icon: ImageVector? = if (glyph != null) null else when (net.id) {
            "telegram" -> Lucide.Send
            "instagram" -> Lucide.Instagram
            "youtube" -> Lucide.Youtube
            "twogis", "yandex_maps", "google_business" -> Lucide.MapPin
            else -> null
        }
        if (glyph != null) {
            // Фирменный значок площадки (контур 24×24) на её цвете; светлый фон — тёмный значок.
            val path = remember(glyph.path) { PathParser().parsePathString(glyph.path).toPath() }
            val ink = if (net.color.luminance() > 0.6f) Color(0xFF111111) else Color.White
            Canvas(Modifier.size(size * 0.56f)) { scale(this.size.width / 24f, pivot = Offset.Zero) { drawPath(path, ink) } }
        } else if (icon != null) Icon(icon, null, size = size * 0.55f, tint = Color.White)
        else Text(
            when (net.id) { "vk" -> "VK"; "dzen" -> "Д"; "tiktok" -> "♪"; else -> net.glyph.uppercase() },
            style = Type.caption.copy(fontWeight = FontWeight.Bold, fontSize = TextUnit(size.value * 0.36f, TextUnitType.Sp)),
            color = Color.White,
        )
    }
}

/** A person's initials on a colour picked from the name. */
@Composable
fun Avatar(name: String, size: Dp = 34.dp, modifier: Modifier = Modifier) {
    val initials = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    Box(
        modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFE8A07A), Color(0xFFB5577A)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(initials, style = Type.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = TextUnit(size.value * 0.38f, TextUnitType.Sp)), color = Color.White)
    }
}

/** The colour of a connection: a small dot, everywhere a project or a notification names its account. */
@Composable
fun ConnDot(color: Color, size: Dp = 10.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(color))
}

/** A count over an icon or beside a label; [ring] cuts it out of what is under it. */
@Composable
fun CountBadge(count: Int, modifier: Modifier = Modifier, color: Color = Color(0xFFE5484D), ring: Color? = null) {
    Box(
        modifier.defaultMinSize(minWidth = 18.dp).height(18.dp).clip(CircleShape)
            .then(if (ring != null) Modifier.border(2.dp, ring, CircleShape) else Modifier)
            .background(color).padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(count.toString(), style = Type.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = TextUnit(11f, TextUnitType.Sp)), color = Color.White)
    }
}

/** A thin bar of a share done. */
@Composable
fun Progress(value: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(Kit.colors.muted)) {
        Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
    }
}

private val pictureTints = listOf(
    listOf(Color(0xFFF3B25B), Color(0xFF8A4B22)),
    listOf(Color(0xFFD9BE94), Color(0xFF7A5B3A)),
    listOf(Color(0xFF7FB77E), Color(0xFF2F5D3A)),
)

/** A media placeholder of the demo: a warm gradient with an image sign, until the exported pictures are in. */
@Composable
fun Picture(index: Int, modifier: Modifier = Modifier) {
    val c = pictureTints[index % pictureTints.size]
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(c)), contentAlignment = Alignment.Center) {
        Icon(Lucide.Image, null, size = 22.dp, tint = Color.White.copy(alpha = 0.85f))
    }
}

/** A platform's face by the server's name for it (`telegram`, `vk`, …). */
@Composable
fun NetBadge(net: String, size: Dp = 28.dp, modifier: Modifier = Modifier) = NetBadge(op.ui.kit.Nets.of(net), size, modifier)
