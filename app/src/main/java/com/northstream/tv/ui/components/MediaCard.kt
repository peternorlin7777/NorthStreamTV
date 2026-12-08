package com.northstream.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.CardRatio
import com.northstream.tv.ui.theme.CardSize
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.Pill
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.Type

/**
 * Shared card for channels, movies, series and guide rows.
 *
 * Posters use a fixed 2:3 area and a single lazily-loaded image, so a catalog with tens of thousands
 * of entries only ever composes (and decodes) what is on screen. The card itself is transparent:
 * the artwork carries the layout and focus adds a bright ring, which reads like a receiver poster
 * wall rather than a stack of boxes. The favourite star is its own focus target, so it is reachable
 * with the D-pad as well as with a tap.
 *
 * Type and spacing come from the shared scale, so a poster in Hem, Filmer and Favoriter is the same
 * size and weight everywhere.
 */
@Composable
fun MediaCard(
    title: String,
    subtitle: String?,
    imageUrl: String?,
    favorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    /** Reports focus so a row can remember the card a viewer came back to. */
    onFocused: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    poster: Boolean = false,
    progress: Float? = null,
    testTag: String? = null,
    favoriteTestTag: String? = null,
    badge: String? = null,
) {
    FocusableTile(
        onClick = onClick,
        transparent = true,
        // The two shapes keep the insets they have always had: a poster 4 dp, a wide card 6 dp.
        // That is what holds the 156 dp poster artwork and the 228 dp wide artwork still.
        contentPadding = if (poster) CardSize.posterInset else CardSize.wideInset,
        onFocused = onFocused,
        modifier = modifier.then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (poster) CardRatio.poster else CardRatio.wide)
                .clip(RoundedCornerShape(Radius.md))
                .background(SurfaceDark)
                // A tagged card exposes its artwork, so a test can measure the 2:3 / 16:9 area
                // itself instead of the whole card, which also holds the captions.
                .then(if (testTag != null) Modifier.testTag("${testTag}_artwork") else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (imageUrl.isNullOrBlank()) {
                ChannelLogo(
                    logoUrl = null,
                    name = title,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    // A poster fills its 2:3 area; channel and group artwork is fitted instead,
                    // because a logo with its edges cut off is unreadable.
                    contentScale = if (poster) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // A short scrim under the top corners keeps the badge and the star readable on a bright
            // poster without dimming the artwork itself.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.34f)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x66000000), Color.Transparent),
                        ),
                    ),
            )

            badge?.let { label ->
                Text(
                    text = label,
                    style = Type.eyebrow.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                    color = OnPill,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(Space.sm)
                        .clip(RoundedCornerShape(Radius.xs))
                        .background(Accent)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }

            // A card without a toggle (the Favoriter categories, which hold everything already)
            // simply has no star.
            onToggleFavorite?.let { toggle ->
                val favoriteDescription = stringResource(
                    if (favorite) R.string.favorite_remove else R.string.favorite_add,
                )
                // The star sits inside the card, so the direction search can only ever land on it
                // by accident (for instance to the right of the last card in a row) and the viewer
                // would see an invisible focus stop. It stays a tap target and is taken out of the
                // D-pad order; favouriting with the remote is the card's detail pane.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Space.xs)
                        .then(if (favoriteTestTag != null) Modifier.testTag(favoriteTestTag) else Modifier)
                        .clip(CircleShape)
                        .background(Glass)
                        .border(1.dp, Color(0x33FFFFFF), CircleShape)
                        .focusProperties { canFocus = false }
                        .clickable(onClick = toggle)
                        .semantics { contentDescription = favoriteDescription }
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (favorite) "★" else "☆",
                        style = Type.caption.copy(fontSize = 13.sp),
                        color = if (favorite) Accent else TextPrimary.copy(alpha = 0.9f),
                    )
                }
            }

            progress?.let { value ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color(0x77000000)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(value.coerceIn(0f, 1f))
                            .background(Brush.horizontalGradient(listOf(Accent, Accent.copy(alpha = 0.7f)))),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(Space.sm))

        Text(
            text = title,
            style = Type.cardTitle.copy(fontWeight = FontWeight.Medium),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = subtitle.orEmpty(),
                style = Type.caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
