package rulescompiler

import java.nio.file.Files
import java.nio.file.Path

object CompilerTest {
    @JvmStatic
    fun main(args: Array<String>) {
        compilesArrayOptionsPagedTextAndVariants()
        compilesAlphabeticalMapsWithoutChangingScores()
        compilesHandlerOnlyInteractions()
        compilesEventBoundScenesAndSharedStartScripts()
        compilesOptionSetsVisibilityAndCases()
        compilesMultipleOptionSets()
        compilesDebugGeneratedOptionIdsFromText()
        compilesCompactTokenMapping()
        compilesExplicitIdsWithGeneratedActions()
        rejectsInvalidSceneEventsAndOptionSetReferences()
        resolvesYamlAliasesForReusableOptionsAndScripts()
        compilesScenesAndEscapesCsv()
        compilesQualifiedSceneReferencesAndSceneGoto()
        rejectsInvalidSceneReferences()
        rejectsUnknownSceneGotos()
        compilesKeyboardShortcuts()
        compilesExplicitIdsWithoutGeneratedChoiceRules()
        compilesRawRulesWithoutChangingStockFields()
        parsesMarkupAndPreservesLiteralLessThan()
        parsesBuiltInColorMarkup()
        parsesFontAndItalicMarkup()
        rejectsMalformedMarkup()
        keepsPlainScalarsAsStrings()
        rejectsUnsupportedYamlTags()
        allowsExplicitStringSequenceAndMapTags()
        compilesProjectCampaignRules()
        compilesSceneNamedStarts()
        rejectsListFormScenesAndStarts()
        preservesOverlappingStartConditions()
        rejectsMissingSceneTargets()
        rejectsUnrepresentableOptionLabels()
        rejectsDeprecatedSchemaKeys()
        rejectsDuplicateYamlKeys()
        println("CompilerTest passed")
    }

    private fun compilesArrayOptionsPagedTextAndVariants() {
        val source = """
            interactions:
              demo:
                starts:
                  greeting:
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
                          condition: §global.showStatus
                          cases:
                            - condition:
                                - "§global.routeOne"
                                - "!§global.locked"
                              goto: farewell
                            - condition: "!§global.routeOne"
                              script: DismissDialog
                  farewell:
                    variants:
                      - "First possible response."
                      - "Second possible response."
                    options: []
        """.trimIndent()
        val csv = compileDebug(rulesYaml(source))
        check(csv.contains("\"sms.demo.scene.greeting\",\"sms.demo.scene.greeting\",,,\"First paragraph.\",\"sms.demo.option.greeting.continue_page_1:Continue\""), "first page gets the generated Continue option")
        check(csv.contains("sms.demo.option.greeting.continue_page_1:Continue"), "generated page option ID is deterministic")
        check(csv.contains("sms.demo.scene.greeting.page.2"), "later page gets its own generated trigger")
        check(csv.contains("\"Second paragraph.\""), "later page text is preserved")
        check(csv.contains("sms.demo.choice.greeting.continue.page.1"), "generated page choice advances to the next page")
        check(csv.contains("sms.demo.option.greeting.leave:Leave"), "debug option IDs include the option text")
        check(csv.contains("sms.demo.option.greeting.check_status:Check status"), "debug option IDs are human-readable")
        check(csv.contains("\$option == sms.demo.option.greeting.check_status\n\$global.routeOne\n!\$global.locked"), "case conditions accept YAML arrays")
        check(csv.contains("First possible response.\nOR\nSecond possible response."), "text variants compile to native OR separators")
    }

    private fun compilesAlphabeticalMapsWithoutChangingScores() {
        val source = """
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
        """.trimIndent()
        val csv = compileDebug(rulesYaml(source))
        check(csv.contains("\"sms.demo.open.farewell\",\"OpenInteractionDialog\",,\"FireAll sms.demo.scene.farewell\""), "alphabetically first scene is the inferred start")
        check(csv.indexOf("\"sms.demo.scene.farewell\",\"sms.demo.scene.farewell\"") < csv.indexOf("\"sms.demo.scene.greeting\",\"sms.demo.scene.greeting\""), "scene rows emit alphabetically")
        check(csv.contains("FireAll sms.demo.scene.farewell"), "scene destinations resolve with map-form scenes")

        val starts = rulesYaml("""
            interactions:
              demo:
                condition: "§global.base score:10"
                starts:
                  farewell: |-
                    §global.shared score:7
                  greeting:
                    - condition: "§global.shared score:3"
                scenes:
                  greeting: {}
                  farewell: {}
        """.trimIndent())
        val explicitCsv = compileDebug(starts)
        check(explicitCsv.contains("sms.demo.open.farewell"), "scene-named starts compile")
        check(explicitCsv.indexOf("sms.demo.open.farewell") < explicitCsv.indexOf("sms.demo.open.greeting"), "starts emit alphabetically")
        check(explicitCsv.contains("\$global.base score:10\n\$global.shared score:3") && explicitCsv.contains("\$global.base score:10\n\$global.shared score:7"), "authored native scores are preserved")
        check(!explicitCsv.contains("\$global.shared score:4") && !explicitCsv.contains("\$global.shared score:8"), "alphabetical ordering does not inject condition scores")
        check(explicitCsv.lineSequence().count { it.contains("\"OpenInteractionDialog\"") } == 2, "explicit starts suppress an inferred start")
    }

    private fun compilesHandlerOnlyInteractions() {
        val csv = compileDebug(rulesYaml("""
            interactions:
              sms_campaign_item_callbacks:
                handlers:
                  blankConstruct:
                    trigger: sms_tBlankConstructClicked
                    script: sms_cBlankConstruct
                  pseudocoreUplink:
                    trigger: sms_tPseudocoreUplinkClicked
                    script: sms_cPseudocoreUplink
        """.trimIndent()))
        check(csv.contains("\"sms.sms_campaign_item_callbacks.handler.blankconstruct\",\"sms_tBlankConstructClicked\",,\"sms_cBlankConstruct\""), "handler-only interactions emit callback rows")
        check(csv.contains("\"sms.sms_campaign_item_callbacks.handler.pseudocoreuplink\",\"sms_tPseudocoreUplinkClicked\""), "multiple callbacks can share an interaction")
        check(!csv.contains(".open.") && !csv.contains(".scene."), "handler-only interactions emit no synthetic rows")
    }

    private fun compilesEventBoundScenesAndSharedStartScripts() {
        val csv = compileDebug(rulesYaml("""
            interactions:
              demo:
                script: ShowDefaultVisual
                starts:
                  greeting:
                    - script: §visited = true
                scenes:
                  greeting: {}
                  eventScene:
                    on:
                      trigger: DemoEvent
                      condition: §eventEnabled
                      fire: FireBest
                    text: Event arrived.
        """.trimIndent()))
        check(csv.contains("ShowDefaultVisual\n\$visited = true\nFireAll sms.demo.scene.greeting"), "shared start script precedes start-specific script and scene dispatch")
        check(csv.contains("\"sms.demo.event.eventscene\",\"DemoEvent\",\"\$eventEnabled\",\"FireBest sms.demo.scene.eventscene\""), "event binding preserves trigger, condition, and FireBest")
    }

    private fun compilesOptionSetsVisibilityAndCases() {
        val csv = compileDebug(rulesYaml("""
            interactions:
              demo:
                optionSets:
                  common:
                    - Leave:
                        script: DismissDialog
                        shortcut: ESC
                scenes:
                  menu:
                    optionSets: common
                    options:
                      - Assess the station:
                          condition:
                            - §stationShutdown
                            - §stationUnsealed
                          cases:
                            - condition: "!§defendersDefeated"
                              goto: assessment
                            - condition: §defendersDefeated
                              script: SalvageEntity showCost
                  assessment: {}
        """.trimIndent()))
        check(csv.contains("sms.demo.option.menu.leave:Leave"), "option sets retain readable debug IDs")
        check(csv.contains("SetShortcut sms.demo.option.menu.leave \"\"ESCAPE\"\""), "option-set shortcuts are initialized")
        check(csv.contains("\$stationShutdown\n\$stationUnsealed"), "visibility condition is separate from case conditions")
        check(csv.contains("sms.demo.choice.menu.assess_the_station.case.1") && csv.contains("sms.demo.choice.menu.assess_the_station.case.2"), "case rules include option text")
        check(csv.contains("\$option == sms.demo.option.menu.assess_the_station\n!\$defendersDefeated") && csv.contains("\$option == sms.demo.option.menu.assess_the_station\n\$defendersDefeated"), "selection conditions combine option and case conditions")
    }

    private fun compilesDebugGeneratedOptionIdsFromText() {
        val csv = compileDebug(rulesYaml("""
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
                    optionSets: common
                  target: {}
        """.trimIndent()))
        check(csv.contains("sms.demo.option.menu.assess_the_structure_for_salvage:Assess the structure for salvage"), "debug option IDs include long display labels")
        check(csv.contains("externalNative:Native"), "explicit native option IDs remain unchanged")
        check(csv.contains("sms.demo.option.menu.power_down_the_structure:Power down the structure"), "debug IDs continue after explicit options")
        check(csv.contains("sms.demo.option.menu.a_long_imported_option_label:A long imported option label"), "imported options use readable debug IDs")
        check(csv.contains("sms.demo.choice.menu.assess_the_structure_for_salvage") && csv.contains("sms.demo.choice.menu.a_long_imported_option_label"), "debug choice rules include option text")
        check(csv.contains("\$option == sms.demo.option.menu.assess_the_structure_for_salvage"), "selection rule matches generated option ID")
    }

    private fun compilesMultipleOptionSets() {
        val scalarYaml = rulesYaml("""
            interactions:
              demo:
                optionSets:
                  common:
                    - Leave:
                        script: DismissDialog
                  extra:
                    - Continue:
                        script: DismissDialog
                scenes:
                  menu:
                    optionSets: common, extra
        """.trimIndent())
        val listYaml = scalarYaml.replace("optionSets: common, extra", "optionSets: [common, extra]")
        val scalarCsv = compileDebug(scalarYaml)
        check(scalarCsv == compileDebug(listYaml), "comma-separated references equal the ordered-list form")
        check(scalarCsv.contains("sms.demo.option.menu.leave:Leave") && scalarCsv.contains("sms.demo.option.menu.continue:Continue") && scalarCsv.contains("DismissDialog"), "multiple sets import in order")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                optionSets:
                  invalid,name: []
                scenes:
                  menu: {}
        """.trimIndent()), "Option set IDs cannot contain commas")
    }

    private fun compilesCompactTokenMapping() {
        val source = rulesYaml("""
            interactions:
              demo:
                starts:
                  menu:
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
        """.trimIndent())
        val csv = Compiler.compile(source)
        check(csv == Compiler.compile(source), "compact token allocation is deterministic")
        check(csv.contains("\"sms.1\",\"OpenInteractionDialog\",,\"FireAll sms.0\""), "entry and scene trigger use allocated tokens")
        val marker = ":Go to the destination"
        val optionLabel = csv.indexOf(marker)
        val optionNameStart = csv.lastIndexOf("sms.", optionLabel)
        val optionId = csv.substring(optionNameStart, optionLabel)
        check(Regex("sms\\.[0-9]+").matches(optionId) && csv.contains("\$option == $optionId"), "generated option IDs and references share a mapping")
        val choiceRow = csv.lineSequence().firstOrNull { it.contains(",\"DialogOptionSelected\",") }
        check(choiceRow != null && Regex("\"sms\\.[0-9]+\",.*").matches(choiceRow), "generated choice rule IDs use allocated names")
        check(csv.contains("nativeLeave:Leave") && csv.contains("SetShortcut nativeLeave \"\"ESCAPE\"\""), "explicit IDs are not compacted")
        val eventRow = csv.lineSequence().firstOrNull { it.contains("Event text remains unchanged.") }
        val eventColumns = eventRow?.split(",", limit = 3)?.toTypedArray() ?: emptyArray()
        check(eventColumns.size == 3 && eventColumns[0] == eventColumns[1], "event rule ID and trigger share a mapped name")
        check(csv.contains("BeatDefendersContinue") && csv.contains("PostSalvagePerform") && csv.contains("externalCallback") && csv.contains("sms_cExternalCallback"), "native triggers and raw identifiers remain unchanged")
        check(csv.contains("Visible dialogue remains unchanged.") && csv.contains("Destination dialogue remains unchanged.") && csv.contains("Event text remains unchanged."), "rendered dialogue is never mapped")
        check(!csv.contains("sms.demo."), "compact mode omits long generated tokens")
        val debugCsv = Compiler.compile(source, true)
        check(debugCsv.contains("sms.demo.option.menu.go_to_the_destination:Go to the destination"), "debug mode restores readable option token")
        check(debugCsv.contains("sms.demo.choice.menu.go_to_the_destination"), "debug mode restores readable selection token")
        check(debugCsv.contains("\"sms.demo.scene.destination\",\"sms.demo.scene.destination\""), "debug mode keeps readable scene tokens")
    }

    private fun compilesExplicitIdsWithGeneratedActions() {
        val csv = compileDebug(rulesYaml("""
            interactions:
              demo:
                scenes:
                  menu:
                    options:
                      - Forfeit:
                          id: sms_oInsuranceForfeit
                          script: sms_cInsuranceFraudForfeit
                          goto: forfeited
                  forfeited: {}
        """.trimIndent()))
        check(csv.contains("sms_oInsuranceForfeit:Forfeit"), "explicit native option ID is emitted unchanged")
        check(csv.contains("\$option == sms_oInsuranceForfeit") && csv.contains("sms_cInsuranceFraudForfeit\nFireAll sms.demo.scene.forfeited"), "explicit native IDs can have generated actions")
    }

    private fun rejectsInvalidSceneEventsAndOptionSetReferences() {
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  eventScene:
                    on:
                      trigger: DemoEvent
                      fire: FireSometimes
        """.trimIndent()), "Expected FireAll or FireBest")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  menu:
                    optionSets: missing
        """.trimIndent()), "Unknown option set 'missing'")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  menu:
                    options:
                      - Choice:
                          cases:
                            - condition: §route
                              script: First
                            - condition: §route
                              script: Second
        """.trimIndent()), "cannot repeat the same condition")
    }

    private fun resolvesYamlAliasesForReusableOptionsAndScripts() {
        val csv = compileDebug(rulesYaml("""
            interactions:
              demo:
                starts:
                  first:
                scenes:
                  first:
                    script: &showSalvageOptions |-
                      SalvageEntity showCost
                      FireAll PopulateSalvageOptions2
                    options:
                      - Leave: &leaveAction
                          script: DismissDialog
                  second:
                    script: *showSalvageOptions
                    options:
                      - Leave: *leaveAction
        """.trimIndent()))
        check(csv.contains("sms.demo.choice.first.leave"), "anchored option compiles at first use")
        check(csv.contains("sms.demo.choice.second.leave"), "aliased action compiles at second use")
        check(csv.contains("\"sms.demo.scene.first\",\"sms.demo.scene.first\",,\"SalvageEntity showCost\nFireAll PopulateSalvageOptions2\""), "anchored script is a scalar")
        check(csv.contains("\"sms.demo.scene.second\",\"sms.demo.scene.second\",,\"SalvageEntity showCost\nFireAll PopulateSalvageOptions2\""), "aliased script compiles identically")
    }

    private fun keepsPlainScalarsAsStrings() {
        val csv = compileDebug(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting:
                scenes:
                  greeting:
                    text: no
                    options:
                      - No:
                          script: DismissDialog
        """.trimIndent()))
        check(csv.contains("\"no\""), "plain text that resembles a YAML boolean remains a string")
        check(csv.contains(":No"), "plain option text that resembles a YAML boolean remains a string")
    }

    private fun rejectsUnsupportedYamlTags() {
        val unsupportedTags = listOf(
            "!!float 1.25",
            "!!int 12",
            "!!bool true",
            "!!null null",
            "!!timestamp 2026-12-26",
            "!!binary SGVsbG8=",
            "!!set {}",
            "!custom value",
        )
        for (taggedValue in unsupportedTags) {
            expectFailure("""
                interactions:
                  demo:
                    scenes:
                      greeting:
                        text: $taggedValue
                        options: []
            """.trimIndent(), "Unsupported YAML tag")
        }

        for (taggedValue in listOf("!!custom value", "!<tag:example.com,2026:custom> value")) {
            expectFailureContainingOneOf(
                """
                    interactions:
                      demo:
                        scenes:
                          greeting:
                            text: $taggedValue
                            options: []
                """.trimIndent(),
                "Unsupported YAML tag",
                "Global tag is not allowed",
            )
        }

        expectFailure("""
            interactions: !custom
              demo:
                scenes:
                  greeting:
                    text: Hello.
                    options: []
        """.trimIndent(), "Unsupported YAML tag")
        expectFailure("""
            interactions:
              demo:
                scenes:
                  greeting:
                    text: Hello.
                    options: !custom []
        """.trimIndent(), "Unsupported YAML tag")
        expectFailureContainingOneOf(
            """
                interactions:
                  demo:
                    scenes:
                      greeting:
                        text: Hello.
                        options: !!custom []
            """.trimIndent(),
            "Unsupported YAML tag",
            "Global tag is not allowed",
        )
    }

    private fun allowsExplicitStringSequenceAndMapTags() {
        val csv = compileDebug("""
            !!map
            interactions: !!map
              demo: !!map
                scenes: !!map
                  greeting: !!map
                    text: !!str Hello.
                    options: !!seq []
        """.trimIndent())
        check(csv.contains("Hello."), "explicit STR, SEQ, and MAP tags are allowed")
    }

    private fun compilesScenesAndEscapesCsv() {
        val yaml = rulesYaml("""
            interactions:
              demo:
                condition: "§customType == demo score:500"
                starts:
                  greeting:
                    - condition: "!§global.visited"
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
                            - condition: "§global.routeOne"
                              goto: farewell
                            - condition: "!§global.routeOne"
                              script: DismissDialog
                  farewell:
                    text: <color=#9BFF00>Goodbye.</color>
                    script: sms_cReturn {{greeting}}
                    options:
                      - Leave:
                          script: DismissDialog
                  ordered:
                    options:
                      - First:
                          script: DismissDialog
                      - Gated:
                          condition: "§global.showGated"
                          cases:
                            - condition: "§global.showGated"
                              script: DismissDialog
                      - Last:
                          script: DismissDialog
                handlers:
                  external:
                    trigger: DemoTrigger
                    condition: "§customType == demo"
                    script: DoSomething
        """.trimIndent())
        val csv = compileDebug(yaml)
        check(csv.startsWith("id,trigger,conditions,script,text,options,notes\n"), "CSV header")
        check(csv.contains("sms.demo.open.greeting"), "entry rule keeps exact scene name")
        check(csv.contains("FireAll sms.demo.scene.greeting"), "start scene trigger")
        check(csv.contains("sms.demo.option.greeting.continue:Continue"), "debug option ID includes label")
        check(csv.contains("sms.demo.option.greeting.conditional:Conditional"), "conditional branches share one displayed option")
        check(csv.contains("sms.demo.choice.greeting.conditional.case.1") && csv.contains("sms.demo.choice.greeting.conditional.case.2"), "conditional cases get separate selection rules")
        check(csv.contains("\$option == sms.demo.option.greeting.conditional\n\$global.routeOne") && csv.contains("\$option == sms.demo.option.greeting.conditional\n!\$global.routeOne"), "selection rules combine option and case tests")
        check(csv.contains("sms.demo.option.greeting.continue:Continue\nsms.demo.option.greeting.alternate:Alternate"), "unconditional options share a multiline CSV field")
        check(csv.contains("SetShortcut sms.demo.option.greeting.continue \"\"ESCAPE\"\""), "escape shortcut command")
        check(csv.contains("Welcome, \"\"captain\"\"."), "quoted text is escaped for CSV")
        check(csv.contains("FireAll sms.demo.scene.farewell"), "scene transition trigger")
        check(csv.contains("sms_cReturn sms.demo.scene.greeting"), "scene reference in script")
        val markup = "<color=#9BFF00>Goodbye.</color>"
        val encoded = MarkupEncoding.encode(MarkupParser.parse(markup))
        check(encoded.matches(Regex("[0-9a-f]+")), "markup command argument uses tokenizer-safe characters")
        check(csv.contains("sms_cAddMarkupText $encoded"), "markup uses renderer command")
        check(csv.indexOf("sms_cAddMarkupText $encoded") < csv.indexOf("sms_cReturn sms.demo.scene.greeting"), "markup runs before the authored script")
        check(!csv.contains("<color=") && !csv.contains("sms_story_"), "markup and legacy prefix do not leak into CSV")
        check(!csv.contains("sms_demo_option_"), "old underscore option fallback is removed")
        check(csv.contains("sms.demo.scene.greeting\",,,\n"), "empty fields are unquoted")
        val ordered = csv.indexOf("\"sms.demo.scene.ordered\"")
        val conditional = csv.indexOf("\"sms.demo.scene.ordered.options.1\"")
        val trailing = csv.indexOf("\"sms.demo.scene.ordered.options.2\"")
        check(ordered >= 0 && ordered < conditional && conditional < trailing, "conditional option groups preserve source order")
        check(csv.contains("sms.demo.handler.external") && csv.contains("DemoTrigger") && csv.contains("DoSomething"), "interaction handler is retained")
        check(!csv.contains("{{scene:"), "symbolic scene references are resolved")
    }

    private fun compilesQualifiedSceneReferencesAndSceneGoto() {
        val csv = compileDebug(rulesYaml("""
            interactions:
              first:
                scenes:
                  caller:
                    script: Use {{destination}}
                  destination:
                    text:
                      - First page.
                      - Final page.
                    continue: Continue
                    script: Use {{interactions.second.scenes.target}}
                    goto: final
                  final: {}
              second:
                scenes:
                  target: {}
        """.trimIndent()))
        check(csv.contains("Use sms.first.scene.destination"), "local scene reference uses current interaction")
        check(csv.contains("Use sms.second.scene.target"), "qualified cross-interaction reference resolves")
        check(csv.contains("\"sms.first.scene.destination.page.2\",\"sms.first.scene.destination.page.2\",,\"FireAll sms.first.scene.final\""), "scene goto runs after final text page")
    }

    private fun rejectsInvalidSceneReferences() {
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  greeting:
                    script: "Call {{scene.greeting}}"
        """.trimIndent()), "Invalid scene reference")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  greeting:
                    script: "Call {{missing}}"
        """.trimIndent()), "Unknown scene reference")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  greeting:
                    script: "Call {{interactions.demo.scenes.missing}}"
        """.trimIndent()), "Unknown scene in scene reference")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  greeting:
                    script: "Call {{interactions.missing.scenes.target}}"
        """.trimIndent()), "Unknown interaction in scene reference")
    }

    private fun rejectsUnknownSceneGotos() {
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  greeting:
                    goto: missing
        """.trimIndent()), "Unknown next scene 'missing'")
    }

    private fun compilesKeyboardShortcuts() {
        val csv = compileDebug(rulesYaml("""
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
        """.trimIndent()))
        check(csv.contains("SetShortcut sms.shortcuts.option.menu.letter \"\"Q\"\""), "letter shortcut is normalized")
        check(csv.contains("SetShortcut sms.shortcuts.option.menu.digit \"\"7\"\""), "digit shortcut is emitted")
        check(csv.contains("SetShortcut sms.shortcuts.option.menu.space \"\"SPACE\"\""), "SPACE shortcut is emitted")
        check(csv.contains("SetShortcut sms.shortcuts.option.menu.enter \"\"RETURN\"\""), "ENTER translates to RETURN")
        check(csv.contains("SetShortcut sms.shortcuts.option.menu.leave \"\"ESCAPE\"\""), "ESC remains supported")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  menu:
                    options:
                      - Invalid:
                          script: DismissDialog
                          shortcut: AB
        """.trimIndent()), "use one ASCII letter/digit, ESC, SPACE, or ENTER")
    }

    private fun compilesExplicitIdsWithoutGeneratedChoiceRules() {
        val csv = Compiler.compile(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting:
                scenes:
                  greeting:
                    options:
                      - Cut comms:
                          id: cutCommLinkNoText
                          shortcut: ESC
        """.trimIndent()))
        check(csv.contains("cutCommLinkNoText:Cut comms"), "explicit ID is emitted exactly without a namespace")
        check(csv.contains("SetShortcut cutCommLinkNoText \"\"ESCAPE\"\""), "explicit-ID option gets its shortcut")
        check(!csv.contains("sms.demo.choice.greeting."), "explicit-ID option has no generated handler")

        val explicitCsv = Compiler.compile(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting:
                scenes:
                  greeting:
                    options:
                      - Native:
                          id: externalId
                          goto: destination
                  destination:
                    options: []
        """.trimIndent()))
        check(explicitCsv.contains("externalId:Native") && explicitCsv.contains("\$option == externalId"), "explicit native IDs can have generated selection behavior")
    }

    private fun compilesRawRulesWithoutChangingStockFields() {
        val csv = Compiler.compile(rulesYaml("""
            rawRules:
              sms_LegacyCallback:
                trigger: DialogOptionSelected
                condition: |-
                  §option == salPerform
                  §customType == sms_concealed_probe score:100
                script: |-
                  sms_cConcealedProbeAddHullmod
                  SalvageEntity checkAccidents
                text: A raw rule's text.
                options: leave:Leave
        """.trimIndent()))
        check(csv.contains("\"sms_LegacyCallback\",\"DialogOptionSelected\",\"\$option == salPerform\n\$customType == sms_concealed_probe score:100\",\"sms_cConcealedProbeAddHullmod\nSalvageEntity checkAccidents\",\"A raw rule's text.\",\"leave:Leave\","), "raw rules preserve IDs and native fields")
    }

    private fun parsesMarkupAndPreservesLiteralLessThan() {
        val parsed = MarkupParser.parse("Use < as text, then <color=#FF6400>highlight</color>.")
        check(parsed.text == "Use < as text, then highlight.", "literal less-than is preserved")
        check(parsed.highlights.size == 1, "valid color markup is parsed as one highlight")
        check(parsed.highlights[0].color?.rgb == 0xffff6400.toInt(), "negative highlight hex color is exact")
        check(parsed.segments.size == 3, "plain and highlighted text is split into segments")
        check(parsed.segments[1].text == "highlight" && parsed.segments[1].color?.rgb == 0xffff6400.toInt(), "highlight segment retains text and color")
        val trailing = MarkupParser.parse("Trailing delimiter <")
        check(trailing.text == "Trailing delimiter <", "unclosed angle delimiter is rendered literally")
    }

    private fun parsesFontAndItalicMarkup() {
        val markup = "<font=victor><i>Styled <color=#FF6400>text</color></i></font>"
        val parsed = MarkupParser.parse(markup)
        check(parsed.text == "Styled text", "font and italic tags are removed from rendered text")
        check(parsed.font == "victor" && parsed.italic, "paragraph font and italics are retained")
        check(parsed.segments.size == 2 && parsed.segments[1].color?.rgb == 0xffff6400.toInt(), "font and italic styles preserve inline color spans")
        val encoded = MarkupEncoding.encode(parsed)
        check(encoded.startsWith("030100000002"), "markup payload starts with font, italic, and segment data")

        val csv = compileDebug(rulesYaml("""
            interactions:
              styles:
                scenes:
                  greeting:
                    text: '<font=victor><i>Styled</i></font>'
        """.trimIndent()))
        check(csv.contains("sms_cAddMarkupText " + MarkupEncoding.encode(MarkupParser.parse("<font=victor><i>Styled</i></font>"))), "font and italic markup uses renderer command")
        expectMarkupFailure("Normal <i>italic</i> text")
        expectMarkupFailure("<font=unknown>unsupported font</font>")
    }

    private fun parsesBuiltInColorMarkup() {
        val markup = "<color=positive>Good</color> and <color=negative>bad</color>"
        val parsed = MarkupParser.parse(markup)
        check(parsed.text == "Good and bad", "built-in color tags are removed from rendered text")
        check(parsed.segments.size == 3, "built-in colors produce independently renderable segments")
        check(parsed.segments[0].builtInColor == MarkupParser.BuiltInColor.POSITIVE, "positive color label is retained")
        check(parsed.segments[2].builtInColor == MarkupParser.BuiltInColor.NEGATIVE, "negative color label is retained")
        check(MarkupEncoding.encode(MarkupParser.parse("<color=positive>up</color>")) == "00000000000102000000027570", "positive markup uses current payload encoding")
        check(MarkupEncoding.encode(MarkupParser.parse("<color=negative>down</color>")) == "0000000000010300000004646f776e", "negative markup uses current payload encoding")

        val csv = compileDebug(rulesYaml("""
            interactions:
              colors:
                scenes:
                  greeting:
                    text: '<color=positive>Good</color> and <color=negative>bad</color>'
        """.trimIndent()))
        check(csv.contains("sms_cAddMarkupText " + MarkupEncoding.encode(parsed)), "built-in color text uses markup renderer")
        expectMarkupFailure("<color=unknown>unsupported color</color>")
    }

    private fun rejectsMalformedMarkup() {
        expectMarkupFailure("<color=#FF6400>unclosed")
        expectMarkupFailure("</color>unexpected")
        expectMarkupFailure("<bold>unsupported</bold>")
    }

    private fun expectMarkupFailure(markup: String) {
        try {
            MarkupParser.parse(markup)
            throw AssertionError("Expected malformed markup to be rejected: $markup")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }

    private fun compilesProjectCampaignRules() {
        val yaml = Files.readString(Path.of("data", "campaign", "rules.yaml"))
        val compactCsv = Compiler.compile(yaml)
        val generatedCsv = Files.readString(Path.of("data", "campaign", "rules.csv"))
        check(generatedCsv == compactCsv, "generated rules CSV matches current compiler output")
        val csv = compileDebug(yaml)

        val elevationError = "<color=#FF6400>Error: This command could not be completed</color>\nReason: Insufficient elevation"
        check(csv.contains("sms_cAddMarkupText " + MarkupEncoding.encode(MarkupParser.parse(elevationError))), "elevation markup uses a tokenizer-safe argument")
        check(!csv.contains("sms_tNucleusSalvageNoDefender"), "no legacy salvage trigger reference")
        check(!csv.contains("sms_story_"), "legacy generated prefix is absent")
        check(!csv.contains("\"sms:"), "generated rule IDs use dots")
        check(csv.contains("sms.sms_station_nucleus.option.firstcontact.continue:Continue"), "debug option IDs include option text")
        check(csv.contains("sms.sms_station_nucleus.event.salvageafterdefenders"), "nucleus defender continuation is event-bound")
        check(csv.contains("sms.sms_station_nucleus.handler.postsalvage"), "nucleus post-salvage handler is interaction-scoped")
        check(csv.contains("BeatDefendersContinue"), "defender victory trigger is migrated")
        check(csv.contains("\$salvageLeaveText = Leave"), "salvage leave label is set")
        check(csv.contains("SalvageEntity showCost"), "salvage assessment uses stock command")
        check(csv.contains("FireAll PopulateSalvageOptions2"), "stock salvage options are populated")
        check(csv.contains("PostSalvagePerform"), "post-salvage trigger is migrated")
        check(csv.contains("\$sms_NucleusSalvaged = true"), "salvage completion flag is recorded")
        check(csv.contains("!\$sms_NucleusSalvaged"), "salvage option checks local flag")
        check(!csv.contains("\$entity.sms_NucleusSalvaged"), "salvage flag scope is consistent")
        check(csv.contains("sms.sms_concealed_station.handler.salvaged"), "concealed-station completion stays with its interaction")
        check(csv.contains("sms.sms_concealed_station.event.salvagetype"), "concealed-station salvage callback targets its scene")
        check(csv.contains("sms.sms_concealed_station.event.servicebay"), "service-bay callback targets its scene")

        for (callbackTrigger in arrayOf(
            "sms_tBlankConstructClicked",
            "sms_tPseudocoreUplinkClicked",
            "sms_tRemoteBeaconNoShieldLootPicked",
            "sms_tConcealedStationHullmod",
            "sms_tConcealedStationSuperconstruct",
            "sms_tConcealedStationOfficer",
            "sms_tConcealedStationAddedHullmod",
        )) {
            check(csv.contains("\"$callbackTrigger\""), "callback trigger is authored: $callbackTrigger")
        }
        check(csv.contains("sms.sms_campaign_item_callbacks.handler.blankconstruct"), "item callbacks share handler-only interaction")
        check(csv.contains("sms.sms_campaign_item_callbacks.handler.pseudocoreuplink"), "item callback interaction keeps pseudocore callback")
        check(!csv.contains("sms.sms_campaign_item_callbacks.open.") && !csv.contains("sms.sms_campaign_item_callbacks.scene."), "handler group creates no dummy scene or start")
        check(!csv.contains("sms_tNucleusSelectOption") && !csv.contains("sms_tNucleusPopulateOptions") && !csv.contains("sms_cNucleusAddOptions"), "obsolete nucleus callbacks are absent")
        check(csv.contains("sms.sms_emitter_array.scene.firstcontact"), "emitter-array dialogue is scene-authored")
        check(csv.contains("sms.sms_remote_beacon.scene.unlooted") && csv.contains("sms.sms_remote_beacon.scene.lootresult") && csv.contains("sms.sms_remote_beacon.scene.defenderarrival"), "remote-beacon dialogue and callbacks are scene-authored")
        check(csv.contains("sms.sms_remote_beacon.event.lootresult") && csv.contains("sms.sms_remote_beacon.event.defenderarrival"), "remote-beacon callbacks are scene-bound")
        check(csv.contains("sms.sms_concealed_station.scene.firstcontact") && csv.contains("sms.sms_concealed_station.scene.servicebay") && csv.contains("sms.sms_concealed_station.scene.recoveredofficer") && csv.contains("sms.sms_concealed_station.scene.hullmodresult"), "concealed-station flows are grouped in scenes")
        check(!csv.contains("sms.sms_concealed_station_hullmod."), "separate concealed-station hullmod interaction is removed")
        check(csv.contains("sms.sms_concealed_probe.scene.defenses"), "concealed-probe encounter is scene-authored")
        check(csv.contains("sms.sms_curator_greeting.scene.static"), "curator greeting is scene-authored")
        check(csv.contains("sms.sms_insurance_fleet.scene.opening"), "insurance comms flow is scene-authored")
        check(csv.contains("sms.sms_curator_greeting.open.static") && !csv.contains("sms.sms_curator_greeting.open.hail"), "curator infers its sole start")
        check(csv.contains("sms.sms_insurance_fleet.open.opening") && !csv.contains("sms.sms_insurance_fleet.open.collection"), "insurance opening scene is explicit")
        check(csv.contains("sms.sms_insurance_fleet.handler.hail"), "insurance hail callback stays with its interaction")
        check(csv.contains("\$option == sms_oInsuranceForfeit") && csv.contains("sms_cInsuranceFraudForfeit\nFireAll sms.sms_insurance_fleet.scene.forfeited"), "forfeit option runs action and transition")
        check(csv.contains("sms_oInsuranceForfeit:Forfeit the recovered ships"), "insurance confirmation keeps its native ID")
        check(csv.contains("cutCommLinkNoText:Cut the comms link and power up weapons"), "insurance comms choice keeps native ID")
        check(!csv.contains("sms_InsuranceFleetComms"), "legacy raw insurance comms rule is removed")
        check(csv.contains("sms.sms_remote_beacon.option.containerlooted.loot_the_rest_of_the_facility:Loot the rest of the facility"), "debug remote-beacon option ID includes text")
        check(csv.contains("sms_cRemoteBeaconAdditionalLoot"), "remote-beacon choice invokes loot command")
    }

    private fun compilesSceneNamedStarts() {
        val csv = compileDebug(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting: "!§global.visited"
                  farewell:
                    - condition: §global.visited
                    - script: §global.returned = true
                scenes:
                  greeting: {}
                  farewell: {}
        """.trimIndent()))
        check(csv.contains("\"sms.demo.open.greeting\",\"OpenInteractionDialog\",\"!\$global.visited\""), "start key names scene and scalar supplies condition")
        check(csv.contains("\"sms.demo.open.farewell\",\"OpenInteractionDialog\",\"\$global.visited\",\"\$global.returned = true\nFireAll sms.demo.scene.farewell\""), "start fields preserve condition and script")
    }

    private fun rejectsListFormScenesAndStarts() {
        expectFailure(rulesYaml("""
            interactions:
              demo:
                starts:
                  - greeting: "!§global.visited"
                scenes:
                  greeting: {}
        """.trimIndent()), "Expected a mapping at interactions.demo.starts")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  - greeting: {}
        """.trimIndent()), "Expected a mapping at interactions.demo.scenes")
    }

    private fun preservesOverlappingStartConditions() {
        val csv = compileDebug(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting:
                  farewell:
                scenes:
                  greeting: {}
                  farewell: {}
        """.trimIndent()))
        check(csv.contains("\"sms.demo.open.greeting\",\"OpenInteractionDialog\",,\"FireAll sms.demo.scene.greeting\""), "unconditional starts remain native rules without compiler scores")
    }

    private fun rejectsMissingSceneTargets() {
        expectFailure(rulesYaml("""
            interactions:
              demo:
                starts:
                  missing:
                scenes:
                  greeting:
                    text: Hello.
        """.trimIndent()), "Start key must exactly match a scene name")
    }

    private fun rejectsUnrepresentableOptionLabels() {
        expectFailure(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting:
                scenes:
                  greeting:
                    options:
                      - "Text: with colon":
                          script: DismissDialog
        """.trimIndent()), "cannot contain colons")
    }

    private fun rejectsDeprecatedSchemaKeys() {
        expectFailure(rulesYaml("""
            interactions:
              demo:
                conditions: "§global.visible"
                starts:
                  greeting:
                scenes:
                  greeting: {}
        """.trimIndent()), "Unsupported field 'conditions'")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting:
                    - when: "§global.visible"
                scenes:
                  greeting: {}
        """.trimIndent()), "Unsupported field 'when'")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting:
                    - scene: greeting
                scenes:
                  greeting: {}
        """.trimIndent()), "Unsupported field 'scene'")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                startScript: ShowDefaultVisual
                scenes:
                  greeting: {}
        """.trimIndent()), "Unsupported field 'startScript'")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                scenes:
                  greeting:
                    optionsFrom: common
        """.trimIndent()), "Unsupported field 'optionsFrom'")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting:
                scenes:
                  greeting:
                    options:
                      - Conditional:
                          next: greeting
        """.trimIndent()), "Unsupported field 'next'")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting:
                scenes:
                  greeting:
                    options:
                      - Conditional:
                          cases:
                            - when: "§global.visible"
                              goto: greeting
        """.trimIndent()), "Unsupported field 'when'")
        expectFailure(rulesYaml("""
            interactions:
              demo:
                starts:
                  greeting:
                scenes:
                  greeting: {}
                handlers:
                  external:
                    trigger: DemoTrigger
                    conditions: "§global.visible"
        """.trimIndent()), "Unsupported field 'conditions'")
    }

    private fun rejectsDuplicateYamlKeys() {
        expectFailure(rulesYaml("""
            interactions: {}
            interactions: {}
        """.trimIndent()), "duplicate key")
    }

    private fun expectFailure(yaml: String, expectedMessage: String) {
        try {
            Compiler.compile(yaml)
            throw AssertionError("Expected compiler failure containing: $expectedMessage")
        } catch (e: IllegalArgumentException) {
            check(e.message.orEmpty().contains(expectedMessage), "failure message: ${e.message}")
        }
    }

    private fun expectFailureContainingOneOf(yaml: String, vararg expectedMessages: String) {
        try {
            Compiler.compile(yaml)
            throw AssertionError("Expected compiler failure containing one of: ${expectedMessages.joinToString()}")
        } catch (e: IllegalArgumentException) {
            check(
                expectedMessages.any { e.message.orEmpty().contains(it) },
                "failure message: ${e.message}",
            )
        }
    }

    private fun compileDebug(yaml: String): String = Compiler.compile(yaml, true)

    private fun rulesYaml(source: String): String = source.replace('§', '$')

    private fun check(condition: Boolean, message: String) {
        if (!condition) throw AssertionError(message)
    }
}