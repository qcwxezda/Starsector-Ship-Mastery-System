package rulescompiler

internal class OptionNodeCompiler(
    compiler: Compiler,
    private val rows: MutableList<RuleRow>,
    private val ruleIds: MutableSet<String>,
) : NodeCompiler<OptionCompilationNode>(compiler) {
    override fun compile(node: OptionCompilationNode) {
        val (optionIdFromYaml, text, path, actions, cases, shortcut, visibility, hasAction) = node.option
        val hasExplicitId = actions.containsKey("id")
        val optionId = if (hasExplicitId) optionIdFromYaml else node.interaction.tokens.name(
            compiler.optionTriggerName(node.interaction.id, node.sceneId, text),
        )
        val order = if (actions.containsKey("order")) {
            "${compiler.formatOrder(compiler.parseOrder(actions["order"], "$path.order"))}:"
        } else ""
        compiler.addOptionGroup(node.optionGroups, visibility, CompiledOption(optionId, text, order, shortcut))
        if (cases.isEmpty() && hasAction) {
            compiler.addChoiceRule(
                rows, ruleIds, node.interaction.prefix, node.interaction.id,
                node.interaction.scenes, node.interaction.interactions, node.sceneId, text,
                optionId, path, actions, "", null, node.interaction.tokens,
            )
        } else {
            for ((number, conditions, caseActions) in cases) {
                compiler.addChoiceRule(
                    rows, ruleIds, node.interaction.prefix, node.interaction.id,
                    node.interaction.scenes, node.interaction.interactions, node.sceneId, text,
                    optionId, "$path.cases.$number", caseActions,
                    conditions, number, node.interaction.tokens,
                )
            }
        }
    }
}