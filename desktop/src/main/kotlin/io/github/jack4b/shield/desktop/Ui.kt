package io.github.jack4b.shield.desktop

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------- paleta Szafir/Obsydian + 4 motywy jak w telefonie (1.4.0+)

enum class DesktopPalette(
    val label: String,
    val accent: Color,
    val accentContainer: Color,
    val accentSecondary: Color,
    val onAccent: Color,
    val onAccentContainer: Color,
) {
    SAPPHIRE("Szafir", Color(0xFF5B9DFF), Color(0xFF15294A), Color(0xFF38BDF8), Color(0xFF061630), Color(0xFFCDE2FF)),
    AMETHYST("Ametyst", Color(0xFFA78BFA), Color(0xFF2B1F4E), Color(0xFFF472B6), Color(0xFF1D0F3A), Color(0xFFE5DBFF)),
    AMBER("Bursztyn", Color(0xFFF59E0B), Color(0xFF3E290C), Color(0xFFFB7185), Color(0xFF261502), Color(0xFFFFE0A6)),
    EMERALD("Szmaragd", Color(0xFF34D399), Color(0xFF113529), Color(0xFF38BDF8), Color(0xFF04261B), Color(0xFFB3F7DC)),
    ;

    companion object {
        fun fromStored(name: String?): DesktopPalette =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SAPPHIRE
    }
}

object C {
    var palette by androidx.compose.runtime.mutableStateOf(DesktopPalette.SAPPHIRE)

    val bg = Color(0xFF0A0F1A)
    val tile = Color(0xFF111827)
    val tileHigh = Color(0xFF182235)
    val line = Color(0xFF23304A)
    val text = Color(0xFFEBF0F7)
    val textVariant = Color(0xFFA7B4C9)
    val muted = Color(0xFF7E8DA6)
    val accent: Color get() = palette.accent
    val accentContainer: Color get() = palette.accentContainer
    val accentSecondary: Color get() = palette.accentSecondary
    val onAccent: Color get() = palette.onAccent
    val safe = Color(0xFF34D399)
    val safeContainer = Color(0xFF103326)
    val warn = Color(0xFFFBBF24)
    val warnContainer = Color(0xFF3B2C11)
    val danger = Color(0xFFFB7185)
    val dangerContainer = Color(0xFF3D1722)
    val unknownContainer = Color(0xFF1C2638)
}

private fun fontFamily(file: String) = runCatching {
    FontFamily(
        Font("font/$file", FontWeight.Normal), Font("font/$file", FontWeight.Medium),
        Font("font/$file", FontWeight.SemiBold), Font("font/$file", FontWeight.Bold),
    )
}.getOrDefault(FontFamily.Default)

val SpaceGrotesk = fontFamily("space_grotesk.ttf")
val JetBrainsMono = fontFamily("jetbrains_mono.ttf")

object T {
    val label = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.8.sp)
    val number = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, fontFeatureSettings = "tnum")
    val big = TextStyle(fontFamily = JetBrainsMono, fontWeight = FontWeight.SemiBold, fontSize = 52.sp, lineHeight = 58.sp, fontFeatureSettings = "tnum")
    val value = TextStyle(fontFamily = JetBrainsMono, fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum")
    val mono = TextStyle(fontFamily = JetBrainsMono, fontSize = 14.sp, lineHeight = 20.sp, fontFeatureSettings = "tnum")
}

@Composable
fun ShieldTheme(content: @Composable () -> Unit) {
    val base = Typography()
    val p = C.palette
    fun TextStyle.g(w: FontWeight = FontWeight.SemiBold) = copy(fontFamily = SpaceGrotesk, fontWeight = w, letterSpacing = (-0.2).sp)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.accentContainer, onPrimaryContainer = p.onAccentContainer,
            secondary = p.accentSecondary, tertiary = C.warn, background = C.bg, onBackground = C.text, surface = C.bg, onSurface = C.text,
            surfaceVariant = C.tileHigh, onSurfaceVariant = C.textVariant, error = C.danger,
            outline = Color(0xFF5A6B88), outlineVariant = C.line, surfaceContainer = C.tile, surfaceContainerHigh = C.tileHigh,
            surfaceContainerHighest = Color(0xFF202D45), surfaceContainerLow = Color(0xFF0D1321), surfaceContainerLowest = Color(0xFF060911),
            surfaceBright = Color(0xFF273552), inverseSurface = C.text, inverseOnSurface = Color(0xFF151C2B),
        ),
        typography = Typography(
            displaySmall = base.displaySmall.g(FontWeight.Bold), headlineLarge = base.headlineLarge.g(FontWeight.Bold),
            headlineMedium = base.headlineMedium.g(FontWeight.Bold), headlineSmall = base.headlineSmall.g(FontWeight.Bold),
            titleLarge = base.titleLarge.g(), titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            bodyLarge = base.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp), bodyMedium = base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
            labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        ),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(12.dp),
            large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(20.dp),
        ),
    ) { Surface(color = C.bg, contentColor = C.text) { content() } }
}

// ---------------------------------------------------------------- status

enum class Status(val glyph: String) {
    ON("●"),
    WARN("▲"),
    DANGER("●"),
    OFF("○"),
    ACCENT("●"),
    ;

    val color: Color
        get() = when (this) {
            ON -> C.safe
            WARN -> C.warn
            DANGER -> C.danger
            OFF -> C.muted
            ACCENT -> C.accent
        }

    val container: Color
        get() = when (this) {
            ON -> C.safeContainer
            WARN -> C.warnContainer
            DANGER -> C.dangerContainer
            OFF -> C.unknownContainer
            ACCENT -> C.accentContainer
        }
}

fun fmt(n: Long): String = "%,d".format(n).replace(',', ' ')
fun fmt(n: Int): String = fmt(n.toLong())

// ---------------------------------------------------------------- podstawowe klocki

/** Etykieta techniczna: mono, wersaliki, przygaszona. */
@Composable
fun TechLabel(text: String, modifier: Modifier = Modifier, color: Color = C.muted) =
    Text(text.uppercase(), style = T.label, color = color, modifier = modifier, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** Kafelek z obramowaniem 1 dp — podstawowy element wyglądu technicznego. */
@Composable
fun Tile(
    modifier: Modifier = Modifier,
    border: Color = C.line,
    tint: Color? = null,
    onClick: (() -> Unit)? = null,
    padding: Int = 18,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    var m = modifier.clip(shape).background(C.tile)
    if (tint != null) m = m.background(Brush.linearGradient(listOf(tint.copy(alpha = 0.16f), Color.Transparent)))
    m = m.border(1.dp, border, shape)
    if (onClick != null) m = m.clickable(role = Role.Button, onClick = onClick)
    Column(m.padding(padding.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** Grupa wierszy w jednym kafelku, oddzielonych linią 1 dp (jak `GroupCard` w telefonie). */
@Composable
fun GroupCard(modifier: Modifier = Modifier, rows: List<@Composable () -> Unit>) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(C.tile).border(1.dp, C.line, shape)) {
        rows.forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider(color = C.line, thickness = 1.dp)
            row()
        }
    }
}

/** Wiersz listy: ikona, tytuł, podpis, element z prawej. */
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = C.accent,
    onClick: (() -> Unit)? = null,
    titleStyle: TextStyle? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    var m = Modifier.fillMaxWidth()
    if (onClick != null) m = m.clickable(onClick = onClick)
    Row(m.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        icon?.let {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(iconTint.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                Icon(it, null, tint = iconTint, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = titleStyle ?: MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = C.textVariant) }
        }
        trailing()
    }
}

/** Prostokątna etykieta statusu (6 dp), np. KRYT / WYS / ŚR. */
@Composable
fun Badge(text: String, color: Color, container: Color) {
    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(container).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text.uppercase(), style = T.label.copy(fontWeight = FontWeight.SemiBold), color = color)
    }
}

/** Pasek segmentów (stan modułów 3/4, ryzyko 10 pkt). */
@Composable
fun SegmentBar(total: Int, colors: (Int) -> Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { i -> Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(colors(i))) }
    }
}

/** Zakładki w kafelku — segmenty mono (jak `TechTabs` w Sieci). */
@Composable
fun TechTabs(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.clip(shape).background(C.tile).border(1.dp, C.line, shape).horizontalScroll(rememberScrollState()).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tabs.forEachIndexed { i, t ->
            val sel = i == selected
            Box(
                Modifier.clip(RoundedCornerShape(9.dp)).background(if (sel) C.accentContainer else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(i) }.padding(horizontal = 16.dp, vertical = 8.dp),
            ) { Text(t.uppercase(), style = T.label.copy(fontSize = 12.sp), color = if (sel) C.accent else C.textVariant) }
        }
    }
}

/** Licznik w kafelku: etykieta, kropka statusu, liczba, podpis. */
@Composable
fun CounterTile(label: String, value: String, caption: String, dot: Color?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Tile(modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TechLabel(label, Modifier.weight(1f))
            dot?.let { Box(Modifier.size(8.dp).clip(CircleShape).background(it)) }
        }
        Text(value, style = T.number)
        Text(caption, style = MaterialTheme.typography.bodySmall, color = C.textVariant, maxLines = 2)
    }
}

/** Kafelek szybkiej akcji: ikona w kolorze akcentu nad krótkim tytułem. */
@Composable
fun ActionTile(icon: ImageVector, title: String, modifier: Modifier = Modifier, tint: Color = C.accent, enabled: Boolean = true, subtitle: String? = null, onClick: () -> Unit) {
    Tile(modifier.heightIn(min = 104.dp), onClick = if (enabled) onClick else null, padding = 14) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, tint = if (enabled) tint else C.muted, modifier = Modifier.size(26.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (enabled) C.text else C.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            subtitle?.let { Text(it, style = T.label, color = C.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
    }
}

/** Nagłówek sekcji z opcjonalną akcją z prawej („Wszystko”). */
@Composable
fun SectionHeader(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        TechLabel(text, Modifier.weight(1f))
        action?.let { Text(it, color = C.accent, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onAction).padding(4.dp)) }
    }
}

/** Nagłówek ekranu: tytuł Space Grotesk + podtytuł mono, akcje z prawej. */
@Composable
fun ScreenHeader(title: String, subtitle: String, subtitleColor: Color = C.muted, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            TechLabel(subtitle, color = subtitleColor)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Przycisk obrysowany (techniczny), opcjonalnie wypełniony akcentem. */
@Composable
fun TechButton(text: String, icon: ImageVector? = null, filled: Boolean = false, color: Color = C.accent, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val bg = if (filled) color else Color.Transparent
    val fg = when {
        !enabled -> C.muted
        filled -> C.onAccent
        else -> color
    }
    Row(
        modifier.clip(shape).background(if (enabled) bg else Color.Transparent).border(1.dp, if (filled && enabled) color else C.line, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        icon?.let { Icon(it, null, tint = fg, modifier = Modifier.size(18.dp)) }
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

/** Pole w kafelku (jedno pole „Sprawdź” jak na Starcie telefonu). */
@Composable
fun TechField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    mono: Boolean = false,
    singleLine: Boolean = true,
    minHeight: Int = 0,
    password: Boolean = false,
    onSubmit: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(C.tile).border(1.dp, C.line, shape).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.let { Icon(it, null, tint = C.muted, modifier = Modifier.size(22.dp)) }
        Box(Modifier.weight(1f).heightIn(min = minHeight.dp)) {
            if (value.isEmpty()) Text(placeholder, color = C.muted, style = if (mono) T.mono else MaterialTheme.typography.bodyLarge)
            BasicTextField(
                value, onValueChange, singleLine = singleLine,
                textStyle = (if (mono) T.mono else MaterialTheme.typography.bodyLarge).copy(color = C.text),
                cursorBrush = SolidColor(C.accent),
                visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onSubmit?.invoke() }, onSearch = { onSubmit?.invoke() }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = if (onSubmit != null) androidx.compose.ui.text.input.ImeAction.Search else androidx.compose.ui.text.input.ImeAction.Default),
                modifier = Modifier.fillMaxWidth().then(
                    if (onSubmit != null && singleLine) Modifier.onEnter(onSubmit) else Modifier,
                ),
            )
        }
        trailing()
    }
}

/** Enter w polu jednowierszowym (na komputerze klawiatura nie ma przycisku „Szukaj”). */
fun Modifier.onEnter(action: () -> Unit): Modifier = onPreviewKeyEvent { e ->
    if ((e.key == Key.Enter || e.key == Key.NumPadEnter) && e.type == KeyEventType.KeyDown) {
        action()
        true
    } else {
        false
    }
}

/** Przełącznik w stylu technicznym (Material 3 Switch z kolorami akcentu). */
@Composable
fun TechSwitch(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    androidx.compose.material3.Switch(
        checked = checked, onCheckedChange = onChange, enabled = enabled,
        colors = androidx.compose.material3.SwitchDefaults.colors(
            checkedThumbColor = C.onAccent, checkedTrackColor = C.accent,
            uncheckedThumbColor = C.muted, uncheckedTrackColor = C.tileHigh, uncheckedBorderColor = C.line,
        ),
    )

// ---------------------------------------------------------------- wykresy

/** Wykres powierzchniowy 7 dni z kropką na dziś (jak na Starcie telefonu). */
@Composable
fun AreaChart(values: List<Long>, modifier: Modifier = Modifier, color: Color = C.accent) {
    Canvas(modifier) {
        if (values.isEmpty()) return@Canvas
        val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        val stepX = if (values.size > 1) size.width / (values.size - 1) else size.width
        val pts = values.mapIndexed { i, v -> Offset(i * stepX, size.height - 6f - (size.height - 12f) * (v / max)) }
        val area = Path().apply {
            moveTo(pts.first().x, size.height)
            pts.forEach { lineTo(it.x, it.y) }
            lineTo(pts.last().x, size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.02f))))
        val line = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        drawPath(line, color, style = Stroke(width = 3f))
        drawCircle(color, 6f, pts.last())
    }
}

/** Słupki godzinowe (24). */
@Composable
fun HourBars(hourly: List<Int>, modifier: Modifier = Modifier) {
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(96.dp)) {
            val max = (hourly.maxOrNull() ?: 0).coerceAtLeast(1)
            val w = size.width / 24f
            val now = java.time.LocalTime.now().hour
            hourly.forEachIndexed { h, v ->
                val bh = (size.height * v / max).coerceAtLeast(3f)
                val c = if (h == now) C.accent else C.accent.copy(alpha = if (v > 0) 0.55f else 0.12f)
                drawRoundRect(c, Offset(h * w + 3, size.height - bh), Size(w - 6, bh), CornerRadius(3f, 3f))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            listOf("00", "06", "12", "18").forEach { Text(it, style = T.label, color = C.muted, modifier = Modifier.weight(1f)) }
        }
    }
}

// ---------------------------------------------------------------- logo

/** Tarcza z „ptaszkiem” — rysowana, ta sama dla okna i zasobnika. */
class ShieldPainter(private val color: Color, private val background: Color? = null) : Painter() {
    override val intrinsicSize = Size(64f, 64f)
    override fun DrawScope.onDraw() {
        val s = size.minDimension
        background?.let { drawRoundRect(it, cornerRadius = CornerRadius(s * 0.24f, s * 0.24f)) }
        val inset = if (background != null) s * 0.2f else s * 0.06f
        val w = s - 2 * inset
        val shield = Path().apply {
            moveTo(inset + w / 2, inset)
            lineTo(inset + w * 0.92f, inset + w * 0.16f)
            lineTo(inset + w * 0.92f, inset + w * 0.48f)
            cubicTo(inset + w * 0.92f, inset + w * 0.76f, inset + w * 0.70f, inset + w * 0.93f, inset + w / 2, inset + w)
            cubicTo(inset + w * 0.30f, inset + w * 0.93f, inset + w * 0.08f, inset + w * 0.76f, inset + w * 0.08f, inset + w * 0.48f)
            lineTo(inset + w * 0.08f, inset + w * 0.16f)
            close()
        }
        drawPath(shield, color)
        val check = Path().apply {
            moveTo(inset + w * 0.30f, inset + w * 0.52f)
            lineTo(inset + w * 0.45f, inset + w * 0.66f)
            lineTo(inset + w * 0.72f, inset + w * 0.38f)
        }
        drawPath(check, background ?: C.bg, style = Stroke(width = w * 0.09f, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

@Composable
fun Logo(size: Int = 44, color: Color = C.accent) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.27f).dp)).background(C.accentContainer), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Image(ShieldPainter(color), null, Modifier.size((size * 0.6f).dp))
    }
}

@Composable
fun Gap(h: Int) = Spacer(Modifier.height(h.dp))

@Composable
fun VGap(w: Int) = Spacer(Modifier.width(w.dp))

/** Równa wysokość kafelków w wierszu. */
@Composable
fun TileRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
