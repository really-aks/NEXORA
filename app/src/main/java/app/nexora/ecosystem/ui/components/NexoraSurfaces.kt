package app.nexora.ecosystem.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nexora.ecosystem.core.data.VisualQualityTier
import app.nexora.ecosystem.ui.theme.LocalNexoraAppearance
import app.nexora.ecosystem.ui.theme.NexoraColors
import app.nexora.ecosystem.ui.theme.NexoraRadius
import app.nexora.ecosystem.ui.theme.NexoraSpacing

private const val RESTRAINED_SPECULAR_RIM_AGSL = """
uniform float2 size;
uniform float cornerRadius;
uniform float strokeWidth;
uniform float4 rimColor;

float sdRoundedRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - (b - float2(r));
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 coord) {
    float2 halfSize = max(size * 0.5, float2(1.0));
    float2 centered = coord - halfSize;
    float r = min(cornerRadius, min(halfSize.x, halfSize.y));
    float sd = sdRoundedRect(centered, halfSize, r);
    if (sd > 0.5 || sd < -strokeWidth * 2.2) return half4(0.0);
    float edgeMask = smoothstep(-strokeWidth * 2.0, -0.35, sd) * smoothstep(0.5, -0.2, sd);
    float topBias = clamp(0.65 - (centered.y / max(halfSize.y, 1.0)) * 0.45, 0.15, 1.0);
    float glow = edgeMask * topBias * 0.55;
    return half4(rimColor.rgb * glow, rimColor.a * glow);
}
"""

/**
 * Root ambient canvas respecting Light/Dark mode and VisualQualityTier.
 */
@Composable
fun NexoraAmbientBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val appearance = LocalNexoraAppearance.current
    val cs = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        if (appearance.qualityTier != VisualQualityTier.CLEAN_ECO && appearance.isDark) {
            Box(
                modifier = Modifier
                    .size(380.dp)
                    .offset(x = (-120).dp, y = (-100).dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                cs.primary.copy(alpha = if (appearance.qualityTier == VisualQualityTier.ULTRA_GLASS) 0.22f else 0.13f),
                                Color.Transparent
                            ),
                            center = Offset.Unspecified,
                            radius = Float.POSITIVE_INFINITY
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .size(340.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 120.dp, y = 100.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                cs.secondary.copy(alpha = if (appearance.qualityTier == VisualQualityTier.ULTRA_GLASS) 0.16f else 0.09f),
                                Color.Transparent
                            ),
                            center = Offset.Unspecified,
                            radius = Float.POSITIVE_INFINITY
                        )
                    )
            )
        }
        content()
    }
}

/**
 * Restrained Liquid Glass surface reserved for hero dashboard highlights, floating controls,
 * and navigation bars — never forced onto dense forms or productivity lists.
 */
@Composable
fun NexoraGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = NexoraRadius.card,
    accentTint: Color? = null,
    contentPadding: Dp = NexoraSpacing.lg,
    content: @Composable ColumnScope.() -> Unit
) {
    val appearance = LocalNexoraAppearance.current
    val shape = RoundedCornerShape(cornerRadius)
    val cs = MaterialTheme.colorScheme

    val topFill = when {
        appearance.qualityTier == VisualQualityTier.CLEAN_ECO -> cs.surface
        accentTint != null -> accentTint.copy(alpha = if (appearance.isDark) 0.20f else 0.12f)
        appearance.isDark -> NexoraColors.GlassTopDark
        else -> NexoraColors.GlassTopLight
    }
    val bottomFill = when {
        appearance.qualityTier == VisualQualityTier.CLEAN_ECO -> cs.surface
        accentTint != null -> cs.surface.copy(alpha = 0.92f)
        appearance.isDark -> NexoraColors.GlassBottomDark
        else -> NexoraColors.GlassBottomLight
    }
    val borderTop = (accentTint ?: if (appearance.isDark) Color.White else cs.primary)
        .copy(alpha = if (appearance.isDark) 0.30f else 0.22f)
    val borderBottom = cs.outline.copy(alpha = 0.12f)

    val useAgslSpecular = appearance.qualityTier == VisualQualityTier.ULTRA_GLASS &&
        !appearance.reducedMotion &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val agslShader = remember(useAgslSpecular) {
        if (useAgslSpecular && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(RESTRAINED_SPECULAR_RIM_AGSL) }.getOrNull()
        } else null
    }

    val specularModifier = if (agslShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Modifier.drawWithContent {
            drawContent()
            if (size.width > 4f && size.height > 4f) {
                runCatching {
                    val rim = accentTint ?: Color.White
                    agslShader.setFloatUniform("size", size.width, size.height)
                    agslShader.setFloatUniform("cornerRadius", cornerRadius.toPx())
                    agslShader.setFloatUniform("strokeWidth", 1.25.dp.toPx())
                    agslShader.setFloatUniform("rimColor", rim.red, rim.green, rim.blue, rim.alpha)
                    drawRect(brush = ShaderBrush(agslShader), blendMode = BlendMode.Plus)
                }
            }
        }
    } else Modifier

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topFill, bottomFill)))
            .border(width = 0.85.dp, brush = Brush.verticalGradient(listOf(borderTop, borderBottom)), shape = shape)
            .then(specularModifier)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Clean, high-legibility professional card for lists, diagnostics, forms, and settings.
 */
@Composable
fun NexoraCleanCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = NexoraRadius.control,
    contentPadding: Dp = NexoraSpacing.lg,
    content: @Composable ColumnScope.() -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cs.surface)
            .border(width = 0.75.dp, color = cs.outline, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun NexoraStatusBadge(
    label: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.16f))
            .border(0.7.dp, tint.copy(alpha = 0.42f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun NexoraSectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = cs.onBackground
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
        }
    }
}

@Composable
fun NexoraLoadingState(
    message: String,
    modifier: Modifier = Modifier
) {
    NexoraCleanCard(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NexoraSpacing.md)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun NexoraEmptyState(
    title: String,
    description: String,
    icon: ImageVector = Icons.Rounded.Inbox,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    NexoraCleanCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)
        ) {
            Icon(icon, contentDescription = null, tint = cs.secondary, modifier = Modifier.size(30.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text(description, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(NexoraSpacing.xs))
                OutlinedButton(onClick = onAction, shape = RoundedCornerShape(NexoraRadius.control)) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun NexoraErrorState(
    title: String,
    message: String,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    NexoraCleanCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NexoraSpacing.sm)
            ) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = cs.error)
                Text(title, style = MaterialTheme.typography.titleMedium, color = cs.error)
            }
            Text(message, style = MaterialTheme.typography.bodySmall, color = cs.onSurface)
            if (retryLabel != null && onRetry != null) {
                OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(NexoraRadius.control)) {
                    Text(retryLabel)
                }
            }
        }
    }
}
