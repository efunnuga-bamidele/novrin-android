package com.dele.ascend.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The look of the Novrin desktop apps: every section has its own deep colour, cards are clear glass,
 * and symbols are little glass emblems. The colours and shapes are the ones in novrin-kit.
 */
enum class Palette(main: Long, deep: Long, dark: Long, bright: Long) {
    MAGENTA(0xA527C9, 0x4A149A, 0x10063A, 0xFF9DF2),
    GREEN(0x3F9A4A, 0x1D6438, 0x0B2C1B, 0xB6FF9A),
    PINK(0xC0286F, 0x7C1650, 0x35071F, 0xFF9CCB),
    ORANGE(0xD26A1D, 0x8F3512, 0x3A1207, 0xFFD67A),
    BLUE(0x2A7FDC, 0x1C3F9F, 0x0B1746, 0x9FDCFF),
    TEAL(0x2AA195, 0x14616B, 0x072A35, 0x9FFFF0),
    VIOLET(0x6A3FE6, 0x3A1A9E, 0x120738, 0xC9B6FF),
    INDIGO(0x3554D1, 0x1C2A7C, 0x0A0E25, 0xA5BDFF);

    val main = Color(0xFF000000 or main)
    val deep = Color(0xFF000000 or deep)
    val dark = Color(0xFF000000 or dark)
    val bright = Color(0xFF000000 or bright)
}

/** The outline an emblem is cut from (a 240-unit square, as in novrin-kit). */
enum class EmblemBody(d: String) {
    DROP("M120 18C136 52 204 92 204 142c0 42-36 72-84 72s-84-30-84-72C36 92 104 52 120 18Z"),
    CIRCLE("M120 22C174 22 214 62 214 116S174 210 120 210 26 170 26 116 66 22 120 22Z"),
    DIAMOND("M100 30a28 28 0 0 1 40 0l70 70a28 28 0 0 1 0 40l-70 70a28 28 0 0 1-40 0l-70-70a28 28 0 0 1 0-40Z"),
    SQUARE("M72 24h96a48 48 0 0 1 48 48v96a48 48 0 0 1-48 48H72a48 48 0 0 1-48-48V72a48 48 0 0 1 48-48Z"),
    FOLDED("M62 36h96l48 46v92a30 30 0 0 1-30 30H62a30 30 0 0 1-30-30V66a30 30 0 0 1 30-30Z"),
    DOME("M34 150C34 88 72 40 120 40s86 48 86 110c0 28-14 46-36 46H70c-22 0-36-18-36-46Z");

    val path: Path = PathParser().parsePathString(d).toPath()
}

/** The parts of the home screen, in menu order. */
enum class Section(val hub: String, val label: String, val tagline: String, val icon: String, val palette: Palette, val body: EmblemBody) {
    HOME("", "Home", "", "home", Palette.VIOLET, EmblemBody.DOME),
    MY_HOME("smart", "My Home", "Your rooms, lights and heating", "lamp", Palette.TEAL, EmblemBody.DROP),
    AI("ai", "AI", "Ask ECHO, or open another assistant", "spark", Palette.MAGENTA, EmblemBody.DIAMOND),
    TOOLS("eng", "Tools", "Simulators and calculators that work offline", "flame", Palette.ORANGE, EmblemBody.SQUARE),
    FIELD("field", "Field work", "Shifts, site notes and getting there", "pin", Palette.GREEN, EmblemBody.DROP),
    NOTES("pen", "Pen & Notes", "Sketch, write and keep it", "pen", Palette.PINK, EmblemBody.FOLDED),
    NOVRIN("novrin", "Novrin apps", "Everything Novrin makes for Android", "bag", Palette.BLUE, EmblemBody.SQUARE),
    APPS("", "Apps", "", "apps", Palette.INDIGO, EmblemBody.SQUARE),
    SEARCH("", "Search", "", "search", Palette.INDIGO, EmblemBody.CIRCLE),
    SETTINGS("", "Settings", "Make Novrin yours", "gear", Palette.INDIGO, EmblemBody.CIRCLE);

    companion object {
        fun ofHub(id: String): Section? = entries.firstOrNull { id.isNotEmpty() && it.hub == id }
    }
}

val PageCurve = CubicBezierEasing(0.2f, 0.8f, 0.3f, 1f)

/** The section's colour behind everything. It melts into the next one when you change section. */
@Composable
fun NovrinBackdrop(palette: Palette = Sys.section.palette) {
    val spec = tween<Color>(500, easing = PageCurve)
    val main by animateColorAsState(palette.main, spec, label = "main")
    val deep by animateColorAsState(palette.deep, spec, label = "deep")
    val dark by animateColorAsState(palette.dark, spec, label = "dark")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.linearGradient(listOf(deep, dark), Offset(0f, size.height * 0.2f), Offset(size.width, size.height * 0.8f)))
        glow(main.copy(alpha = 0.55f), Offset(0.95f, 1f), 0.60f)
        glow(main.copy(alpha = 0.80f), Offset(0.30f, 0.20f), 0.56f)
    }
}

/** A soft oval of light, stretched to the shape of the screen. */
private fun DrawScope.glow(color: Color, at: Offset, radius: Float) {
    val side = size.width
    scale(1f, size.height / size.width, pivot = Offset.Zero) {
        val centre = Offset(at.x * side, at.y * side)
        drawRect(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), centre, radius * side), size = Size(side, side))
    }
}

/** A glass emblem with one of the line icons on it. */
@Composable
fun Emblem(icon: String, palette: Palette, body: EmblemBody, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        val light = lerp(palette.bright, Color.White, 0.2f)
        Box(Modifier.fillMaxSize().drawWithCache {
            val k = this.size.minDimension / 240f
            val path = Path().apply { addPath(body.path); transform(Matrix().apply { scale(k, k) }) }
            fun p(x: Float, y: Float) = Offset(x * k, y * k)
            val fill = Brush.linearGradient(0f to light.copy(alpha = 0.92f), 0.45f to palette.main.copy(alpha = 0.95f), 1f to palette.deep, start = p(60f, 20f), end = p(170f, 215f))
            val shine = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.62f), Color.Transparent), p(120f, -30f), 125f * k)
            val edge = Brush.linearGradient(0f to Color.White.copy(alpha = 0.95f), 0.4f to Color.White.copy(alpha = 0.12f), 1f to light.copy(alpha = 0.8f), start = p(30f, 20f), end = p(210f, 215f))
            onDrawBehind {
                translate(0f, 11f * k) { drawPath(path, palette.dark.copy(alpha = 0.85f)) }
                drawPath(path, fill)
                clipPath(path) { drawOval(shine, p(8f, -40f), Size(224f * k, 140f * k)) }
                drawPath(path, edge, style = Stroke(3f * k))
            }
        })
        val glyph = size * 0.46f
        // Domes, drops and folded sheets carry their weight low, so the symbol sits a little lower too.
        val drop = if (body == EmblemBody.DROP || body == EmblemBody.DOME || body == EmblemBody.FOLDED) size * 0.05f else 0.dp
        Box(Modifier.padding(top = drop + size * 0.03f)) { AIcon(icon, palette.dark.copy(alpha = 0.55f), glyph) }
        Box(Modifier.padding(top = drop)) { AIcon(icon, Color.White, glyph) }
    }
}

@Composable
fun Emblem(section: Section, size: Dp, modifier: Modifier = Modifier) = Emblem(section.icon, section.palette, section.body, size, modifier)

/** The big round button for a page's main action, with coloured light around it. */
@Composable
fun GoButton(icon: String, label: String, size: Dp = 86.dp, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val p = Sys.section.palette
    Box(modifier.size(size + 36.dp).drawBehind {
        val r = this.size.minDimension / 2
        fun halo(c: Color, dx: Float, dy: Float) = drawCircle(
            Brush.radialGradient(listOf(c.copy(alpha = 0.55f), Color.Transparent), center + Offset(dx * r, dy * r), r * 0.86f), r, center)
        if (enabled) { halo(p.bright, -0.14f, -0.14f); halo(Color(0xFFFF7A6B), 0.14f, -0.08f); halo(Color(0xFF7A8BFF), 0f, 0.16f) }
        drawCircle(Color.White.copy(alpha = 0.55f), size.toPx() / 2 + 5.dp.toPx(), center, style = Stroke(1.5.dp.toPx()))
        val button = size.toPx()
        drawCircle(Brush.radialGradient(listOf(lerp(p.bright, p.main, 0.3f), p.main, p.deep),
            Offset(center.x, center.y - button * 0.38f), button * 0.95f), button / 2, center)
        drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.75f), Color.Transparent), center.y - button / 2, center.y + button / 4),
            button / 2 - 0.5.dp.toPx(), center, style = Stroke(1.dp.toPx()))
    }, contentAlignment = Alignment.Center) {
        Column(Modifier.size(size).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
            AIcon(icon, Color.White, size * 0.28f)
            Text(label, color = Color.White, fontSize = if (size >= 80.dp) 14.sp else 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** The top of a section's page: its emblem, its name and one plain line. */
@Composable
fun PageHeader(section: Section, sub: String = section.tagline, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (Sys.compact) 14.dp else 20.dp)) {
        Emblem(section, if (Sys.compact) 60.dp else 88.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(section.label, color = Sys.Text, fontSize = if (Sys.compact) 28.sp else 38.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = Sys.Dim, fontSize = if (Sys.compact) 14.sp else 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** A small glass button, or a bright one for the choice you most likely want. */
@Composable
fun GlassButton(text: String, modifier: Modifier = Modifier, bright: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.clip(shape)
        .background(if (bright) Sys.Cyan else Sys.Text.copy(alpha = if (Sys.theme.light) 0.08f else 0.16f))
        .border(1.dp, Sys.Text.copy(alpha = 0.10f), shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (!bright) Sys.Text else if (Sys.theme.light) Color.White else Sys.Bg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

// The older menus name their icons with emoji; these are the matching line icons and colours.
private val SYMBOLS = mapOf(
    "🔥" to ("flame" to Palette.ORANGE), "🧊" to ("cube" to Palette.BLUE), "🖥" to ("screen" to Palette.INDIGO),
    "🔌" to ("plug" to Palette.VIOLET), "♨" to ("thermo" to Palette.PINK), "🩺" to ("chart" to Palette.TEAL),
    "📋" to ("list" to Palette.GREEN), "🧰" to ("tools" to Palette.ORANGE), "⚡" to ("bolt" to Palette.ORANGE),
    "🔧" to ("tools" to Palette.INDIGO), "💧" to ("drop" to Palette.BLUE), "🔩" to ("gear" to Palette.TEAL),
    "📐" to ("swap" to Palette.MAGENTA), "⇄" to ("swap" to Palette.MAGENTA), "📷" to ("image" to Palette.GREEN),
    "⭘" to ("ring" to Palette.TEAL), "💨" to ("wind" to Palette.BLUE), "⛽" to ("drop" to Palette.TEAL),
    "⌖" to ("scan" to Palette.GREEN), "🛰" to ("screen" to Palette.INDIGO), "🧮" to ("grid" to Palette.BLUE),
    "📝" to ("pen" to Palette.PINK), "✅" to ("check" to Palette.GREEN), "🧭" to ("pin" to Palette.BLUE),
    "🔦" to ("lamp" to Palette.ORANGE), "▶" to ("play" to Palette.GREEN), "⏹" to ("stop" to Palette.PINK),
    "⧉" to ("split" to Palette.VIOLET), "🌙" to ("moon" to Palette.INDIGO), "🔋" to ("battery" to Palette.GREEN),
    "📍" to ("pin" to Palette.PINK), "📸" to ("scan" to Palette.TEAL), "🔒" to ("lock" to Palette.VIOLET),
    "🔔" to ("bell" to Palette.ORANGE), "⚙" to ("gear" to Palette.INDIGO), "📶" to ("wifi" to Palette.BLUE),
    "🔆" to ("sun" to Palette.ORANGE), "🔊" to ("sound" to Palette.PINK), "📺" to ("screen" to Palette.MAGENTA),
    "ᛒ" to ("bluetooth" to Palette.BLUE), "✈" to ("plane" to Palette.TEAL), "🔗" to ("link" to Palette.VIOLET), "🗄" to ("storage" to Palette.INDIGO),
    "📦" to ("cube" to Palette.ORANGE), "🔐" to ("shield" to Palette.TEAL), "🕐" to ("clock" to Palette.MAGENTA), "🌐" to ("globe" to Palette.BLUE),
    "♿" to ("person" to Palette.GREEN), "ℹ" to ("info" to Palette.INDIGO),
    "✎" to ("pen" to Palette.PINK), "◧" to ("split" to Palette.TEAL), "🎨" to ("palette" to Palette.MAGENTA),
)

/** Status and navigation bar symbols that suit the page behind them, for windows of their own. */
@Composable
fun PlainSystemBars() {
    val view = androidx.compose.ui.platform.LocalView.current
    val light = Sys.theme.light
    androidx.compose.runtime.SideEffect {
        val w = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        w.isNavigationBarContrastEnforced = false
        androidx.core.view.WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
    }
}

/** A tile's symbol: a glass emblem in the Novrin look, the plain symbol in the others. */
@Composable
fun Symbol(icon: String, size: Dp, fontSize: Int = 20) {
    val known = SYMBOLS[icon.trim().removeSuffix("\uFE0F")]
    when {
        !Sys.deep -> Box(Modifier.size(size).clip(RoundedCornerShape(size / 3)).background(Sys.Cyan.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
            Text(icon, color = Sys.Cyan, fontSize = fontSize.sp, maxLines = 1)
        }
        known != null -> Emblem(known.first, known.second, EmblemBody.SQUARE, size)
        else -> Box(Modifier.size(size).clip(RoundedCornerShape(size / 3)).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Text(icon, color = Color.White, fontSize = fontSize.sp, maxLines = 1)
        }
    }
}
