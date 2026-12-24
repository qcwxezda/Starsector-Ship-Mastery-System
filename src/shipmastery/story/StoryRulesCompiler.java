package shipmastery.story;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Compiles scene-oriented story YAML into native Starsector rules CSV. */
public final class StoryRulesCompiler {
    private static final String HEADER = "id,trigger,conditions,script,text,options,notes";
    private static final Pattern SCENE_REFERENCE = Pattern.compile("\\{\\{scene\\.([^}]+)}}");
    private static final Pattern OPTION_BRANCH = Pattern.compile("next\\.(\\d+)");
    private static final Pattern MARKUP_TAG = Pattern.compile("</?[A-Za-z][A-Za-z0-9]*(?:(?:\\s*=[^<>]*)|(?:\\s+[^<>]*))?\\s*/?>");

    private StoryRulesCompiler() {}

    public static void main(String[] args) throws IOException {
        Path input = args.length > 0 ? Path.of(args[0]) : Path.of("data/campaign/story_rules.yaml");
        Path output = args.length > 1 ? Path.of(args[1]) : input.resolveSibling("generated_rules.csv");
        String csv = compile(Files.readString(input, StandardCharsets.UTF_8));
        Files.writeString(output, csv, StandardCharsets.UTF_8);
        System.out.println("Compiled " + input + " to " + output);
    }

    public static String compile(String yaml) {
        Map<String, Object> root = StoryYamlReader.parse(yaml);
        onlyKeys(root, Set.of("interactions"), "story rules");
        List<RuleRow> rows = new ArrayList<>();
        Set<String> ruleIds = new LinkedHashSet<>();

        Map<String, Object> interactions = optionalMap(root.get("interactions"), "interactions");
        for (Map.Entry<String, Object> interactionEntry : interactions.entrySet()) {
            compileInteraction(interactionEntry.getKey(), interactionEntry.getValue(), rows, ruleIds);
        }

        StringBuilder output = new StringBuilder(HEADER).append('\n');
        for (RuleRow row : rows) {
            output.append(csv(row.id)).append(',')
                    .append(csv(row.trigger)).append(',')
                    .append(csv(row.conditions)).append(',')
                    .append(csv(row.script)).append(',')
                    .append(csv(row.text)).append(',')
                    .append(csv(row.options)).append(',')
                    .append(csv(row.notes)).append('\n');
        }
        return output.toString();
    }

    private static void compileInteraction(String id, Object raw, List<RuleRow> rows, Set<String> ruleIds) {
        validateIdentifier(id, "interactions");
        String path = "interactions." + id;
        Map<String, Object> interaction = requireMap(raw, path);
        onlyKeys(interaction, Set.of("trigger", "conditions", "starts", "scenes", "handlers"), path);
        String trigger = optionalString(interaction, "trigger", path);
        if (trigger == null) trigger = "OpenInteractionDialog";
        String conditions = optionalString(interaction, "conditions", path);
        Map<String, Object> starts = requireMap(interaction.get("starts"), path + ".starts");
        Map<String, Object> scenes = requireMap(interaction.get("scenes"), path + ".scenes");
        if (starts.isEmpty()) throw new IllegalArgumentException("Expected at least one start at " + path + ".starts");
        if (scenes.isEmpty()) throw new IllegalArgumentException("Expected at least one scene at " + path + ".scenes");

        Map<String, Map<String, Object>> parsedScenes = new LinkedHashMap<>();
        for (Map.Entry<String, Object> sceneEntry : scenes.entrySet()) {
            validateIdentifier(sceneEntry.getKey(), path + ".scenes");
            String scenePath = path + ".scenes." + sceneEntry.getKey();
            Map<String, Object> scene = requireMap(sceneEntry.getValue(), scenePath);
            onlyKeys(scene, Set.of("text", "script", "optionsFrom", "options"), scenePath);
            optionalString(scene, "text", scenePath);
            optionalString(scene, "script", scenePath);
            parsedScenes.put(sceneEntry.getKey(), scene);
        }

        for (Map.Entry<String, Map<String, Object>> sceneEntry : parsedScenes.entrySet()) {
            String sceneId = sceneEntry.getKey();
            String scenePath = path + ".scenes." + sceneId;
            Map<String, Object> scene = sceneEntry.getValue();
            String optionsFrom = optionalString(scene, "optionsFrom", scenePath);
            if (optionsFrom != null && !parsedScenes.containsKey(optionsFrom)) {
                throw new IllegalArgumentException("Unknown optionsFrom scene '" + optionsFrom + "' at " + scenePath);
            }
            Map<String, Object> options = optionalMap(scene.get("options"), scenePath + ".options");
            for (Map.Entry<String, Object> optionEntry : options.entrySet()) {
                validateIdentifier(optionEntry.getKey(), scenePath + ".options");
                String optionPath = scenePath + ".options." + optionEntry.getKey();
                Map<String, Object> option = requireMap(optionEntry.getValue(), optionPath);
                for (String key : option.keySet()) {
                    if (!Set.of("text", "next", "script", "response", "shortcut", "order").contains(key)
                            && !OPTION_BRANCH.matcher(key).matches()) {
                        throw new IllegalArgumentException("Unsupported field '" + key + "' at " + optionPath);
                    }
                }
                String optionText = requiredString(option, "text", optionPath);
                if (containsMarkup(optionText)) {
                    throw new IllegalArgumentException("Markup is not supported in option text at " + optionPath);
                }
                if (optionText.indexOf(':') >= 0 || optionText.indexOf('\n') >= 0 || optionText.indexOf('\r') >= 0) {
                    throw new IllegalArgumentException("Option text cannot contain colons or line breaks at " + optionPath);
                }

                String next = optionalString(option, "next", optionPath);
                validateNextScene(next, parsedScenes, optionPath);
                String script = optionalString(option, "script", optionPath);
                optionalString(option, "response", optionPath);
                List<OptionBranch> branches = optionBranches(option, optionPath, parsedScenes);
                if (!branches.isEmpty() && (next != null || script != null || option.containsKey("response"))) {
                    throw new IllegalArgumentException("Conditional next branches cannot be combined with option-level actions at " + optionPath);
                }
                String shortcut = optionalString(option, "shortcut", optionPath);
                if (shortcut != null && !"ESC".equalsIgnoreCase(shortcut)) {
                    throw new IllegalArgumentException("Unsupported shortcut '" + shortcut + "' at " + optionPath);
                }
                if (branches.isEmpty() && next == null && script == null && !option.containsKey("response")) {
                    throw new IllegalArgumentException("Option must define next, script, response, or conditional next branches at " + optionPath);
                }
                if (option.containsKey("order")) parseOrder(option.get("order"), optionPath + ".order");
            }
        }

        String prefix = interactionPrefix(id);
        for (Map.Entry<String, Object> startEntry : starts.entrySet()) {
            validateIdentifier(startEntry.getKey(), path + ".starts");
            String startPath = path + ".starts." + startEntry.getKey();
            Map<String, Object> start = requireMap(startEntry.getValue(), startPath);
            onlyKeys(start, Set.of("scene", "when", "script"), startPath);
            String sceneId = requiredString(start, "scene", startPath);
            if (!parsedScenes.containsKey(sceneId)) {
                throw new IllegalArgumentException("Unknown start scene '" + sceneId + "' at " + startPath);
            }
            String startConditions = combine(conditions, condition(start.get("when"), startPath + ".when"));
            String script = appendScript(resolveSceneReferences(optionalString(start, "script", startPath), id, parsedScenes),
                    "FireAll " + sceneTrigger(id, sceneId));
            addRow(rows, ruleIds, new RuleRow(prefix + ".open." + slug(startEntry.getKey()), trigger,
                    startConditions, script, "", "", ""));
        }

        for (Map.Entry<String, Map<String, Object>> sceneEntry : parsedScenes.entrySet()) {
            String sceneId = sceneEntry.getKey();
            String scenePath = path + ".scenes." + sceneId;
            Map<String, Object> scene = sceneEntry.getValue();
            String bodyScript = resolveSceneReferences(optionalString(scene, "script", scenePath), id, parsedScenes);
            String text = optionalString(scene, "text", scenePath);
            if (containsMarkup(text)) {
                bodyScript = prependScript(markupCommand(text), bodyScript);
                text = "";
            }
            String optionsFrom = optionalString(scene, "optionsFrom", scenePath);
            if (optionsFrom != null) {
                bodyScript = appendScript(bodyScript, "FireAll " + sceneTrigger(id, optionsFrom));
            }

            Map<String, Object> options = optionalMap(scene.get("options"), scenePath + ".options");
            List<OptionGroup> optionGroups = new ArrayList<>();
            for (Map.Entry<String, Object> optionEntry : options.entrySet()) {
                String optionId = optionTriggerId(id, sceneId, optionEntry.getKey());
                String optionPath = scenePath + ".options." + optionEntry.getKey();
                Map<String, Object> option = requireMap(optionEntry.getValue(), optionPath);
                String optionText = requiredString(option, "text", optionPath);
                String shortcut = optionalString(option, "shortcut", optionPath);
                String order = option.containsKey("order") ? formatOrder(parseOrder(option.get("order"), optionPath + ".order")) + ":" : "";
                CompiledOption compiledOption = new CompiledOption(optionId, optionText, order, shortcut);
                List<OptionBranch> branches = optionBranches(option, optionPath, parsedScenes);
                if (branches.isEmpty()) {
                    addOptionGroup(optionGroups, "", compiledOption);
                    addChoiceRule(rows, ruleIds, prefix, id, parsedScenes, sceneId, optionEntry.getKey(),
                            optionId, optionPath, option, "", null);
                } else {
                    for (OptionBranch branch : branches) {
                        addOptionGroup(optionGroups, branch.conditions, compiledOption);
                        addChoiceRule(rows, ruleIds, prefix, id, parsedScenes, sceneId, optionEntry.getKey(),
                                optionId, optionPath + "." + branch.key, branch.actions, branch.conditions, branch.number);
                    }
                }
            }

            List<CompiledOption> initialOptions = !optionGroups.isEmpty() && optionGroups.get(0).condition.isEmpty()
                    ? optionGroups.remove(0).options : null;
            List<String> sceneOptionLines = new ArrayList<>();
            if (initialOptions != null) {
                addOptionLines(initialOptions, sceneOptionLines);
                bodyScript = appendScript(bodyScript, shortcutScript(initialOptions));
            }
            addRow(rows, ruleIds, new RuleRow(prefix + ".scene." + slug(sceneId),
                    sceneTrigger(id, sceneId), "", bodyScript,
                    text == null ? "" : text, String.join("\n", sceneOptionLines), ""));

            int optionGroup = 0;
            for (OptionGroup group : optionGroups) {
                List<String> optionLines = new ArrayList<>();
                addOptionLines(group.options, optionLines);
                addRow(rows, ruleIds, new RuleRow(prefix + ".scene." + slug(sceneId) + ".options." + ++optionGroup,
                        sceneTrigger(id, sceneId), group.condition, shortcutScript(group.options),
                        "", String.join("\n", optionLines), ""));
            }
        }

        Map<String, Object> handlers = optionalMap(interaction.get("handlers"), path + ".handlers");
        for (Map.Entry<String, Object> handlerEntry : handlers.entrySet()) {
            validateIdentifier(handlerEntry.getKey(), path + ".handlers");
            String handlerPath = path + ".handlers." + handlerEntry.getKey();
            Map<String, Object> handler = requireMap(handlerEntry.getValue(), handlerPath);
            onlyKeys(handler, Set.of("trigger", "conditions", "script", "text", "options", "notes"), handlerPath);
            String script = resolveSceneReferences(optionalString(handler, "script", handlerPath), id, parsedScenes);
            String text = optionalString(handler, "text", handlerPath);
            if (containsMarkup(text)) {
                script = prependScript(markupCommand(text), script);
                text = "";
            }
            addRow(rows, ruleIds, new RuleRow(prefix + ".handler." + slug(handlerEntry.getKey()),
                    requiredString(handler, "trigger", handlerPath),
                    optionalString(handler, "conditions", handlerPath),
                    script,
                    text,
                    optionalString(handler, "options", handlerPath),
                    optionalString(handler, "notes", handlerPath)));
        }
    }

    private static void addOptionLines(List<CompiledOption> options, List<String> lines) {
        for (CompiledOption option : options) {
            lines.add(option.order + option.id + ":" + option.label);
        }
    }

    private static void addOptionGroup(List<OptionGroup> groups, String condition, CompiledOption option) {
        if (groups.isEmpty() || !groups.get(groups.size() - 1).condition.equals(condition)) {
            groups.add(new OptionGroup(condition, new ArrayList<>()));
        }
        groups.get(groups.size() - 1).options.add(option);
    }

    private static void addChoiceRule(List<RuleRow> rows, Set<String> ruleIds, String prefix,
                                      String interactionId, Map<String, Map<String, Object>> scenes,
                                      String sceneId, String optionKey, String optionId, String actionPath,
                                      Map<String, Object> action, String branchConditions, Integer branchNumber) {
        String selectionScript = resolveSceneReferences(optionalString(action, "script", actionPath), interactionId, scenes);
        String next = optionalString(action, "next", actionPath);
        if (next != null) selectionScript = appendScript(selectionScript, "FireAll " + sceneTrigger(interactionId, next));
        String selectionText = optionalString(action, "response", actionPath);
        if (containsMarkup(selectionText)) {
            selectionScript = prependScript(markupCommand(selectionText), selectionScript);
            selectionText = "";
        }
        String choiceId = prefix + ".choice." + slug(sceneId) + "." + slug(optionKey);
        if (branchNumber != null) choiceId += ".branch." + branchNumber;
        addRow(rows, ruleIds, new RuleRow(choiceId, "DialogOptionSelected",
                combine("$option == " + optionId, branchConditions), selectionScript,
                selectionText == null ? "" : selectionText, "", ""));
    }

    private static List<OptionBranch> optionBranches(Map<String, Object> option, String optionPath,
                                                     Map<String, Map<String, Object>> scenes) {
        List<OptionBranch> branches = new ArrayList<>();
        Set<String> branchConditions = new LinkedHashSet<>();
        int expectedNumber = 1;
        for (Map.Entry<String, Object> entry : option.entrySet()) {
            Matcher matcher = OPTION_BRANCH.matcher(entry.getKey());
            if (!matcher.matches()) continue;

            int number;
            try {
                number = Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Invalid conditional branch number at " + optionPath + "." + entry.getKey(), e);
            }
            if (number != expectedNumber) {
                throw new IllegalArgumentException("Conditional next branches must be numbered consecutively from next.1 at " + optionPath);
            }
            expectedNumber++;

            String branchPath = optionPath + "." + entry.getKey();
            Map<String, Object> branch = requireMap(entry.getValue(), branchPath);
            onlyKeys(branch, Set.of("when", "next", "script", "response"), branchPath);
            String branchCondition = condition(branch.get("when"), branchPath + ".when");
            if (branchCondition.isBlank()) {
                throw new IllegalArgumentException("Conditional branch requires when at " + branchPath);
            }
            if (!branchConditions.add(branchCondition)) {
                throw new IllegalArgumentException("Conditional branches cannot repeat the same when condition at " + branchPath);
            }

            String next = optionalString(branch, "next", branchPath);
            validateNextScene(next, scenes, branchPath);
            String script = optionalString(branch, "script", branchPath);
            String response = optionalString(branch, "response", branchPath);
            if (next == null && script == null && response == null) {
                throw new IllegalArgumentException("Conditional branch must define next, script, or response at " + branchPath);
            }
            branches.add(new OptionBranch(entry.getKey(), number, branchCondition, branch));
        }
        return branches;
    }

    private static void validateNextScene(String next, Map<String, Map<String, Object>> scenes, String path) {
        if (next != null && !scenes.containsKey(next)) {
            throw new IllegalArgumentException("Unknown next scene '" + next + "' at " + path);
        }
    }

    private static String shortcutScript(List<CompiledOption> options) {
        List<String> commands = new ArrayList<>();
        for (CompiledOption option : options) {
            if ("ESC".equalsIgnoreCase(option.shortcut)) {
                commands.add("SetShortcut " + option.id + " \"ESCAPE\"");
            }
        }
        return String.join("\n", commands);
    }

    private static String sceneTrigger(String interactionId, String sceneId) {
        return interactionPrefix(interactionId) + ".scene." + slug(sceneId);
    }

    private static String optionTriggerId(String interactionId, String sceneId, String optionId) {
        return interactionPrefix(interactionId) + ".option." + slug(sceneId) + "." + slug(optionId);
    }

    private static String interactionPrefix(String interactionId) {
        return "sms." + slug(interactionId);
    }

    private static boolean containsMarkup(String text) {
        return text != null && MARKUP_TAG.matcher(text).find();
    }

    private static String markupCommand(String text) {
        String encoded = StoryMarkupEncoding.encode(text);
        return "sms_cAddMarkupText " + encoded;
    }

    private static String resolveSceneReferences(String script, String interactionId, Map<String, Map<String, Object>> scenes) {
        if (script == null) return "";
        Matcher matcher = SCENE_REFERENCE.matcher(script);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String sceneId = matcher.group(1).trim();
            if (!scenes.containsKey(sceneId)) {
                throw new IllegalArgumentException("Unknown scene reference '" + sceneId + "' in script");
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(sceneTrigger(interactionId, sceneId)));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String condition(Object raw, String path) {
        if (raw == null) return "";
        if (raw instanceof String expression) return expression.trim();
        Map<String, Object> scopes = requireMap(raw, path);
        onlyKeys(scopes, Set.of("global", "entity", "local"), path);
        if (scopes.isEmpty()) throw new IllegalArgumentException("Expected memory tests at " + path);
        List<String> conditions = new ArrayList<>();
        for (Map.Entry<String, Object> scope : scopes.entrySet()) {
            Map<String, Object> tests = requireMap(scope.getValue(), path + "." + scope.getKey());
            if (tests.isEmpty()) throw new IllegalArgumentException("Expected memory tests at " + path + "." + scope.getKey());
            for (Map.Entry<String, Object> test : tests.entrySet()) {
                String value = test.getValue().toString();
                if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                    throw new IllegalArgumentException("Expected true or false for " + test.getKey() + " at " + path);
                }
                String key = test.getKey();
                if (key.startsWith("$")) key = key.substring(1);
                if (key.startsWith(scope.getKey() + ".")) key = key.substring(scope.getKey().length() + 1);
                if (key.isBlank() || key.contains(" ")) throw new IllegalArgumentException("Invalid memory key at " + path + ": " + test.getKey());
                String variable = "$" + ("local".equals(scope.getKey()) ? "" : scope.getKey() + ".") + key;
                conditions.add(Boolean.parseBoolean(value) ? variable : "!" + variable);
            }
        }
        return String.join("\n", conditions);
    }

    private static String combine(String first, String second) {
        if (first == null || first.isBlank()) return second == null ? "" : second.trim();
        if (second == null || second.isBlank()) return first.trim();
        return first.trim() + "\n" + second.trim();
    }

    private static String appendScript(String first, String second) {
        if (first == null || first.isBlank()) return second == null ? "" : second.trim();
        if (second == null || second.isBlank()) return first.trim();
        return first.trim() + "\n" + second.trim();
    }

    private static String prependScript(String first, String second) {
        return appendScript(second, first);
    }


    private static float parseOrder(Object raw, String path) {
        try {
            float order = Float.parseFloat(raw.toString());
            if (!Float.isFinite(order)) throw new NumberFormatException();
            return order;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Expected a finite numeric order at " + path, e);
        }
    }

    private static String formatOrder(float order) {
        return String.format(Locale.ROOT, "%s", order);
    }

    private static String slug(String value) {
        String result = value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (result.isEmpty()) throw new IllegalArgumentException("Identifier does not contain ASCII letters or digits: " + value);
        return result;
    }

    private static void validateIdentifier(String value, String path) {
        if (value == null || !value.matches("[A-Za-z][A-Za-z0-9_-]*")) {
            throw new IllegalArgumentException("Expected an identifier using letters, digits, '_' or '-': " + path + "." + value);
        }
    }

    private static void addRow(List<RuleRow> rows, Set<String> ids, RuleRow row) {
        validateRuleId(row.id);
        if (!ids.add(row.id)) throw new IllegalArgumentException("Duplicate generated rule id: " + row.id);
        rows.add(row);
    }

    private static void validateRuleId(String value) {
        if (value == null || !value.matches("[A-Za-z][A-Za-z0-9_.-]*")) {
            throw new IllegalArgumentException("Expected a rule id using letters, digits, '_', '-', or '.': " + value);
        }
    }

    private static String csv(String value) {
        if (value == null || value.isEmpty()) return "";
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String requiredString(Map<String, Object> values, String key, String path) {
        Object value = values.get(key);
        if (!(value instanceof String string) || string.isBlank()) {
            throw new IllegalArgumentException("Expected non-empty string at " + path + "." + key);
        }
        return string;
    }

    private static String optionalString(Map<String, Object> values, String key, String path) {
        if (!values.containsKey(key)) return null;
        return requiredString(values, key, path);
    }

    private static Map<String, Object> optionalMap(Object value, String path) {
        return value == null ? new LinkedHashMap<>() : requireMap(value, path);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> requireMap(Object value, String path) {
        if (!(value instanceof Map<?, ?>)) throw new IllegalArgumentException("Expected a mapping at " + path);
        return (Map<String, Object>) value;
    }

    private static void onlyKeys(Map<String, Object> values, Set<String> allowed, String path) {
        for (String key : values.keySet()) {
            if (!allowed.contains(key)) throw new IllegalArgumentException("Unsupported field '" + key + "' at " + path);
        }
    }

    private record CompiledOption(String id, String label, String order, String shortcut) {}
    private record OptionBranch(String key, int number, String conditions, Map<String, Object> actions) {}
    private record OptionGroup(String condition, List<CompiledOption> options) {}
    private record RuleRow(String id, String trigger, String conditions, String script, String text, String options, String notes) {}
}