# Story rules authoring

`data/campaign/rules.yaml` is the human-edited source for the generated
`data/campaign/rules.csv`. The compiler writes ordinary Starsector
rule rows; it does not add a runtime dialogue engine. Triggers, condition syntax,
commands, and rule execution still follow the stock rules system.
SnakeYAML is used only by this build-time compiler; the game reads the generated
CSV and does not need the YAML parser in the mod JAR.

Run the compiler from the mod root:

```powershell
.\gradlew.bat :rulescompiler:compileRules
```

By default, generated compiler-owned identifiers are shortened to deterministic,
unique `sms.<number>` tokens. Use debug mode to emit the readable long forms,
including option text in generated option and choice-rule identifiers:

```powershell
.\gradlew.bat :rulescompiler:compileRules -PdebugRules=true
```

Debug mode is intended for inspecting generated output. It does not rename
stock triggers, raw-rule IDs, explicit option IDs, command names, or dialogue
text. The short-name table is rebuilt deterministically for each compilation;
all generated references use the same mapping.

Do not edit the generated `rules.csv` by hand. Recompile after changing the YAML.
Run `.\gradlew.bat :rulescompiler:testRules` for compiler regression checks.

## File structure

The root document has an `interactions` mapping and an optional `rawRules`
mapping. Each interaction is keyed by a stable ID and contains a named scene
mapping, trigger-specific handlers, or both. Scene interactions may also define a
default trigger, shared conditions, and optional start rules:

```yaml
interactions:
  example_station:
    trigger: OpenInteractionDialog
    condition: "$customType == example_station score:1000"
    scenes:
      introduction:
        text: "The station answers your hail."
        options:
          - Continue: mainMenu
          - Leave:
              script: DismissDialog
              shortcut: ESC
      mainMenu:
        text: "What would you like to do?"
        options: []
```

Interaction and scene names should be stable identifiers beginning with a
letter and continuing with letters, digits, underscores, or hyphens. Define
`scenes` and `starts` as mappings so all names are visible at a glance. The
compiler emits scenes and start rules in
case-insensitive alphabetical order, using case-sensitive order to break ties.
This ordering is only a deterministic translation order; it does not alter
condition expressions, add scores, or determine which matching rule wins.

## Context-free compiler grammar (EBNF)

The grammar below describes the parsed YAML value tree, using JSON-like map and
list notation to make the structure unambiguous. It is not a requirement to
write YAML with braces or commas: ordinary block YAML, flow YAML, quoted keys,
block scalars, comments, anchors, and aliases are accepted by SnakeYAML. `*`
means zero or more, `+` means one or more, and `?` means optional. Scene and
start mappings are emitted alphabetically; other mappings are traversed in
source order. Mapping order never defines rule priority, but source order can
affect CSV row order, compact token assignment, and the order of scoped
condition tests. Lists preserve their order. The compiler rejects duplicate
mapping keys and fields not listed for that mapping.

```text
document          ::= "{" [root-member ("," root-member)*] "}"
root-member       ::= "interactions" ":" interactions
                    | "rawRules" ":" raw-rules

interactions      ::= "{" [interaction-entry ("," interaction-entry)*] "}"
interaction-entry ::= identifier ":" interaction
interaction      ::= "{" [interaction-member ("," interaction-member)*] "}"
interaction-member ::= "trigger" ":" string
                     | "condition" ":" condition
                     | "script" ":" string
                     | "optionSets" ":" option-sets
                     | "starts" ":" starts
                     | "scenes" ":" scenes
                     | "handlers" ":" handlers

option-sets       ::= "{" [option-set-entry ("," option-set-entry)*] "}"
option-set-entry  ::= identifier ":" options
starts            ::= "{" start-entry ("," start-entry)* "}"
start-entry       ::= identifier ":" (condition-string | start-fields | null)
start-fields      ::= "[" [start-field ("," start-field)*] "]"
start-field       ::= "{" ("condition" ":" condition | "script" ":" string) "}"
condition-string  ::= string

scenes            ::= "{" [scene-entry ("," scene-entry)*] "}"
scene-entry       ::= identifier ":" scene
scene             ::= "{" [scene-member ("," scene-member)*] "}"
scene-member      ::= "text" ":" (string | string-sequence)
                    | "variants" ":" string-sequence
                    | "continue" ":" string
                    | "script" ":" string
                    | "goto" ":" identifier
                    | "on" ":" event
                    | "optionSets" ":" (option-set-ref | identifier-sequence)
                    | "options" ":" options
event             ::= "{" [event-member ("," event-member)*] "}"
event-member      ::= "trigger" ":" string
                    | "condition" ":" condition
                    | "fire" ":" ("FireAll" | "FireBest")

options           ::= "[" [option ("," option)*] "]"
option            ::= "{" option-text ":" (identifier | option-action) "}"
option-action     ::= "{" [option-member ("," option-member)*] "}"
option-member     ::= "id" ":" identifier
                    | "condition" ":" condition
                    | "cases" ":" cases
                    | "goto" ":" identifier
                    | "script" ":" string
                    | "response" ":" string
                    | "options" ":" string
                    | "shortcut" ":" string
                    | "order" ":" scalar
cases             ::= "[" case ("," case)* "]"
case              ::= "{" [case-member ("," case-member)*] "}"
case-member       ::= "condition" ":" condition
                    | "goto" ":" identifier
                    | "script" ":" string
                    | "response" ":" string
                    | "options" ":" string

condition         ::= string | string-sequence | scoped-condition
string-sequence   ::= "[" [string ("," string)*] "]"
identifier-sequence ::= "[" [identifier ("," identifier)*] "]"
option-set-ref    ::= identifier ("," identifier)*
scoped-condition  ::= "{" scope-entry ("," scope-entry)* "}"
scope-entry       ::= ("global" | "entity" | "local") ":" memory-tests
memory-tests      ::= "{" memory-test ("," memory-test)* "}"
memory-test       ::= string ":" boolean
boolean           ::= "true" | "false"

handlers          ::= "{" [handler-entry ("," handler-entry)*] "}"
handler-entry     ::= identifier ":" handler
handler           ::= "{" [handler-member ("," handler-member)*] "}"
handler-member    ::= "trigger" ":" string
                    | "condition" ":" condition
                    | "script" ":" string
                    | "text" ":" string
                    | "options" ":" string
                    | "notes" ":" string

raw-rules         ::= "{" [raw-rule-entry ("," raw-rule-entry)*] "}"
raw-rule-entry    ::= rule-id ":" raw-rule
raw-rule          ::= "{" [raw-rule-member ("," raw-rule-member)*] "}"
raw-rule-member   ::= "trigger" ":" string
                    | "condition" ":" string
                    | "script" ":" string
                    | "text" ":" string
                    | "options" ":" string
                    | "notes" ":" string

string            ::= non-null YAML scalar returned as a Java string
scalar            ::= YAML scalar
identifier        ::= letter (letter | digit | "_" | "-")*
rule-id           ::= letter (letter | digit | "_" | "-" | ".")*
option-text       ::= non-empty string scalar
letter            ::= ASCII letter
digit             ::= ASCII digit
```

In block YAML, write list members as indented `-` items. Lists may be empty at
the grammar level; per-field minimum lengths are defined below. `text` may be
omitted (equivalent to empty text), or be one scalar or a list of at least two
non-empty strings. `variants` must contain at least two non-empty strings and
cannot be combined with `text`. Condition lists may be empty (and then add no
tests), but any condition string in a list must be non-empty.
`optionSets` may be a comma-separated scalar or an ordered list; each name must
resolve to an option set. Option-set identifiers cannot contain commas. The
YAML reader keeps plain boolean- and number-looking scalars
as strings; `order` is parsed separately as a finite number.

### Semantic constraints beyond the grammar

- The root map and all nested maps have exactly the allowed fields shown above;
  each key occurs at most once. YAML keys must be strings. A document may omit
  either or both root fields.
- Interaction, scene, start, handler, option-set, and explicit option IDs use
  `letter[letter|digit|_|-]*`; raw rule IDs additionally permit dots. Generated
  CSV rule IDs must be unique.
  Mappings may be empty where the grammar uses `*`, but an interaction must
  ultimately contain at least one scene or one handler.
- If an interaction has scenes and omits `starts`, its alphabetically first
  scene is the implicit start. If `starts` is present, it must be non-empty and
  every start key must exactly match a scene name in that interaction.
  Handler-only interactions
  omit `starts`; they cannot define starts without scenes.
- Each scene `goto`, option `goto`, case `goto`, scene reference, and
  `optionSets` name must resolve. `on.trigger`, handler `trigger`, and raw-rule
  `trigger` must be non-empty strings; the compiler otherwise leaves stock and
  mod-defined trigger names alone.
- A scene event requires `trigger`; `fire` defaults to `FireAll` and accepts
  only `FireAll` or `FireBest`. An event condition is independent of the
  interaction's start condition.
- Each option list item is a one-entry map from display text to either a
  destination identifier or an action map. Display text cannot be blank,
  contain `:`, contain a line break, or contain markup. An explicit `id` is
  optional; without one, an option needs an action. A native ID without an
  action is allowed for options handled externally. A `cases` list is non-empty,
  each case has a non-empty condition and at least one action (`goto`, `script`,
  `response`, or native `options`), and cases cannot be combined with those
  action fields at the option level. Exact duplicate case conditions and
  duplicate option IDs within a scene (including imported sets) are rejected.
- `condition` accepts a stock condition string, a list of stock condition
  strings (emitted as separate lines), or a non-empty map of `global`,
  `entity`, and/or `local` memory tests. Each scoped map must contain at least
  one key with a `true` or `false` value (case-insensitive). Conditions are
  otherwise passed to Starsector without parsing or rewriting their expression
  language.
- `shortcut` accepts one ASCII letter/digit, `ESC`/`ESCAPE`, `SPACE`, or
  `ENTER`; `ENTER` compiles to the stock key name `RETURN`. `order` must parse
  as a finite number. Native option payloads in action `options`, handler
  `options`, and raw-rule `options` are strings and are passed to stock rules.
- Scene references embedded in `script` fields use `{{sceneId}}` for the
  current interaction or
  `{{interactions.interactionId.scenes.sceneId}}` across interactions. They are
  resolved in start, scene, handler, and option scripts; raw-rule scripts are
  deliberately emitted verbatim.

```text
scene-reference ::= "{{" identifier "}}"
                  | "{{interactions." identifier ".scenes." identifier "}}"
```

Markup is a nested subgrammar, not part of YAML syntax. It is recognized in
scene `text`, option `response`, and handler `text`; variants, option labels,
scripts, and raw-rule text do not use the markup compiler:

```text
markup-text ::= (plain-text | color-span | font-span | italic-span)*
color-span  ::= "<color=" color ">" markup-text "</color>"
color       ::= "#" hex-digit hex-digit hex-digit hex-digit hex-digit hex-digit
              | "positive" | "negative"
font-span   ::= "<font=" font ">" markup-text "</font>"
font        ::= "insignia" | "orbitron" | "victor" | "small_insignia"
              | "smallinsignia" | "small-insignia"
italic-span ::= "<i>" markup-text "</i>"
              | "<em>" markup-text "</em>"
```

Markup tag names and named colors/fonts are case-insensitive. Tags must be
balanced and properly nested. Font and italic styling must cover the entire
text value; only color spans may vary inline. Other HTML-like tags are rejected
when they are parsed as markup. Literal text without recognized markup passes
through unchanged.

### Starts

If `starts` is omitted, the compiler creates one entry rule for the
alphabetically first scene. Use explicit `starts` when entry behavior depends
on conditions or when different situations should open different scenes. Each
key in the `starts` mapping must exactly match a scene name. Its value is either
a condition shorthand or an ordered list of start fields (`condition` and/or
`script`):

```yaml
starts:
  introduction: "!$global.visited"
  mainMenu:
    - condition: $global.visited
    - script: $global.returned = true
```

The compiler emits start rules alphabetically by key but preserves their native
conditions and scores exactly as authored. Alphabetical order is not a priority
or `if/else` policy: when multiple starts match, Starsector's rule engine
selects among them according to its normal matching and scoring behavior.
Each rule uses the interaction's `trigger` and `condition`; the start key is
the exact scene name and destination. A scalar start value supplies its
condition. In the list form, each item must be a one-field mapping containing
`condition` or `script`; each field may occur at most once. A `script` runs after the
interaction-level `script` and before the generated `FireAll` call. A key with
an empty value is an unconditional start. An explicitly empty `starts` mapping
is invalid.

An interaction containing only `handlers` may omit both `scenes` and `starts`;
the compiler emits only the handler rows, without a synthetic dialog entry or
empty scene. A handler-only interaction must contain at least one handler.

The default interaction trigger is `OpenInteractionDialog`; set another stock or
mod-defined trigger for event-driven scenes such as comms or fleet encounters.
Use a scene's `on` field when an external trigger should enter a scene directly.
Keep action-only callbacks in an interaction's `handlers` and reserve root-level
`rawRules` for rows that cannot be usefully expressed as a scene or handler.

### Scenes and text

Each interaction can define a shared `script` and named `optionSets`. The
interaction-level `script` runs before a start's own `script` and the generated
`FireAll` scene dispatch. This is useful for setup shared by all entry rules,
such as a visual command.

Each scene can have `text`, `script`, `goto`, `on`, `options`, and
`optionSets`:

- A scalar `text` displays one text passage.
- A list of `text` strings creates sequential pages. Set `continue` to the
  option label used between pages:

  ```yaml
  text:
    - |-
      The first passage can contain multiple paragraphs.

      It remains one page.
    - |-
      This passage is shown after Continue is selected.
  continue: Continue
  ```

  The compiler creates the intermediate triggers, option IDs, and
  `DialogOptionSelected` rules. The scene `script` runs only on its first page;
  authored options and `optionSets` are applied on the final page. A `continue`
  label is required for two or more pages and is invalid for a single page.
- `variants` is an alternative to `text`: it is a list of at least two
  alternative passages. The compiler joins them with the stock CSV `OR`
  separator so the game selects one alternative. Color markup is not supported
  in variants.
- `on` binds an external event to this scene. The required `trigger`, optional
  `condition`, and optional `fire` (`FireAll` by default, or `FireBest`) compile
  to a native rule that dispatches the scene. The selected fire mode is
  preserved; this does not change the matching semantics of the stock command.
- `optionSets` names option sets from this interaction. Use a scalar for one
  set or a comma-separated string (for example, `optionSets: leave, common`)
  for multiple sets; an ordered YAML list is also accepted. Option-set IDs
  cannot contain commas. Options written directly on the scene appear first;
  imported sets are appended in reference order.
  This copies only option definitions, not another scene's text or script.
- `script` runs when the scene is entered. For paged scenes it runs only on the
  first page.
- `goto` names another scene in this interaction and emits `FireAll` to it.
  For paged scenes the transition runs after the final page, after the scene's
  authored script.

Do not specify both `text` and `variants`. Text fields support the compiler's
`<color=#RRGGBB>...</color>`, `<color=positive>...</color>`, and
`<color=negative>...</color>` markup, which is converted to the mod's markup
command instead of being emitted as literal CSV markup. The `positive` and
`negative` labels resolve at runtime through Starsector's
`Misc.getPositiveHighlightColor()` and `Misc.getNegativeHighlightColor()`;
hex colors remain fixed RGB values. `<font=insignia>`,
`<font=orbitron>`, `<font=victor>`, and `<font=small_insignia>` select a
paragraph font; `<i>...</i>` (or `<em>...</em>`) italicizes the paragraph.
Color markup may still highlight inline portions of that paragraph. Font and
italic tags must cover the entire text value: the compiler rejects mixed
font/italic runs because Starsector's text-panel label has one font and one
italic transform for the whole label, rather than a per-character style API.
The public `TextPanelAPI` font setters and `LabelAPI.italicize()` implement
these styles. The reflection bridge can reach internal members, but the
renderer source confirms that the font and italic transform are label-wide;
using reflection would not provide safe inline typography. Bold, underline,
strike-through, and size spans remain unsupported.

Markup rendering commands run before the authored scene script so text is
added before scene side effects.

## Options

`options` is an ordered YAML list. Each item maps the displayed text to a scene
ID or action mapping. Use `optionSets` on an interaction to define reusable
lists of options, then reference one or more names with a scene's
`optionSets`. Local options appear first and imported options are appended in
the order named. Option sets copy only option definitions; they do not run
another scene's text or script:

```yaml
interactions:
  example_station:
    optionSets:
      leave:
        - Leave:
            script: DismissDialog
            shortcut: ESC
    scenes:
      introduction:
        options:
          - Continue: mainMenu
        optionSets: leave
```

For multiple sets, use comma separation (`optionSets: leave, common`) or an
ordered list (`optionSets: [leave, common]`).

The option's `id` is optional. When omitted, its generated ID is based on the
display text and namespaced by interaction and scene. Generated choice-rule
IDs also include that option text. Default compact mode maps these compiler-
generated names to unique `sms.<number>` tokens; debug mode emits the readable
long forms. Identical option text within the same scene produces the same
generated name. Compact aliases are assigned in deterministic compiler
emission order, so adding or reordering generated symbols can renumber later
aliases. Use an explicit `id` when an option needs a distinct, stable, or
externally referenced ID.
The compiler creates a generated selection rule when an action is defined. An
explicit `id` is emitted unchanged. An ID with no action is an
externally handled/native option; an explicit ID may also define `goto`,
`script`, `response`, or `options`, in which case the generated selection rule
matches `$option` against that exact ID. Labels cannot contain `:` or line
breaks because the native CSV option syntax uses `:` as its separator.

Supported action fields are:

- `condition`: controls whether the option is contributed to the menu. It is
  evaluated while the scene's options are built, separately from selection
  cases.
- `goto`: a single destination scene; it can be combined with `script` and/or
  `response`.
- `cases`: an ordered list of conditional actions for the same visible option.
- `script`: stock rule-command script to execute when selected.
- `response`: text to add after selecting the option.
- `options`: native option lines to add after selection; useful when a stock
  command or callback expects fixed option IDs.
- `shortcut`: one ASCII letter or digit, `SPACE`, `ENTER`, or `ESC` (case-
  insensitive). `ENTER` is emitted as LWJGL's `RETURN` key name.
- `order`: numeric option ordering value for the stock option panel.
- `id`: exact native option ID, as described above.

### Conditional choices

Use `condition` for the shared visibility rule and `cases` for what happens
after selection. Each case requires its own `condition` and at least one of
`goto`, `script`, `response`, or `options`:

```yaml
options:
  - Assess the station:
      condition:
        - $global.station_shutdown
        - $global.station_unsealed
        - "!$global.station_salvaged"
      cases:
        - condition: "!$global.defenders_defeated"
          goto: salvageAssessment
        - condition: $global.defenders_defeated
          script: |-
            $salvageLeaveText = Leave
            SalvageEntity showCost
            FireAll PopulateSalvageOptions2
```

The option is visible only when every option-level condition passes. Once
selected, each matching case is a separate native `DialogOptionSelected` rule;
this is not a guaranteed `if/else` chain. Conditions should be mutually
exclusive when only one action should run. The compiler rejects duplicate
case-condition expressions but cannot prove arbitrary Starsector expressions
exclusive. Conditions can have side effects, so the compiler does not reorder
or factor option-level and case-level conditions. A case's `options` field
emits native option lines exactly as authored, without generated IDs.

Each string in a `condition` list becomes a separate stock condition line; they
are ANDed by the rules engine. A multiline scalar can express the same
conditions. Quote expressions that begin with `!`, since YAML otherwise treats
`!` as a tag indicator.

For simple boolean memory checks, `condition` can also be a scoped mapping:

```yaml
condition:
  global:
    station_shutdown: true
    station_salvaged: false
  local:
    already_visited: false
```

This compiles to `$global.station_shutdown`, `!$global.station_salvaged`, and
`!$already_visited`. Use a string or list for conditions that require the full
stock rule-expression syntax.

## Reusing YAML values

SnakeYAML supports standard YAML anchors and aliases. Use them to share repeated
scalar destinations or action mappings without adding compiler-specific
reference syntax:

```yaml
scenes:
  menu:
    options:
      - Go back: &backToMenu mainMenu
  confirmation:
    options:
      - Go back: *backToMenu
```

Aliases reuse the YAML value only; each option still gets its own generated
ID, scoped to its scene.

## Raw handlers and stock rules

Use a scene-level `on` binding when an external trigger should display or enter
that scene. Use `handlers` for triggers that only run commands and do not need
scene text or options. Each handler becomes one native rule row. If an
interaction has no player-facing scenes, use it as a handler-only group to keep
related callbacks together:

```yaml
handlers:
  afterBattle:
    trigger: BeatDefendersContinue
    condition: "$customType == example_station score:100"
    script: FireAll {{interactions.example_station.scenes.salvageAssessment}}
```

Handler fields are `trigger` (required), `condition`, `script`, `text`,
`options`, and `notes`. These values are emitted as native CSV fields; handler
conditions and scripts use stock Starsector syntax. In compiler-managed
scripts, `{{sceneId}}` expands to a scene trigger in the current interaction;
use `{{interactions.interactionId.scenes.sceneId}}` to reference a scene in any
interaction. Both forms are validated and are supported in scene, start,
handler, and option scripts. The former `{{scene.sceneId}}` syntax is invalid.

Event bindings use a different execution path: the generated callback rule
fires the named scene with `FireAll` by default, or `FireBest` when explicitly
requested. Put a callback's exact trigger condition on the scene's `on`
mapping; an interaction's start `condition` does not implicitly apply to event
bindings.

Use top-level `rawRules` for rows that must retain a fixed rule ID, trigger, or
option ID—for example, callbacks called directly by Java or options created
dynamically by a command:

```yaml
rawRules:
  sms_LegacySalvageCallback:
    trigger: DialogOptionSelected
    condition: |-
      $option == salPerform
      $customType == example_probe score:100
    script: |-
      sms_cExampleProbeSalvage
      SalvageEntity checkAccidents
```

The mapping key becomes the exact native rule ID. `trigger` is required;
`condition`, `script`, `text`, `options`, and `notes` are emitted verbatim as
the corresponding stock CSV fields. Prefer scenes for ordinary dialogue and
reserve raw rules for engine or Java integration points that need exact stock
identifiers.

## Output model and limitations

Generated IDs use the `sms.<interaction>...` namespace. Starts invoke scenes
with `FireAll`; options generate `DialogOptionSelected` rules conditioned on
`$option`; direct destinations invoke the target scene with `FireAll`. This
means generated rules retain the stock rule engine's matching, condition,
command, scoring, and dialog lifecycle behavior.

The compiler validates scene references, event dispatch modes, option-set
references, option shape, supported shortcuts, duplicate YAML keys, and
generated rule IDs. It does not statically validate arbitrary stock commands,
memory expressions, custom handler triggers, or whether case conditions are
logically exclusive. For behavior outside this scene/choice model, use a
handler or an existing/custom stock rule command.