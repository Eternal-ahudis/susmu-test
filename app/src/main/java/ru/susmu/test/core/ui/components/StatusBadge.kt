package ru.susmu.test.core.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.susmu.test.R
import ru.susmu.test.core.ui.theme.SusmuThemeTokens

/**
 * Статус готовности элемента или результата проверки.
 */
enum class SusmuStatus {
    READY,
    ERROR,
    REVIEW
}

/**
 * Компактная плашка статуса («Готов» / «Ошибка» / «Проверить»).
 */
@Composable
fun StatusBadge(
    status: SusmuStatus,
    modifier: Modifier = Modifier,
    labelOverride: String? = null
) {
    val semantic = SusmuThemeTokens.semanticColors
    val (bgColor, textColor, defaultText) = when (status) {
        SusmuStatus.READY -> Triple(
            semantic.successContainer,
            semantic.onSuccessContainer,
            stringResource(R.string.status_ready)
        )
        SusmuStatus.ERROR -> Triple(
            semantic.errorContainer,
            semantic.onErrorContainer,
            stringResource(R.string.status_error)
        )
        SusmuStatus.REVIEW -> Triple(
            semantic.warningContainer,
            semantic.onWarningContainer,
            stringResource(R.string.status_review)
        )
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        contentColor = textColor
    ) {
        Text(
            text = labelOverride ?: defaultText,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
