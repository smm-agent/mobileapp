package op.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import cx.m42.superizer.kit.DarkKitColors
import cx.m42.superizer.kit.KitColors
import cx.m42.superizer.kit.KitShapes
import cx.m42.superizer.kit.KitTheme
import cx.m42.superizer.kit.KitTypography
import cx.m42.superizer.kit.LightKitColors
import op.res.Res
import op.res.dejavu_sans_mono
import op.res.inter_bold
import op.res.inter_medium
import op.res.inter_regular
import op.res.inter_semi_bold
import org.jetbrains.compose.resources.Font

/**
 * What OpenPost adds to the kit's palette — the web app's (index.css): a navy brand on a cool grey page in the
 * light theme, a light blue on near-black in the dark one. Everything a screen paints comes from here or from
 * `Kit.colors`; a screen never writes a colour literal, except a platform's own colour ([op.data.Nets]).
 */
@Immutable
data class OpColors(
    /** The page behind the cards; `Kit.colors.background` stays the fill of fields and buttons. */
    val canvas: Color,
    val sidebar: Color,
    val brand: Color,
    /** A tinted fill: the selected navigation item, an icon tile, a chosen option. */
    val brandSoft: Color,
    /** Brand-coloured text and icons on `brandSoft` or on a card. */
    val brandText: Color,
    val brandBorder: Color,
    val heroFrom: Color,
    val heroTo: Color,
    val chart: List<Color>,
    val grid: Color,
    /** The stage under a video or a picture being reviewed: dark in both themes. */
    val stage: Color,
    val stageText: Color,
    val stageMuted: Color,
    val stageLine: Color,
    val shadow: Color,
    // The statuses of the web app's tones (components/v2/status/tones.ts).
    val revise: Color,
    val scheduled: Color,
    val published: Color,
    // An edit on the stage, by its status: the stage is dark in both themes, so these do not change.
    val noteOpen: Color = Color(0xFFF5A524),
    val noteDone: Color = Color(0xFF3CCB7F),
    val noteDeclined: Color = Color(0xFFF0565B),
    val playhead: Color = Color(0xFFFFFFFF),
) {
    val hero: Brush get() = Brush.linearGradient(listOf(heroFrom, heroTo))
}

private val Navy = Color(0xFF0D264F)

val LightOpColors = OpColors(
    canvas = Color(0xFFF8FAFB),
    sidebar = Color(0xFFFFFFFF),
    brand = Navy,
    brandSoft = Color(0xFFEBEFF5),
    brandText = Navy,
    brandBorder = Color(0xFFC9D4E5),
    heroFrom = Color(0xFF0D264F),
    heroTo = Color(0xFF2B5BA8),
    chart = listOf(Color(0xFF2B5BA8), Color(0xFF12A594), Color(0xFFF2A20C), Color(0xFFE5578A), Color(0xFF7C66DC), Color(0xFF8B8D98)),
    grid = Color(0xFFE7EBF0),
    stage = Color(0xFF0B0E13),
    stageText = Color(0xFFE6EAF0),
    stageMuted = Color(0xFF8D97A6),
    stageLine = Color(0xFF262C36),
    shadow = Color(0x1A0D1B2E),
    revise = Color(0xFFD9480F),
    scheduled = Color(0xFF6D4ACF),
    published = Color(0xFF0E8A5F),
)

val DarkOpColors = OpColors(
    canvas = Color(0xFF11151C),
    sidebar = Color(0xFF141922),
    brand = Color(0xFF6EABF7),
    brandSoft = Color(0xFF1B2A44),
    brandText = Color(0xFF9CC6FA),
    brandBorder = Color(0xFF2A4670),
    heroFrom = Color(0xFF16305A),
    heroTo = Color(0xFF2F6BC0),
    chart = listOf(Color(0xFF6EABF7), Color(0xFF2CC5B3), Color(0xFFF6B93B), Color(0xFFF0709E), Color(0xFF9E8CFC), Color(0xFF8B8D98)),
    grid = Color(0xFF242A35),
    stage = Color(0xFF07090C),
    stageText = Color(0xFFE6EAF0),
    stageMuted = Color(0xFF8D97A6),
    stageLine = Color(0xFF262C36),
    shadow = Color(0x66000000),
    revise = Color(0xFFF08A4B),
    scheduled = Color(0xFFA48BF5),
    published = Color(0xFF34C38F),
)

private val LightColors: KitColors = LightKitColors.copy(
    background = Color(0xFFFFFFFF),
    foreground = Color(0xFF1D2530),
    card = Color(0xFFFFFFFF),
    onCard = Color(0xFF1D2530),
    popover = Color(0xFFFFFFFF),
    onPopover = Color(0xFF1D2530),
    primary = Navy,
    onPrimary = Color(0xFFF7FAFC),
    secondary = Color(0xFFEBEFF5),
    muted = Color(0xFFE9EDF2),
    mutedForeground = Color(0xFF65748B),
    accent = Color(0xFFEBEFF5),
    border = Color(0xFFDCE1E8),
    input = Color(0xFFD3D9E2),
    ring = Color(0xFF2B5BA8),
    success = Color(0xFF16A34A),
    warning = Color(0xFFE08A00),
    info = Color(0xFF2B7FE0),
)

private val DarkColors: KitColors = DarkKitColors.copy(
    background = Color(0xFF181C25),
    foreground = Color(0xFFE2E8EE),
    card = Color(0xFF181C25),
    onCard = Color(0xFFE2E8EE),
    popover = Color(0xFF1C212B),
    onPopover = Color(0xFFE2E8EE),
    primary = Color(0xFF6EABF7),
    onPrimary = Color(0xFF0B1426),
    secondary = Color(0xFF2A303C),
    muted = Color(0xFF262B36),
    mutedForeground = Color(0xFF99A6B8),
    accent = Color(0xFF2A303C),
    border = Color(0xFF333B48),
    input = Color(0xFF3A4352),
    ring = Color(0xFF6EABF7),
    onSuccess = Color.White,
)

val LocalOpColors = staticCompositionLocalOf { LightOpColors }

/** `Op.colors.brandSoft`, beside `Kit.colors`. */
object Op {
    val colors: OpColors
        @Composable @ReadOnlyComposable get() = LocalOpColors.current
}

/** Extra text styles the kit's ten roles do not cover. */
@Immutable
data class OpType(
    val display: TextStyle,
    val metric: TextStyle,
    val overline: TextStyle,
    val caption: TextStyle,
    val bodyMedium: TextStyle,
    val num: TextStyle,
    val monoSmall: TextStyle,
    /** A timecode: tabular figures, so it does not jitter while playing. */
    val timecode: TextStyle,
)

val LocalOpType = staticCompositionLocalOf<OpType> { error("OpTheme is missing") }

@Composable
fun OpTheme(dark: Boolean, content: @Composable () -> Unit) {
    val inter = FontFamily(
        Font(Res.font.inter_regular, FontWeight.Normal),
        Font(Res.font.inter_medium, FontWeight.Medium),
        Font(Res.font.inter_semi_bold, FontWeight.SemiBold),
        Font(Res.font.inter_bold, FontWeight.Bold),
    )
    val mono = FontFamily(Font(Res.font.dejavu_sans_mono, FontWeight.Normal))
    fun s(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0) =
        TextStyle(fontFamily = inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.em)

    val typography = KitTypography(
        h1 = s(32, 38, FontWeight.Bold, -0.025),
        h2 = s(26, 32, FontWeight.SemiBold, -0.022),
        h3 = s(21, 27, FontWeight.SemiBold, -0.018),
        h4 = s(18, 25, FontWeight.SemiBold, -0.012),
        p = s(15, 22),
        lead = s(17, 26),
        large = s(16, 24, FontWeight.SemiBold, -0.006),
        small = s(13, 18, FontWeight.Medium),
        muted = s(13, 18),
        mono = TextStyle(fontFamily = mono, fontSize = 12.5.sp, lineHeight = 18.sp),
    )
    val type = OpType(
        display = s(38, 42, FontWeight.SemiBold, -0.03).copy(fontFeatureSettings = "tnum"),
        metric = s(26, 32, FontWeight.SemiBold, -0.02).copy(fontFeatureSettings = "tnum"),
        overline = s(11, 16, FontWeight.SemiBold, 0.06),
        caption = s(12, 16),
        bodyMedium = s(14, 20, FontWeight.Medium),
        num = s(14, 20).copy(fontFeatureSettings = "tnum"),
        monoSmall = TextStyle(fontFamily = mono, fontSize = 11.5.sp, lineHeight = 17.sp),
        timecode = s(13, 18, FontWeight.Medium).copy(fontFeatureSettings = "tnum"),
    )
    CompositionLocalProvider(
        LocalOpColors provides if (dark) DarkOpColors else LightOpColors,
        LocalOpType provides type,
    ) {
        KitTheme(
            dark = dark,
            colors = if (dark) DarkColors else LightColors,
            typography = typography,
            shapes = KitShapes(radius = Dp(10f)),
            content = content,
        )
    }
}

val Type: OpType
    @Composable @ReadOnlyComposable get() = LocalOpType.current
