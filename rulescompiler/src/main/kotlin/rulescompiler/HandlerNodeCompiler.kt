package rulescompiler

internal class HandlerNodeCompiler(
    compiler: Compiler,
    private val rows: MutableList<RuleRow>,
    private val ruleIds: MutableSet<String>,
) : NodeCompiler<InteractionCompilation>(compiler) {
    override fun compile(node: InteractionCompilation) {
        for ((handlerId, rawHandler) in node.handlers) {
            compiler.validateIdentifier(handlerId, "${node.path}.handlers")
            val handlerPath = "${node.path}.handlers.$handlerId"
            val handler = compiler.requireMap(rawHandler, handlerPath)
            compiler.onlyKeys(handler, setOf("trigger", "condition", "script", "text", "options", "notes"), handlerPath)
            var script = compiler.resolveSceneReferences(compiler.optionalString(handler, "script", handlerPath), node.id, node.scenes, node.interactions, node.tokens)
            var text = compiler.optionalString(handler, "text", handlerPath)
            if (compiler.containsMarkup(text)) {
                script = compiler.prependScript(compiler.markupCommand(text!!), script)
                text = ""
            }
            compiler.addRow(rows, ruleIds, RuleRow(
                node.tokens.name("${node.prefix}.handler.${compiler.slug(handlerId)}"),
                compiler.requiredString(handler, "trigger", handlerPath),
                compiler.optionalString(handler, "condition", handlerPath), script, text,
                compiler.optionalString(handler, "options", handlerPath), compiler.optionalString(handler, "notes", handlerPath),
            ))
        }
    }
}