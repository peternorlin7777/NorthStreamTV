package com.northstream.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.northstream.tv.R
import com.northstream.tv.ui.theme.Accent
import com.northstream.tv.ui.theme.SurfaceDark
import com.northstream.tv.ui.theme.TextMuted
import com.northstream.tv.ui.theme.TextPrimary

enum class BannerTone { INFO, SUCCESS, WARNING, ERROR }

private val ErrorColor = Color(0xFFFF8A80)
private val SuccessColor = Color(0xFF9BE89B)
private val WarningColor = Color(0xFFFFD54F)

/** Deliberately static (no infinite animation) so UI tests never wait on a running clock. */
@Composable
fun LoadingPane(
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.loading),
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Accent),
            )
            Text(
                text = message,
                style = TextStyle(fontSize = 14.sp, color = TextMuted),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun EmptyPane(
    message: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = message,
                style = TextStyle(fontSize = 17.sp, color = TextPrimary),
                textAlign = TextAlign.Center,
            )
            hint?.let {
                Text(
                    text = it,
                    style = TextStyle(fontSize = 13.sp, color = TextMuted),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun ErrorPane(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    retryFocus: FocusRequester? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    testTag: String? = null,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = title,
                style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary),
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = TextStyle(fontSize = 15.sp, color = ErrorColor),
                textAlign = TextAlign.Center,
            )
            hint?.let {
                Text(
                    text = it,
                    style = TextStyle(fontSize = 13.sp, color = TextMuted),
                    textAlign = TextAlign.Center,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (onRetry != null) {
                    TvButton(
                        label = retryLabel ?: stringResource(R.string.retry),
                        onClick = onRetry,
                        modifier = (retryFocus?.let { Modifier.focusRequester(it) } ?: Modifier)
                            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
                    )
                }
                if (onSecondary != null && secondaryLabel != null) {
                    TvButton(label = secondaryLabel, onClick = onSecondary)
                }
            }
        }
    }
}

@Composable
fun StatusBanner(
    message: String,
    tone: BannerTone = BannerTone.INFO,
    modifier: Modifier = Modifier,
) {
    val color = when (tone) {
        BannerTone.INFO -> Accent
        BannerTone.SUCCESS -> SuccessColor
        BannerTone.WARNING -> WarningColor
        BannerTone.ERROR -> ErrorColor
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(SurfaceDark.copy(alpha = 0.9f), shape)
            .border(1.dp, color.copy(alpha = 0.5f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = message,
            style = TextStyle(fontSize = 13.sp, color = color),
        )
    }
}
