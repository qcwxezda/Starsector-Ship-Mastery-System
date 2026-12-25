package rulescompiler;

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
public final class Compiler {
    private static final String HEADER = "id,trigger,conditions,script,text,options,notes";
    private static final Pattern SCENE_REFERENCE = Pattern.compile("\\{\\{scene\\.([^}]+)}}");
    private static final Pattern MARKUP_TAG = Pattern.compile("</?[A-Za-z][A-Za-z0-9]*(?:\\s*=[^<>]*|\\s+[^<>]*)?\\s*/?>");

    private Compiler() {}

    public static void main(String[] args) throws IOException {
        Path input = args.length > 0 ? Path.of(args[0]) : Path.of("data/campaign/rules.yaml");
        Path output = args.length > 1 ? Path.of(args[1]) : input.resolveSibling("rules.csv");
        String csv = compile(Files.readString(input, StandardCharsets.UTF_8));
        Files.writeString(output, csv, StandardCharsets.UTF_8);
        System.out.println("Compiled " + input + " to " + output);
    }

    public static String compile(String yaml) {
        Map<String, Object> root = YamlReader.parse(yaml);
        onlyKeys(root, Set.of("interactions", "rawRules"), "story rules");
        List<RuleRow> rows = new ArrayList<>();
        Set<String> ruleIds = new LinkedHashSet<>();

        Map<String, Object> interactions = optionalMap(root.get("interactions"), "interactions");
        for (Map.Entry<String, Object> interactionEntry : interactions.entrySet()) {
            compileInteraction(interactionEntry.getKey(), interactionEntry.getValue(), rows, ruleIds);
        }
        Map<String, Object> rawRules = optionalMap(root.get("rawRules"), "rawRules");
        for (Map.Entry<String, Object> ruleEntry : rawRules.entrySet()) {
            compileRawRule(ruleEntry.getKey(), ruleEntry.getValue(), rows, ruleIds);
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

    private static void compileRawRule(String id, Object raw, List<RuleRow> rows, Set<String> ruleIds) {
        validateRuleId(id);
        String path = "rawRules." + id;
        Map<String, Object> rule = requireMap(raw, path);
        onlyKeys(rule, Set.of("trigger", "condition", "script", "text", "options", "notes"), path);
        addRow(rows, ruleIds, new RuleRow(id,
                requiredString(rule, "trigger", path),
                optionalString(rule, "condition", path),
                optionalString(rule, "script", path),
                optionalString(rule, "text", path),
                optionalString(rule, "options", path),
                optionalString(rule, "notes", path)));
    }

    private static void compileInteraction(String id, Object raw, List<RuleRow> rows, Set<String> ruleIds) {
        validateIdentifier(id, "interactions");
        String path = "interactions." + id;
        Map<String, Object> interaction = requireMap(raw, path);
        onlyKeys(interaction, Set.of("trigger", "condition", "starts", "scenes", "handlers"), path);
        String trigger = optionalString(interaction, "trigger", path);
        if (trigger == null) trigger = "OpenInteractionDialog";
        String conditions = optionalString(interaction, "condition", path);
        Map<String, Object> rawScenes = scenesMap(interaction.get("scenes"), path + ".scenes");
        if (rawScenes.isEmpty()) throw new IllegalArgumentException("Expected at least one scene at " + path + ".scenes");
        Map<String, Object> starts;
        if (interaction.containsKey("starts")) {
            starts = requireMap(interaction.get("starts"), path + ".starts");
            if (starts.isEmpty()) throw new IllegalArgumentException("Expected at least one start at " + path + ".starts");
        } else {
            starts = new LinkedHashMap<>();
            String firstScene = rawScenes.keySet().iterator().next();
            starts.put(firstScene, Map.of("scene", firstScene));
        }

        Map<String, SceneSpec> scenes = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : rawScenes.entrySet()) {
            validateIdentifier(entry.getKey(), path + ".scenes");
            String scenePath = path + ".scenes." + entry.getKey();
            Map<String, Object> scene = requireMap(entry.getValue(), scenePath);
            onlyKeys(scene, Set.of("text", "variants", "continue", "script", "optionsFrom", "options"), scenePath);
            if (scene.containsKey("text") && scene.containsKey("variants")) {
                throw new IllegalArgumentException("Use either text or variants, not both, at " + scenePath);
            }
            List<String> pages = textPages(scene.get("text"), scenePath + ".text");
            List<String> variants = scene.containsKey("variants")
                    ? stringList(scene.get("variants"), scenePath + ".variants") : List.of();
            if (!variants.isEmpty()) {
                if (variants.size() < 2) {
                    throw new IllegalArgumentException("Expected at least two text variants at " + scenePath + ".variants");
                }
                for (String variant : variants) {
                    if (containsMarkup(variant)) {
                        throw new IllegalArgumentException("Markup is not supported in text variants at " + scenePath + ".variants");
                    }
                }
                pages = List.of(String.join("\nOR\n", variants));
            }
            String continueText = optionalString(scene, "continue", scenePath);
            if (pages.size() > 1 && continueText == null) {
                throw new IllegalArgumentException("Paged text requires a continue label at " + scenePath + ".continue");
            }
            if (pages.size() <= 1 && continueText != null) {
                throw new IllegalArgumentException("Continue label requires at least two text pages at " + scenePath + ".continue");
            }
            validateOptionText(continueText, scenePath + ".continue");
            String script = optionalString(scene, "script", scenePath);
            String optionsFrom = optionalString(scene, "optionsFrom", scenePath);
            List<OptionSpec> options = parseOptions(scene.get("options"), scenePath + ".options", rawScenes);
            scenes.put(entry.getKey(), new SceneSpec(pages, continueText, script, optionsFrom, options));
        }

        for (Map.Entry<String, SceneSpec> entry : scenes.entrySet()) {
            String optionsFrom = entry.getValue().optionsFrom;
            if (optionsFrom != null && !scenes.containsKey(optionsFrom)) {
                throw new IllegalArgumentException("Unknown optionsFrom scene '" + optionsFrom + "' at " + path + ".scenes." + entry.getKey());
            }
        }

        String prefix = interactionPrefix(id);
        for (Map.Entry<String, Object> startEntry : starts.entrySet()) {
            validateIdentifier(startEntry.getKey(), path + ".starts");
            String startPath = path + ".starts." + startEntry.getKey();
            Map<String, Object> start = requireMap(startEntry.getValue(), startPath);
            onlyKeys(start, Set.of("scene", "condition", "script"), startPath);
            String sceneId = requiredString(start, "scene", startPath);
            if (!scenes.containsKey(sceneId)) {
                throw new IllegalArgumentException("Unknown start scene '" + sceneId + "' at " + startPath);
            }
            String startConditions = combine(conditions, condition(start.get("condition"), startPath + ".condition"));
            String script = appendScript(resolveSceneReferences(optionalString(start, "script", startPath), id, scenes),
                    "FireAll " + sceneTrigger(id, sceneId));
            addRow(rows, ruleIds, new RuleRow(prefix + ".open." + slug(startEntry.getKey()), trigger,
                    startConditions, script, "", "", ""));
        }

        for (Map.Entry<String, SceneSpec> sceneEntry : scenes.entrySet()) {
            String sceneId = sceneEntry.getKey();
            SceneSpec scene = sceneEntry.getValue();
            for (int pageIndex = 0; pageIndex < scene.pages.size(); pageIndex++) {
                boolean firstPage = pageIndex == 0;
                boolean lastPage = pageIndex == scene.pages.size() - 1;
                String triggerForPage = pageTrigger(id, sceneId, pageIndex + 1);
                String bodyScript = firstPage
                        ? resolveSceneReferences(scene.script, id, scenes) : "";
                String text = scene.pages.get(pageIndex);
                if (containsMarkup(text)) {
                    bodyScript = prependScript(markupCommand(text), bodyScript);
                    text = "";
                }

                List<OptionGroup> optionGroups = new ArrayList<>();
                if (!lastPage) {
                    String optionId = optionTriggerId(id, sceneId, "continue_page_" + (pageIndex + 1));
                    CompiledOption nextPage = new CompiledOption(optionId, scene.continueText, "", null);
                    addPageAdvanceRule(rows, ruleIds, prefix, sceneId, pageIndex + 1, optionId,
                            pageTrigger(id, sceneId, pageIndex + 2));
                    optionGroups.add(new OptionGroup("", new ArrayList<>(List.of(nextPage))));
                } else {
                    for (OptionSpec option : scene.options) {
                        boolean hasExplicitId = option.actions.containsKey("id");
                        String optionId = hasExplicitId ? option.id : optionTriggerId(id, sceneId, option.id);
                        String order = option.actions.containsKey("order")
                                ? formatOrder(parseOrder(option.actions.get("order"), option.path + ".order")) + ":" : "";
                        CompiledOption compiled = new CompiledOption(optionId, option.text, order, option.shortcut);
                        if (option.branches.isEmpty()) {
                            addOptionGroup(optionGroups, "", compiled);
                            if (!hasExplicitId) {
                                addChoiceRule(rows, ruleIds, prefix, id, scenes, sceneId, option.id,
                                        optionId, option.path, option.actions, "", null);
                            }
                        } else {
                            for (OptionBranch branch : option.branches) {
                                addOptionGroup(optionGroups, branch.conditions, compiled);
                                addChoiceRule(rows, ruleIds, prefix, id, scenes, sceneId, option.id,
                                        optionId, option.path + ".goto." + branch.number, branch.actions,
                                        branch.conditions, branch.number);
                            }
                        }
                    }
                    if (scene.optionsFrom != null) {
                        SceneSpec optionsScene = scenes.get(scene.optionsFrom);
                        bodyScript = appendScript(bodyScript, "FireAll " + pageTrigger(id, scene.optionsFrom, optionsScene.pages.size()));
                    }
                }

                List<CompiledOption> initialOptions = !optionGroups.isEmpty() && optionGroups.get(0).condition.isEmpty()
                        ? optionGroups.remove(0).options : null;
                List<String> optionLines = new ArrayList<>();
                if (initialOptions != null) {
                    addOptionLines(initialOptions, optionLines);
                    bodyScript = appendScript(bodyScript, shortcutScript(initialOptions));
                }
                String ruleId = prefix + ".scene." + slug(sceneId)
                        + (pageIndex == 0 ? "" : ".page." + (pageIndex + 1));
                addRow(rows, ruleIds, new RuleRow(ruleId, triggerForPage, "", bodyScript,
                        text, String.join("\n", optionLines), ""));

                int optionGroup = 0;
                for (OptionGroup group : optionGroups) {
                    List<String> groupLines = new ArrayList<>();
                    addOptionLines(group.options, groupLines);
                    addRow(rows, ruleIds, new RuleRow(ruleId + ".options." + ++optionGroup,
                            triggerForPage, group.condition, shortcutScript(group.options),
                            "", String.join("\n", groupLines), ""));
                }
            }
        }

        Map<String, Object> handlers = optionalMap(interaction.get("handlers"), path + ".handlers");
        for (Map.Entry<String, Object> handlerEntry : handlers.entrySet()) {
            validateIdentifier(handlerEntry.getKey(), path + ".handlers");
            String handlerPath = path + ".handlers." + handlerEntry.getKey();
            Map<String, Object> handler = requireMap(handlerEntry.getValue(), handlerPath);
            onlyKeys(handler, Set.of("trigger", "condition", "script", "text", "options", "notes"), handlerPath);
            String script = resolveSceneReferences(optionalString(handler, "script", handlerPath), id, scenes);
            String text = optionalString(handler, "text", handlerPath);
            if (containsMarkup(text)) {
                script = prependScript(markupCommand(text), script);
                text = "";
            }
            addRow(rows, ruleIds, new RuleRow(prefix + ".handler." + slug(handlerEntry.getKey()),
                    requiredString(handler, "trigger", handlerPath),
                    optionalString(handler, "condition", handlerPath),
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
                                      String interactionId, Map<String, SceneSpec> scenes,
                                      String sceneId, String optionKey, String optionId, String actionPath,
                                      Map<String, Object> action, String branchConditions, Integer branchNumber) {
        String selectionScript = resolveSceneReferences(optionalString(action, "script", actionPath), interactionId, scenes);
        String gotoScene = optionalString(action, "goto", actionPath);
        if (gotoScene != null) selectionScript = appendScript(selectionScript, "FireAll " + sceneTrigger(interactionId, gotoScene));
        String selectionText = optionalString(action, "response", actionPath);
        if (containsMarkup(selectionText)) {
            selectionScript = prependScript(markupCommand(selectionText), selectionScript);
            selectionText = "";
        }
        String selectionOptions = optionalString(action, "options", actionPath);
        String choiceId = prefix + ".choice." + slug(sceneId) + "." + slug(optionKey);
        if (branchNumber != null) choiceId += ".branch." + branchNumber;
        addRow(rows, ruleIds, new RuleRow(choiceId, "DialogOptionSelected",
                combine("$option == " + optionId, branchConditions), selectionScript,
                selectionText == null ? "" : selectionText,
                selectionOptions == null ? "" : selectionOptions, ""));
    }

    private static List<OptionSpec> parseOptions(Object raw, String path, Map<String, Object> scenes) {
        if (raw == null) return List.of();
        if (!(raw instanceof List<?> optionList)) {
            throw new IllegalArgumentException("Expected an ordered list of options at " + path);
        }
        List<OptionSpec> options = new ArrayList<>();
        Set<String> optionIds = new LinkedHashSet<>();
        for (int i = 0; i < optionList.size(); i++) {
            String optionPath = path + "[" + i + "]";
            Map<String, Object> labelEntry = requireMap(optionList.get(i), optionPath);
            if (labelEntry.size() != 1) {
                throw new IllegalArgumentException("Each option list item must map one display text to its action at " + optionPath);
            }
            Map.Entry<String, Object> entry = labelEntry.entrySet().iterator().next();
            String label = entry.getKey();
            validateOptionText(label, optionPath);

            Map<String, Object> action;
            if (entry.getValue() instanceof String nextScene) {
                action = new LinkedHashMap<>();
                action.put("goto", nextScene);
            } else {
                action = new LinkedHashMap<>(requireMap(entry.getValue(), optionPath + "." + label));
            }
            onlyKeys(action, Set.of("id", "goto", "script", "response", "options", "shortcut", "order"), optionPath);

            String explicitOptionId = optionalString(action, "id", optionPath);
            boolean hasExplicitId = explicitOptionId != null;
            String optionId = explicitOptionId == null ? slug(label) : explicitOptionId;
            validateIdentifier(optionId, optionPath + ".id");
            if (!optionIds.add(optionId)) {
                throw new IllegalArgumentException("Duplicate option id '" + optionId + "' at " + path);
            }

            String next = action.get("goto") instanceof String scene ? scene : null;
            if (action.containsKey("goto") && next == null && !(action.get("goto") instanceof List<?>)) {
                throw new IllegalArgumentException("Expected a scene name or list of conditional branches at " + optionPath + ".goto");
            }
            List<OptionBranch> branches = new ArrayList<>();
            if (action.containsKey("goto") && !(action.get("goto") instanceof String)) {
                if (!(action.get("goto") instanceof List<?> branchList)) {
                    throw new IllegalArgumentException("Expected a scene name or list of conditional branches at " + optionPath + ".goto");
                }
                if (branchList.isEmpty()) throw new IllegalArgumentException("Expected at least one branch at " + optionPath + ".goto");
                Set<String> branchConditions = new LinkedHashSet<>();
                for (int branchIndex = 0; branchIndex < branchList.size(); branchIndex++) {
                    String branchPath = optionPath + ".goto[" + branchIndex + "]";
                    Map<String, Object> branch = requireMap(branchList.get(branchIndex), branchPath);
                    onlyKeys(branch, Set.of("condition", "scene", "script", "response", "options"), branchPath);
                    String branchCondition = condition(branch.get("condition"), branchPath + ".condition");
                    if (branchCondition.isBlank()) {
                        throw new IllegalArgumentException("Conditional branch requires condition at " + branchPath);
                    }
                    if (!branchConditions.add(branchCondition)) {
                        throw new IllegalArgumentException("Conditional branches cannot repeat the same condition at " + branchPath);
                    }

                    Map<String, Object> branchAction = new LinkedHashMap<>();
                    String branchScene = optionalString(branch, "scene", branchPath);
                    if (branchScene != null) {
                        validateNextScene(branchScene, scenes, branchPath);
                        branchAction.put("goto", branchScene);
                    }
                    String branchScript = optionalString(branch, "script", branchPath);
                    if (branchScript != null) branchAction.put("script", branchScript);
                    String branchResponse = optionalString(branch, "response", branchPath);
                    if (branchResponse != null) branchAction.put("response", branchResponse);
                    String branchOptions = optionalString(branch, "options", branchPath);
                    if (branchOptions != null) branchAction.put("options", branchOptions);
                    if (branchAction.isEmpty()) {
                        throw new IllegalArgumentException("Conditional branch must define scene, script, response, or options at " + branchPath);
                    }
                    branches.add(new OptionBranch(branchIndex + 1,
                            branchCondition, branchAction));
                }
            } else if (next != null) {
                validateNextScene(next, scenes, optionPath);
            }

            String script = optionalString(action, "script", optionPath);
            optionalString(action, "response", optionPath);
            if (!branches.isEmpty() && (script != null || action.containsKey("response") || action.containsKey("options"))) {
                throw new IllegalArgumentException("Conditional goto branches cannot be combined with option-level script, response, or options at " + optionPath);
            }
            if (hasExplicitId && (action.containsKey("goto") || script != null
                    || action.containsKey("response") || action.containsKey("options"))) {
                throw new IllegalArgumentException("Options with an explicit id cannot define goto, script, response, or options at " + optionPath);
            }
            String shortcut = optionalString(action, "shortcut", optionPath);
            if (shortcut != null && !"ESC".equalsIgnoreCase(shortcut)) {
                throw new IllegalArgumentException("Unsupported shortcut '" + shortcut + "' at " + optionPath);
            }
            if (!hasExplicitId && branches.isEmpty() && next == null && script == null
                    && !action.containsKey("response") && !action.containsKey("options")) {
                throw new IllegalArgumentException("Option must define goto, script, response, options, or conditional goto branches at " + optionPath);
            }
            if (action.containsKey("order")) parseOrder(action.get("order"), optionPath + ".order");
            options.add(new OptionSpec(optionId, label, optionPath, action, branches, shortcut));
        }
        return options;
    }

    private static List<String> textPages(Object raw, String path) {
        if (raw == null) return List.of("");
        if (raw instanceof String text) return List.of(text);
        List<String> pages = stringList(raw, path);
        if (pages.size() < 2) throw new IllegalArgumentException("Expected at least two text pages at " + path);
        return pages;
    }

    private static List<String> stringList(Object raw, String path) {
        if (!(raw instanceof List<?> values) || values.isEmpty()) {
            throw new IllegalArgumentException("Expected a non-empty list of strings at " + path);
        }
        List<String> strings = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            Object value = values.get(i);
            if (!(value instanceof String text) || text.isBlank()) {
                throw new IllegalArgumentException("Expected a non-empty string at " + path + "[" + i + "]");
            }
            strings.add(text);
        }
        return strings;
    }

    private static Map<String, Object> scenesMap(Object raw, String path) {
        if (raw instanceof Map<?, ?>) return requireMap(raw, path);
        if (!(raw instanceof List<?> sceneList)) {
            throw new IllegalArgumentException("Expected a list of scenes at " + path);
        }
        if (sceneList.isEmpty()) throw new IllegalArgumentException("Expected at least one scene at " + path);

        Map<String, Object> scenes = new LinkedHashMap<>();
        for (int i = 0; i < sceneList.size(); i++) {
            String scenePath = path + "[" + i + "]";
            Map<String, Object> sceneEntry = requireMap(sceneList.get(i), scenePath);
            if (sceneEntry.size() != 1) {
                throw new IllegalArgumentException("Expected a single scene entry at " + scenePath);
            }
            Map.Entry<String, Object> entry = sceneEntry.entrySet().iterator().next();
            if (scenes.containsKey(entry.getKey())) {
                throw new IllegalArgumentException("Duplicate scene id '" + entry.getKey() + "' at " + scenePath);
            }
            scenes.put(entry.getKey(), entry.getValue());
        }
        return scenes;
    }

    private static void validateOptionText(String text, String path) {
        if (text == null) return;
        if (text.isBlank()) throw new IllegalArgumentException("Expected non-empty option text at " + path);
        if (containsMarkup(text)) throw new IllegalArgumentException("Markup is not supported in option text at " + path);
        if (text.indexOf(':') >= 0 || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Option text cannot contain colons or line breaks at " + path);
        }
    }

    private static void addPageAdvanceRule(List<RuleRow> rows, Set<String> ruleIds, String prefix,
                                           String sceneId, int pageNumber, String optionId, String nextTrigger) {
        String choiceId = prefix + ".choice." + slug(sceneId) + ".continue.page." + pageNumber;
        addRow(rows, ruleIds, new RuleRow(choiceId, "DialogOptionSelected",
                "$option == " + optionId, "FireAll " + nextTrigger, "", "", ""));
    }

    private static void validateNextScene(String next, Map<String, ?> scenes, String path) {
        if (next != null && !scenes.containsKey(next)) {
            throw new IllegalArgumentException("Unknown next scene '" + next + "' at " + path);
        }
    }

    private static String pageTrigger(String interactionId, String sceneId, int pageNumber) {
        String trigger = sceneTrigger(interactionId, sceneId);
        return pageNumber == 1 ? trigger : trigger + ".page." + pageNumber;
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
        String encoded = MarkupEncoding.encode(MarkupParser.parse(text));
        return "sms_cAddMarkupText " + encoded;
    }

    private static String resolveSceneReferences(String script, String interactionId, Map<String, SceneSpec> scenes) {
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
        if (raw instanceof List<?> expressions) {
            List<String> conditions = new ArrayList<>();
            for (int i = 0; i < expressions.size(); i++) {
                Object expression = expressions.get(i);
                if (!(expression instanceof String string) || string.isBlank()) {
                    throw new IllegalArgumentException("Expected a non-empty condition string at " + path + "[" + i + "]");
                }
                conditions.add(string.trim());
            }
            return String.join("\n", conditions);
        }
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

    private record SceneSpec(List<String> pages, String continueText, String script, String optionsFrom,
                             List<OptionSpec> options) {}
    private record OptionSpec(String id, String text, String path, Map<String, Object> actions,
                              List<OptionBranch> branches, String shortcut) {}
    private record CompiledOption(String id, String label, String order, String shortcut) {}
    private record OptionBranch(int number, String conditions, Map<String, Object> actions) {}
    private record OptionGroup(String condition, List<CompiledOption> options) {}
    private record RuleRow(String id, String trigger, String conditions, String script, String text, String options, String notes) {}
}