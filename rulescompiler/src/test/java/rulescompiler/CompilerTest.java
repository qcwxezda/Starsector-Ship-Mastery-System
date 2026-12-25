package rulescompiler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CompilerTest {
    private CompilerTest() {}

    public static void main(String[] args) throws IOException {
        compilesArrayOptionsPagedTextAndVariants();
        compilesAlphabeticalMapsWithoutChangingScores();
        compilesHandlerOnlyInteractions();
        compilesEventBoundScenesAndSharedStartScripts();
        compilesOptionSetsVisibilityAndCases();
        compilesDebugGeneratedOptionIdsFromText();
        compilesCompactTokenMapping();
        compilesExplicitIdsWithGeneratedActions();
        rejectsInvalidSceneEventsAndOptionSetReferences();
        resolvesYamlAliasesForReusableOptionActions();
        compilesScenesAndEscapesCsv();
        compilesKeyboardShortcuts();
        compilesExplicitIdsWithoutGeneratedChoiceRules();
        compilesRawRulesWithoutChangingStockFields();
        parsesMarkupAndPreservesLiteralLessThan();
        parsesFontAndItalicMarkup();
        rejectsMalformedMarkup();
        keepsPlainScalarsAsStrings();
        compilesProjectCampaignRules();
        compilesMapFormStarts();
        rejectsDuplicateStartIdsInLists();
        preservesOverlappingStartConditions();
        rejectsDuplicateSceneIdsInLists();
        rejectsMissingSceneTargets();
        rejectsUnrepresentableOptionLabels();
        rejectsDeprecatedSchemaKeys();
        rejectsDuplicateYamlKeys();
        System.out.println("CompilerTest passed");
    }

    private static void compilesArrayOptionsPagedTextAndVariants() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: greeting
                    scenes:
                      greeting:
                        text:
                          - First paragraph.
                          - Second paragraph.
                        continue: Continue
                        options:
                          - Leave:
                              script: DismissDialog
                              shortcut: ESC
                          - "Check status":
                              condition: $global.showStatus
                              cases:
                                - condition:
                                    - "$global.routeOne"
                                    - "!$global.locked"
                                  goto: farewell
                                - condition: "!$global.routeOne"
                                  script: DismissDialog
                      farewell:
                        variants:
                          - "First possible response."
                          - "Second possible response."
                        options: []
                """;

        String csv = compileDebug(yaml);
        check(csv.contains("\"sms.demo.scene.greeting\",\"sms.demo.scene.greeting\",,,\"First paragraph.\",\"sms.demo.option.greeting.continue_page_1:Continue\""),
                "first page gets the generated Continue option");
        check(csv.contains("sms.demo.option.greeting.continue_page_1:Continue"), "generated page option ID is deterministic");
        check(csv.contains("sms.demo.scene.greeting.page.2"), "later page gets its own generated trigger");
        check(csv.contains("\"Second paragraph.\""), "later page text is preserved");
        check(csv.contains("sms.demo.choice.greeting.continue.page.1"), "generated page choice advances to the next page");
        check(csv.contains("sms.demo.option.greeting.leave:Leave"), "debug option IDs include the option text");
        check(csv.contains("sms.demo.option.greeting.check_status:Check status"), "debug option IDs are human-readable");
        check(csv.contains("$option == sms.demo.option.greeting.check_status\n$global.routeOne\n!$global.locked"),
                "case conditions accept YAML arrays");
        check(csv.contains("First possible response.\nOR\nSecond possible response."),
                "text variants compile to native OR separators");
    }

    private static void compilesAlphabeticalMapsWithoutChangingScores() {
        String yaml = """
                interactions:
                  demo:
                    scenes:
                      greeting:
                        text: Hello.
                        options:
                          - Continue: farewell
                      farewell:
                        text: Goodbye.
                        options:
                          - Leave:
                              script: DismissDialog
                """;

        String csv = compileDebug(yaml);
        check(csv.contains("\"sms.demo.open.farewell\",\"OpenInteractionDialog\",,\"FireAll sms.demo.scene.farewell\""),
                "the alphabetically first scene is used as the default start");
        check(csv.indexOf("\"sms.demo.scene.farewell\",\"sms.demo.scene.farewell\"")
                        < csv.indexOf("\"sms.demo.scene.greeting\",\"sms.demo.scene.greeting\""),
                "scene rows are emitted alphabetically, independent of YAML map order");
        check(csv.contains("FireAll sms.demo.scene.farewell"), "scene destinations resolve with map-form scenes");

        String explicitStarts = """
                interactions:
                  demo:
                    condition: "$global.base score:10"
                    starts:
                      selected:
                        scene: farewell
                        condition: "$global.shared score:7"
                      fallback:
                        scene: greeting
                        condition: "$global.shared score:3"
                    scenes:
                      greeting: {}
                      farewell: {}
                """;
        String explicitCsv = compileDebug(explicitStarts);
        check(explicitCsv.contains("sms.demo.open.selected"), "explicit map-form starts compile");
        check(explicitCsv.indexOf("sms.demo.open.fallback") < explicitCsv.indexOf("sms.demo.open.selected"),
                "start rules are emitted alphabetically, independent of YAML map order");
        check(explicitCsv.contains("$global.base score:10\n$global.shared score:3")
                        && explicitCsv.contains("$global.base score:10\n$global.shared score:7"),
                "compiler preserves authored native scores without adjusting them for ordering");
        check(!explicitCsv.contains("$global.shared score:4") && !explicitCsv.contains("$global.shared score:8"),
                "alphabetical rule ordering does not inject condition scores");
        check(!explicitCsv.contains("sms.demo.open.greeting"), "explicit starts suppress the inferred default start");
    }

    private static void compilesHandlerOnlyInteractions() {
        String yaml = """
                interactions:
                  sms_campaign_item_callbacks:
                    handlers:
                      blankConstruct:
                        trigger: sms_tBlankConstructClicked
                        script: sms_cBlankConstruct
                      pseudocoreUplink:
                        trigger: sms_tPseudocoreUplinkClicked
                        script: sms_cPseudocoreUplink
                """;

        String csv = compileDebug(yaml);
        check(csv.contains("\"sms.sms_campaign_item_callbacks.handler.blankconstruct\",\"sms_tBlankConstructClicked\",,\"sms_cBlankConstruct\""),
                "handler-only interactions emit their callback rows");
        check(csv.contains("\"sms.sms_campaign_item_callbacks.handler.pseudocoreuplink\",\"sms_tPseudocoreUplinkClicked\""),
                "multiple callbacks can share one handler-only interaction");
        check(!csv.contains(".open.") && !csv.contains(".scene."),
                "handler-only interactions do not emit synthetic start or scene rows");
    }

    private static void compilesEventBoundScenesAndSharedStartScripts() {
        String yaml = """
                interactions:
                  demo:
                    startScript: ShowDefaultVisual
                    starts:
                      - opening:
                          scene: greeting
                          script: $visited = true
                    scenes:
                      - greeting: {}
                      - eventScene:
                          on:
                            trigger: DemoEvent
                            condition: $eventEnabled
                            fire: FireBest
                          text: Event arrived.
                """;

        String csv = compileDebug(yaml);
        check(csv.contains("ShowDefaultVisual\n$visited = true\nFireAll sms.demo.scene.greeting"),
                "shared start script runs before start-specific script and scene dispatch");
        check(csv.contains("\"sms.demo.event.eventscene\",\"DemoEvent\",\"$eventEnabled\",\"FireBest sms.demo.scene.eventscene\""),
                "event-bound scenes emit a trigger rule with preserved condition and FireBest dispatch");
    }

    private static void compilesOptionSetsVisibilityAndCases() {
        String yaml = """
                interactions:
                  demo:
                    optionSets:
                      common:
                        - Leave:
                            script: DismissDialog
                            shortcut: ESC
                    scenes:
                      - menu:
                          optionsFrom: [common]
                          options:
                            - Assess the station:
                                condition:
                                  - $stationShutdown
                                  - $stationUnsealed
                                cases:
                                  - condition: "!$defendersDefeated"
                                    goto: assessment
                                  - condition: $defendersDefeated
                                    script: SalvageEntity showCost
                      - assessment: {}
                """;

        String csv = compileDebug(yaml);
        check(csv.contains("sms.demo.option.menu.leave:Leave"), "option sets retain readable option IDs in debug mode");
        check(csv.contains("SetShortcut sms.demo.option.menu.leave \"\"ESCAPE\"\""), "option-set shortcuts are initialized");
        check(csv.contains("$stationShutdown\n$stationUnsealed"), "option condition controls visibility independently of selection cases");
        check(csv.contains("sms.demo.choice.menu.assess_the_station.case.1")
                        && csv.contains("sms.demo.choice.menu.assess_the_station.case.2"),
                "debug case rules include the option text");
        check(csv.contains("$option == sms.demo.option.menu.assess_the_station\n!$defendersDefeated")
                        && csv.contains("$option == sms.demo.option.menu.assess_the_station\n$defendersDefeated"),
                "selection conditions combine the option ID with each case condition");
    }

    private static void compilesDebugGeneratedOptionIdsFromText() {
        String yaml = """
                interactions:
                  demo:
                    optionSets:
                      common:
                        - "A long imported option label":
                            script: DismissDialog
                    scenes:
                      menu:
                        options:
                          - "Assess the structure for salvage": target
                          - Native:
                              id: externalNative
                          - "Power down the structure": target
                        optionsFrom: [common]
                      target: {}
                """;

        String csv = compileDebug(yaml);
        check(csv.contains("sms.demo.option.menu.assess_the_structure_for_salvage:Assess the structure for salvage"),
                "debug option IDs include long display labels");
        check(csv.contains("externalNative:Native"), "explicit native option IDs remain unchanged");
        check(csv.contains("sms.demo.option.menu.power_down_the_structure:Power down the structure"),
                "debug option IDs include option text after explicit-ID entries");
        check(csv.contains("sms.demo.option.menu.a_long_imported_option_label:A long imported option label"),
                "debug option IDs include text from imported options");
        check(csv.contains("sms.demo.choice.menu.assess_the_structure_for_salvage")
                        && csv.contains("sms.demo.choice.menu.a_long_imported_option_label"),
                "debug selection-rule IDs include the option text");
        check(csv.contains("$option == sms.demo.option.menu.assess_the_structure_for_salvage"),
                "generated selection rules match their readable option IDs");
    }

    private static void compilesCompactTokenMapping() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      opening:
                        scene: menu
                    scenes:
                      menu:
                        text: Visible dialogue remains unchanged.
                        options:
                          - Go to the destination: destination
                          - Leave:
                              id: nativeLeave
                              script: DismissDialog
                              shortcut: ESC
                      destination:
                        text: Destination dialogue remains unchanged.
                        options: []
                      afterBattle:
                        on:
                          trigger: BeatDefendersContinue
                          fire: FireBest
                        text: Event text remains unchanged.
                rawRules:
                  externalCallback:
                    trigger: PostSalvagePerform
                    script: sms_cExternalCallback
                """;

        String csv = Compiler.compile(yaml);
        check(csv.equals(Compiler.compile(yaml)), "compact token allocation is deterministic");
        check(csv.contains("\"sms.1\",\"OpenInteractionDialog\",,\"FireAll sms.0\""),
                "the entry rule and its generated scene trigger use allocated short names");
        String optionMarker = ":Go to the destination";
        int optionLabel = csv.indexOf(optionMarker);
        int optionNameStart = csv.lastIndexOf("sms.", optionLabel);
        String optionId = csv.substring(optionNameStart, optionLabel);
        check(optionId.matches("sms\\.[0-9]+") && csv.contains("$option == " + optionId),
                "generated option names and their selection references use the same mapping");
        String choiceRow = null;
        for (String row : csv.split("\\n")) {
            if (row.contains(",\"DialogOptionSelected\",")) {
                choiceRow = row;
                break;
            }
        }
        check(choiceRow != null && choiceRow.matches("\"sms\\.[0-9]+\",.*"),
                "generated choice rule IDs use allocated names");
        check(csv.contains("nativeLeave:Leave") && csv.contains("SetShortcut nativeLeave \"\"ESCAPE\"\""),
                "explicit native option IDs are not mapped");
        String eventRow = null;
        for (String row : csv.split("\\n")) {
            if (row.contains("Event text remains unchanged.")) {
                eventRow = row;
                break;
            }
        }
        String[] eventColumns = eventRow == null ? new String[0] : eventRow.split(",", 3);
        check(eventColumns.length == 3 && eventColumns[0].equals(eventColumns[1]),
                "an event scene's generated rule ID and trigger share the mapped name");
        check(csv.contains("BeatDefendersContinue") && csv.contains("PostSalvagePerform")
                        && csv.contains("externalCallback") && csv.contains("sms_cExternalCallback"),
                "native triggers and raw-rule identifiers remain unchanged");
        check(csv.contains("Visible dialogue remains unchanged.")
                        && csv.contains("Destination dialogue remains unchanged.")
                        && csv.contains("Event text remains unchanged."),
                "rendered dialogue text is never mapped");
        check(!csv.contains("sms.demo."), "compact mode omits compiler-generated long names");

        String debugCsv = Compiler.compile(yaml, true);
        check(debugCsv.contains("sms.demo.option.menu.go_to_the_destination:Go to the destination"),
                "debug mode restores the long option-text token");
        check(debugCsv.contains("sms.demo.choice.menu.go_to_the_destination"),
                "debug mode restores the long selection-rule token");
        check(debugCsv.contains("\"sms.demo.scene.destination\",\"sms.demo.scene.destination\""),
                "debug mode keeps readable generated scene tokens");
    }

    private static void compilesExplicitIdsWithGeneratedActions() {
        String yaml = """
                interactions:
                  demo:
                    scenes:
                      - menu:
                          options:
                            - Forfeit:
                                id: sms_oInsuranceForfeit
                                script: sms_cInsuranceFraudForfeit
                                goto: forfeited
                      - forfeited: {}
                """;

        String csv = compileDebug(yaml);
        check(csv.contains("sms_oInsuranceForfeit:Forfeit"), "explicit native option ID is emitted unchanged");
        check(csv.contains("$option == sms_oInsuranceForfeit")
                        && csv.contains("sms_cInsuranceFraudForfeit\nFireAll sms.demo.scene.forfeited"),
                "explicit native IDs can still be handled by generated selection rules");
    }

    private static void rejectsInvalidSceneEventsAndOptionSetReferences() {
        String invalidFire = """
                interactions:
                  demo:
                    scenes:
                      - eventScene:
                          on:
                            trigger: DemoEvent
                            fire: FireSometimes
                """;
        expectFailure(invalidFire, "Expected FireAll or FireBest");

        String unknownSet = """
                interactions:
                  demo:
                    scenes:
                      - menu:
                          optionsFrom: [missing]
                """;
        expectFailure(unknownSet, "Unknown option set 'missing'");

        String duplicateCase = """
                interactions:
                  demo:
                    scenes:
                      - menu:
                          options:
                            - Choice:
                                cases:
                                  - condition: $route
                                    script: First
                                  - condition: $route
                                    script: Second
                """;
        expectFailure(duplicateCase, "cannot repeat the same condition");
    }

    private static void resolvesYamlAliasesForReusableOptionActions() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: first
                    scenes:
                      first:
                        options:
                          - Leave: &leaveAction
                              script: DismissDialog
                      second:
                        options:
                          - Leave: *leaveAction
                """;

        String csv = compileDebug(yaml);
        check(csv.contains("sms.demo.choice.first.leave"), "anchored option compiles at its first use");
        check(csv.contains("sms.demo.choice.second.leave"), "aliased option action compiles at its second use");
    }

    private static void keepsPlainScalarsAsStrings() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: greeting
                    scenes:
                      greeting:
                        text: no
                        options:
                          - No:
                              script: DismissDialog
                """;

        String csv = compileDebug(yaml);
        check(csv.contains("\"no\""), "plain text that resembles a YAML boolean remains text");
        check(csv.contains(":No"), "plain option text that resembles a YAML boolean remains text");
    }

    private static void compilesScenesAndEscapesCsv() {
        String yaml = """
                interactions:
                  demo:
                    condition: "$customType == demo score:500"
                    starts:
                      - opening:
                          scene: greeting
                          condition: "!$global.visited"
                    scenes:
                      greeting:
                        text: |-
                          Welcome, "captain".
                          Choose a path.
                        options:
                          - Continue:
                              goto: farewell
                              shortcut: ESC
                          - Alternate: farewell
                          - Conditional:
                              cases:
                                - condition: "$global.routeOne"
                                  goto: farewell
                                - condition: "!$global.routeOne"
                                  script: DismissDialog
                      farewell:
                        text: <color=#9BFF00>Goodbye.</color>
                        script: sms_cReturn {{scene.greeting}}
                        options:
                          - Leave:
                              script: DismissDialog
                      ordered:
                        options:
                          - First:
                              script: DismissDialog
                          - Gated:
                              condition: "$global.showGated"
                              cases:
                                - condition: "$global.showGated"
                                  script: DismissDialog
                          - Last:
                              script: DismissDialog
                    handlers:
                      external:
                        trigger: DemoTrigger
                        condition: "$customType == demo"
                        script: DoSomething
              """;

        String csv = compileDebug(yaml);
        check(csv.startsWith("id,trigger,conditions,script,text,options,notes\n"), "CSV header");
        check(csv.contains("sms.demo.open.opening"), "generated entry rule uses dotted namespace");
        check(csv.contains("FireAll sms.demo.scene.greeting"), "start scene trigger");
        check(csv.contains("sms.demo.option.greeting.continue:Continue"), "debug option ID includes its display text");
        check(csv.contains("sms.demo.option.greeting.conditional:Conditional"), "conditional branches share one displayed option ID and text");
        check(csv.contains("sms.demo.choice.greeting.conditional.case.1"), "first case gets its own selection rule");
        check(csv.contains("sms.demo.choice.greeting.conditional.case.2"), "second case gets its own selection rule");
        check(csv.contains("$option == sms.demo.option.greeting.conditional\n$global.routeOne"), "first branch applies its condition when selected");
        check(csv.contains("$option == sms.demo.option.greeting.conditional\n!$global.routeOne"), "second branch applies its condition when selected");
        check(csv.contains("sms.demo.option.greeting.continue:Continue\nsms.demo.option.greeting.alternate:Alternate"),
                "unconditional options share a multiline CSV field");
        check(csv.contains("SetShortcut sms.demo.option.greeting.continue \"\"ESCAPE\"\""), "escape shortcut command");
        check(csv.contains("Welcome, \"\"captain\"\"."), "quoted text escaped for CSV");
        check(csv.contains("FireAll sms.demo.scene.farewell"), "scene transition trigger");
        check(csv.contains("sms_cReturn sms.demo.scene.greeting"), "scene reference in script");
        String markup = "<color=#9BFF00>Goodbye.</color>";
        String encodedMarkup = MarkupEncoding.encode(MarkupParser.parse(markup));
        check(encodedMarkup.matches("[0-9a-f]+"), "markup command argument uses tokenizer-safe characters");
        check(csv.contains("sms_cAddMarkupText " + encodedMarkup), "markup is routed through renderer command");
        check(csv.indexOf("sms_cAddMarkupText " + encodedMarkup) < csv.indexOf("sms_cReturn sms.demo.scene.greeting"),
                "markup renders before the authored scene script");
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

    private static void compilesKeyboardShortcuts() {
        String yaml = """
                interactions:
                  shortcuts:
                    scenes:
                      menu:
                        options:
                          - Letter:
                              script: DismissDialog
                              shortcut: q
                          - Digit:
                              script: DismissDialog
                              shortcut: "7"
                          - Space:
                              script: DismissDialog
                              shortcut: space
                          - Enter:
                              script: DismissDialog
                              shortcut: ENTER
                          - Leave:
                              script: DismissDialog
                              shortcut: ESC
                """;

        String csv = compileDebug(yaml);
        check(csv.contains("SetShortcut sms.shortcuts.option.menu.letter \"\"Q\"\""),
                "single letter shortcuts are normalized to the engine key name");
        check(csv.contains("SetShortcut sms.shortcuts.option.menu.digit \"\"7\"\""),
                "single digit shortcuts are emitted");
        check(csv.contains("SetShortcut sms.shortcuts.option.menu.space \"\"SPACE\"\""),
                "SPACE shortcut is emitted");
        check(csv.contains("SetShortcut sms.shortcuts.option.menu.enter \"\"RETURN\"\""),
                "ENTER is translated to LWJGL's RETURN key name");
        check(csv.contains("SetShortcut sms.shortcuts.option.menu.leave \"\"ESCAPE\"\""),
                "the existing ESC shortcut remains supported");

        String invalidShortcut = """
                interactions:
                  demo:
                    scenes:
                      menu:
                        options:
                          - Invalid:
                              script: DismissDialog
                              shortcut: AB
                """;
        expectFailure(invalidShortcut, "use one ASCII letter/digit, ESC, SPACE, or ENTER");
    }

    private static void compilesRawRulesWithoutChangingStockFields() {
        String yaml = """
                rawRules:
                  sms_LegacyCallback:
                    trigger: DialogOptionSelected
                    condition: |-
                      $option == salPerform
                      $customType == sms_concealed_probe score:100
                    script: |-
                      sms_cConcealedProbeAddHullmod
                      SalvageEntity checkAccidents
                    text: A raw rule's text.
                    options: leave:Leave
                """;

        String csv = Compiler.compile(yaml);
        check(csv.contains("\"sms_LegacyCallback\",\"DialogOptionSelected\",\"$option == salPerform\n$customType == sms_concealed_probe score:100\",\"sms_cConcealedProbeAddHullmod\nSalvageEntity checkAccidents\",\"A raw rule's text.\",\"leave:Leave\","),
                "raw rules preserve IDs and native CSV fields");
    }

    private static void compilesExplicitIdsWithoutGeneratedChoiceRules() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: greeting
                    scenes:
                      greeting:
                        options:
                          - Cut comms:
                              id: cutCommLinkNoText
                              shortcut: ESC
                """;

        String csv = Compiler.compile(yaml);
        check(csv.contains("cutCommLinkNoText:Cut comms"), "explicit ID is emitted exactly without a namespace");
        check(csv.contains("SetShortcut cutCommLinkNoText \"\"ESCAPE\"\""), "explicit-ID option receives its shortcut");
        check(!csv.contains("sms.demo.choice.greeting."), "explicit-ID option has no generated selection handler");

        String explicitIdWithAction = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: greeting
                    scenes:
                      greeting:
                        options:
                          - Native:
                              id: externalId
                              goto: destination
                      destination:
                        options: []
                """;
        String explicitCsv = Compiler.compile(explicitIdWithAction);
        check(explicitCsv.contains("externalId:Native") && explicitCsv.contains("$option == externalId"),
                "explicit native IDs can have generated selection behavior");
    }

    private static void parsesMarkupAndPreservesLiteralLessThan() {
        MarkupParser.ParsedText parsed = MarkupParser.parse(
                "Use < as text, then <color=#FF6400>highlight</color>.");
        check(parsed.text().equals("Use < as text, then highlight."), "literal less-than is preserved");
        check(parsed.highlights().size() == 1, "valid color markup is parsed as one highlight");
        check(parsed.highlights().get(0).color().getRGB() == 0xffff6400,
                "negative highlight hex color is retained exactly");
        check(parsed.segments().size() == 3, "plain and highlighted text is split into renderable segments");
        check(parsed.segments().get(1).text().equals("highlight")
                        && parsed.segments().get(1).color().getRGB() == 0xffff6400,
                "highlight segment retains its text and color");

        MarkupParser.ParsedText trailing = MarkupParser.parse("Trailing delimiter <");
        check(trailing.text().equals("Trailing delimiter <"), "unclosed angle delimiter is rendered literally");
    }

    private static void parsesFontAndItalicMarkup() {
        String markup = "<font=victor><i>Styled <color=#FF6400>text</color></i></font>";
        MarkupParser.ParsedText parsed = MarkupParser.parse(markup);
        check(parsed.text().equals("Styled text"), "font and italic tags are removed from rendered text");
        check("victor".equals(parsed.font()) && parsed.italic(), "paragraph font and italics are retained");
        check(parsed.segments().size() == 2 && parsed.segments().get(1).color().getRGB() == 0xffff6400,
                "font and italic styles preserve inline color spans");
        String encoded = MarkupEncoding.encode(parsed);
        check(encoded.startsWith("000000020301"), "font, italic, and color data use markup payload version two");

        String yaml = """
                interactions:
                  styles:
                    scenes:
                      greeting:
                        text: '<font=victor><i>Styled</i></font>'
                """;
        String csv = compileDebug(yaml);
        check(csv.contains("sms_cAddMarkupText " + MarkupEncoding.encode(MarkupParser.parse("<font=victor><i>Styled</i></font>"))),
                "font and italic scene markup is routed through the renderer command");

        expectMarkupFailure("Normal <i>italic</i> text");
        expectMarkupFailure("<font=unknown>unsupported font</font>");
    }

    private static void rejectsMalformedMarkup() {
        expectMarkupFailure("<color=#FF6400>unclosed");
        expectMarkupFailure("</color>unexpected");
        expectMarkupFailure("<bold>unsupported</bold>");
    }

    private static void expectMarkupFailure(String markup) {
        try {
            MarkupParser.parse(markup);
            throw new AssertionError("Expected malformed markup to be rejected: " + markup);
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }

    private static void compilesProjectCampaignRules() throws IOException {
        String yaml = Files.readString(Path.of("data", "campaign", "rules.yaml"));
        String compactCsv = Compiler.compile(yaml);
        String generatedCsv = Files.readString(Path.of("data", "campaign", "rules.csv"));
        check(generatedCsv.equals(compactCsv), "generated rules CSV matches the current YAML compiler output");
        String csv = compileDebug(yaml);

        String elevationError = "<color=#FF6400>Error: This command could not be completed</color>\nReason: Insufficient elevation";
        check(csv.contains("sms_cAddMarkupText " + MarkupEncoding.encode(MarkupParser.parse(elevationError))),
                "elevation error markup uses a single tokenizer-safe argument");

        check(!csv.contains("sms_tNucleusSalvageNoDefender"), "no legacy salvage trigger reference");
        check(!csv.contains("sms_story_"), "legacy generated prefix is absent");
        check(!csv.contains("\"sms:"), "generated rule IDs use dots, not colons");
        check(csv.contains("sms.sms_station_nucleus.option.firstcontact.continue:Continue"),
                "debug nucleus option IDs include the option text");
        check(csv.contains("sms.sms_station_nucleus.event.salvageafterdefenders"),
                "nucleus defender continuation is bound directly to its event scene");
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
        check(csv.contains("sms.sms_concealed_station.handler.salvaged"),
                "concealed-station completion stays with its scene interaction");
        check(csv.contains("sms.sms_concealed_station.event.salvagetype"),
                "concealed-station salvage callback is bound directly to its scene");
        check(csv.contains("sms.sms_concealed_station.event.servicebay"),
                "concealed-station service-bay callback targets its local scene");

        for (String callbackTrigger : new String[]{
                "sms_tBlankConstructClicked",
                "sms_tPseudocoreUplinkClicked",
                "sms_tRemoteBeaconNoShieldLootPicked",
                "sms_tConcealedStationHullmod",
                "sms_tConcealedStationSuperconstruct",
                "sms_tConcealedStationOfficer",
                "sms_tConcealedStationAddedHullmod"
        }) {
            check(csv.contains("\"" + callbackTrigger + "\""), "callback trigger is authored: " + callbackTrigger);
        }
        check(csv.contains("sms.sms_campaign_item_callbacks.handler.blankconstruct"),
                "item callbacks share a handler-only interaction");
        check(csv.contains("sms.sms_campaign_item_callbacks.handler.pseudocoreuplink"),
                "handler-only interaction keeps the pseudocore callback");
        check(!csv.contains("sms.sms_campaign_item_callbacks.open.")
                        && !csv.contains("sms.sms_campaign_item_callbacks.scene."),
                "item callback grouping creates no dummy scene or start rows");
        check(!csv.contains("sms_tNucleusSelectOption"), "obsolete nucleus selection callback is removed");
        check(!csv.contains("sms_tNucleusPopulateOptions"), "obsolete nucleus option-population callback is removed");
        check(!csv.contains("sms_cNucleusAddOptions"), "obsolete nucleus option command is removed from generated rules");
        check(csv.contains("sms.sms_emitter_array.scene.firstcontact"), "emitter-array dialogue is scene-authored");
        check(csv.contains("sms.sms_remote_beacon.scene.unlooted"), "remote-beacon dialogue is scene-authored");
        check(csv.contains("sms.sms_remote_beacon.scene.lootresult"), "remote-beacon loot result is grouped with its interaction");
        check(csv.contains("sms.sms_remote_beacon.scene.defenderarrival"), "remote-beacon defender encounter is grouped with its interaction");
        check(csv.contains("sms.sms_remote_beacon.event.lootresult"), "remote-beacon callback is bound to its result scene");
        check(csv.contains("sms.sms_remote_beacon.event.defenderarrival"), "remote-beacon encounter callback is bound to its arrival scene");
        check(csv.contains("sms.sms_concealed_station.scene.firstcontact"), "concealed-station dialogue is scene-authored");
        check(csv.contains("sms.sms_concealed_station.scene.servicebay"), "concealed-station hullmod path is grouped with its interaction");
        check(csv.contains("sms.sms_concealed_station.scene.recoveredofficer"), "concealed-station officer path is grouped with its interaction");
        check(csv.contains("sms.sms_concealed_station.scene.hullmodresult"), "concealed-station hullmod result is grouped with its interaction");
        check(!csv.contains("sms.sms_concealed_station_hullmod."), "separate concealed-station hullmod interaction is removed");
        check(csv.contains("sms.sms_concealed_probe.scene.defenses"), "concealed-probe encounter is scene-authored");
        check(csv.contains("sms.sms_curator_greeting.scene.static"), "curator greeting is scene-authored");
        check(csv.contains("sms.sms_insurance_fleet.scene.opening"), "insurance comms flow is scene-authored");
        check(csv.contains("sms.sms_curator_greeting.open.static") && !csv.contains("sms.sms_curator_greeting.open.hail"),
                "curator greeting infers its sole start scene");
        check(csv.contains("sms.sms_insurance_fleet.open.opening")
                        && !csv.contains("sms.sms_insurance_fleet.open.collection"),
                "insurance comms explicitly preserves its intended opening scene despite alphabetical scene ordering");
        check(csv.contains("sms.sms_insurance_fleet.handler.hail"), "insurance fleet hail callback stays with its interaction");
        check(csv.contains("$option == sms_oInsuranceForfeit")
                        && csv.contains("sms_cInsuranceFraudForfeit\nFireAll sms.sms_insurance_fleet.scene.forfeited"),
                "explicit forfeit option ID runs its action and scene transition directly");
        check(csv.contains("sms_oInsuranceForfeit:Forfeit the recovered ships"), "insurance confirmation keeps its command-defined option ID");
        check(csv.contains("cutCommLinkNoText:Cut the comms link and power up weapons"), "insurance cut-comms choice keeps its engine option ID");
        check(!csv.contains("sms_InsuranceFleetComms"), "legacy raw insurance comms rule is removed");
        check(csv.contains("sms.sms_remote_beacon.option.containerlooted.loot_the_rest_of_the_facility:Loot the rest of the facility"),
                "debug remote-beacon follow-up includes the option text in its generated ID");
        check(csv.contains("sms_cRemoteBeaconAdditionalLoot"), "remote-beacon follow-up invokes its loot command from the scene choice");
    }


    private static void rejectsMissingSceneTargets() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: missing
                    scenes:
                      greeting:
                        text: Hello.
                """;
        expectFailure(yaml, "Unknown start scene");
    }

    private static void compilesMapFormStarts() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      opening:
                        scene: greeting
                    scenes:
                      greeting: {}
                """;
        String csv = compileDebug(yaml);
        check(csv.contains("sms.demo.open.opening"), "map-form starts are accepted");
    }

    private static void rejectsDuplicateStartIdsInLists() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: greeting
                      - opening:
                          scene: farewell
                    scenes:
                      - greeting: {}
                      - farewell: {}
                """;
        expectFailure(yaml, "Duplicate start id 'opening'");
    }

    private static void preservesOverlappingStartConditions() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      first:
                        scene: greeting
                      second:
                        scene: farewell
                    scenes:
                      greeting: {}
                      farewell: {}
                """;
        String csv = compileDebug(yaml);
        check(csv.contains("\"sms.demo.open.first\",\"OpenInteractionDialog\",,\"FireAll sms.demo.scene.greeting\""),
                "unconditional starts remain native rules rather than receiving compiler priority scores");
    }

    private static void rejectsDuplicateSceneIdsInLists() {
        String yaml = """
                interactions:
                  demo:
                    scenes:
                      - greeting: {}
                      - greeting: {}
                """;
        expectFailure(yaml, "Duplicate scene id 'greeting'");
    }

    private static void rejectsUnrepresentableOptionLabels() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: greeting
                    scenes:
                      greeting:
                        options:
                          - "Text: with colon":
                              script: DismissDialog
                """;
        expectFailure(yaml, "cannot contain colons");
    }

    private static void rejectsDeprecatedSchemaKeys() {
        String interactionConditions = """
                interactions:
                  demo:
                    conditions: "$global.visible"
                    starts:
                      - opening:
                          scene: greeting
                    scenes:
                      greeting: {}
                """;
        expectFailure(interactionConditions, "Unsupported field 'conditions'");

        String startWhen = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: greeting
                          when: "$global.visible"
                    scenes:
                      greeting: {}
                """;
        expectFailure(startWhen, "Unsupported field 'when'");

        String optionNext = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: greeting
                    scenes:
                      greeting:
                        options:
                          - Conditional:
                              next: greeting
                """;
        expectFailure(optionNext, "Unsupported field 'next'");

        String branchWhen = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: greeting
                    scenes:
                      greeting:
                        options:
                          - Conditional:
                              cases:
                                - when: "$global.visible"
                                  goto: greeting
                """;
        expectFailure(branchWhen, "Unsupported field 'when'");

        String handlerConditions = """
                interactions:
                  demo:
                    starts:
                      - opening:
                          scene: greeting
                    scenes:
                      greeting: {}
                    handlers:
                      external:
                        trigger: DemoTrigger
                        conditions: "$global.visible"
                """;
        expectFailure(handlerConditions, "Unsupported field 'conditions'");
    }

    private static void rejectsDuplicateYamlKeys() {
        String yaml = """
                interactions: {}
                interactions: {}
                """;
        expectFailure(yaml, "duplicate key");
    }

    private static void expectFailure(String yaml, String expectedMessage) {
        try {
            Compiler.compile(yaml);
            throw new AssertionError("Expected compiler failure containing: " + expectedMessage);
        } catch (IllegalArgumentException e) {
            check(e.getMessage().contains(expectedMessage), "failure message: " + e.getMessage());
        }
    }

    private static String compileDebug(String yaml) {
        return Compiler.compile(yaml, true);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}