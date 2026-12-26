package rulescompiler

internal class EventNodeCompiler(
    compiler: Compiler,
    private val rows: MutableList<RuleRow>,
    private val ruleIds: MutableSet<String>,
) : NodeCompiler<EventCompilation>(compiler) {
    override fun compile(node: EventCompilation) {
        compiler.addRow(rows, ruleIds, RuleRow(
            node.interaction.tokens.name("${node.interaction.prefix}.event.${compiler.slug(node.sceneId)}"),
            node.event.trigger, node.event.condition,
            "${node.event.fire} ${compiler.sceneTrigger(node.interaction.id, node.sceneId, node.interaction.tokens)}",
            "", "", "",
        ))
    }
}