package ru.susmu.test.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val CardShape = RoundedCornerShape(12.dp)

/**
 * Стандартная белая карточка ЮУГМУ с рамкой 1dp (#DCE3DE), скруглением 12dp и без теней.
 */
@Composable
fun SusmuCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    fillMaxHeight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = CardDefaults.outlinedCardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        contentColor = MaterialTheme.colorScheme.onSurface
    )
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    val elevation = CardDefaults.outlinedCardElevation(
        defaultElevation = 0.dp,
        pressedElevation = 0.dp,
        focusedElevation = 0.dp,
        hoveredElevation = 0.dp
    )
    val innerModifier = if (fillMaxHeight) {
        Modifier.fillMaxSize().padding(20.dp)
    } else {
        Modifier.fillMaxWidth().padding(20.dp)
    }

    if (onClick != null) {
        OutlinedCard(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = CardShape,
            colors = colors,
            border = border,
            elevation = elevation
        ) {
            Column(
                modifier = innerModifier,
                content = content
            )
        }
    } else {
        OutlinedCard(
            modifier = modifier.fillMaxWidth(),
            shape = CardShape,
            colors = colors,
            border = border,
            elevation = elevation
        ) {
            Column(
                modifier = innerModifier,
                content = content
            )
        }
    }
}
