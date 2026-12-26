package rulescompiler

internal class RawRuleNodeCompiler(
    compiler: Compiler,
    private val rows: MutableList<RuleRow>,
    private val ruleIds: MutableSet<String>,
) : NodeCompiler<RawRuleNode>(compiler) {
    override fun compile(node: RawRuleNode) {
        compiler.validateRuleId(node.id)
        val path = "rawRules.${node.id}"
        val rule = compiler.requireMap(node.value, path)
        compiler.onlyKeys(rule, setOf("trigger", "condition", "script", "text", "options", "notes"), path)
        compiler.addRow(rows, ruleIds, RuleRow(
            node.id,
            compiler.requiredString(rule, "trigger", path),
            compiler.optionalString(rule, "condition", path),
            compiler.optionalString(rule, "script", path),
            compiler.optionalString(rule, "text", path),
            compiler.optionalString(rule, "options", path),
            compiler.optionalString(rule, "notes", path),
        ))
    }
}