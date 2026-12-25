package rulescompiler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class CompilerTest {
    private CompilerTest() {}

    public static void main(String[] args) throws IOException {
        compilesArrayOptionsPagedTextAndVariants();
        compilesOrderedScenesWithAnImplicitStart();
        resolvesYamlAliasesForReusableOptionActions();
        compilesScenesAndEscapesCsv();
        compilesExplicitIdsWithoutGeneratedChoiceRules();
        compilesRawRulesWithoutChangingStockFields();
        parsesMarkupAndPreservesLiteralLessThan();
        rejectsMalformedMarkup();
        keepsPlainScalarsAsStrings();
        compilesProjectCampaignRules();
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
                      opening:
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
                              goto:
                                - condition:
                                    - "$global.routeOne"
                                    - "!$global.locked"
                                  scene: farewell
                                - condition: "!$global.routeOne"
                                  script: DismissDialog
                      farewell:
                        variants:
                          - "First possible response."
                          - "Second possible response."
                        options: []
                """;

        String csv = Compiler.compile(yaml);
        check(csv.contains("\"sms.demo.scene.greeting\",\"sms.demo.scene.greeting\",,,\"First paragraph.\",\"sms.demo.option.greeting.continue_page_1:Continue\""),
                "first page gets the generated Continue option");
        check(csv.contains("sms.demo.option.greeting.continue_page_1:Continue"), "generated page option ID is deterministic");
        check(csv.contains("sms.demo.scene.greeting.page.2"), "later page gets its own generated trigger");
        check(csv.contains("\"Second paragraph.\""), "later page text is preserved");
        check(csv.contains("sms.demo.choice.greeting.continue.page.1"), "generated page choice advances to the next page");
        check(csv.contains("sms.demo.option.greeting.leave:Leave"), "option key is emitted as the display text");
        check(csv.contains("sms.demo.option.greeting.check_status:Check status"), "option IDs are derived from display text when omitted");
        check(csv.contains("$option == sms.demo.option.greeting.check_status\n$global.routeOne\n!$global.locked"),
                "branch conditions accept YAML arrays");
        check(csv.contains("First possible response.\nOR\nSecond possible response."),
                "text variants compile to native OR separators");
    }

    private static void compilesOrderedScenesWithAnImplicitStart() {
        String yaml = """
                interactions:
                  demo:
                    scenes:
                      - greeting:
                          text: Hello.
                          options:
                            - Continue: farewell
                      - farewell:
                          text: Goodbye.
                          options:
                            - Leave:
                                script: DismissDialog
                """;

        String csv = Compiler.compile(yaml);
        check(csv.contains("\"sms.demo.open.greeting\",\"OpenInteractionDialog\",,\"FireAll sms.demo.scene.greeting\""),
                "the first listed scene is used as the default start");
        check(csv.indexOf("sms.demo.scene.greeting") < csv.indexOf("sms.demo.scene.farewell"),
                "scene rows retain YAML list order");
        check(csv.contains("FireAll sms.demo.scene.farewell"), "scene destinations still resolve with list-form scenes");

        String explicitStarts = """
                interactions:
                  demo:
                    starts:
                      selected:
                        scene: farewell
                    scenes:
                      - greeting: {}
                      - farewell: {}
                """;
        String explicitCsv = Compiler.compile(explicitStarts);
        check(explicitCsv.contains("sms.demo.open.selected"), "explicit starts remain supported with scene lists");
        check(!explicitCsv.contains("sms.demo.open.greeting"), "explicit starts suppress the inferred default start");
    }

    private static void resolvesYamlAliasesForReusableOptionActions() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      opening:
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

        String csv = Compiler.compile(yaml);
        check(csv.contains("sms.demo.choice.first.leave"), "anchored option compiles at its first use");
        check(csv.contains("sms.demo.choice.second.leave"), "aliased option action compiles at its second use");
    }

    private static void keepsPlainScalarsAsStrings() {
        String yaml = """
                interactions:
                  demo:
                    starts:
                      opening:
                        scene: greeting
                    scenes:
                      greeting:
                        text: no
                        options:
                          - No:
                              script: DismissDialog
                """;

        String csv = Compiler.compile(yaml);
        check(csv.contains("\"no\""), "plain text that resembles a YAML boolean remains text");
        check(csv.contains(":No"), "plain option text that resembles a YAML boolean remains text");
    }

    private static void compilesScenesAndEscapesCsv() {
        String yaml = """
                interactions:
                  demo:
                    condition: "$customType == demo score:500"
                    starts:
                      opening:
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
                              goto:
                                - condition: "$global.routeOne"
                                  scene: farewell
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
                              goto:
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

        String csv = Compiler.compile(yaml);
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
        String encodedMarkup = MarkupEncoding.encode(MarkupParser.parse(markup));
        check(encodedMarkup.matches("[0-9a-f]+"), "markup command argument uses tokenizer-safe characters");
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
                      opening:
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
                      opening:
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
        expectFailure(explicitIdWithAction, "Options with an explicit id cannot define goto");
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
        String csv = Compiler.compile(yaml);
        String generatedCsv = Files.readString(Path.of("data", "campaign", "rules.csv"));
        check(generatedCsv.equals(csv), "generated rules CSV matches the current YAML compiler output");

        String elevationError = "<color=#FF6400>Error: This command could not be completed</color>\nReason: Insufficient elevation";
        check(csv.contains("sms_cAddMarkupText " + MarkupEncoding.encode(MarkupParser.parse(elevationError))),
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
        check(csv.contains("sms.sms_concealed_station.handler.salvaged"),
                "concealed-station completion stays with its scene interaction");

        for (String callbackTrigger : new String[]{
                "sms_tBlankConstructClicked",
                "sms_tPseudocoreUplinkClicked",
                "sms_tRemoteBeaconNoShieldLootPicked",
                "sms_tConcealedStationHullmod",
                "sms_tConcealedStationSuperconstruct",
                "sms_tConcealedStationOfficer",
                "sms_tConcealedStationAddedHullmod"
        }) {
            check(csv.contains("\"" + callbackTrigger + "\""), "callback trigger is scene-authored: " + callbackTrigger);
        }
        check(!csv.contains("sms_tNucleusSelectOption"), "obsolete nucleus selection callback is removed");
        check(!csv.contains("sms_tNucleusPopulateOptions"), "obsolete nucleus option-population callback is removed");
        check(!csv.contains("sms_cNucleusAddOptions"), "obsolete nucleus option command is removed from generated rules");
        check(csv.contains("sms.sms_emitter_array.scene.firstcontact"), "emitter-array dialogue is scene-authored");
        check(csv.contains("sms.sms_remote_beacon.scene.unlooted"), "remote-beacon dialogue is scene-authored");
        check(csv.contains("sms.sms_remote_beacon_loot_result.scene.completed"), "remote-beacon loot result is scene-authored");
        check(csv.contains("sms.sms_remote_beacon_defender_encounter.scene.arrival"), "remote-beacon defender encounter is scene-authored");
        check(csv.contains("sms.sms_concealed_station.scene.firstcontact"), "concealed-station dialogue is scene-authored");
        check(csv.contains("sms.sms_concealed_station_hullmod.scene.servicebay"), "concealed-station hullmod path is scene-authored");
        check(csv.contains("sms.sms_concealed_station_officer.scene.recoveredofficer"), "concealed-station officer path is scene-authored");
        check(csv.contains("sms.sms_concealed_probe.scene.defenses"), "concealed-probe encounter is scene-authored");
        check(csv.contains("sms.sms_curator_greeting.scene.static"), "curator greeting is scene-authored");
        check(csv.contains("sms.sms_insurance_fleet.scene.opening"), "insurance comms flow is scene-authored");
        check(csv.contains("sms.sms_insurance_fleet.handler.hail"), "insurance fleet hail callback stays with its interaction");
        check(csv.contains("sms.sms_insurance_fleet.handler.forfeit"), "dynamic forfeit selection transitions through a scene handler");
        check(csv.contains("sms_oInsuranceForfeit:Forfeit the recovered ships"), "insurance confirmation keeps its command-defined option ID");
        check(csv.contains("cutCommLinkNoText:Cut the comms link and power up weapons"), "insurance cut-comms choice keeps its engine option ID");
        check(!csv.contains("sms_InsuranceFleetComms"), "legacy raw insurance comms rule is removed");
        check(csv.contains("sms.sms_remote_beacon.option.containerlooted.loot_the_rest_of_the_facility:Loot the rest of the facility"),
                "remote-beacon follow-up uses a generated scene option ID");
        check(csv.contains("sms_cRemoteBeaconAdditionalLoot"), "remote-beacon follow-up invokes its loot command from the scene choice");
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
                      opening:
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
                      opening:
                        scene: greeting
                    scenes:
                      greeting: {}
                """;
        expectFailure(interactionConditions, "Unsupported field 'conditions'");

        String startWhen = """
                interactions:
                  demo:
                    starts:
                      opening:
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
                      opening:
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
                      opening:
                        scene: greeting
                    scenes:
                      greeting:
                        options:
                          - Conditional:
                              goto:
                                - when: "$global.visible"
                                  scene: greeting
                """;
        expectFailure(branchWhen, "Unsupported field 'when'");

        String handlerConditions = """
                interactions:
                  demo:
                    starts:
                      opening:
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

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}