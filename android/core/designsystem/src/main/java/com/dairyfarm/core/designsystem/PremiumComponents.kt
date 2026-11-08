package com.dairyfarm.core.designsystem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun PremiumScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = topBar,
        bottomBar = bottomBar,
        floatingActionButton = floatingActionButton,
        containerColor = MaterialTheme.colorScheme.background,
        content = content,
    )
}

@Composable
fun FarmHeader(
    farmName: String,
    location: String?,
    alertCount: Int,
    onAlertsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val initials = farmName
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifBlank { "F" }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(DairyFarmColors.SoftMint),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initials,
                style = MaterialTheme.typography.titleSmall,
                color = DairyFarmColors.ForestGreen,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.width(DairyFarmSpacing.sm))
        Column(Modifier.weight(1f)) {
            Text(
                text = farmName.uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!location.isNullOrBlank()) {
                Text(
                    text = location,
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(
            onClick = onAlertsClick,
            modifier = Modifier.semantics {
                contentDescription = if (alertCount > 0) "Alerts, $alertCount open" else "Alerts"
            },
        ) {
            Box {
                Icon(
                    imageVector = Icons.Outlined.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                )
                if (alertCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(DairyFarmColors.ExpenseCoral),
                    )
                }
            }
        }
    }
}

/**
 * Month profit summary.
 * [chartValues] must be real operating-profit samples (e.g. last 7 days).
 * When null/empty/all-zero, shows a tasteful empty chart state — never fake bars.
 */
@Composable
fun FinancialSummaryCard(
    title: String,
    amount: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    chartValues: List<Float>? = null,
    chartEmptyLabel: String = "No trend yet",
) {
    val reduced = rememberReducedMotion()
    var visible by remember { mutableStateOf(reduced) }
    LaunchedEffect(Unit) { visible = true }

    val hasChart = chartValues != null &&
        chartValues.size >= 2 &&
        chartValues.any { kotlin.math.abs(it) > 0.001f }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(dairyTween(reduced, 200)) +
            slideInVertically(dairyTween(reduced, 200)) { it / 6 },
    ) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .semantics { contentDescription = "$title $amount" },
            shape = DairyFarmShapes.card,
            color = DairyFarmColors.ForestGreen,
            shadowElevation = 2.dp,
        ) {
            Row(
                modifier = Modifier
                    .padding(DairyFarmSpacing.md)
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Spacer(Modifier.height(DairyFarmSpacing.xxs))
                    Text(
                        text = amount,
                        style = DairyFarmMoneyStyleLarge,
                        color = Color.White,
                    )
                }
                Spacer(Modifier.width(DairyFarmSpacing.sm))
                if (hasChart) {
                    ProfitTrendChart(
                        values = chartValues!!,
                        modifier = Modifier
                            .width(108.dp)
                            .height(48.dp),
                    )
                } else {
                    Text(
                        text = chartEmptyLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f),
                    )
                }
            }
        }
    }
}

/** Data-driven mini bar chart for operating profit samples (can include negatives). */
@Composable
fun ProfitTrendChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    barColor: Color = Color.White.copy(alpha = 0.8f),
    negativeBarColor: Color = Color(0xFFFFB4A2),
) {
    Canvas(modifier = modifier) {
        if (values.isEmpty()) return@Canvas
        val maxAbs = values.maxOf { kotlin.math.abs(it) }.coerceAtLeast(0.01f)
        val gap = size.width * 0.08f / values.size
        val barW = ((size.width - gap * (values.size - 1)) / values.size).coerceAtLeast(4f)
        val midY = size.height * 0.5f
        values.forEachIndexed { i, v ->
            val h = (kotlin.math.abs(v) / maxAbs) * (size.height * 0.45f)
            val top = if (v >= 0f) midY - h else midY
            drawRoundRect(
                color = if (v >= 0f) barColor else negativeBarColor,
                topLeft = Offset(i * (barW + gap), top),
                size = Size(barW, h.coerceAtLeast(2f)),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
        drawLine(
            color = Color.White.copy(alpha = 0.25f),
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 1f,
        )
    }
}

@Composable
fun CompactMetricCard(
    label: String,
    value: String,
    iconKind: DairyFarmIconKind,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    enterDelayMs: Int = 0,
) {
    val reduced = rememberReducedMotion()
    var visible by remember { mutableStateOf(reduced) }
    LaunchedEffect(Unit) {
        if (!reduced && enterDelayMs > 0) delay(enterDelayMs.toLong())
        visible = true
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(dairyTween(reduced, 160)) +
            slideInVertically(dairyTween(reduced, 160)) { it / 8 },
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "$label $value" },
            shape = DairyFarmShapes.cardSm,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 1.dp,
            tonalElevation = 0.dp,
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                ColorfulIconTile(kind = iconKind, size = 34.dp)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = DairyFarmColors.MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    color = valueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun CompactStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics { contentDescription = "$label $value" },
        shape = DairyFarmShapes.cardSm,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Column(Modifier.padding(DairyFarmSpacing.cardPad)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = DairyFarmColors.MutedText,
            )
            Spacer(Modifier.height(DairyFarmSpacing.xxs))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = valueColor,
            )
        }
    }
}

@Composable
fun QuickActionTile(
    label: String,
    iconKind: DairyFarmIconKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(90),
        label = "quickActionScale",
    )
    Column(
        modifier = modifier
            .scale(scale)
            .clip(DairyFarmShapes.cardSm)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = DairyFarmSpacing.xxs)
            .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ColorfulIconTile(kind = iconKind, size = 48.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Hub / More navigation row with colorful Material Symbols tile. */
@Composable
fun ModuleNavCard(
    title: String,
    subtitle: String,
    iconKind: DairyFarmIconKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics { contentDescription = "$title. $subtitle" },
        shape = DairyFarmShapes.cardSm,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Row(
            Modifier.padding(DairyFarmSpacing.cardPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ColorfulIconTile(kind = iconKind, size = 40.dp)
            Spacer(Modifier.width(DairyFarmSpacing.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = DairyFarmColors.MutedText,
            )
        }
    }
}

/** Polished Excel / PDF export pair — navigates to real Reports, never fake downloads. */
@Composable
fun ExportActionRow(
    onExcel: () -> Unit,
    onPdf: () -> Unit,
    modifier: Modifier = Modifier,
    footnote: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
        ) {
            ExportActionChip(
                label = "Export to Excel",
                iconKind = DairyFarmIconKind.Excel,
                onClick = onExcel,
                modifier = Modifier.weight(1f),
            )
            ExportActionChip(
                label = "Export to PDF",
                iconKind = DairyFarmIconKind.Pdf,
                onClick = onPdf,
                modifier = Modifier.weight(1f),
            )
        }
        if (footnote != null) {
            Spacer(Modifier.height(DairyFarmSpacing.xxs))
            Text(
                footnote,
                style = MaterialTheme.typography.labelSmall,
                color = DairyFarmColors.MutedText,
            )
        }
    }
}

@Composable
fun ExportActionChip(
    label: String,
    iconKind: DairyFarmIconKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = tween(90),
        label = "exportChipScale",
    )
    Surface(
        modifier = modifier
            .scale(scale)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = label },
        shape = DairyFarmShapes.cardSm,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, DairyFarmColors.OutlineLight),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ColorfulIconTile(kind = iconKind, size = 32.dp)
            Spacer(Modifier.width(DairyFarmSpacing.xs))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Full-width primary CTA used as the hero action on module hubs. */
@Composable
fun ModulePrimaryCta(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconKind: DairyFarmIconKind? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = tween(90),
        label = "moduleCtaScale",
    )
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .scale(scale),
        shape = DairyFarmShapes.button,
        interactionSource = interaction,
        colors = ButtonDefaults.buttonColors(
            containerColor = DairyFarmColors.ForestGreen,
            contentColor = Color.White,
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
    ) {
        if (iconKind != null) {
            ColorfulIconTile(kind = iconKind, size = 28.dp)
            Spacer(Modifier.width(DairyFarmSpacing.xs))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** Soft forest highlight strip for outstanding / month totals. */
@Composable
fun HighlightStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics { contentDescription = "$label $value" },
        shape = DairyFarmShapes.card,
        color = DairyFarmColors.ForestGreen,
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(DairyFarmSpacing.md)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
            Spacer(Modifier.height(4.dp))
            Text(value, style = DairyFarmMoneyStyleLarge, color = Color.White)
            if (caption != null) {
                Spacer(Modifier.height(4.dp))
                Text(caption, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f))
            }
        }
    }
}

@Composable
fun PremiumActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(90),
        label = "premiumBtnScale",
    )
    Button(
        onClick = { if (!loading) onClick() },
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .scale(scale),
        enabled = enabled && !loading,
        shape = DairyFarmShapes.button,
        interactionSource = interaction,
        colors = ButtonDefaults.buttonColors(
            containerColor = DairyFarmColors.ForestGreen,
            contentColor = Color.White,
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search",
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = DairyFarmColors.MutedText)
        },
        shape = DairyFarmShapes.field,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            disabledContainerColor = MaterialTheme.colorScheme.surface,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
fun TransactionRow(
    title: String,
    subtitle: String,
    amount: String,
    meta: String?,
    iconKind: DairyFarmIconKind,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = DairyFarmSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColorfulIconTile(kind = iconKind, size = 40.dp)
        Spacer(Modifier.width(DairyFarmSpacing.sm))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = DairyFarmColors.MutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(amount, style = MaterialTheme.typography.titleSmall)
            if (meta != null) {
                Text(meta, style = MaterialTheme.typography.labelSmall, color = DairyFarmColors.MutedText)
            }
        }
    }
}

@Composable
fun CattleListCard(
    tag: String,
    name: String,
    status: String,
    detail: String,
    pendingSync: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val tone = when (status.uppercase()) {
        "ACTIVE" -> StatusTone.Positive
        "DRY" -> StatusTone.Warning
        "SOLD", "DECEASED", "ARCHIVED" -> StatusTone.Danger
        else -> StatusTone.Neutral
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = DairyFarmShapes.cardSm,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Row(
            Modifier.padding(DairyFarmSpacing.cardPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ColorfulIconTile(kind = DairyFarmIconKind.Cattle, size = 40.dp)
            Spacer(Modifier.width(DairyFarmSpacing.sm))
            Column(Modifier.weight(1f)) {
                Text(
                    "$tag · $name",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (pendingSync) {
                    Text(
                        "Pending sync",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
            StatusBadge(text = status, tone = tone)
        }
    }
}

@Composable
fun CattleProfileCard(
    name: String,
    breed: String,
    tagId: String,
    ageLabel: String?,
    modifier: Modifier = Modifier,
    photo: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = DairyFarmShapes.card,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(DairyFarmColors.SoftSage),
                contentAlignment = Alignment.Center,
            ) {
                if (photo != null) {
                    photo()
                } else {
                    ColorfulIconTile(kind = DairyFarmIconKind.Cattle, size = 56.dp)
                }
            }
            Column(Modifier.padding(DairyFarmSpacing.cardPad)) {
                Text(name, style = MaterialTheme.typography.titleLarge)
                Text(
                    listOfNotNull(breed, ageLabel, "Tag $tagId").joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }
        }
    }
}

@Composable
fun ChartCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = DairyFarmShapes.card,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Column(Modifier.padding(DairyFarmSpacing.cardPad)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
            }
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            content()
        }
    }
}

@Composable
fun PremiumTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = singleLine,
        enabled = enabled,
        shape = DairyFarmShapes.field,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = DairyFarmColors.ForestGreen,
            unfocusedBorderColor = DairyFarmColors.OutlineLight,
        ),
    )
}

@Composable
fun OutstandingBalancesRow(
    label: String,
    amount: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics { contentDescription = "$label $amount" },
        shape = DairyFarmShapes.cardSm,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.padding(DairyFarmSpacing.cardPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
                Spacer(Modifier.height(2.dp))
                Text(amount, style = MaterialTheme.typography.titleLarge)
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = DairyFarmColors.MutedText,
            )
        }
    }
}

@Composable
fun LoadingSkeleton(
    modifier: Modifier = Modifier,
    lines: Int = 3,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
    ) {
        repeat(lines) { i ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (i == lines - 1) 0.65f else 1f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(DairyFarmColors.OutlineLight.copy(alpha = 0.65f)),
            )
        }
    }
}

@Composable
fun SuccessFeedback(
    visible: Boolean,
    message: String,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(initialScale = 0.92f),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            shape = DairyFarmShapes.cardSm,
            color = DairyFarmColors.SoftMint,
            shadowElevation = 2.dp,
        ) {
            Row(
                modifier = Modifier.padding(DairyFarmSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = DairyFarmColors.RevenueGreen,
                )
                Spacer(Modifier.width(DairyFarmSpacing.xs))
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DairyFarmColors.ForestGreen,
                    modifier = Modifier.weight(1f),
                )
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss")
                    }
                }
            }
        }
    }
}

/** Distinct morning / afternoon / evening production session card. */
@Composable
fun SessionMetricCard(
    label: String,
    value: String,
    kind: DairyFarmIconKind,
    modifier: Modifier = Modifier,
    unit: String = "L",
    enterDelayMs: Int = 0,
) {
    // Callers should pass a bare number (e.g. DisplayFormat.volume). If a unit was
    // already included (e.g. DisplayFormat.volumeLitres), do not append again.
    val trimmed = value.trim()
    val display = when {
        trimmed == "—" || unit.isBlank() -> trimmed
        trimmed.endsWith(" $unit", ignoreCase = true) ||
            trimmed.endsWith(unit, ignoreCase = true) -> trimmed
        else -> "$trimmed $unit"
    }
    CompactMetricCard(
        label = label,
        value = display,
        iconKind = kind,
        modifier = modifier,
        enterDelayMs = enterDelayMs,
    )
}

/** Tall export destination card for Reports hub. */
@Composable
fun ReportExportCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconKind: DairyFarmIconKind = DairyFarmIconKind.Excel,
    icon: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = dairyTween(reduced, 240),
        label = "reportExportScale",
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = title },
        shape = DairyFarmShapes.card,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
    ) {
        Row(
            Modifier.padding(DairyFarmSpacing.cardPad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                icon()
            } else {
                ColorfulIconTile(kind = iconKind, size = 48.dp)
            }
            Spacer(Modifier.width(DairyFarmSpacing.sm))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = DairyFarmColors.MutedText,
            )
        }
    }
}

