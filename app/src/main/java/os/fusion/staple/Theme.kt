package os.fusion.staple

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val StapleLightColors = lightColorScheme(
    primary = Color(0xFF1E3A5F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9E6F5),
    onPrimaryContainer = Color(0xFF0D233D),
    secondary = Color(0xFF4A607A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3EAF2),
    onSecondaryContainer = Color(0xFF1A2C40),
    tertiary = Color(0xFF2E6B4F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD7EFE2),
    onTertiaryContainer = Color(0xFF0D3322),
    background = Color(0xFFF5F7FA),
    onBackground = Color(0xFF161B22),
    surface = Color(0xFFF5F7FA),
    onSurface = Color(0xFF161B22),
    surfaceVariant = Color(0xFFE6EBF1),
    onSurfaceVariant = Color(0xFF475464),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEDF1F6),
    surfaceContainerHigh = Color(0xFFE3E9F0),
    outline = Color(0xFF718093),
    outlineVariant = Color(0xFFCFD8E3),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBEAE8),
    onErrorContainer = Color(0xFF5C110D),
)

val StapleDarkColors = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF0A2540),
    primaryContainer = Color(0xFF1F3654),
    onPrimaryContainer = Color(0xFFDCE9FA),
    secondary = Color(0xFFB4C6DA),
    onSecondary = Color(0xFF1F3042),
    secondaryContainer = Color(0xFF273444),
    onSecondaryContainer = Color(0xFFD8E4F1),
    tertiary = Color(0xFF8CD5AE),
    onTertiary = Color(0xFF0B3522),
    tertiaryContainer = Color(0xFF1B3E2E),
    onTertiaryContainer = Color(0xFFCFF0DE),
    background = Color(0xFF0F141A),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF0F141A),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1E2631),
    onSurfaceVariant = Color(0xFFAAB6C4),
    surfaceContainerLow = Color(0xFF161C24),
    surfaceContainer = Color(0xFF1B232D),
    surfaceContainerHigh = Color(0xFF222C38),
    outline = Color(0xFF6E7D8F),
    outlineVariant = Color(0xFF2E3A48),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF5A110E),
    errorContainer = Color(0xFF421A19),
    onErrorContainer = Color(0xFFF9DEDC),
)

val StapleTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun StapleTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) StapleDarkColors else StapleLightColors,
        typography = StapleTypography,
        content = content,
    )
}
