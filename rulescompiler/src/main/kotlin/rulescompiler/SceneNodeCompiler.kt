package rulescompiler

internal class SceneNodeCompiler(
    compiler: Compiler,
    private val rows: MutableList<RuleRow>,
    private val ruleIds: MutableSet<String>,
) : NodeCompiler<InteractionCompilation>(compiler) {
    override fun compile(node: InteractionCompilation) {
        val optionCompiler = OptionNodeCompiler(compiler, rows, ruleIds)
        for ((sceneId, scene) in compiler.alphabeticalEntries(node.scenes)) {
            val event = scene.event ?: continue
            EventNodeCompiler(compiler, rows, ruleIds).compile(EventCompilation(node, sceneId, event))
        }

        for ((sceneId, scene) in compiler.alphabeticalEntries(node.scenes)) {
            for (pageIndex in scene.pages.indices) {
                val firstPage = pageIndex == 0
                val lastPage = pageIndex == scene.pages.lastIndex
                val triggerForPage = compiler.pageTrigger(node.id, sceneId, pageIndex + 1, node.tokens)
                var bodyScript = if (firstPage) {
                    compiler.resolveSceneReferences(scene.script, node.id, node.scenes, node.interactions, node.tokens)
                } else ""
                if (lastPage && scene.gotoScene != null) {
                    bodyScript = compiler.appendScript(bodyScript, "FireAll ${compiler.sceneTrigger(node.id, scene.gotoScene, node.tokens)}")
                }
                var text = scene.pages[pageIndex]
                if (compiler.containsMarkup(text)) {
                    bodyScript = compiler.prependScript(compiler.markupCommand(text), bodyScript)
                    text = ""
                }

                val optionGroups = mutableListOf<OptionGroup>()
                if (!lastPage) {
                    val optionId = node.tokens.name(compiler.optionTriggerName(node.id, sceneId, "${scene.continueText} page ${pageIndex + 1}"))
                    val nextPage = CompiledOption(optionId, scene.continueText!!, "", null)
                    compiler.addPageAdvanceRule(
                        rows, ruleIds, node.prefix, sceneId, pageIndex + 1, optionId,
                        compiler.pageTrigger(node.id, sceneId, pageIndex + 2, node.tokens), scene.continueText, node.tokens,
                    )
                    optionGroups.add(OptionGroup("", mutableListOf(nextPage)))
                } else {
                    for (option in scene.options) {
                        optionCompiler.compile(OptionCompilationNode(node, sceneId, option, optionGroups))
                    }
                }

                val initialOptions = if (optionGroups.isNotEmpty() && optionGroups[0].condition.isEmpty()) {
                    optionGroups.removeAt(0).options
                } else null
                val optionLines = mutableListOf<String>()
                if (initialOptions != null) {
                    compiler.addOptionLines(initialOptions, optionLines)
                    bodyScript = compiler.appendScript(bodyScript, compiler.shortcutScript(initialOptions))
                }
                val ruleId = node.tokens.name(
                    "${node.prefix}.scene.${compiler.slug(sceneId)}" + if (pageIndex == 0) "" else ".page.${pageIndex + 1}",
                )
                compiler.addRow(rows, ruleIds, RuleRow(
                    ruleId, triggerForPage, "", bodyScript, text, optionLines.joinToString("\n"), "",
                ))

                var optionGroupIndex = 0
                for ((condition, options) in optionGroups) {
                    val groupLines = mutableListOf<String>()
                    compiler.addOptionLines(options, groupLines)
                    optionGroupIndex++
                    compiler.addRow(rows, ruleIds, RuleRow(
                        node.tokens.name(
                            "${node.prefix}.scene.${compiler.slug(sceneId)}" +
                                (if (pageIndex == 0) "" else ".page.${pageIndex + 1}") + ".options.$optionGroupIndex",
                        ),
                        triggerForPage, condition, compiler.shortcutScript(options), "", groupLines.joinToString("\n"), "",
                    ))
                }
            }
        }
    }
}