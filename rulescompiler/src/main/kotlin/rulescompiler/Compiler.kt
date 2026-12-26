package rulescompiler

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.LinkedHashMap
import java.util.LinkedHashSet
import java.util.Locale
import java.util.Comparator
import java.util.regex.Pattern

/** Compiles scene-oriented story YAML into native Starsector rules CSV. */
class Compiler {
    private fun compileDocument(yaml: String, debugTokens: Boolean): String {
        val root = YamlReader.parse(yaml)
        onlyKeys(root, setOf("interactions", "rawRules"), "story rules")
        val rows = mutableListOf<RuleRow>()
        val ruleIds = LinkedHashSet<String>()
        val tokens = TokenRepository(debugTokens, root)

        val interactions = optionalMap(root["interactions"], "interactions")
        val nodeCompiler = InteractionNodeCompiler(this, rows, ruleIds, tokens, interactions)
        for ((interactionId, interaction) in interactions) nodeCompiler.compile(InteractionNode(interactionId, interaction))
        val rawRules = optionalMap(root["rawRules"], "rawRules")
        val rawRuleCompiler = RawRuleNodeCompiler(this, rows, ruleIds)
        for ((ruleId, rule) in rawRules) rawRuleCompiler.compile(RawRuleNode(ruleId, rule))

        return buildString {
            append(HEADER).append('\n')
            for ((id, trigger, conditions, script, text, options, notes) in rows) {
                append(csv(id)).append(',')
                    .append(csv(trigger)).append(',')
                    .append(csv(conditions)).append(',')
                    .append(csv(script)).append(',')
                    .append(csv(text)).append(',')
                    .append(csv(options)).append(',')
                    .append(csv(notes)).append('\n')
            }
        }
    }

    companion object {
        private const val HEADER = "id,trigger,conditions,script,text,options,notes"
        private val SCENE_REFERENCE = Pattern.compile("\\{\\{([^{}]+)}}")
        private val MARKUP_TAG = Pattern.compile("</?[A-Za-z][A-Za-z0-9]*(?:\\s*=[^<>]*|\\s+[^<>]*)?\\s*/?>")

        @Throws(IOException::class)
        @JvmStatic
        fun main(args: Array<String>) {
            var input: Path? = null
            var output: Path? = null
            var debugTokens = false
            for (arg in args) {
                when {
                    arg == "--debug" -> debugTokens = true
                    arg.startsWith("--debug=") -> {
                        val value = arg.substring("--debug=".length)
                        if (!value.equals("true", ignoreCase = true) && !value.equals("false", ignoreCase = true)) {
                            throw IllegalArgumentException("Expected --debug=true or --debug=false")
                        }
                        debugTokens = value.toBoolean()
                    }
                    input == null -> input = Path.of(arg)
                    output == null -> output = Path.of(arg)
                    else -> throw IllegalArgumentException("Unexpected compiler argument: $arg")
                }
            }
            val source = input ?: Path.of("data/campaign/rules.yaml")
            val destination = output ?: source.resolveSibling("rules.csv")
            val csv = Compiler().compileDocument(Files.readString(source, StandardCharsets.UTF_8), debugTokens)
            Files.writeString(destination, csv, StandardCharsets.UTF_8)
            println("Compiled $source to $destination (debug tokens: $debugTokens)")
        }

        @JvmStatic
        fun compile(yaml: String): String = Compiler().compileDocument(yaml, false)

        @JvmStatic
        fun compile(yaml: String, debugTokens: Boolean): String = Compiler().compileDocument(yaml, debugTokens)
    }

    internal fun parseStart(raw: Any?, path: String): MutableMap<String, Any?> {
        val fields = LinkedHashMap<String, Any?>()
        if (raw == null) return fields
        if (raw is String) {
            if (raw.isBlank()) return fields
            fields["condition"] = raw
            return fields
        }
        if (raw !is List<*>) throw IllegalArgumentException("Expected a condition or ordered field list at $path")
        for ((index, rawEntry) in raw.withIndex()) {
            val fieldPath = "$path[$index]"
            val entry = requireMap(rawEntry, fieldPath)
            if (entry.size != 1) throw IllegalArgumentException("Expected one start field per list item at $fieldPath")
            onlyKeys(entry, setOf("condition", "script"), fieldPath)
            val (key, value) = entry.entries.first()
            if (fields.containsKey(key)) throw IllegalArgumentException("Duplicate start field '$key' at $path")
            if (key == "condition") {
                if (value == null || condition(value, "$fieldPath.condition").isBlank()) {
                    throw IllegalArgumentException("Expected a non-empty start condition at $fieldPath")
                }
            } else {
                requiredString(entry, key, fieldPath)
            }
            fields[key] = value
        }
        return fields
    }

    internal fun addOptionLines(options: List<CompiledOption>, lines: MutableList<String>) {
        for ((id, label, order) in options) lines.add("$order$id:$label")
    }

    internal fun addOptionGroup(groups: MutableList<OptionGroup>, condition: String, option: CompiledOption) {
        if (groups.isEmpty() || groups.last().condition != condition) groups.add(OptionGroup(condition, mutableListOf()))
        groups.last().options.add(option)
    }

    internal fun addChoiceRule(
        rows: MutableList<RuleRow>,
        ruleIds: MutableSet<String>,
        prefix: String,
        interactionId: String,
        scenes: Map<String, SceneSpec>,
        interactions: Map<String, Any?>,
        sceneId: String,
        optionText: String,
        optionId: String,
        actionPath: String,
        action: Map<String, Any?>,
        caseConditions: String,
        caseNumber: Int?,
        tokens: TokenRepository,
    ) {
        var selectionScript = resolveSceneReferences(optionalString(action, "script", actionPath), interactionId, scenes, interactions, tokens)
        val gotoScene = optionalString(action, "goto", actionPath)
        if (gotoScene != null) selectionScript = appendScript(selectionScript, "FireAll ${sceneTrigger(interactionId, gotoScene, tokens)}")
        var selectionText = optionalString(action, "response", actionPath)
        if (containsMarkup(selectionText)) {
            selectionScript = prependScript(markupCommand(selectionText!!), selectionScript)
            selectionText = ""
        }
        val selectionOptions = optionalString(action, "options", actionPath)
        var choiceName = "$prefix.choice.${slug(sceneId)}.${slug(optionText)}"
        if (caseNumber != null) choiceName += ".case.$caseNumber"
        val choiceId = tokens.name(choiceName)
        addRow(rows, ruleIds, RuleRow(
            choiceId,
            "DialogOptionSelected",
            combine("\$option == $optionId", caseConditions),
            selectionScript,
            selectionText ?: "",
            selectionOptions ?: "",
            "",
        ))
    }

    internal fun parseEvent(raw: Any?, path: String): EventSpec? {
        if (raw == null) return null
        val event = requireMap(raw, path)
        onlyKeys(event, setOf("trigger", "condition", "fire"), path)
        val fire = optionalString(event, "fire", path) ?: "FireAll"
        if (fire != "FireAll" && fire != "FireBest") {
            throw IllegalArgumentException("Expected FireAll or FireBest at $path.fire")
        }
        return EventSpec(requiredString(event, "trigger", path), condition(event["condition"], "$path.condition"), fire)
    }

    internal fun addOptions(target: MutableList<OptionSpec>, ids: MutableSet<String>, source: List<OptionSpec>, path: String) {
        for (option in source) {
            if (!ids.add(option.id)) throw IllegalArgumentException("Duplicate option id '${option.id}' at $path")
            target.add(option)
        }
    }

    internal fun parseOptions(raw: Any?, path: String, scenes: Map<String, Any?>): List<OptionSpec> {
        if (raw == null) return emptyList()
        if (raw !is List<*>) throw IllegalArgumentException("Expected an ordered list of options at $path")
        val options = mutableListOf<OptionSpec>()
        val optionIds = LinkedHashSet<String>()
        for ([index, rawOption] in raw.withIndex()) {
            val optionPath = "$path[$index]"
            val labelEntry = requireMap(rawOption, optionPath)
            if (labelEntry.size != 1) {
                throw IllegalArgumentException("Each option list item must map one display text to its action at $optionPath")
            }
            val (label, rawAction) = labelEntry.entries.first()
            validateOptionText(label, optionPath)

            val action = if (rawAction is String) {
                linkedMapOf<String, Any?>("goto" to rawAction)
            } else {
                LinkedHashMap(requireMap(rawAction, "$optionPath.$label"))
            }
            onlyKeys(action, setOf("id", "condition", "cases", "goto", "script", "response", "options", "shortcut", "order"), optionPath)

            val explicitOptionId = optionalString(action, "id", optionPath)
            val hasExplicitId = explicitOptionId != null
            val optionId = explicitOptionId ?: slug(label)
            validateIdentifier(optionId, "$optionPath.id")
            if (!optionIds.add(optionId)) throw IllegalArgumentException("Duplicate option id '$optionId' at $path")

            val visibility = condition(action["condition"], "$optionPath.condition")
            val next = optionalString(action, "goto", optionPath)
            val cases = mutableListOf<OptionCase>()
            if (action.containsKey("cases")) {
                if (listOf("goto", "script", "response", "options").any(action::containsKey)) {
                    throw IllegalArgumentException("Cases cannot be combined with option-level goto, script, response, or options at $optionPath")
                }
                val rawCases = action["cases"]
                if (rawCases !is List<*>) throw IllegalArgumentException("Expected an ordered list of cases at $optionPath.cases")
                if (rawCases.isEmpty()) throw IllegalArgumentException("Expected at least one case at $optionPath.cases")
                val caseConditions = LinkedHashSet<String>()
                for ([caseIndex, rawCase] in rawCases.withIndex()) {
                    val casePath = "$optionPath.cases[$caseIndex]"
                    val choiceCase = requireMap(rawCase, casePath)
                    onlyKeys(choiceCase, setOf("condition", "goto", "script", "response", "options"), casePath)
                    val caseCondition = condition(choiceCase["condition"], "$casePath.condition")
                    if (caseCondition.isBlank()) throw IllegalArgumentException("Conditional case requires condition at $casePath")
                    if (!caseConditions.add(caseCondition)) throw IllegalArgumentException("Cases cannot repeat the same condition at $casePath")

                    val caseAction = LinkedHashMap(choiceCase)
                    caseAction.remove("condition")
                    val caseScene = optionalString(caseAction, "goto", casePath)
                    if (caseScene != null) validateNextScene(caseScene, scenes, casePath)
                    if (caseAction.isEmpty()) {
                        throw IllegalArgumentException("Case must define goto, script, response, or options at $casePath")
                    }
                    cases.add(OptionCase(caseIndex + 1, caseCondition, caseAction))
                }
            } else if (next != null) {
                validateNextScene(next, scenes, optionPath)
            }

            val script = optionalString(action, "script", optionPath)
            optionalString(action, "response", optionPath)
            val hasAction = next != null || script != null || action.containsKey("response") || action.containsKey("options") || cases.isNotEmpty()
            val shortcut = normalizeShortcut(optionalString(action, "shortcut", optionPath), optionPath)
            if (!hasExplicitId && !hasAction) {
                throw IllegalArgumentException("Option must define goto, script, response, options, or cases at $optionPath")
            }
            if (action.containsKey("order")) parseOrder(action["order"], "$optionPath.order")
            options.add(OptionSpec(optionId, label, optionPath, action, cases, shortcut, visibility, hasAction))
        }
        return options
    }

    internal fun textPages(raw: Any?, path: String): List<String> {
        if (raw == null) return listOf("")
        if (raw is String) return listOf(raw)
        val pages = stringList(raw, path)
        if (pages.size < 2) throw IllegalArgumentException("Expected at least two text pages at $path")
        return pages
    }

    internal fun stringList(raw: Any?, path: String): List<String> {
        if (raw !is List<*> || raw.isEmpty()) throw IllegalArgumentException("Expected a non-empty list of strings at $path")
        val strings = mutableListOf<String>()
        for ((index, value) in raw.withIndex()) {
            if (value !is String || value.isBlank()) {
                throw IllegalArgumentException("Expected a non-empty string at $path[$index]")
            }
            strings.add(value)
        }
        return strings
    }

    internal fun optionSetReferences(raw: Any?, path: String): List<String> {
        if (raw == null) return emptyList()
        if (raw is String) return splitOptionSetReferences(raw, path)
        if (raw !is List<*>) throw IllegalArgumentException("Expected option-set names or an ordered list of names at $path")
        val result = mutableListOf<String>()
        for ((index, value) in raw.withIndex()) {
            if (value !is String) throw IllegalArgumentException("Expected a non-empty name at $path[$index]")
            result.addAll(splitOptionSetReferences(value, "$path[$index]"))
        }
        return result
    }

    private fun splitOptionSetReferences(value: String, path: String): List<String> {
        val parts = value.split(",", ignoreCase = false, limit = 0)
        return parts.map { part ->
            val name = part.trim()
            if (name.isEmpty()) throw IllegalArgumentException("Expected a non-empty option-set name at $path")
            validateIdentifier(name, path)
            name
        }
    }

    internal fun <T> alphabeticalEntries(map: Map<String, T>): List<Map.Entry<String, T>> =
        map.entries.sortedWith(Comparator { first, second ->
            val caseInsensitiveOrder = String.CASE_INSENSITIVE_ORDER.compare(first.key, second.key)
            if (caseInsensitiveOrder != 0) caseInsensitiveOrder else first.key.compareTo(second.key)
        })

    internal fun validateOptionText(text: String?, path: String) {
        if (text == null) return
        if (text.isBlank()) throw IllegalArgumentException("Expected non-empty option text at $path")
        if (containsMarkup(text)) throw IllegalArgumentException("Markup is not supported in option text at $path")
        if (':' in text || '\n' in text || '\r' in text) {
            throw IllegalArgumentException("Option text cannot contain colons or line breaks at $path")
        }
    }

    internal fun addPageAdvanceRule(
        rows: MutableList<RuleRow>, ruleIds: MutableSet<String>, prefix: String, sceneId: String,
        pageNumber: Int, optionId: String, nextTrigger: String, continueText: String, tokens: TokenRepository,
    ) {
        val choiceId = tokens.name("$prefix.choice.${slug(sceneId)}.${slug(continueText)}.page.$pageNumber")
        addRow(rows, ruleIds, RuleRow(choiceId, "DialogOptionSelected", "\$option == $optionId", "FireAll $nextTrigger", "", "", ""))
    }

    internal fun validateNextScene(next: String?, scenes: Map<String, *>, path: String) {
        if (next != null && !scenes.containsKey(next)) throw IllegalArgumentException("Unknown next scene '$next' at $path")
    }

    internal fun pageTrigger(interactionId: String, sceneId: String, pageNumber: Int, tokens: TokenRepository): String {
        val trigger = "${interactionPrefix(interactionId)}.scene.${slug(sceneId)}"
        return tokens.name(if (pageNumber == 1) trigger else "$trigger.page.$pageNumber")
    }

    internal fun shortcutScript(options: List<CompiledOption>): String = options.mapNotNull { option ->
        option.shortcut?.let { "SetShortcut ${option.id} \"$it\"" }
    }.joinToString("\n")

    private fun normalizeShortcut(shortcut: String?, path: String): String? {
        if (shortcut == null) return null
        val normalized = shortcut.uppercase(Locale.ROOT)
        if (normalized.length == 1 && (normalized[0] in 'A'..'Z' || normalized[0] in '0'..'9')) return normalized
        return when (normalized) {
            "ESC", "ESCAPE" -> "ESCAPE"
            "SPACE" -> "SPACE"
            "ENTER" -> "RETURN"
            else -> throw IllegalArgumentException("Unsupported shortcut '$shortcut' at $path; use one ASCII letter/digit, ESC, SPACE, or ENTER")
        }
    }

    internal fun sceneTrigger(interactionId: String, sceneId: String, tokens: TokenRepository): String =
        tokens.name("${interactionPrefix(interactionId)}.scene.${slug(sceneId)}")

    internal fun optionTriggerName(interactionId: String, sceneId: String, optionText: String): String =
        "${interactionPrefix(interactionId)}.option.${slug(sceneId)}.${slug(optionText)}"

    internal fun interactionPrefix(interactionId: String): String = "sms.${slug(interactionId)}"

    internal fun containsMarkup(text: String?): Boolean = text != null && MARKUP_TAG.matcher(text).find()

    internal fun markupCommand(text: String): String = "sms_cAddMarkupText ${MarkupEncoding.encode(MarkupParser.parse(text))}"

    internal fun resolveSceneReferences(
        script: String?, interactionId: String, scenes: Map<String, SceneSpec>,
        interactions: Map<String, Any?>, tokens: TokenRepository,
    ): String {
        if (script == null) return ""
        val matcher = SCENE_REFERENCE.matcher(script)
        val result = StringBuffer()
        while (matcher.find()) {
            val reference = matcher.group(1).trim()
            val parts = reference.split(".", ignoreCase = false, limit = 0)
            val targetInteractionId: String
            val sceneId: String
            if (parts.size == 1) {
                targetInteractionId = interactionId
                sceneId = parts[0]
                validateIdentifier(sceneId, "scene reference")
                if (!scenes.containsKey(sceneId)) {
                    throw IllegalArgumentException("Unknown scene reference '$reference' in interaction '$interactionId'")
                }
            } else if (parts.size == 4 && parts[0] == "interactions" && parts[2] == "scenes") {
                targetInteractionId = parts[1]
                sceneId = parts[3]
                validateIdentifier(targetInteractionId, "scene reference")
                validateIdentifier(sceneId, "scene reference")
                val rawTarget = interactions[targetInteractionId]
                    ?: throw IllegalArgumentException("Unknown interaction in scene reference '$reference'")
                val target = requireMap(rawTarget, "interactions.$targetInteractionId")
                val targetScenes = optionalMap(target["scenes"], "interactions.$targetInteractionId.scenes")
                if (!targetScenes.containsKey(sceneId)) {
                    throw IllegalArgumentException("Unknown scene in scene reference '$reference'")
                }
            } else {
                throw IllegalArgumentException("Invalid scene reference '{{$reference}}'; use {{sceneId}} or {{interactions.interactionId.scenes.sceneId}}")
            }
            matcher.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(sceneTrigger(targetInteractionId, sceneId, tokens)))
        }
        matcher.appendTail(result)
        return result.toString()
    }

    internal fun condition(raw: Any?, path: String): String {
        if (raw == null) return ""
        if (raw is String) return raw.trim()
        if (raw is List<*>) {
            val conditions = mutableListOf<String>()
            for ((index, expression) in raw.withIndex()) {
                if (expression !is String || expression.isBlank()) {
                    throw IllegalArgumentException("Expected a non-empty condition string at $path[$index]")
                }
                conditions.add(expression.trim())
            }
            return conditions.joinToString("\n")
        }
        val scopes = requireMap(raw, path)
        onlyKeys(scopes, setOf("global", "entity", "local"), path)
        if (scopes.isEmpty()) throw IllegalArgumentException("Expected memory tests at $path")
        val conditions = mutableListOf<String>()
        for ((scope, rawTests) in scopes) {
            val tests = requireMap(rawTests, "$path.$scope")
            if (tests.isEmpty()) throw IllegalArgumentException("Expected memory tests at $path.$scope")
            for ((testKey, testValue) in tests) {
                val value = testValue.toString()
                if (!value.equals("true", ignoreCase = true) && !value.equals("false", ignoreCase = true)) {
                    throw IllegalArgumentException("Expected true or false for $testKey at $path")
                }
                var key = testKey
                if (key.startsWith('$')) key = key.substring(1)
                if (key.startsWith("$scope.")) key = key.substring(scope.length + 1)
                if (key.isBlank() || ' ' in key) throw IllegalArgumentException("Invalid memory key at $path: $testKey")
                val variable = "$" + (if (scope == "local") "" else "$scope.") + key
                conditions.add(if (value.equals("true", ignoreCase = true)) variable else "!$variable")
            }
        }
        return conditions.joinToString("\n")
    }

    internal fun combine(first: String?, second: String?): String = when {
        first.isNullOrBlank() -> second?.trim().orEmpty()
        second.isNullOrBlank() -> first.trim()
        else -> first.trim() + "\n" + second.trim()
    }

    internal fun appendScript(first: String?, second: String?): String = combine(first, second)

    internal fun prependScript(first: String?, second: String?): String = appendScript(first, second)

    internal fun parseOrder(raw: Any?, path: String): Float {
        try {
            val order = raw.toString().toFloat()
            if (!order.isFinite()) throw NumberFormatException()
            return order
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("Expected a finite numeric order at $path", e)
        }
    }

    internal fun formatOrder(order: Float): String = String.format(Locale.ROOT, "%s", order)

    internal fun slug(value: String): String {
        val result = value.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").replace(Regex("^_+|_+$"), "")
        if (result.isEmpty()) throw IllegalArgumentException("Identifier does not contain ASCII letters or digits: $value")
        return result
    }

    internal fun validateIdentifier(value: String, path: String) {
        if (!value.matches(Regex("[A-Za-z][A-Za-z0-9_-]*"))) {
            throw IllegalArgumentException("Expected an identifier using letters, digits, '_' or '-': $path.$value")
        }
    }

    internal fun addRow(rows: MutableList<RuleRow>, ids: MutableSet<String>, row: RuleRow) {
        validateRuleId(row.id)
        if (!ids.add(row.id)) throw IllegalArgumentException("Duplicate generated rule id: ${row.id}")
        rows.add(row)
    }

    internal fun validateRuleId(value: String) {
        if (!value.matches(Regex("[A-Za-z][A-Za-z0-9_.-]*"))) {
            throw IllegalArgumentException("Expected a rule id using letters, digits, '_', '-', or '.': $value")
        }
    }

    private fun csv(value: String?): String = if (value.isNullOrEmpty()) "" else "\"${value.replace("\"", "\"\"")}\""

    internal fun requiredString(values: Map<String, Any?>, key: String, path: String): String {
        val value = values[key]
        if (value !is String || value.isBlank()) throw IllegalArgumentException("Expected non-empty string at $path.$key")
        return value
    }

    internal fun optionalString(values: Map<String, Any?>, key: String, path: String): String? =
        if (!values.containsKey(key)) null else requiredString(values, key, path)

    internal fun optionalMap(value: Any?, path: String): Map<String, Any?> =
        if (value == null) emptyMap() else requireMap(value, path)

    @Suppress("UNCHECKED_CAST")
    internal fun requireMap(value: Any?, path: String): Map<String, Any?> {
        if (value !is Map<*, *>) throw IllegalArgumentException("Expected a mapping at $path")
        return value as Map<String, Any?>
    }

    internal fun onlyKeys(values: Map<String, Any?>, allowed: Set<String>, path: String) {
        for (key in values.keys) {
            if (key !in allowed) throw IllegalArgumentException("Unsupported field '$key' at $path")
        }
    }

}