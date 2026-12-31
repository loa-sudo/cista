package com.cista.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cista.app.data.local.CistaThemePreset
import com.cista.app.ui.theme.CistaMonoTextStyle
import com.cista.app.ui.theme.CistaRadii
import com.cista.app.ui.theme.CistaThemeDefaults
import com.cista.app.ui.theme.colorSchemeForPreset
import com.cista.app.ui.theme.extendedColorsForPreset

/**
 * Tactile printed-photo frame inspired by physical archival prints on a viewing table.
 */
@Composable
fun PrintedPhotoFrame(
    modifier: Modifier = Modifier,
    mattePadding: Dp = 6.dp,
    cornerRadius: Dp = CistaRadii.thumbPrint,
    elevation: Dp = 4.dp,
    highlighted: Boolean = false,
    borderColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val ext = CistaThemeDefaults.colors
    val shape: Shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val innerShape: Shape = remember(cornerRadius) {
        RoundedCornerShape((cornerRadius - 3.dp).coerceAtLeast(2.dp))
    }
    val strokeColor = when {
        highlighted -> MaterialTheme.colorScheme.primary
        borderColor != null -> borderColor
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = if (ext.isDark) 0.dp else elevation,
                shape = shape,
                ambientColor = ext.frameShadow,
                spotColor = ext.frameShadow
            )
            .clip(shape)
            .background(ext.frameMatte)
            .border(
                width = if (highlighted) 2.5.dp else 1.dp,
                color = strokeColor,
                shape = shape
            )
            .padding(mattePadding)
    ) {
        Box(
            modifier = Modifier
                .clip(innerShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            content = content
        )
    }
}

/**
 * Subtle tactile archival paper/stone backdrop used on Modo Mesa.
 * Automatically disables texture on OLED Night or when reduced motion / user toggle is off.
 */
@Composable
fun ArchivalStageBackground(
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val ext = CistaThemeDefaults.colors
    val reducedMotion = CistaThemeDefaults.reducedMotion
    val grainAlpha = if (enabled && !reducedMotion) ext.backdropGrainAlpha else 0f
    val dotColor = if (ext.isDark) {
        Color.White.copy(alpha = grainAlpha)
    } else {
        Color.Black.copy(alpha = grainAlpha)
    }

    Box(
        modifier = modifier
            .background(ext.heroBackdrop)
            .then(
                if (grainAlpha > 0f) {
                    Modifier.drawBehind {
                        val stepPx = 10.dp.toPx()
                        val dotRadius = 0.75.dp.toPx()
                        var y = stepPx * 0.5f
                        var row = 0
                        while (y < size.height) {
                            val offsetX = if (row % 2 == 0) 0f else stepPx * 0.5f
                            var x = stepPx * 0.5f + offsetX
                            while (x < size.width) {
                                drawCircle(
                                    color = dotColor,
                                    radius = dotRadius,
                                    center = Offset(x, y)
                                )
                                x += stepPx
                            }
                            y += stepPx
                            row++
                        }
                    }
                } else {
                    Modifier
                }
            ),
        content = content
    )
}

/**
 * Tabular camera timestamp badge anchored at the bottom-right corner of the hero print.
 */
@Composable
fun FilmTimestampRibbon(
    timestampText: String,
    modifier: Modifier = Modifier
) {
    val ext = CistaThemeDefaults.colors
    Surface(
        modifier = modifier,
        color = ext.timestampRibbonBg,
        contentColor = ext.timestampRibbonFg,
        shape = RoundedCornerShape(CistaRadii.thumb),
        shadowElevation = if (ext.isDark) 0.dp else 2.dp
    ) {
        Text(
            text = timestampText,
            style = CistaMonoTextStyle.copy(
                color = ext.timestampRibbonFg,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.4.sp
            ),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/**
 * Tactile theme swatch card used in Ajustes to preview each WCAG-verified preset visually.
 */
@Composable
fun ThemePreviewCard(
    preset: CistaThemePreset,
    darkPreview: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = remember(preset, darkPreview) { colorSchemeForPreset(preset, darkPreview) }
    val ext = remember(preset, darkPreview) { extendedColorsForPreset(preset, darkPreview) }
    val cardShape = RoundedCornerShape(CistaRadii.card)

    Surface(
        modifier = modifier
            .clip(cardShape)
            .clickable(onClick = onClick),
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            // Mini table + printed card + date milestone preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ext.heroBackdrop)
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(10.dp))
                    .padding(6.dp)
            ) {
                Row(
                    modifier = Modifier.align(Alignment.CenterStart),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Date milestone tile swatch
                    Box(
                        modifier = Modifier
                            .size(width = 24.dp, height = 38.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(ext.dateMilestoneBg)
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(width = 14.dp, height = 3.dp)
                                .clip(CircleShape)
                                .background(ext.dateMilestoneFg.copy(alpha = 0.85f))
                        )
                    }
                    // Framed card swatch with accent strip
                    Box(
                        modifier = Modifier
                            .size(width = 50.dp, height = 38.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(ext.frameMatte)
                            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(5.dp))
                            .padding(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(scheme.surfaceContainerHighest)
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(2.dp)
                                    .size(width = 18.dp, height = 6.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(scheme.primary)
                            )
                        }
                    }
                }

                if (selected) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Tema activo",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(scheme.primary)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = preset.displayName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
