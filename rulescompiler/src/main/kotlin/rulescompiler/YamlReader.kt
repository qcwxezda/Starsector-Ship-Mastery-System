package rulescompiler

import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.AbstractConstruct
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.error.YAMLException
import org.yaml.snakeyaml.nodes.Node
import org.yaml.snakeyaml.nodes.Tag
import org.yaml.snakeyaml.representer.Representer
import org.yaml.snakeyaml.resolver.Resolver

internal object YamlReader {
    private val ALLOWED_TAGS = setOf(Tag.STR, Tag.SEQ, Tag.MAP)

    private fun createParser(): Yaml {
        val loaderOptions = LoaderOptions().apply {isAllowDuplicateKeys = false}
        val dumperOptions = DumperOptions()
        return Yaml(
            object : SafeConstructor(loaderOptions) {
                init {
                    yamlConstructors.keys.retainAll(ALLOWED_TAGS)
                    yamlConstructors[null] = object : AbstractConstruct() {
                        override fun construct(node: Node): Any {
                            throw YAMLException("Unsupported YAML tag: ${node.tag}")
                        }
                    }
                }
            },
            Representer(dumperOptions),
            dumperOptions,
            loaderOptions,
            object : Resolver() {
                override fun addImplicitResolvers() = Unit
            },
        )
    }

    fun parse(yaml: String): Map<String, Any?> {
        val loaded = try {
            createParser().load<Any?>(yaml)
        } catch (e: YAMLException) {
            throw IllegalArgumentException("Invalid YAML: ${e.message}", e)
        }

        require(loaded is Map<*, *> && loaded.keys.all { it is String }) {
            "Expected a YAML mapping with string keys at the root"
        }

        @Suppress("UNCHECKED_CAST")
        return loaded as Map<String, Any?>
    }

}