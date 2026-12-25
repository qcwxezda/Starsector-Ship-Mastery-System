package rulescompiler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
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
    private static final Pattern SCENE_REFERENCE = Pattern.compile("\\{\\{([^{}]+)}}");
    private static final Pattern MARKUP_TAG = Pattern.compile("</?[A-Za-z][A-Za-z0-9]*(?:\\s*=[^<>]*|\\s+[^<>]*)?\\s*/?>");
    private static final Pattern TOKEN_WORD = Pattern.compile("[A-Za-z][A-Za-z0-9_.-]*");

    private Compiler() {}

    public static void main(String[] args) throws IOException {
        Path input = null;
        Path output = null;
        boolean debugTokens = false;
        for (String arg : args) {
            if ("--debug".equals(arg)) {
                debugTokens = true;
            } else if (arg.startsWith("--debug=")) {
                String value = arg.substring("--debug=".length());
                if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                    throw new IllegalArgumentException("Expected --debug=true or --debug=false");
                }
                debugTokens = Boolean.parseBoolean(value);
            } else if (input == null) {
                input = Path.of(arg);
            } else if (output == null) {
                output = Path.of(arg);
            } else {
                throw new IllegalArgumentException("Unexpected compiler argument: " + arg);
            }
        }
        if (input == null) input = Path.of("data/campaign/rules.yaml");
        if (output == null) output = input.resolveSibling("rules.csv");
        String csv = compile(Files.readString(input, StandardCharsets.UTF_8), debugTokens);
        Files.writeString(output, csv, StandardCharsets.UTF_8);
        System.out.println("Compiled " + input + " to " + output + " (debug tokens: " + debugTokens + ")");
    }

    public static String compile(String yaml) {
        return compile(yaml, false);
    }

    public static String compile(String yaml, boolean debugTokens) {
        Map<String, Object> root = YamlReader.parse(yaml);
        onlyKeys(root, Set.of("interactions", "rawRules"), "story rules");
        List<RuleRow> rows = new ArrayList<>();
        Set<String> ruleIds = new LinkedHashSet<>();
        TokenRepository tokens = new TokenRepository(debugTokens, root);

        Map<String, Object> interactions = optionalMap(root.get("interactions"), "interactions");
        for (Map.Entry<String, Object> interactionEntry : interactions.entrySet()) {
            compileInteraction(interactionEntry.getKey(), interactionEntry.getValue(), rows, ruleIds,
                    tokens, interactions);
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

    private static void compileInteraction(String id, Object raw, List<RuleRow> rows, Set<String> ruleIds,
                                            TokenRepository tokens, Map<String, Object> interactions) {
        validateIdentifier(id, "interactions");
        String path = "interactions." + id;
        Map<String, Object> interaction = requireMap(raw, path);
        onlyKeys(interaction, Set.of("trigger", "condition", "script", "optionSets", "starts", "scenes", "handlers"), path);
        String trigger = optionalString(interaction, "trigger", path);
        if (trigger == null) trigger = "OpenInteractionDialog";
        String conditions = optionalString(interaction, "condition", path);
        String interactionScript = optionalString(interaction, "script", path);
        Map<String, Object> rawScenes = optionalMap(interaction.get("scenes"), path + ".scenes");
        Map<String, Object> rawOptionSets = optionalMap(interaction.get("optionSets"), path + ".optionSets");
        Map<String, List<OptionSpec>> optionSets = new LinkedHashMap<>();
        for (Map.Entry<String, Object> optionSet : rawOptionSets.entrySet()) {
            if (optionSet.getKey().contains(",")) {
                throw new IllegalArgumentException("Option set IDs cannot contain commas at " + path + ".optionSets");
            }
            validateIdentifier(optionSet.getKey(), path + ".optionSets");
            optionSets.put(optionSet.getKey(), parseOptions(optionSet.getValue(),
                    path + ".optionSets." + optionSet.getKey(), rawScenes));
        }
        Map<String, Object> handlers = optionalMap(interaction.get("handlers"), path + ".handlers");
        if (rawScenes.isEmpty() && handlers.isEmpty()) {
            throw new IllegalArgumentException("Expected at least one scene or handler at " + path);
        }
        Map<String, Object> starts;
        if (interaction.containsKey("starts")) {
            if (rawScenes.isEmpty()) {
                throw new IllegalArgumentException("Starts require at least one scene at " + path + ".scenes");
            }
            starts = requireMap(interaction.get("starts"), path + ".starts");
            if (starts.isEmpty()) throw new IllegalArgumentException("Expected at least one start at " + path + ".starts");
        } else if (!rawScenes.isEmpty()) {
            starts = new LinkedHashMap<>();
            String firstScene = alphabeticalEntries(rawScenes).get(0).getKey();
            starts.put(firstScene, null);
        } else {
            starts = new LinkedHashMap<>();
        }

        Map<String, SceneSpec> scenes = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : alphabeticalEntries(rawScenes)) {
            validateIdentifier(entry.getKey(), path + ".scenes");
            String scenePath = path + ".scenes." + entry.getKey();
            Map<String, Object> scene = requireMap(entry.getValue(), scenePath);
            onlyKeys(scene, Set.of("text", "variants", "continue", "script", "goto",
                    "on", "optionSets", "options"), scenePath);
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
            String gotoScene = optionalString(scene, "goto", scenePath);
            validateNextScene(gotoScene, rawScenes, scenePath + ".goto");
            EventSpec event = parseEvent(scene.get("on"), scenePath + ".on");
            List<String> optionSetNames = optionSetReferences(scene.get("optionSets"), scenePath + ".optionSets");
            List<OptionSpec> options = parseOptions(scene.get("options"), scenePath + ".options", rawScenes);
            List<OptionSpec> allOptions = new ArrayList<>();
            Set<String> allOptionIds = new LinkedHashSet<>();
            addOptions(allOptions, allOptionIds, options, scenePath + ".options");
            for (String optionSetName : optionSetNames) {
                List<OptionSpec> optionSet = optionSets.get(optionSetName);
                if (optionSet == null) {
                    throw new IllegalArgumentException("Unknown option set '" + optionSetName + "' at " + scenePath + ".optionSets");
                }
                addOptions(allOptions, allOptionIds, optionSet, scenePath + ".optionSets");
            }
            scenes.put(entry.getKey(), new SceneSpec(pages, continueText, script, gotoScene, event, allOptions));
        }

        String prefix = interactionPrefix(id);
        for (Map.Entry<String, Object> startEntry : alphabeticalEntries(starts)) {
            String sceneId = startEntry.getKey();
            validateIdentifier(sceneId, path + ".starts");
            String startPath = path + ".starts." + sceneId;
            if (!scenes.containsKey(sceneId)) {
                throw new IllegalArgumentException("Start key must exactly match a scene name; unknown scene '" + sceneId + "' at " + startPath);
            }
            Map<String, Object> start = parseStart(startEntry.getValue(), startPath);
            String startConditions = combine(conditions, condition(start.get("condition"), startPath + ".condition"));
            String script = appendScript(resolveSceneReferences(interactionScript, id, scenes, interactions, tokens),
                    resolveSceneReferences(optionalString(start, "script", startPath), id, scenes, interactions, tokens));
            script = appendScript(script, "FireAll " + sceneTrigger(id, sceneId, tokens));
            addRow(rows, ruleIds, new RuleRow(tokens.name(prefix + ".open." + slug(startEntry.getKey())), trigger,
                    startConditions, script, "", "", ""));
        }

        for (Map.Entry<String, SceneSpec> sceneEntry : alphabeticalEntries(scenes)) {
            EventSpec event = sceneEntry.getValue().event;
            if (event != null) {
                addRow(rows, ruleIds, new RuleRow(tokens.name(prefix + ".event." + slug(sceneEntry.getKey())), event.trigger,
                        event.condition, event.fire + " " + sceneTrigger(id, sceneEntry.getKey(), tokens), "", "", ""));
            }
        }

        for (Map.Entry<String, SceneSpec> sceneEntry : alphabeticalEntries(scenes)) {
            String sceneId = sceneEntry.getKey();
            SceneSpec scene = sceneEntry.getValue();
            for (int pageIndex = 0; pageIndex < scene.pages.size(); pageIndex++) {
                boolean firstPage = pageIndex == 0;
                boolean lastPage = pageIndex == scene.pages.size() - 1;
                String triggerForPage = pageTrigger(id, sceneId, pageIndex + 1, tokens);
                String bodyScript = firstPage
                        ? resolveSceneReferences(scene.script, id, scenes, interactions, tokens) : "";
                if (lastPage && scene.gotoScene != null) {
                    bodyScript = appendScript(bodyScript,
                            "FireAll " + sceneTrigger(id, scene.gotoScene, tokens));
                }
                String text = scene.pages.get(pageIndex);
                if (containsMarkup(text)) {
                    bodyScript = prependScript(markupCommand(text), bodyScript);
                    text = "";
                }

                List<OptionGroup> optionGroups = new ArrayList<>();
                if (!lastPage) {
                    String optionId = tokens.name(optionTriggerName(id, sceneId,
                            scene.continueText + " page " + (pageIndex + 1)));
                    CompiledOption nextPage = new CompiledOption(optionId, scene.continueText, "", null);
                    addPageAdvanceRule(rows, ruleIds, prefix, sceneId, pageIndex + 1, optionId,
                            pageTrigger(id, sceneId, pageIndex + 2, tokens), scene.continueText, tokens);
                    optionGroups.add(new OptionGroup("", new ArrayList<>(List.of(nextPage))));
                } else {
                    for (OptionSpec option : scene.options) {
                        boolean hasExplicitId = option.actions.containsKey("id");
                        String optionId = hasExplicitId ? option.id
                                : tokens.name(optionTriggerName(id, sceneId, option.text));
                        String order = option.actions.containsKey("order")
                                ? formatOrder(parseOrder(option.actions.get("order"), option.path + ".order")) + ":" : "";
                        CompiledOption compiled = new CompiledOption(optionId, option.text, order, option.shortcut);
                        addOptionGroup(optionGroups, option.visibility, compiled);
                        if (option.cases.isEmpty() && option.hasAction) {
                            addChoiceRule(rows, ruleIds, prefix, id, scenes, interactions, sceneId, option.text,
                                    optionId, option.path, option.actions, "", null, tokens);
                        } else {
                            for (OptionCase choiceCase : option.cases) {
                                addChoiceRule(rows, ruleIds, prefix, id, scenes, interactions, sceneId, option.text,
                                        optionId, option.path + ".cases." + choiceCase.number, choiceCase.actions,
                                        choiceCase.conditions, choiceCase.number, tokens);
                            }
                        }
                    }
                }

                List<CompiledOption> initialOptions = !optionGroups.isEmpty() && optionGroups.get(0).condition.isEmpty()
                        ? optionGroups.remove(0).options : null;
                List<String> optionLines = new ArrayList<>();
                if (initialOptions != null) {
                    addOptionLines(initialOptions, optionLines);
                    bodyScript = appendScript(bodyScript, shortcutScript(initialOptions));
                }
                String ruleId = tokens.name(prefix + ".scene." + slug(sceneId)
                        + (pageIndex == 0 ? "" : ".page." + (pageIndex + 1)));
                addRow(rows, ruleIds, new RuleRow(ruleId, triggerForPage, "", bodyScript,
                        text, String.join("\n", optionLines), ""));

                int optionGroup = 0;
                for (OptionGroup group : optionGroups) {
                    List<String> groupLines = new ArrayList<>();
                    addOptionLines(group.options, groupLines);
                    addRow(rows, ruleIds, new RuleRow(tokens.name(prefix + ".scene." + slug(sceneId)
                            + (pageIndex == 0 ? "" : ".page." + (pageIndex + 1)) + ".options." + ++optionGroup),
                            triggerForPage, group.condition, shortcutScript(group.options),
                            "", String.join("\n", groupLines), ""));
                }
            }
        }

        for (Map.Entry<String, Object> handlerEntry : handlers.entrySet()) {
            validateIdentifier(handlerEntry.getKey(), path + ".handlers");
            String handlerPath = path + ".handlers." + handlerEntry.getKey();
            Map<String, Object> handler = requireMap(handlerEntry.getValue(), handlerPath);
            onlyKeys(handler, Set.of("trigger", "condition", "script", "text", "options", "notes"), handlerPath);
            String script = resolveSceneReferences(optionalString(handler, "script", handlerPath),
                    id, scenes, interactions, tokens);
            String text = optionalString(handler, "text", handlerPath);
            if (containsMarkup(text)) {
                script = prependScript(markupCommand(text), script);
                text = "";
            }
            addRow(rows, ruleIds, new RuleRow(tokens.name(prefix + ".handler." + slug(handlerEntry.getKey())),
                    requiredString(handler, "trigger", handlerPath),
                    optionalString(handler, "condition", handlerPath),
                    script,
                    text,
                    optionalString(handler, "options", handlerPath),
                    optionalString(handler, "notes", handlerPath)));
        }
    }

    private static Map<String, Object> parseStart(Object raw, String path) {
        Map<String, Object> fields = new LinkedHashMap<>();
        if (raw == null) return fields;
        if (raw instanceof String expression) {
            if (expression.isBlank()) return fields;
            fields.put("condition", expression);
            return fields;
        }
        if (!(raw instanceof List<?> entries)) {
            throw new IllegalArgumentException("Expected a condition or ordered field list at " + path);
        }
        for (int i = 0; i < entries.size(); i++) {
            String fieldPath = path + "[" + i + "]";
            Map<String, Object> entry = requireMap(entries.get(i), fieldPath);
            if (entry.size() != 1) {
                throw new IllegalArgumentException("Expected one start field per list item at " + fieldPath);
            }
            onlyKeys(entry, Set.of("condition", "script"), fieldPath);
            Map.Entry<String, Object> field = entry.entrySet().iterator().next();
            if (fields.containsKey(field.getKey())) {
                throw new IllegalArgumentException("Duplicate start field '" + field.getKey() + "' at " + path);
            }
            if ("condition".equals(field.getKey())) {
                if (field.getValue() == null || condition(field.getValue(), fieldPath + ".condition").isBlank()) {
                    throw new IllegalArgumentException("Expected a non-empty start condition at " + fieldPath);
                }
            } else {
                requiredString(entry, field.getKey(), fieldPath);
            }
            fields.put(field.getKey(), field.getValue());
        }
        return fields;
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
                                      Map<String, Object> interactions,
                                      String sceneId, String optionText, String optionId, String actionPath,
                                      Map<String, Object> action, String caseConditions, Integer caseNumber,
                                      TokenRepository tokens) {
        String selectionScript = resolveSceneReferences(optionalString(action, "script", actionPath),
                interactionId, scenes, interactions, tokens);
        String gotoScene = optionalString(action, "goto", actionPath);
        if (gotoScene != null) selectionScript = appendScript(selectionScript,
                "FireAll " + sceneTrigger(interactionId, gotoScene, tokens));
        String selectionText = optionalString(action, "response", actionPath);
        if (containsMarkup(selectionText)) {
            selectionScript = prependScript(markupCommand(selectionText), selectionScript);
            selectionText = "";
        }
        String selectionOptions = optionalString(action, "options", actionPath);
        String choiceName = prefix + ".choice." + slug(sceneId) + "." + slug(optionText);
        if (caseNumber != null) choiceName += ".case." + caseNumber;
        String choiceId = tokens.name(choiceName);
        addRow(rows, ruleIds, new RuleRow(choiceId, "DialogOptionSelected",
                combine("$option == " + optionId, caseConditions), selectionScript,
                selectionText == null ? "" : selectionText,
                selectionOptions == null ? "" : selectionOptions, ""));
    }

    private static EventSpec parseEvent(Object raw, String path) {
        if (raw == null) return null;
        Map<String, Object> event = requireMap(raw, path);
        onlyKeys(event, Set.of("trigger", "condition", "fire"), path);
        String fire = optionalString(event, "fire", path);
        if (fire == null) fire = "FireAll";
        if (!"FireAll".equals(fire) && !"FireBest".equals(fire)) {
            throw new IllegalArgumentException("Expected FireAll or FireBest at " + path + ".fire");
        }
        return new EventSpec(requiredString(event, "trigger", path),
                condition(event.get("condition"), path + ".condition"), fire);
    }

    private static void addOptions(List<OptionSpec> target, Set<String> ids,
                                   List<OptionSpec> source, String path) {
        for (OptionSpec option : source) {
            if (!ids.add(option.id)) {
                throw new IllegalArgumentException("Duplicate option id '" + option.id + "' at " + path);
            }
            target.add(option);
        }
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
            onlyKeys(action, Set.of("id", "condition", "cases", "goto", "script", "response", "options", "shortcut", "order"), optionPath);

            String explicitOptionId = optionalString(action, "id", optionPath);
            boolean hasExplicitId = explicitOptionId != null;
            String optionId = explicitOptionId == null ? slug(label) : explicitOptionId;
            validateIdentifier(optionId, optionPath + ".id");
            if (!optionIds.add(optionId)) {
                throw new IllegalArgumentException("Duplicate option id '" + optionId + "' at " + path);
            }

            String visibility = condition(action.get("condition"), optionPath + ".condition");
            String next = optionalString(action, "goto", optionPath);
            List<OptionCase> cases = new ArrayList<>();
            if (action.containsKey("cases")) {
                if (action.containsKey("goto") || action.containsKey("script") || action.containsKey("response") || action.containsKey("options")) {
                    throw new IllegalArgumentException("Cases cannot be combined with option-level goto, script, response, or options at " + optionPath);
                }
                Object rawCases = action.get("cases");
                if (!(rawCases instanceof List<?> caseList)) {
                    throw new IllegalArgumentException("Expected an ordered list of cases at " + optionPath + ".cases");
                }
                if (caseList.isEmpty()) throw new IllegalArgumentException("Expected at least one case at " + optionPath + ".cases");
                Set<String> caseConditions = new LinkedHashSet<>();
                for (int caseIndex = 0; caseIndex < caseList.size(); caseIndex++) {
                    String casePath = optionPath + ".cases[" + caseIndex + "]";
                    Map<String, Object> choiceCase = requireMap(caseList.get(caseIndex), casePath);
                    onlyKeys(choiceCase, Set.of("condition", "goto", "script", "response", "options"), casePath);
                    String caseCondition = condition(choiceCase.get("condition"), casePath + ".condition");
                    if (caseCondition.isBlank()) {
                        throw new IllegalArgumentException("Conditional case requires condition at " + casePath);
                    }
                    if (!caseConditions.add(caseCondition)) {
                        throw new IllegalArgumentException("Cases cannot repeat the same condition at " + casePath);
                    }

                    Map<String, Object> caseAction = new LinkedHashMap<>(choiceCase);
                    caseAction.remove("condition");
                    String caseScene = optionalString(caseAction, "goto", casePath);
                    if (caseScene != null) validateNextScene(caseScene, scenes, casePath);
                    if (caseAction.isEmpty()) {
                        throw new IllegalArgumentException("Case must define goto, script, response, or options at " + casePath);
                    }
                    cases.add(new OptionCase(caseIndex + 1, caseCondition, caseAction));
                }
            } else if (next != null) {
                validateNextScene(next, scenes, optionPath);
            }

            String script = optionalString(action, "script", optionPath);
            optionalString(action, "response", optionPath);
            boolean hasAction = next != null || script != null || action.containsKey("response")
                    || action.containsKey("options") || !cases.isEmpty();
            String shortcut = normalizeShortcut(optionalString(action, "shortcut", optionPath), optionPath);
            if (!hasExplicitId && !hasAction) {
                throw new IllegalArgumentException("Option must define goto, script, response, options, or cases at " + optionPath);
            }
            if (action.containsKey("order")) parseOrder(action.get("order"), optionPath + ".order");
            options.add(new OptionSpec(optionId, label, optionPath, action, cases, shortcut, visibility, hasAction));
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

    private static List<String> optionSetReferences(Object raw, String path) {
        if (raw == null) return List.of();
        if (raw instanceof String value) {
            return splitOptionSetReferences(value, path);
        }
        if (!(raw instanceof List<?> values)) {
            throw new IllegalArgumentException("Expected option-set names or an ordered list of names at " + path);
        }
        List<String> result = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            Object value = values.get(i);
            if (!(value instanceof String string)) {
                throw new IllegalArgumentException("Expected a non-empty name at " + path + "[" + i + "]");
            }
            result.addAll(splitOptionSetReferences(string, path + "[" + i + "]"));
        }
        return result;
    }

    private static List<String> splitOptionSetReferences(String value, String path) {
        String[] parts = value.split(",", -1);
        List<String> result = new ArrayList<>(parts.length);
        for (String part : parts) {
            String name = part.trim();
            if (name.isEmpty()) throw new IllegalArgumentException("Expected a non-empty option-set name at " + path);
            validateIdentifier(name, path);
            result.add(name);
        }
        return result;
    }

    private static <T> List<Map.Entry<String, T>> alphabeticalEntries(Map<String, T> map) {
        List<Map.Entry<String, T>> entries = new ArrayList<>(map.entrySet());
        entries.sort(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder())));
        return entries;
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
                                           String sceneId, int pageNumber, String optionId, String nextTrigger,
                                           String continueText, TokenRepository tokens) {
        String choiceId = tokens.name(prefix + ".choice." + slug(sceneId) + "."
                + slug(continueText) + ".page." + pageNumber);
        addRow(rows, ruleIds, new RuleRow(choiceId, "DialogOptionSelected",
                "$option == " + optionId, "FireAll " + nextTrigger, "", "", ""));
    }

    private static void validateNextScene(String next, Map<String, ?> scenes, String path) {
        if (next != null && !scenes.containsKey(next)) {
            throw new IllegalArgumentException("Unknown next scene '" + next + "' at " + path);
        }
    }

    private static String pageTrigger(String interactionId, String sceneId, int pageNumber,
                                      TokenRepository tokens) {
        String trigger = interactionPrefix(interactionId) + ".scene." + slug(sceneId);
        return tokens.name(pageNumber == 1 ? trigger : trigger + ".page." + pageNumber);
    }

    private static String shortcutScript(List<CompiledOption> options) {
        List<String> commands = new ArrayList<>();
        for (CompiledOption option : options) {
            if (option.shortcut != null) commands.add("SetShortcut " + option.id + " \"" + option.shortcut + "\"");
        }
        return String.join("\n", commands);
    }

    private static String normalizeShortcut(String shortcut, String path) {
        if (shortcut == null) return null;
        String normalized = shortcut.toUpperCase(Locale.ROOT);
        if (normalized.length() == 1 && ((normalized.charAt(0) >= 'A' && normalized.charAt(0) <= 'Z')
                || (normalized.charAt(0) >= '0' && normalized.charAt(0) <= '9'))) {
            return normalized;
        }
        return switch (normalized) {
            case "ESC", "ESCAPE" -> "ESCAPE";
            case "SPACE" -> "SPACE";
            case "ENTER" -> "RETURN";
            default -> throw new IllegalArgumentException("Unsupported shortcut '" + shortcut + "' at " + path
                    + "; use one ASCII letter/digit, ESC, SPACE, or ENTER");
        };
    }

    private static String sceneTrigger(String interactionId, String sceneId, TokenRepository tokens) {
        return tokens.name(interactionPrefix(interactionId) + ".scene." + slug(sceneId));
    }

    private static String optionTriggerName(String interactionId, String sceneId, String optionText) {
        return interactionPrefix(interactionId) + ".option." + slug(sceneId) + "." + slug(optionText);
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

    private static String resolveSceneReferences(String script, String interactionId,
                                                 Map<String, SceneSpec> scenes, Map<String, Object> interactions,
                                                 TokenRepository tokens) {
        if (script == null) return "";
        Matcher matcher = SCENE_REFERENCE.matcher(script);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String reference = matcher.group(1).trim();
            String[] parts = reference.split("\\.", -1);
            String targetInteractionId;
            String sceneId;
            if (parts.length == 1) {
                targetInteractionId = interactionId;
                sceneId = parts[0];
                validateIdentifier(sceneId, "scene reference");
                if (!scenes.containsKey(sceneId)) {
                    throw new IllegalArgumentException("Unknown scene reference '" + reference
                            + "' in interaction '" + interactionId + "'");
                }
            } else if (parts.length == 4 && parts[0].equals("interactions") && parts[2].equals("scenes")) {
                targetInteractionId = parts[1];
                sceneId = parts[3];
                validateIdentifier(targetInteractionId, "scene reference");
                validateIdentifier(sceneId, "scene reference");
                Object rawTarget = interactions.get(targetInteractionId);
                if (rawTarget == null) {
                    throw new IllegalArgumentException("Unknown interaction in scene reference '" + reference + "'");
                }
                Map<String, Object> target = requireMap(rawTarget, "interactions." + targetInteractionId);
                Map<String, Object> targetScenes = optionalMap(target.get("scenes"),
                        "interactions." + targetInteractionId + ".scenes");
                if (!targetScenes.containsKey(sceneId)) {
                    throw new IllegalArgumentException("Unknown scene in scene reference '" + reference + "'");
                }
            } else {
                throw new IllegalArgumentException("Invalid scene reference '{{" + reference
                        + "}}'; use {{sceneId}} or {{interactions.interactionId.scenes.sceneId}}");
            }
            matcher.appendReplacement(result,
                    Matcher.quoteReplacement(sceneTrigger(targetInteractionId, sceneId, tokens)));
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
        return appendScript(first, second);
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

    private static final class TokenRepository {
        private final boolean debug;
        private final Map<String, String> mappings = new LinkedHashMap<>();
        private final Set<String> usedNames = new LinkedHashSet<>();
        private int nextName;

        private TokenRepository(boolean debug, Object source) {
            this.debug = debug;
            reserveSourceTokens(source);
        }

        private String name(String fullName) {
            if (debug) return fullName;
            String existing = mappings.get(fullName);
            if (existing != null) return existing;
            String shortName;
            do {
                shortName = "sms." + nextName++;
            } while (!usedNames.add(shortName));
            mappings.put(fullName, shortName);
            return shortName;
        }

        private void reserveSourceTokens(Object value) {
            if (value instanceof String string) {
                Matcher matcher = TOKEN_WORD.matcher(string);
                while (matcher.find()) usedNames.add(matcher.group());
            } else if (value instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    reserveSourceTokens(entry.getKey());
                    reserveSourceTokens(entry.getValue());
                }
            } else if (value instanceof Iterable<?> values) {
                for (Object item : values) reserveSourceTokens(item);
            }
        }
    }

    private record SceneSpec(List<String> pages, String continueText, String script, String gotoScene, EventSpec event,
                             List<OptionSpec> options) {}
    private record OptionSpec(String id, String text, String path, Map<String, Object> actions,
                              List<OptionCase> cases, String shortcut, String visibility, boolean hasAction) {}
    private record CompiledOption(String id, String label, String order, String shortcut) {}
    private record OptionCase(int number, String conditions, Map<String, Object> actions) {}
    private record EventSpec(String trigger, String condition, String fire) {}
    private record OptionGroup(String condition, List<CompiledOption> options) {}
    private record RuleRow(String id, String trigger, String conditions, String script, String text, String options, String notes) {}
}