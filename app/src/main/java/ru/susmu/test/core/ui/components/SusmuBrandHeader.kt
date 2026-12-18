package ru.susmu.test.core.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.susmu.test.R
import ru.susmu.test.core.storage.AppThemeMode
import ru.susmu.test.core.ui.theme.MontserratFontFamily
import ru.susmu.test.core.ui.theme.SusmuGreen

/**
 * Компактная фирменная шапка ЮУГМУ: подложка #0C672F со скруглением одного нижнего угла,
 * знак [R.drawable.ic_susmu_logo] с охранным полем, заголовок «ЮУГМУ», подзаголовок и переключатель темы.
 */
@Composable
fun SusmuBrandHeader(
    modifier: Modifier = Modifier,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onToggleTheme: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SusmuGreen,
        contentColor = Color.White,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(
            topStart = 0.dp,
            topEnd = 0.dp,
            bottomStart = 0.dp,
            bottomEnd = 28.dp
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Охранное поле вокруг монохромного знака строго соблюдается отступами
                Box(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_susmu_logo),
                        contentDescription = stringResource(R.string.university_short_name),
                        modifier = Modifier.size(44.dp)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.university_short_name),
                        fontFamily = MontserratFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.header_subtitle_testing),
                        fontFamily = MontserratFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            if (onToggleTheme != null) {
                val (themeIcon, themeDescRes) = when (themeMode) {
                    AppThemeMode.LIGHT -> Icons.Default.LightMode to R.string.theme_mode_light
                    AppThemeMode.DARK -> Icons.Default.DarkMode to R.string.theme_mode_dark
                    AppThemeMode.SYSTEM -> Icons.Default.BrightnessAuto to R.string.theme_mode_system
                }
                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = themeIcon,
                        contentDescription = stringResource(themeDescRes),
                        tint = Color.White
                    )
                }
            }
        }
    }
}
