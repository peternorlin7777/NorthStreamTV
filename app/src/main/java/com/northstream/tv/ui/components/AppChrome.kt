package com.northstream.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.northstream.tv.ui.theme.ArtworkScrim
import com.northstream.tv.ui.theme.BackdropBrush
import com.northstream.tv.ui.theme.Background
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.GlassHighlight
import com.northstream.tv.ui.theme.HeroScrim
import com.northstream.tv.ui.theme.Motion
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.Type

/**
 * The app's chrome: the backdrop every screen sits on, the header every pane uses and the glass
 * panel floating surfaces are made of.
 *
 * Before this, each screen painted its own gradient and each pane had a slightly different header
 * (different sizes, different spacing, sometimes a bare `Text`). Chrome is what makes eight
 * sections read as one product, so it lives in exactly one place.
 */

/**
 * Full-bleed app backdrop with optional artwork.
 *
 * The gradient is always painted, even when the provider sent no artwork, so a screen never flashes
 * a flat black rectangle while an image loads. Artwork is washed out towards the bottom and left,
 * which is where the rail and the copy sit.
 */
@Composable
fun AppBackdrop(
    artworkUrl: String? = null,
    modifier: Modifier = Modifier,
    testTag: String? = null,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BackdropBrush)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
    ) {
        if (!artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(modifier = Modifier.fillMaxSize().background(HeroScrim))
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.55f to Color.Transparent,
                            1f to Background.copy(alpha = 0.96f),
                        ),
                    ),
            )
        }
        // A soft vignette gives the flat ink depth and keeps the eye on the content.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color.Transparent, ArtworkScrim.copy(alpha = 0.5f)),
                        radius = 1800f,
                    ),
                ),
        )
    }
}

/**
 * Pane header: a small uppercase kicker, a title, an optional one-line summary and right-aligned
 * actions. Every section uses this shape, which is what gives the app its hierarchy.
 */
@Composable
fun PageHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    subtitle: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (eyebrow != null) {
            Text(text = eyebrow, style = Type.eyebrow, maxLines = 1)
            Spacer(modifier = Modifier.height(Space.xs))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = Type.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = Type.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (actions != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Space.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
    }
}

/**
 * Translucent panel with a hairline and a top highlight: the material the player bar, the track
 * menu and the floating dialogs are made of.
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    contentPadding: Int = 16,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(Radius.lg)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Glass)
            .background(GlassHighlight)
            .border(1.dp, GlassEdge, shape)
            .padding(contentPadding.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.sm), content = content)
    }
}

/** The default enter animation for a section's content; see [SectionFade]. */
internal val SectionFadeSpec = Motion.STANDARD_MS
