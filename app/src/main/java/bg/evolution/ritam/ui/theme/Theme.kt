package bg.evolution.ritam.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bg.evolution.ritam.R
import bg.evolution.ritam.core.ActivityType
import bg.evolution.ritam.core.I18n
import bg.evolution.ritam.core.Lang
import bg.evolution.ritam.core.ThemeMode

/** Two-colour gradient that identifies an activity everywhere in the app. */
@Immutable
data class Accent(val main: Color, val deep: Color, val glow: Color) {
    /** Text and icons on top of the accent: white on the dark ones, almost black on the bright ones. */
    val on: Color = if (main.luminance() > 0.42f) Color(0xFF07140F) else Color.White

    /** For small letters and icons on the background: the bright greens can't be read on white. */
    fun ink(dark: Boolean): Color = if (dark || main.luminance() < 0.55f) main else deep
}

val RunAccent = Accent(Color(0xFFFF5E3A), Color(0xFFE8265E), Color(0xFFFF8A5C))
val WalkAccent = Accent(Color(0xFFFFB020), Color(0xFFFF6A00), Color(0xFFFFCF6B))
/** The bike: a bright magenta, far from the red of the run and from the blue of the easy parts. */
val BikeAccent = Accent(Color(0xFFF45BD0), Color(0xFFA21CAF), Color(0xFFFFA3E8))
val RopeAccent = Accent(Color(0xFFA66BFF), Color(0xFF4F46E5), Color(0xFFC4A1FF))
val FreeAccent = Accent(Color(0xFF22D3B6), Color(0xFF0EA5E9), Color(0xFF7CF0DC))
val RestAccent = Accent(Color(0xFF38BDF8), Color(0xFF6366F1), Color(0xFF93DBFF))
/** Breathing: fresh mint into deep green. */
val BreathAccent = Accent(Color(0xFF4ADE9A), Color(0xFF0E9F7A), Color(0xFF9AF5C4))
/** Bioenergetics: the green of new leaves. */
val BioAccent = Accent(Color(0xFFB9DC45), Color(0xFF4F9A2A), Color(0xFFDFF59A))

fun accentOf(type: ActivityType): Accent = when (type) {
    ActivityType.RUN -> RunAccent
    ActivityType.WALK -> WalkAccent
    ActivityType.BIKE -> BikeAccent
    ActivityType.ROPE -> RopeAccent
    ActivityType.FREE -> FreeAccent
    ActivityType.BREATH -> BreathAccent
    ActivityType.BIO -> BioAccent
}

fun accentArgb(type: ActivityType): Int = accentOf(type).main.toArgb()

private fun variable(weight: Int) = FontVariation.Settings(FontVariation.weight(weight))

private fun family(res: Int) = FontFamily(
    Font(res, FontWeight.Light, variationSettings = variable(300)),
    Font(res, FontWeight.Normal, variationSettings = variable(400)),
    Font(res, FontWeight.Medium, variationSettings = variable(500)),
    Font(res, FontWeight.SemiBold, variationSettings = variable(600)),
    Font(res, FontWeight.Bold, variationSettings = variable(700)),
    Font(res, FontWeight.ExtraBold, variationSettings = variable(800)),
    Font(res, FontWeight.Black, variationSettings = variable(900)),
)

/** Sofia Sans, by the Bulgarian type designer Botio Nikoltchev, with the Bulgarian forms of Cyrillic. */
val Sofia = family(R.font.sofia_sans)
val SofiaCondensed = family(R.font.sofia_sans_condensed)
val SofiaNumbers = family(R.font.sofia_sans_extra_condensed)

private val Bulgarian = LocaleList("bg-BG")

/**
 * Text styles for one language. The locale picks the line-breaking and hyphenation rules, and
 * the Bulgarian shapes of Cyrillic letters in Sofia Sans. Headings break into balanced lines,
 * paragraphs with the high-quality strategy and hyphenation.
 */
private fun appTypography(lang: Lang): Typography = Typography().run {
    val locale = if (lang == Lang.EN) LocaleList("en-GB") else Bulgarian
    fun TextStyle.bg(weight: FontWeight? = null, lineBreak: LineBreak = LineBreak.Heading) =
        copy(fontFamily = Sofia, localeList = locale, fontWeight = weight ?: fontWeight, lineBreak = lineBreak,
            hyphens = if (lineBreak == LineBreak.Paragraph) Hyphens.Auto else Hyphens.None)
    copy(
        displayLarge = displayLarge.bg(FontWeight.Bold),
        displayMedium = displayMedium.bg(FontWeight.Bold),
        displaySmall = displaySmall.bg(FontWeight.Bold),
        headlineLarge = headlineLarge.bg(FontWeight.Bold),
        headlineMedium = headlineMedium.bg(FontWeight.Bold),
        headlineSmall = headlineSmall.bg(FontWeight.Bold),
        titleLarge = titleLarge.bg(FontWeight.Bold).copy(fontSize = 23.sp),
        titleMedium = titleMedium.bg(FontWeight.SemiBold).copy(fontSize = 17.sp),
        titleSmall = titleSmall.bg(FontWeight.SemiBold),
        bodyLarge = bodyLarge.bg(lineBreak = LineBreak.Paragraph).copy(fontSize = 17.sp),
        bodyMedium = bodyMedium.bg(lineBreak = LineBreak.Paragraph).copy(fontSize = 15.sp),
        bodySmall = bodySmall.bg(lineBreak = LineBreak.Paragraph).copy(fontSize = 13.sp),
        labelLarge = labelLarge.bg(FontWeight.SemiBold).copy(fontSize = 15.sp, letterSpacing = 0.2.sp),
        labelMedium = labelMedium.bg(FontWeight.SemiBold).copy(fontSize = 13.sp),
        labelSmall = labelSmall.bg(FontWeight.SemiBold).copy(fontSize = 12.sp, letterSpacing = 0.4.sp),
    )
}

private val Typographies = Lang.entries.associateWith(::appTypography)

/** Big numbers: stopwatch, distance, pace. */
val NumberStyle = TextStyle(fontFamily = SofiaNumbers, fontWeight = FontWeight.SemiBold, localeList = Bulgarian, fontFeatureSettings = "tnum, lnum")
val CondensedStyle = TextStyle(fontFamily = SofiaCondensed, fontWeight = FontWeight.SemiBold, localeList = Bulgarian, fontFeatureSettings = "tnum, lnum")

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** Colours outside Material's scheme. */
@Immutable
data class RitamColors(
    val dark: Boolean,
    val background: Color,
    val card: Color,
    val cardBorder: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
)

val LocalRitam = staticCompositionLocalOf {
    RitamColors(true, Color.Black, Color.DarkGray, Color.Gray, Color.White, Color.LightGray, Color.Gray)
}

private fun darkScheme(black: Boolean) = darkColorScheme(
    primary = RunAccent.main,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF4A1C12),
    onPrimaryContainer = Color(0xFFFFDBD1),
    secondary = FreeAccent.main,
    onSecondary = Color(0xFF00201A),
    tertiary = RopeAccent.main,
    background = if (black) Color.Black else Color(0xFF0B0C10),
    onBackground = Color(0xFFF3F4F7),
    surface = if (black) Color.Black else Color(0xFF0B0C10),
    onSurface = Color(0xFFF3F4F7),
    surfaceVariant = Color(0xFF1C1F27),
    onSurfaceVariant = Color(0xFFA3A9B7),
    surfaceContainerLowest = if (black) Color.Black else Color(0xFF08090C),
    surfaceContainerLow = if (black) Color(0xFF0A0B0E) else Color(0xFF111319),
    surfaceContainer = if (black) Color(0xFF101217) else Color(0xFF15181F),
    surfaceContainerHigh = if (black) Color(0xFF16191F) else Color(0xFF1B1E26),
    surfaceContainerHighest = if (black) Color(0xFF1D2028) else Color(0xFF22262F),
    outline = Color(0xFF3A3F4B),
    outlineVariant = Color(0xFF262A33),
    error = Color(0xFFFF6B6B),
    inverseSurface = Color(0xFFF3F4F7),
    inverseOnSurface = Color(0xFF15181F),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFFE5482A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBD1),
    onPrimaryContainer = Color(0xFF3B0A00),
    secondary = Color(0xFF0F9E87),
    tertiary = Color(0xFF7C4DFF),
    background = Color(0xFFF5F5F8),
    onBackground = Color(0xFF14161B),
    surface = Color(0xFFF5F5F8),
    onSurface = Color(0xFF14161B),
    surfaceVariant = Color(0xFFE7E8EE),
    onSurfaceVariant = Color(0xFF5B606D),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBFBFD),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF0F1F5),
    surfaceContainerHighest = Color(0xFFE8E9EF),
    outline = Color(0xFFC6C8D1),
    outlineVariant = Color(0xFFE2E3E9),
    error = Color(0xFFD32F2F),
)

@Composable
fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.BLACK -> true
}

@Composable
fun RitamTheme(mode: ThemeMode = ThemeMode.DARK, content: @Composable () -> Unit) {
    val dark = isDarkTheme(mode)
    val black = mode == ThemeMode.BLACK
    val scheme = if (dark) darkScheme(black) else LightScheme
    val colors = if (dark) {
        RitamColors(
            dark = true,
            background = scheme.background,
            card = if (black) Color(0xFF0F1115) else Color(0xFF14171E),
            cardBorder = Color.White.copy(alpha = 0.07f),
            text = Color(0xFFF3F4F7),
            muted = Color(0xFFA3A9B7),
            faint = Color(0xFF6B7180),
        )
    } else {
        RitamColors(
            dark = false,
            background = scheme.background,
            card = Color.White,
            cardBorder = Color(0xFF14161B).copy(alpha = 0.06f),
            text = Color(0xFF14161B),
            muted = Color(0xFF5B606D),
            faint = Color(0xFF9398A4),
        )
    }
    CompositionLocalProvider(LocalRitam provides colors) {
        MaterialTheme(colorScheme = scheme, typography = Typographies.getValue(I18n.lang), shapes = AppShapes, content = content)
    }
}
