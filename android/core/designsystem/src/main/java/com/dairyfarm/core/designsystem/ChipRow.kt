package com.dairyfarm.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

data class ChipOption(
    val id: String,
    val label: String,
)

/**
 * Horizontally scrolling filter chips.
 * Prevents the Material3 collapse where a constrained chip wraps each letter vertically.
 * Trailing fade + soft edge hint when more chips are off-screen.
 */
/** Alias matching the premium component set name. */
@Composable
fun FilterChipRow(
    options: List<ChipOption>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    includeAll: Boolean = true,
    allLabel: String = "All",
) = DairyFarmChipRow(
    options = options,
    selectedId = selectedId,
    onSelect = onSelect,
    modifier = modifier,
    includeAll = includeAll,
    allLabel = allLabel,
)

@Composable
fun DairyFarmChipRow(
    options: List<ChipOption>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    includeAll: Boolean = true,
    allLabel: String = "All",
) {
    val listState = rememberLazyListState()
    val canScrollForward by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf false
            last.index < info.totalItemsCount - 1 ||
                last.offset + last.size > info.viewportEndOffset
        }
    }
    val canScrollBack by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }
    val edgeColor = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
    ) {
        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.CenterStart),
            horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
            contentPadding = PaddingValues(end = if (canScrollForward) 20.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (includeAll) {
                item(key = "__all__") {
                    SafeFilterChip(
                        selected = selectedId.isEmpty(),
                        label = allLabel,
                        onClick = { onSelect("") },
                    )
                }
            }
            items(options, key = { it.id }) { option ->
                SafeFilterChip(
                    selected = selectedId == option.id,
                    label = option.label,
                    onClick = { onSelect(option.id) },
                )
            }
        }
        if (canScrollBack) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .height(48.dp)
                    .width(18.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(edgeColor, Color.Transparent),
                        ),
                    ),
            )
        }
        if (canScrollForward) {
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .height(48.dp)
                    .width(28.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, edgeColor),
                        ),
                    ),
            )
        }
    }
}

@Composable
fun SafeFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier.heightIn(min = 36.dp),
        label = {
            Text(
                text = label,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outline,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
        ),
    )
}
