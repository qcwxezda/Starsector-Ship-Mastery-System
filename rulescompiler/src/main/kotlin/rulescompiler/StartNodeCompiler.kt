package rulescompiler

internal class StartNodeCompiler(
    compiler: Compiler,
    private val rows: MutableList<RuleRow>,
    private val ruleIds: MutableSet<String>,
) : NodeCompiler<InteractionCompilation>(compiler) {
    override fun compile(node: InteractionCompilation) {
        for ((sceneId, rawStart) in compiler.alphabeticalEntries(node.starts)) {
            compiler.validateIdentifier(sceneId, "${node.path}.starts")
            val startPath = "${node.path}.starts.$sceneId"
            if (!node.scenes.containsKey(sceneId)) {
                throw IllegalArgumentException("Start key must exactly match a scene name; unknown scene '$sceneId' at $startPath")
            }
            val start = compiler.parseStart(rawStart, startPath)
            val startConditions = compiler.combine(node.conditions, compiler.condition(start["condition"], "$startPath.condition"))
            var script = compiler.appendScript(
                compiler.resolveSceneReferences(node.interactionScript, node.id, node.scenes, node.interactions, node.tokens),
                compiler.resolveSceneReferences(compiler.optionalString(start, "script", startPath), node.id, node.scenes, node.interactions, node.tokens),
            )
            script = compiler.appendScript(script, "FireAll ${compiler.sceneTrigger(node.id, sceneId, node.tokens)}")
            compiler.addRow(rows, ruleIds, RuleRow(
                node.tokens.name("${node.prefix}.open.${compiler.slug(sceneId)}"), node.trigger,
                startConditions, script, "", "", "",
            ))
        }
    }
}