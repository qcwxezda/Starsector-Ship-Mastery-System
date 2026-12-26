package rulescompiler

import java.util.LinkedHashMap
import java.util.LinkedHashSet
import java.util.regex.Pattern

internal data class InteractionNode(val id: String, val value: Any?)
internal data class RawRuleNode(val id: String, val value: Any?)
internal data class InteractionCompilation(
    val id: String,
    val path: String,
    val trigger: String,
    val conditions: String?,
    val interactionScript: String?,
    val starts: Map<String, Any?>,
    val scenes: Map<String, SceneSpec>,
    val handlers: Map<String, Any?>,
    val prefix: String,
    val interactions: Map<String, Any?>,
    val tokens: TokenRepository,
)
internal data class OptionCompilationNode(
    val interaction: InteractionCompilation,
    val sceneId: String,
    val option: OptionSpec,
    val optionGroups: MutableList<OptionGroup>,
)
internal data class EventCompilation(
    val interaction: InteractionCompilation,
    val sceneId: String,
    val event: EventSpec,
)

internal class TokenRepository(private val debug: Boolean, source: Any?) {
    private val mappings = LinkedHashMap<String, String>()
    private val usedNames = LinkedHashSet<String>()
    private var nextName = 0

    init {
        reserveSourceTokens(source)
    }

    fun name(fullName: String): String {
        if (debug) return fullName
        mappings[fullName]?.let { return it }
        var shortName: String
        do {
            shortName = "sms.${nextName++}"
        } while (!usedNames.add(shortName))
        mappings[fullName] = shortName
        return shortName
    }

    private fun reserveSourceTokens(value: Any?) {
        when (value) {
            is String -> {
                val matcher = TOKEN_WORD.matcher(value)
                while (matcher.find()) usedNames.add(matcher.group())
            }
            is Map<*, *> -> value.forEach { (key, nested) ->
                reserveSourceTokens(key)
                reserveSourceTokens(nested)
            }
            is Iterable<*> -> value.forEach(::reserveSourceTokens)
        }
    }

    private companion object {
        val TOKEN_WORD: Pattern = Pattern.compile("[A-Za-z][A-Za-z0-9_.-]*")
    }
}

internal data class SceneSpec(
    val pages: List<String>,
    val continueText: String?,
    val script: String?,
    val gotoScene: String?,
    val event: EventSpec?,
    val options: List<OptionSpec>,
)

internal data class OptionSpec(
    val id: String,
    val text: String,
    val path: String,
    val actions: Map<String, Any?>,
    val cases: List<OptionCase>,
    val shortcut: String?,
    val visibility: String,
    val hasAction: Boolean,
)

internal data class CompiledOption(val id: String, val label: String, val order: String, val shortcut: String?)
internal data class OptionCase(val number: Int, val conditions: String, val actions: Map<String, Any?>)
internal data class EventSpec(val trigger: String, val condition: String, val fire: String)
internal data class OptionGroup(val condition: String, val options: MutableList<CompiledOption>)
internal data class RuleRow(
    val id: String,
    val trigger: String,
    val conditions: String?,
    val script: String?,
    val text: String?,
    val options: String?,
    val notes: String?,
)