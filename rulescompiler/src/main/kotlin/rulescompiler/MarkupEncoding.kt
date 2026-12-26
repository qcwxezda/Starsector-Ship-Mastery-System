package rulescompiler

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

object MarkupEncoding {
    private val HEX = "0123456789abcdef".toCharArray()

    fun encode(parsed: MarkupParser.ParsedText): String {
        try {
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { output ->
                output.writeByte(fontCode(parsed.font))
                output.writeBoolean(parsed.italic)
                output.writeInt(parsed.segments.size)
                for (segment in parsed.segments) {
                    when {
                        segment.builtInColor != null -> output.writeByte(
                            if (segment.builtInColor == MarkupParser.BuiltInColor.POSITIVE) 2 else 3
                        )
                        segment.color != null -> {
                            output.writeByte(1)
                            output.writeInt(segment.color.rgb)
                        }
                        else -> output.writeByte(0)
                    }
                    val text = segment.text.toByteArray(StandardCharsets.UTF_8)
                    output.writeInt(text.size)
                    output.write(text)
                }
            }
            return toHex(bytes.toByteArray())
        } catch (e: IOException) {
            throw IllegalStateException("Unable to encode story markup", e)
        }
    }

    private fun toHex(bytes: ByteArray): String {
        val encoded = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val value = bytes[i].toInt() and 0xff
            encoded[i * 2] = HEX[value ushr 4]
            encoded[i * 2 + 1] = HEX[value and 0x0f]
        }
        return String(encoded)
    }

    private fun fontCode(font: String?): Int = when (font) {
        null -> 0
        "insignia" -> 1
        "orbitron" -> 2
        "victor" -> 3
        "small_insignia" -> 4
        else -> throw IllegalArgumentException("Unsupported story font: $font")
    }
}