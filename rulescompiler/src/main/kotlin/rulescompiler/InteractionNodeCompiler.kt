package rulescompiler

import java.util.LinkedHashMap
import java.util.LinkedHashSet

internal class InteractionNodeCompiler(
    compiler: Compiler,
    private val rows: MutableList<RuleRow>,
    private val ruleIds: MutableSet<String>,
    private val tokens: TokenRepository,
    private val interactions: Map<String, Any?>,
) : NodeCompiler<InteractionNode>(compiler) {
    override fun compile(node: InteractionNode) {
        val id = node.id
        compiler.validateIdentifier(id, "interactions")
        val path = "interactions.$id"
        val interaction = compiler.requireMap(node.value, path)
        compiler.onlyKeys(interaction, setOf("trigger", "condition", "script", "optionSets", "starts", "scenes", "handlers"), path)
        val trigger = compiler.optionalString(interaction, "trigger", path) ?: "OpenInteractionDialog"
        val conditions = compiler.optionalString(interaction, "condition", path)
        val interactionScript = compiler.optionalString(interaction, "script", path)
        val rawScenes = compiler.optionalMap(interaction["scenes"], "$path.scenes")
        val rawOptionSets = compiler.optionalMap(interaction["optionSets"], "$path.optionSets")
        val optionSets = LinkedHashMap<String, List<OptionSpec>>()
        for ((optionSetId, rawOptions) in rawOptionSets) {
            if (optionSetId.contains(',')) {
                throw IllegalArgumentException("Option set IDs cannot contain commas at $path.optionSets")
            }
            compiler.validateIdentifier(optionSetId, "$path.optionSets")
            optionSets[optionSetId] = compiler.parseOptions(rawOptions, "$path.optionSets.$optionSetId", rawScenes)
        }
        val handlers = compiler.optionalMap(interaction["handlers"], "$path.handlers")
        if (rawScenes.isEmpty() && handlers.isEmpty()) {
            throw IllegalArgumentException("Expected at least one scene or handler at $path")
        }

        val starts: Map<String, Any?> = if (interaction.containsKey("starts")) {
            if (rawScenes.isEmpty()) throw IllegalArgumentException("Starts require at least one scene at $path.scenes")
            val configuredStarts = compiler.requireMap(interaction["starts"], "$path.starts")
            if (configuredStarts.isEmpty()) throw IllegalArgumentException("Expected at least one start at $path.starts")
            configuredStarts
        } else if (rawScenes.isNotEmpty()) {
            linkedMapOf(compiler.alphabeticalEntries(rawScenes).first().key to null)
        } else {
            emptyMap()
        }

        val scenes = LinkedHashMap<String, SceneSpec>()
        for ((sceneId, rawScene) in compiler.alphabeticalEntries(rawScenes)) {
            compiler.validateIdentifier(sceneId, "$path.scenes")
            val scenePath = "$path.scenes.$sceneId"
            val scene = compiler.requireMap(rawScene, scenePath)
            compiler.onlyKeys(scene, setOf("text", "variants", "continue", "script", "goto", "on", "optionSets", "options"), scenePath)
            if (scene.containsKey("text") && scene.containsKey("variants")) {
                throw IllegalArgumentException("Use either text or variants, not both, at $scenePath")
            }
            var pages = compiler.textPages(scene["text"], "$scenePath.text")
            val variants = if (scene.containsKey("variants")) compiler.stringList(scene["variants"], "$scenePath.variants") else emptyList()
            if (variants.isNotEmpty()) {
                if (variants.size < 2) throw IllegalArgumentException("Expected at least two text variants at $scenePath.variants")
                for (variant in variants) {
                    if (compiler.containsMarkup(variant)) {
                        throw IllegalArgumentException("Markup is not supported in text variants at $scenePath.variants")
                    }
                }
                pages = listOf(variants.joinToString("\nOR\n"))
            }
            val continueText = compiler.optionalString(scene, "continue", scenePath)
            if (pages.size > 1 && continueText == null) {
                throw IllegalArgumentException("Paged text requires a continue label at $scenePath.continue")
            }
            if (pages.size <= 1 && continueText != null) {
                throw IllegalArgumentException("Continue label requires at least two text pages at $scenePath.continue")
            }
            compiler.validateOptionText(continueText, "$scenePath.continue")
            val script = compiler.optionalString(scene, "script", scenePath)
            val gotoScene = compiler.optionalString(scene, "goto", scenePath)
            compiler.validateNextScene(gotoScene, rawScenes, "$scenePath.goto")
            val event = compiler.parseEvent(scene["on"], "$scenePath.on")
            val optionSetNames = compiler.optionSetReferences(scene["optionSets"], "$scenePath.optionSets")
            val options = compiler.parseOptions(scene["options"], "$scenePath.options", rawScenes)
            val allOptions = mutableListOf<OptionSpec>()
            val allOptionIds = LinkedHashSet<String>()
            compiler.addOptions(allOptions, allOptionIds, options, "$scenePath.options")
            for (optionSetName in optionSetNames) {
                val optionSet = optionSets[optionSetName]
                    ?: throw IllegalArgumentException("Unknown option set '$optionSetName' at $scenePath.optionSets")
                compiler.addOptions(allOptions, allOptionIds, optionSet, "$scenePath.optionSets")
            }
            scenes[sceneId] = SceneSpec(pages, continueText, script, gotoScene, event, allOptions)
        }

        val compilation = InteractionCompilation(
            id, path, trigger, conditions, interactionScript, starts, scenes, handlers,
            compiler.interactionPrefix(id), interactions, tokens,
        )
        StartNodeCompiler(compiler, rows, ruleIds).compile(compilation)
        SceneNodeCompiler(compiler, rows, ruleIds).compile(compilation)
        HandlerNodeCompiler(compiler, rows, ruleIds).compile(compilation)
    }
}