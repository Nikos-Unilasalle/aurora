package com.aurora.irc.ui.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

private val URL_REGEX = Regex("""https?://[^\s<>"']+""")

private val IMAGE_EXTENSIONS = listOf(".jpg", ".jpeg", ".png", ".gif", ".webp")

private fun isImageUrl(url: String): Boolean {
    val path = url.substringBefore('?').substringBefore('#').lowercase()
    return IMAGE_EXTENSIONS.any { path.endsWith(it) }
}

/** First direct-image URL in a message, if any — drives the inline preview. */
fun firstImageUrl(text: String): String? =
    URL_REGEX.findAll(text)
        .map { it.value.trimEnd('.', ',', ')', ']') }
        .firstOrNull(::isImageUrl)

/** Every direct-image URL in a message — feeds the per-channel media gallery. */
fun imageUrls(text: String): List<String> =
    URL_REGEX.findAll(text)
        .map { it.value.trimEnd('.', ',', ')', ']') }
        .filter(::isImageUrl)
        .toList()

/** Message body with URLs rendered as tappable, underlined links. */
@Composable
fun MessageText(text: String, color: Color, linkColor: Color) {
    val annotated = buildAnnotatedString {
        var cursor = 0
        for (match in URL_REGEX.findAll(text)) {
            append(text.substring(cursor, match.range.first))
            val url = match.value.trimEnd('.', ',', ')', ']')
            val link = LinkAnnotation.Url(
                url,
                TextLinkStyles(
                    style = SpanStyle(
                        color = linkColor,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                    ),
                ),
            )
            pushLink(link)
            append(url)
            pop()
            // Keep any trailing punctuation we trimmed out of the link.
            append(match.value.substring(url.length))
            cursor = match.range.last + 1
        }
        append(text.substring(cursor))
    }
    Text(annotated, color = color, style = MaterialTheme.typography.bodyLarge)
}
