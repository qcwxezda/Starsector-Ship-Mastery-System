package shipmastery.story;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class StoryRulesCompilerTest {
    private StoryRulesCompilerTest() {}

    public static void main(String[] args) throws IOException {
        compilesScenesAndEscapesCsv();
        compilesNucleusSalvageLifecycleRules();
        parsesMarkupAndPreservesLiteralLessThan();
        rejectsMissingSceneTargets();
        rejectsUnrepresentableOptionLabels();
        rejectsSiblingOptionConditions();
        System.out.println("StoryRulesCompilerTest passed");
    }

    private static void compilesScenesAndEscapesCsv() {
        String yaml = """
                interactions:
                  demo:
                    conditions: "$customType == demo score:500"
                    starts:
                      opening:
                        scene: greeting
                        when: "!$global.visited"
                    scenes:
                      greeting:
                        text: |-
                          Welcome, "captain".
                          Choose a path.
                        options:
                          continue:
                            text: Continue
                            next: farewell
                            shortcut: ESC
                          alternate:
                            text: Alternate
                            next: farewell
                          conditional:
                            text: Conditional
                            next.1:
                              when: "$global.routeOne"
                              next: farewell
                            next.2:
                              when: "!$global.routeOne"
                              script: DismissDialog
                      farewell:
                        text: <color=#9BFF00>Goodbye.</color>
                        script: sms_cReturn {{scene.greeting}}
                        options:
                          leave:
                            text: Leave
                            script: DismissDialog
                      ordered:
                        options:
                          first:
                            text: First
                            script: DismissDialog
                          gated:
                            text: Gated
                            next.1:
                              when: "$global.showGated"
                              script: DismissDialog
                          last:
                            text: Last
                            script: DismissDialog
                    handlers:
                      external:
                        trigger: DemoTrigger
                        conditions: "$customType == demo"
                        script: DoSomething
              """;

        String csv = StoryRulesCompiler.compile(yaml);
        check(csv.startsWith("id,trigger,conditions,script,text,options,notes\n"), "CSV header");
        check(csv.contains("sms.demo.open.opening"), "generated entry rule uses dotted namespace");
        check(csv.contains("FireAll sms.demo.scene.greeting"), "start scene trigger");
        check(csv.contains("sms.demo.option.greeting.continue:Continue"), "generated option id uses the dotted namespace");
        check(csv.contains("sms.demo.option.greeting.conditional:Conditional"), "conditional branches share one displayed option id and text");
        check(csv.contains("sms.demo.choice.greeting.conditional.branch.1"), "first branch gets its own selection rule");
        check(csv.contains("sms.demo.choice.greeting.conditional.branch.2"), "second branch gets its own selection rule");
        check(csv.contains("$option == sms.demo.option.greeting.conditional\n$global.routeOne"), "first branch applies its condition when selected");
        check(csv.contains("$option == sms.demo.option.greeting.conditional\n!$global.routeOne"), "second branch applies its condition when selected");
        check(csv.contains("sms.demo.option.greeting.continue:Continue\nsms.demo.option.greeting.alternate:Alternate"),
                "unconditional options share a multiline CSV field");
        check(csv.contains("SetShortcut sms.demo.option.greeting.continue \"\"ESCAPE\"\""), "escape shortcut command");
        check(csv.contains("Welcome, \"\"captain\"\"."), "quoted text escaped for CSV");
        check(csv.contains("FireAll sms.demo.scene.farewell"), "scene transition trigger");
        check(csv.contains("sms_cReturn sms.demo.scene.greeting"), "scene reference in script");
        String markup = "<color=#9BFF00>Goodbye.</color>";
        String encodedMarkup = StoryMarkupEncoding.encode(markup);
        check(encodedMarkup.matches("[0-9a-f]+"), "markup command argument uses tokenizer-safe characters");
        check(StoryMarkupEncoding.decode(encodedMarkup).equals(markup), "markup payload round-trips");
        check(csv.contains("sms_cAddMarkupText " + encodedMarkup), "markup is routed through renderer command");
        check(!csv.contains("<color="), "markup does not leak into rules CSV");
        check(!csv.contains("sms_story_"), "legacy rule prefix is removed");
        check(!csv.contains("sms_demo_option_"), "underscore option-id fallback is removed");
        check(csv.contains("sms.demo.scene.greeting\",,,\n"), "empty fields are unquoted");
        int orderedScene = csv.indexOf("\"sms.demo.scene.ordered\"");
        int conditionalOptions = csv.indexOf("\"sms.demo.scene.ordered.options.1\"");
        int trailingOptions = csv.indexOf("\"sms.demo.scene.ordered.options.2\"");
        check(orderedScene >= 0 && orderedScene < conditionalOptions && conditionalOptions < trailingOptions,
                "option groups retain the source order around conditional options");
        check(csv.contains("sms.demo.handler.external"), "interaction handler compiles as a namespaced rule");
        check(csv.contains("DemoTrigger") && csv.contains("DoSomething"), "custom trigger handler is retained");
        check(!csv.contains("{{scene:"), "symbolic scene references resolved");
    }

    private static void compilesNucleusSalvageLifecycleRules() throws IOException {
        String yaml = Files.readString(Path.of("data", "campaign", "story_rules.yaml"));
        String csv = StoryRulesCompiler.compile(yaml);
        String generatedCsv = Files.readString(Path.of("data", "campaign", "generated_rules.csv"));
        check(generatedCsv.equals(csv), "generated rules CSV matches the current YAML compiler output");

        String elevationError = "<color=#FF6400>Error: This command could not be completed</color>\nReason: Insufficient elevation";
        check(csv.contains("sms_cAddMarkupText " + StoryMarkupEncoding.encode(elevationError)),
                "elevation error markup uses a single tokenizer-safe argument");

        check(!csv.contains("sms_tNucleusSalvageNoDefender"), "no legacy salvage trigger reference");
        check(!csv.contains("sms_story_"), "legacy generated prefix is absent");
        check(!csv.contains("\"sms:"), "generated rule IDs use dots, not colons");
        check(csv.contains("sms.sms_station_nucleus.option.firstcontact.continue:Continue"),
                "nucleus option IDs use dotted separators");
        check(csv.contains("sms.sms_station_nucleus.handler.salvageafterdefenders"),
                "nucleus external trigger handler is interaction-scoped");
        check(csv.contains("sms.sms_station_nucleus.handler.postsalvage"),
                "nucleus post-salvage handler is interaction-scoped");
        check(csv.contains("BeatDefendersContinue"), "defender victory trigger is migrated");
        check(csv.contains("$salvageLeaveText = Leave"), "salvage leave label is set");
        check(csv.contains("SalvageEntity showCost"), "salvage assessment uses stock command");
        check(csv.contains("FireAll PopulateSalvageOptions2"), "stock salvage options are populated");
        check(csv.contains("PostSalvagePerform"), "post-salvage trigger is migrated");
        check(csv.contains("$sms_NucleusSalvaged = true"), "salvage completion flag is recorded");
        check(csv.contains("!$sms_NucleusSalvaged"), "salvage option checks the local flag");
        check(!csv.contains("$entity.sms_NucleusSalvaged"), "salvage flag uses consistent memory scope");
    }

    private static void parsesMarkupAndPreservesLiteralLessThan() {
        StoryMarkupParser.ParsedText parsed = StoryMarkupParser.parse("Use < as text, then <color=#FF6400>highlight</color>.");
        check(parsed.text().equals("Use < as text, then highlight."), "literal less-than is preserved");
        check(parsed.highlights().size() == 1, "valid color markup is still highlighted");
        check(parsed.highlights().get(0).color().getRGB() == 0xffff6400, "negative highlight hex color is retained exactly");

        StoryMarkupParser.ParsedText trailing = StoryMarkupParser.parse("Trailing delimiter <");
        check(trailing.text().equals("Trailing delimiter <"), "unclosed angle delimiter is rendered literally");
    }

    private static void rejectsMissingSceneTargets() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      opening:
                        scene: missing
                    scenes:
                      greeting:
                        text: Hello.
                """;
        expectFailure(yaml, "Unknown start scene");
    }

    private static void rejectsUnrepresentableOptionLabels() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      opening:
                        scene: greeting
                    scenes:
                      greeting:
                        options:
                          malformed:
                            text: "Text: with colon"
                            script: DismissDialog
                """;
        expectFailure(yaml, "cannot contain colons");
    }

    private static void rejectsSiblingOptionConditions() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      opening:
                        scene: greeting
                    scenes:
                      greeting:
                        options:
                          malformed:
                            text: Conditional
                            when: "$global.visible"
                            next: greeting
                """;
        expectFailure(yaml, "Unsupported field 'when'");
    }

    private static void expectFailure(String yaml, String expectedMessage) {
        try {
            StoryRulesCompiler.compile(yaml);
            throw new AssertionError("Expected compiler failure containing: " + expectedMessage);
        } catch (IllegalArgumentException e) {
            check(e.getMessage().contains(expectedMessage), "failure message: " + e.getMessage());
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}