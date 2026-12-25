package rulescompiler;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.representer.Representer;
import org.yaml.snakeyaml.resolver.Resolver;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

final class YamlReader {

    private YamlReader() {}

    static Map<String, Object> parse(String yaml) {
        LoaderOptions loaderOptions = new LoaderOptions();
        loaderOptions.setAllowDuplicateKeys(false);
        DumperOptions dumperOptions = new DumperOptions();
        Yaml parser = new Yaml(new SafeConstructor(loaderOptions),
                new Representer(dumperOptions), dumperOptions, loaderOptions, new StringScalarResolver());

        Object loaded;
        try {
            loaded = parser.load(yaml);
        } catch (YAMLException e) {
            throw new IllegalArgumentException("Invalid story rules YAML: " + e.getMessage(), e);
        }

        if (!(loaded instanceof Map<?, ?> root)) {
            throw new IllegalArgumentException("Expected a YAML mapping at the story rules root");
        }
        validateStringKeys(root, "story rules", java.util.Collections.newSetFromMap(new IdentityHashMap<>()));
        @SuppressWarnings("unchecked")
        Map<String, Object> result = (Map<String, Object>) root;
        return result;
    }

    private static void validateStringKeys(Object value, String path, Set<Object> visited) {
        if (!visited.add(value)) return;
        if (value instanceof Map<?, ?> mapping) {
            for (Map.Entry<?, ?> entry : mapping.entrySet()) {
                if (!(entry.getKey() instanceof String key)) {
                    throw new IllegalArgumentException("Expected a string YAML key at " + path);
                }
                validateStringKeys(entry.getValue(), path + "." + key, visited);
            }
        } else if (value instanceof Iterable<?> values) {
            int index = 0;
            for (Object item : values) {
                validateStringKeys(item, path + "[" + index++ + "]", visited);
            }
        }
    }

    private static final class StringScalarResolver extends Resolver {
        @Override
        protected void addImplicitResolvers() {
        }
    }
}