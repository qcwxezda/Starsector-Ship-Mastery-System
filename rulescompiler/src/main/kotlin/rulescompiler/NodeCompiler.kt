package rulescompiler

internal abstract class NodeCompiler<T>(protected val compiler: Compiler) {
    abstract fun compile(node: T)
}