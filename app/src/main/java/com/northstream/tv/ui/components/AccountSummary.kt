package com.northstream.tv.ui.components

import androidx.compose.runtime.Composable
import com.northstream.tv.core.text
import com.northstream.tv.data.model.XtreamAccount

/** Account status line for Settings and the login form, in the composition's language. */
@Composable
fun accountSummary(account: XtreamAccount): String {
    val parts = ArrayList<String>(account.summary.size)
    for (part in account.summary) parts += part.text()
    return parts.joinToString(" · ")
}
