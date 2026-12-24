package shipmastery.story;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;

final class StoryYamlReader {

    private StoryYamlReader() {}

    static Map<String, Object> parse(String yaml) {
        Map<String, Object> root = new LinkedHashMap<>();
        Deque<Frame> parents = new ArrayDeque<>();
        parents.push(new Frame(-1, root));

        String[] lines = yaml.split("\\r?\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.isBlank() || line.stripLeading().startsWith("#")) continue;

            int indent = indentation(line, i + 1);
            String content = line.substring(indent);
            int colon = mappingColon(content);
            if (colon <= 0) {
                throw new IllegalArgumentException("Expected a YAML mapping at line " + (i + 1));
            }

            while (parents.peek().indent >= indent) parents.pop();
            Map<String, Object> parent = parents.peek().values;
            String key = content.substring(0, colon).trim();
            String value = content.substring(colon + 1).trim();
            if (key.isEmpty()) throw new IllegalArgumentException("Empty YAML key at line " + (i + 1));
            if (parent.containsKey(key)) {
                throw new IllegalArgumentException("Duplicate YAML key '" + key + "' at line " + (i + 1));
            }

            if ("|".equals(value) || "|-".equals(value)) {
                StringBuilder block = new StringBuilder();
                int blockIndent = -1;
                while (i + 1 < lines.length) {
                    String next = lines[i + 1];
                    if (next.isBlank()) {
                        block.append('\n');
                        i++;
                        continue;
                    }
                    int nextIndent = indentation(next, i + 2);
                    if (nextIndent <= indent) break;
                    if (blockIndent < 0) blockIndent = nextIndent;
                    if (nextIndent < blockIndent) {
                        throw new IllegalArgumentException("Inconsistent YAML block indentation at line " + (i + 2));
                    }
                    block.append(next.substring(blockIndent)).append('\n');
                    i++;
                }
                if ("|-".equals(value)) {
                    while (block.length() > 0 && block.charAt(block.length() - 1) == '\n') {
                        block.setLength(block.length() - 1);
                    }
                }
                parent.put(key, block.toString());
            } else if (value.isEmpty()) {
                Map<String, Object> child = new LinkedHashMap<>();
                parent.put(key, child);
                parents.push(new Frame(indent, child));
            } else {
                parent.put(key, scalar(value));
            }
        }

        return root;
    }

    private static int indentation(String line, int lineNumber) {
        int indent = 0;
        while (indent < line.length() && line.charAt(indent) == ' ') indent++;
        if (indent < line.length() && line.charAt(indent) == '\t') {
            throw new IllegalArgumentException("Tabs are not supported for YAML indentation at line " + lineNumber);
        }
        return indent;
    }

    private static int mappingColon(String content) {
        int colon = content.indexOf(':');
        while (colon >= 0) {
            if (colon == content.length() - 1 || Character.isWhitespace(content.charAt(colon + 1))) return colon;
            colon = content.indexOf(':', colon + 1);
        }
        return -1;
    }

    private static String scalar(String value) {
        if (value.startsWith("'") && value.endsWith("'") && value.length() >= 2) {
            return value.substring(1, value.length() - 1).replace("''", "'");
        }
        if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
            return value.substring(1, value.length() - 1)
                    .replace("\\\"", "\"")
                    .replace("\\n", "\n")
                    .replace("\\\\", "\\");
        }
        return value;
    }

    private static final class Frame {
        private final int indent;
        private final Map<String, Object> values;

        private Frame(int indent, Map<String, Object> values) {
            this.indent = indent;
            this.values = values;
        }
    }
}