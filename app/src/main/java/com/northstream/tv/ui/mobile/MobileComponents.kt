package com.northstream.tv.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.northstream.tv.R
import com.northstream.tv.data.model.Channel
import com.northstream.tv.ui.components.ButtonVariant
import com.northstream.tv.ui.components.ChannelLogo
import com.northstream.tv.ui.components.ProgressTrack
import com.northstream.tv.ui.components.TvButton
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.CardRatio
import com.northstream.tv.ui.theme.Glass
import com.northstream.tv.ui.theme.GlassEdge
import com.northstream.tv.ui.theme.OnPill
import com.northstream.tv.ui.theme.PanelEdge
import com.northstream.tv.ui.theme.Radius
import com.northstream.tv.ui.theme.Space
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.SurfaceRaised
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary
import com.northstream.tv.ui.theme.TextSecondary
import com.northstream.tv.ui.theme.Type

/**
 * Touch components for the phone and tablet workspace.
 *
 * Same design language as the television side (ink surfaces, one cyan accent, rounded cards, the
 * shared type scale), but built for a thumb: every target is at least 48 dp, nothing depends on a
 * hover or focus state, and cards carry their own scrim so text stays readable over any artwork.
 */

/**
 * D-pad and keyboard focus ring for the touch components.
 *
 * A finger never needs it, which is why the phone UI never had one, but a tablet with a keyboard or
 * a remote does: every tap target here is also a focus target, and this is what says where the
 * focus is. Same cyan outline the television uses, so a focused card looks identical on both.
 *
 * A composable factory rather than a plain modifier: it has to remember whether it is focused.
 */
@Composable
fun Modifier.mobileFocusRing(shape: Shape = RoundedCornerShape(Radius.md)): Modifier {
    var focused by remember { mutableStateOf(false) }
    return this
        .onFocusChanged { focused = it.isFocused }
        .then(if (focused) Modifier.border(2.dp, Accent, shape) else Modifier)
}

/** Titled row above a horizontal rail or a grid. */
@Composable
fun MobileSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = Type.section,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

/**
 * Touch poster: 2:3 artwork, optional rating badge, favourite star with a 40 dp target and an
 * optional progress bar for "continue watching".
 *
 * The whole card is the touch target, not just the artwork: a thumb often lands on the title
 * underneath the poster. The star keeps its own clickable child inside the artwork.
 */
@Composable
fun MobilePosterCard(
    title: String,
    imageUrl: String?,
    favorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rating: String? = null,
    progress: Float? = null,
    subtitle: String? = null,
    onToggleFavorite: (() -> Unit)? = null,
    /** Called when a D-pad or keyboard gives this card focus; used to restore it on return. */
    onFocused: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(Radius.md)
    Column(
        modifier = modifier
            .mobileFocusRing(shape)
            .then(
                if (onFocused == null) Modifier else Modifier.onFocusChanged {
                    if (it.isFocused) onFocused()
                },
            )
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(CardRatio.poster)
                .clip(RoundedCornerShape(Radius.md))
                .background(SurfaceDark),
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = title.trim().take(1).uppercase().ifEmpty { "?" },
                        style = Type.title,
                        color = TextMuted,
                    )
                }
            }

            // Readability scrim: ratings and the star sit on artwork of any brightness.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.36f)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0x66000000)),
                        ),
                    )
                    .align(Alignment.BottomStart),
            )

            rating?.let { value ->
                Text(
                    text = value,
                    style = Type.numeric.copy(color = TextPrimary),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(Space.sm)
                        .clip(RoundedCornerShape(Radius.xs))
                        .background(Color(0xB3000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }

            onToggleFavorite?.let { toggle ->
                StarButton(
                    favorite = favorite,
                    onClick = toggle,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Space.xs),
                )
            }

            progress?.takeIf { it > 0f }?.let { value ->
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
                            .background(Accent),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(Space.sm))

        Text(
            text = title,
            style = Type.cardTitle,
            maxLines = 2,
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
}

/** Favourite toggle with a touch target large enough for a thumb. */
@Composable
fun StarButton(
    favorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(
        if (favorite) R.string.favorite_remove else R.string.favorite_add,
    )
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Glass)
            .border(1.dp, GlassEdge, CircleShape)
            .mobileFocusRing(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (favorite) "★" else "☆",
            style = Type.cardTitle,
            color = if (favorite) Accent else TextPrimary,
        )
    }
}

/**
 * One channel in the phone live list: logo, provider number, name, the programme that is on now
 * and its progress, with the favourite star at the end of the row.
 *
 * Laid out as a 72 dp row so it is comfortable under a thumb and can be scanned while walking.
 */
@Composable
fun MobileChannelRow(
    channel: Channel,
    favourite: Boolean,
    currentProgrammeTitle: String?,
    currentProgrammeTime: String?,
    progress: Float?,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .mobileFocusRing(RoundedCornerShape(Radius.md))
            .clickable(onClick = onClick)
            .padding(start = Space.lg, end = Space.sm, top = Space.md, bottom = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 58.dp, height = 40.dp)
                .clip(RoundedCornerShape(Radius.sm))
                .background(SurfaceRaised),
            contentAlignment = Alignment.Center,
        ) {
            ChannelLogo(
                logoUrl = channel.logoUrl,
                name = channel.name,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(modifier = Modifier.width(Space.md))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                channel.number?.let { number ->
                    Text(
                        text = number.toString(),
                        style = Type.numeric.copy(color = Accent),
                        modifier = Modifier.padding(end = Space.xs),
                    )
                }
                Text(
                    text = channel.name,
                    style = Type.cardTitle,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = currentProgrammeTitle ?: channel.groupTitle,
                style = Type.caption,
                color = if (currentProgrammeTitle != null) TextSecondary else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (currentProgrammeTitle != null && progress != null) {
                Spacer(modifier = Modifier.height(Space.xs))
                ProgressTrack(progress = progress, height = 2)
            }

            currentProgrammeTime?.let { label ->
                Text(
                    text = label,
                    style = Type.numeric,
                    maxLines = 1,
                    modifier = Modifier.padding(top = Space.xxs),
                )
            }
        }

        StarButton(
            favorite = favourite,
            onClick = onToggleFavorite,
        )
    }
}

/** Small solid label used for "NEW" / "CONTINUE" on the wide channel cards. */
@Composable
fun MobileBadge(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = Type.eyebrow.copy(letterSpacing = 1.1.sp),
        color = OnPill,
        modifier = modifier
            .clip(RoundedCornerShape(Radius.xs))
            .background(Accent)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * Search field with the app's glass surface. Uses Material's text field for its cursor, IME and
 * accessibility behaviour, but none of its default colours: the shape, border and type are ours.
 */
@Composable
fun MobileSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        // One line, never wrapped: in a header that shares its row with a title the field can be
        // only a few characters wide, and a wrapping placeholder would grow the field to ten lines
        // and squeeze the content below it off the screen.
        placeholder = {
            Text(
                text = placeholder,
                style = Type.body.copy(color = TextMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(20.dp),
            )
        },
        singleLine = true,
        textStyle = Type.body.copy(color = TextPrimary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(Radius.md),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SurfaceDark,
            unfocusedContainerColor = SurfaceDark.copy(alpha = 0.7f),
            focusedBorderColor = Accent.copy(alpha = 0.7f),
            unfocusedBorderColor = PanelEdge,
            cursorColor = Accent,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * Pill-shaped filter chip that is readable without a focus state.
 *
 * With [onToggleStar] the chip carries a star of its own on the leading edge, exactly like a
 * "★ SWEDEN HD" entry in a receiver's group rail. The star is a separate clickable child: a tap on
 * it toggles the favourite and never selects the group, a tap on the label still filters the list,
 * and a horizontal swipe still scrolls the row (the star does not consume drags).
 */
@Composable
fun MobileFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    starred: Boolean = false,
    onToggleStar: (() -> Unit)? = null,
    starTestTag: String? = null,
    labelTestTag: String? = null,
) {
    val shape = RoundedCornerShape(Radius.pill)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) Accent else SurfaceDark.copy(alpha = 0.8f))
            .border(1.dp, if (selected) Accent else PanelEdge, shape)
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onToggleStar != null) {
            MobileChipStar(
                starred = starred,
                selected = selected,
                onClick = onToggleStar,
                testTag = starTestTag,
            )
        }
        Box(
            modifier = Modifier
                .mobileFocusRing(RoundedCornerShape(Radius.sm))
                .clickable(onClick = onClick)
                .then(if (labelTestTag != null) Modifier.testTag(labelTestTag) else Modifier)
                .heightIn(min = 44.dp)
                .padding(
                    start = if (onToggleStar != null) 2.dp else Space.lg,
                    end = Space.lg,
                    top = Space.xs,
                    bottom = Space.xs,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = Type.buttonSmall,
                color = if (selected) OnPill else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The star inside a filter chip: its own 44 dp target so a thumb never misses it. */
@Composable
private fun MobileChipStar(
    starred: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String?,
) {
    val description = stringResource(
        if (starred) R.string.group_favorite_remove else R.string.group_favorite_add,
    )
    Box(
        modifier = Modifier
            .size(44.dp)
            .mobileFocusRing(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (starred) "★" else "☆",
            style = Type.cardTitle,
            color = when {
                selected -> OnPill
                starred -> Accent
                else -> TextMuted
            },
            maxLines = 1,
        )
    }
}

/** Small action used at the end of a section header ("Show all", "Update now"). */
@Composable
fun MobileTextAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(Radius.pill))
            .background(Color.Transparent)
            .mobileFocusRing(RoundedCornerShape(Radius.pill))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Space.md, vertical = Space.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = Type.buttonSmall,
            color = if (enabled) Accent else TextMuted,
            maxLines = 1,
        )
    }
}

/**
 * Rounded card used for every settings section and detail block: one surface, one hairline and
 * the shared 16 dp rhythm, so the phone does not drift into a second visual language.
 */
@Composable
fun MobileCard(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Glass)
            .background(Brush.verticalGradient(listOf(Color(0x0FFFFFFF), Color(0x00FFFFFF))))
            .border(1.dp, GlassEdge, shape)
            .padding(Space.lg),
        verticalArrangement = Arrangement.spacedBy(Space.md),
        content = content,
    )
}

/** Full-width primary action for detail screens; [TvButton] already handles touch. */
@Composable
fun MobilePrimaryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TvButton(
        label = label,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        variant = ButtonVariant.PRIMARY,
    )
}
