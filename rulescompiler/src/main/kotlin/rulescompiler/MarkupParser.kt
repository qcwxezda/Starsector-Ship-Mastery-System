package rulescompiler

import java.awt.Color
import java.util.ArrayDeque
import java.util.Locale
import java.util.Objects
import java.util.regex.Pattern

object MarkupParser {
    private val TAG = Pattern.compile("<(/?)([A-Za-z][A-Za-z0-9]*)(?:\\s*=\\s*([^<>\\s]+))?\\s*>")

    fun parse(markup: String): ParsedText {
        val text = StringBuilder()
        val highlights = mutableListOf<Highlight>()
        val segments = mutableListOf<Segment>()
        val tags = ArrayDeque<TagFrame>()
        var state = State(null, null, null, false)
        var textStyle: TextStyle? = null
        var position = 0

        while (position < markup.length) {
            val tagStart = markup.indexOf('<', position)
            if (tagStart < 0) {
                textStyle = appendText(markup.substring(position), text, highlights, segments, state, textStyle)
                break
            }
            textStyle = appendText(markup.substring(position, tagStart), text, highlights, segments, state, textStyle)

            val tagEnd = markup.indexOf('>', tagStart)
            if (tagEnd < 0) {
                textStyle = appendText(markup.substring(tagStart), text, highlights, segments, state, textStyle)
                break
            }
            val tagText = markup.substring(tagStart, tagEnd + 1)
            val tag = TAG.matcher(tagText)
            if (!tag.matches()) {
                textStyle = appendText("<", text, highlights, segments, state, textStyle)
                position = tagStart + 1
                continue
            }
            val name = tag.group(2).lowercase(Locale.ROOT)
            val value = tag.group(3)
            if (tag.group(1) == "/") {
                if (value != null || tags.isEmpty() || tags.peek().name != name) {
                    throw IllegalArgumentException("Unexpected closing $name tag in text")
                }
                state = tags.pop().previous
            } else {
                val next = when (name) {
                    "color" -> {
                        if (value == null) {
                            throw IllegalArgumentException("Color markup must use a six-digit hex color, positive, or negative")
                        }
                        if (value.matches(Regex("#[0-9a-fA-F]{6}"))) {
                            State(Color.decode(value), null, state.font, state.italic)
                        } else {
                            when (value.lowercase(Locale.ROOT)) {
                                "positive" -> State(null, BuiltInColor.POSITIVE, state.font, state.italic)
                                "negative" -> State(null, BuiltInColor.NEGATIVE, state.font, state.italic)
                                else -> throw IllegalArgumentException(
                                    "Color markup must use a six-digit hex color, positive, or negative"
                                )
                            }
                        }
                    }
                    "font" -> State(state.color, state.builtInColor, normalizeFont(value), state.italic)
                    "i", "em" -> {
                        if (value != null) throw IllegalArgumentException("Italic markup does not take a value")
                        State(state.color, state.builtInColor, state.font, true)
                    }
                    else -> throw IllegalArgumentException("Unsupported markup tag: $tagText")
                }
                tags.push(TagFrame(name, state))
                state = next
            }
            position = tagEnd + 1
        }

        if (tags.isNotEmpty()) throw IllegalArgumentException("Unclosed ${tags.peek().name} tag in text")
        return ParsedText(text.toString(), highlights, segments, textStyle?.font, textStyle?.italic ?: false)
    }

    private fun appendText(
        value: String,
        text: StringBuilder,
        highlights: MutableList<Highlight>,
        segments: MutableList<Segment>,
        state: State,
        currentStyle: TextStyle?,
    ): TextStyle? {
        if (value.isEmpty()) return currentStyle
        val nextStyle = TextStyle(state.font, state.italic)
        if (currentStyle != null && currentStyle != nextStyle) {
            throw IllegalArgumentException("Font and italic markup must cover the entire text; inline style spans are unsupported")
        }
        val start = text.length
        text.append(value)
        val color = state.color
        val builtInColor = state.builtInColor
        if (color != null || builtInColor != null) {
            highlights.add(Highlight(start, text.length, color, builtInColor))
        }

        val previous = segments.lastOrNull()
        if (previous != null && Objects.equals(previous.color, color) && previous.builtInColor == builtInColor) {
            segments.removeAt(segments.lastIndex)
            segments.add(Segment(previous.text + value, color, builtInColor))
        } else {
            segments.add(Segment(value, color, builtInColor))
        }
        return nextStyle
    }

    private fun normalizeFont(value: String?): String {
        if (value == null) throw IllegalArgumentException("Font markup must specify a supported font")
        return when (value.lowercase(Locale.ROOT).replace('-', '_')) {
            "insignia" -> "insignia"
            "orbitron" -> "orbitron"
            "victor" -> "victor"
            "small_insignia", "smallinsignia" -> "small_insignia"
            else -> throw IllegalArgumentException(
                "Unsupported story font: $value; use insignia, orbitron, victor, or small_insignia"
            )
        }
    }

    data class Highlight(val start: Int, val end: Int, val color: Color?, val builtInColor: BuiltInColor?)
    data class Segment(val text: String, val color: Color?, val builtInColor: BuiltInColor?)
    data class ParsedText(
        val text: String,
        val highlights: List<Highlight>,
        val segments: List<Segment>,
        val font: String?,
        val italic: Boolean,
    )

    enum class BuiltInColor { POSITIVE, NEGATIVE }

    private data class TagFrame(val name: String, val previous: State)
    private data class State(val color: Color?, val builtInColor: BuiltInColor?, val font: String?, val italic: Boolean)
    private data class TextStyle(val font: String?, val italic: Boolean)
}