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

Do not edit the generated `rules.csv` by hand. Recompile after changing the YAML.
Run `.\gradlew.bat :rulescompiler:testRules` for compiler regression checks.

## File structure

The root document has an `interactions` mapping and an optional `rawRules`
mapping. Each interaction is keyed by a stable ID and contains its trigger,
optional rule conditions, an ordered scene list, optional start rules, and
optional trigger-specific handlers:

```yaml
interactions:
  example_station:
    trigger: OpenInteractionDialog
    condition: "$customType == example_station score:1000"
    scenes:
      - introduction:
          text: "The station answers your hail."
          options:
            - Continue: mainMenu
            - Leave:
                script: DismissDialog
                shortcut: ESC
      - mainMenu:
          text: "What would you like to do?"
          options: []
```

Interaction and scene names should be stable identifiers using letters,
digits, and underscores. The scene list order determines scene compilation
order; option and start order also follow their YAML mapping/list order. Existing
map-form `scenes` inputs remain accepted for compatibility, but new stories
should use the list form.

### Starts

If `starts` is omitted, the compiler creates one entry rule for the first scene
in the ordered `scenes` list. Use explicit `starts` when entry behavior depends
on conditions or when different situations should open different scenes. Each
entry under `starts` creates a rule with the interaction's `trigger` and
`condition`. `scene` is required. `condition` adds conditions for that start, and
`script` runs before the compiler-generated `FireAll` call for the scene. An
explicit but empty `starts` mapping is invalid.

The default interaction trigger is `OpenInteractionDialog`; set another stock or
mod-defined trigger for event-driven scenes such as comms, salvage callbacks, or
fleet encounters. Keep callback-only behavior in an interaction's `handlers`
when it does not represent a player-facing scene. Reserve root-level `rawRules`
for rules that cannot be usefully expressed as an interaction or handler.

### Scenes and text

Each scene can have `text`, `script`, `options`, and `optionsFrom`:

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
  authored options and `optionsFrom` are applied on the final page. A `continue`
  label is required for two or more pages and is invalid for a single page.
- `variants` is an alternative to `text`: it is a list of at least two
  alternative passages. The compiler joins them with the stock CSV `OR`
  separator so the game selects one alternative. Color markup is not supported
  in variants.
- `optionsFrom: otherScene` fires that scene's trigger while building this
  scene's final page. It can be useful for sharing dynamic options, but it also
  runs the source scene's text and script; use a dedicated options-only scene
  when that is not desired.
- `script` runs when the scene is entered. For paged scenes it runs only on the
  first page.

Do not specify both `text` and `variants`. Text fields also support the
compiler's `<color=#RRGGBB>...</color>` markup, which is converted to the
mod's markup command instead of being emitted as literal CSV markup.

## Options

`options` is an ordered YAML list. Each item is a one-entry mapping: its key is
the exact option text shown to the player, and its value is either a destination
scene or a mapping of action fields. This avoids repeating the label in a
separate `text` field:

```yaml
options:
  - Continue: nextScene
  - "[Check status]": statusScene
  - Leave:
      script: DismissDialog
      shortcut: ESC
```

The option's `id` is optional. When omitted, the compiler derives it from the
display text (lowercase words joined with underscores), namespaces it by
interaction and scene, and creates a generated scene-selection rule. Set an
explicit `id` only when the exact engine or command-defined ID is needed; it is
emitted unchanged and no scene-selection rule is generated. These options must
be handled by the game or an interaction `handler`, so they cannot define
`goto`, `script`, `response`, or `options`. Labels cannot contain `:` or line
breaks because the native CSV option syntax uses `:` as its separator.

Supported action fields are:

- `goto`: a scene ID, or a list of conditional branches (below).
- `script`: stock rule-command script to execute when selected.
- `response`: text to add after selecting the option.
- `options`: native option lines to add after selection; useful when a stock
  command or callback expects fixed option IDs.
- `shortcut`: currently only `ESC` is supported.
- `order`: numeric option ordering value for the stock option panel.
- `id`: exact native option ID, as described above.

An option can combine a direct `goto` scene with `script` and/or `response`.
For instance, set a campaign memory value in `script` and then transition with
`goto`.

### Conditional choices

Use a list under `goto` when the same visible choice has different effects
depending on conditions. Branch order is preserved. Each branch requires
`condition` and must specify at least one of `scene`, `script`, `response`, or
`options`:

```yaml
options:
  - Assess the station:
      goto:
        - condition:
            - $global.station_shutdown
            - $global.station_unsealed
            - "!$global.station_salvaged"
          scene: salvageAssessment
        - condition: "$global.station_shutdown\n$global.station_unsealed\n$global.defenders_defeated"
          script: |-
            $salvageLeaveText = Leave
            SalvageEntity showCost
            FireAll PopulateSalvageOptions2
```

A conditional branch can set `options` to native option lines when those IDs
are consumed by an existing stock command or handler. Unlike scene-generated
choices, those option IDs are emitted exactly as authored and are not given the
interaction/scene namespace.

Each string in a `condition` list becomes a separate stock condition line; they are
ANDed by the rules engine. A multiline scalar can express the same conditions.
Quote expressions that begin with `!`, since YAML otherwise treats `!` as a
tag indicator. Conditions should be mutually exclusive where only one branch
should execute.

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
  - menu:
      options:
        - Go back: &backToMenu mainMenu
  - confirmation:
      options:
        - Go back: *backToMenu
```

Aliases reuse the YAML value only; each option still gets its own generated
ID, scoped to its scene.

## Raw handlers and stock rules

Use `handlers` for triggers that are not ordinary scene selections, such as a
battle continuation or post-salvage callback. Each handler becomes one native
rule row:

```yaml
handlers:
  afterBattle:
    trigger: BeatDefendersContinue
    condition: "$customType == example_station score:100"
    script: FireAll {{scene.salvageAssessment}}
```

Handler fields are `trigger` (required), `condition`, `script`, `text`,
`options`, and `notes`. These values are emitted as native CSV fields; handler
conditions and scripts use stock Starsector syntax. `{{scene.sceneId}}` in a
script expands to that interaction's generated scene trigger.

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

The compiler validates scene references, option shape, supported shortcuts,
duplicate YAML keys, and generated rule IDs. It does not statically validate
arbitrary stock commands, memory expressions, custom handler triggers, or
whether branch conditions are logically exclusive. For behavior outside this
scene/choice model, use a raw handler or an existing/custom stock rule command.