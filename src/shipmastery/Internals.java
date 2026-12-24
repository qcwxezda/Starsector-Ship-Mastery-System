package shipmastery;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.util.Pair;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import shipmastery.aicoreinterface.AICoreInterfacePlugin;
import shipmastery.mastery.MasteryEffect;
import shipmastery.mastery.data.HullMasteryData;
import shipmastery.mastery.data.MasteryInfo;
import shipmastery.mastery.data.MasteryLevelData;
import shipmastery.mastery.preset.PresetCheckScript;
import shipmastery.mastery.stats.ShipStat;
import shipmastery.plugin.ModPlugin;
import shipmastery.util.IntRef;
import shipmastery.util.MasteryUtils;
import shipmastery.util.Utils;

import java.io.IOException;
import java.util.*;
import java.util.function.Function;

@SuppressWarnings("unchecked")
final class Internals {

    // Maps stat ids to their singleton stat objects
    private static final Map<String, ShipStat> statSingletonMap = new HashMap<>();
    // Maps AI core ids to their singleton interface plugins
    private static final Map<String, AICoreInterfacePlugin> aiCoreInterfaceSingletonMap = new HashMap<>();
    // Maps mastery effect classes to their ids
    private static final Map<Class<?>, String> effectToIdMap = new HashMap<>();
    // Maps mastery ids to the cached selection weights for each hull
    private static final Map<String, Map<String, Float>> selectionWeightMap = new HashMap<>();
    // Keep track of all rerolled ships this save, as their mastery effects must be recreated on game load.
    private static final Set<String> rerolledSpecs = new HashSet<>();
    // Maps preset names to scripts that check whether a hull matches the preset
    private static final Map<String, PresetCheckScript> presetNameToCheckerMap = new HashMap<>();
    // Maps hull ids to their mastery data
    private static final Map<String, HullMasteryData> masteryMap = new HashMap<>();
    private static JSONObject masteryAssignments;
    // Maps mastery ids to their metadata
    private static final Map<String, MasteryInfo> masteryInfoMap = new HashMap<>();
    // Maps alias hull ids to their parent hull ids
    private static final Map<String, String> masteryAliasMap = new HashMap<>();
    private static boolean shouldGenerate = true;

    private Internals() {}

    static void addRerolledSpecThisSave(ShipHullSpecAPI spec) {
        rerolledSpecs.add(spec.getHullId());
    }

    static void clearRerolledSpecsThisSave() {
        rerolledSpecs.clear();
    }

    static int getMaxMasteryLevel(ShipHullSpecAPI spec) {
        HullMasteryData data = masteryMap.get(Utils.getRestoredHullSpecId(spec));
        return data == null ? 0 : data.getMaxLevel();
    }

    static MasteryLevelData getLevelData(ShipHullSpecAPI spec, int level) {
        String id = Utils.getRestoredHullSpecId(spec);
        HullMasteryData masteryData = masteryMap.get(id);
        if (masteryData == null) return null;
        generateIfNeeded(spec);
        return masteryData.getDataForLevel(level);
    }

    static MasteryLevelData getLevelDataNoGenerate(ShipHullSpecAPI spec, int level) {
        HullMasteryData masteryData = masteryMap.get(Utils.getRestoredHullSpecId(spec));
        return masteryData == null ? null : masteryData.getDataForLevel(level);
    }

    // prevent infinite recursion
    static void generateIfNeeded(ShipHullSpecAPI spec) {
        String id = Utils.getRestoredHullSpecId(spec);
        HullMasteryData masteryData = masteryMap.get(id);
        if (masteryData == null) return;
        // Don't generate if so early in the load process that the persistent data hasn't been loaded yet
        Boolean b = (Boolean) Global.getSector().getPersistentData().get(ModPlugin.RANDOM_MODE_KEY);
        if (b == null) return;
        if (!masteryData.isGenerated() && shouldGenerate) {
            try {
                shouldGenerate = false;
                generateMasteries(spec);
                masteryData.setGenerated(true);
                shouldGenerate = true;
            } catch (InstantiationException | IllegalAccessException | NoSuchMethodException e) {
                throw new RuntimeException(e);
            }
        }
    }

    static void loadStats() throws NoSuchMethodException, IllegalAccessException, JSONException, IOException, ClassNotFoundException {
        JSONArray statsList = Global.getSettings().getMergedSpreadsheetData("id", "data/shipmastery/stats_list.csv");
        for (int i = 0; i < statsList.length(); i++) {
            JSONObject item = statsList.getJSONObject(i);
            String id = item.getString("id");
            String className = item.getString("location");
            Class<?> cls = Global.getSettings().getScriptClassLoader().loadClass(className);
            ShipStat stat = (ShipStat) Utils.instantiateClassNoParams(cls);
            stat.id = id;
            stat.description = item.getString("description");
            stat.tier = item.optInt("tier", 1);
            stat.defaultAmount = (float) item.optDouble("default_amount", 1f);
            stat.tags.addAll(Arrays.asList(item.getString("tags").trim().split("\\s+")));
            statSingletonMap.put(id, stat);
        }
    }

    static AICoreInterfacePlugin getAICoreInterfacePlugin(String coreId) {
        return aiCoreInterfaceSingletonMap.get(coreId);
    }

    static Map<String, AICoreInterfacePlugin> getAICoreInterfaceSingletonMap() {
        return Collections.unmodifiableMap(aiCoreInterfaceSingletonMap);
    }

    static void loadAICoreInterfaces() throws NoSuchMethodException, IllegalAccessException, JSONException, IOException, ClassNotFoundException, InstantiationException {
        JSONArray interfaceList = Global.getSettings().getMergedSpreadsheetData("commodity_id", "data/shipmastery/ai_core_interface_list.csv");
        for (int i = 0; i < interfaceList.length(); i++) {
            JSONObject item = interfaceList.getJSONObject(i);
            String commodityId = item.getString("commodity_id");
            String className = item.getString("plugin");
            Class<?> cls = Global.getSettings().getScriptClassLoader().loadClass(className);
            var plugin = Utils.instantiateClassNoParams(cls);
            if (!(plugin instanceof AICoreInterfacePlugin p)) {
                throw new InstantiationException("plugin "
                        + className
                        +  " in ai_core_interface_list.csv must implement shipmastery.aicoreinterface.AICoreInterfacePlugin");
            }
            aiCoreInterfaceSingletonMap.put(commodityId, p);
        }
    }

    static shipmastery.mastery.data.MasteryGenerator makeGenerator(String rawString) {
        String[] strList = rawString.trim().split("\\s+");
        String id = strList[0];
        String[] params = Arrays.copyOfRange(strList, 1, strList.length);
        MasteryInfo info = masteryInfoMap.get(id);
        if (info == null) {
            throw new RuntimeException("Unknown mastery effect: " + id);
        }
        return new shipmastery.mastery.data.MasteryGenerator(info, params);
    }

    static void processLevelData(Object generator, MasteryLevelData data, String optionId)
            throws JSONException {
        if (generator instanceof String) {
            data.addGeneratorToList(optionId, makeGenerator((String) generator));
        }
        // Array of strings means no options, just a list of mastery effects
        else if (generator instanceof JSONArray array) {
            if (array.length() == 0) return;
            for (int i = 0; i < array.length(); i++) {
                try {
                    String effectString = array.getString(i);
                    data.addGeneratorToList(optionId, makeGenerator(effectString));
                } catch (JSONException e) {
                    throw new RuntimeException(array.getString(i) + " is not a string");
                }
            }
        }
        else if (generator instanceof JSONObject json) {
            for (var it = json.keys(); it.hasNext(); ) {
                if (!(it.next() instanceof String key)) continue;
                processLevelData(json.get(key), data, key);
            }
        }
        else {
            throw new RuntimeException("Unable to parse generator: " + generator);
        }
    }

    /** The boolean in the pair is True if the level was directly set and False if the level was propagated from a preset. */
    static Map<Integer, Pair<MasteryLevelData, Boolean>> initMasteries(
            String name,
            Set<String> presetChain,
            Map<String, Map<Integer, Pair<MasteryLevelData, Boolean>>> cachedPresetData,
            IntRef savedMaxLevel) throws JSONException {
        var cached = cachedPresetData.get(name);
        if (cached != null) {
            return cached;
        }

        if (presetChain.contains(name)) {
            throw new RuntimeException("Circular mastery preset dependency: " + presetChain + " -> " + name);
        }

        Map<Integer, Pair<MasteryLevelData, Boolean>> levelDataMap = new HashMap<>();
        Integer maxLevel = null;
        JSONObject json = (JSONObject) masteryAssignments.opt(name);
        presetChain.add(name);

        if (json != null && json.has("maxLevel")) {
            maxLevel = json.getInt("maxLevel");
        }

        Object presetStringOrArray = json == null ? null : json.opt("preset");
        List<String> presets = new ArrayList<>();
        if (presetStringOrArray != null) {
            if (presetStringOrArray instanceof String str) {
                presets.add(str);
            } else {
                JSONArray jsonArray  = (JSONArray) presetStringOrArray;
                for (int i = 0; i < jsonArray.length(); i++) {
                    presets.add(jsonArray.getString(i));
                }
            }
        }

        // No declared presets
        // If itself a preset, then use _DEFAULT_
        // If a hull spec, then check all possible presets
        if (presets.isEmpty() && !Objects.equals(name, ShipMastery.DEFAULT_PRESET_NAME)) {
            if (Utils.allHullSpecIds.contains(name)) {
                List<Pair<String, Float>> presetsWithScore = new ArrayList<>();
                for (var entry : presetNameToCheckerMap.entrySet()) {
                    if (entry.getValue() == null) continue;
                    float score = entry.getValue().computeScore(Global.getSettings().getHullSpec(name));
                    if (score > 0f) {
                        presetsWithScore.add(new Pair<>(entry.getKey(), score));
                    }
                }
                presetsWithScore.sort(Comparator.comparing((Function<Pair<String, Float>, Float>) (a -> a.two)).reversed());
                for (var pair : presetsWithScore) {
                    presets.add(pair.one);
                }
            }
        }

        // Still empty, use default spec
        if (presets.isEmpty() && !Objects.equals(name, ShipMastery.DEFAULT_PRESET_NAME)) {
            presets.add(ShipMastery.DEFAULT_PRESET_NAME);
        }

        Map<String, Map<Integer, Pair<MasteryLevelData, Boolean>>> presetLevelData = new LinkedHashMap<>();
        for (String preset : presets) {
            // Check that the preset is actually a preset
            if (!presetNameToCheckerMap.containsKey(preset)) {
                throw new RuntimeException("Unknown mastery preset: " + preset);
            }
            var data = initMasteries(preset, presetChain, cachedPresetData, savedMaxLevel);
            presetLevelData.put(preset, data);
            if (maxLevel == null) {
                maxLevel = savedMaxLevel.value;
            }
        }

        int ml = maxLevel == null ? 0 : maxLevel;
        if (json != null && json.has("levels")) {
            JSONObject levels = (JSONObject) json.get("levels");
            Iterator<String> itr = levels.keys();
            while (itr.hasNext()) {
                String levelStr = itr.next();
                int level;
                if ("max".equals(levelStr.toLowerCase(Locale.ROOT))) {
                    level = ml;
                } else {
                    level = Integer.parseInt(levelStr);
                }
                MasteryLevelData levelData = new MasteryLevelData(name, level);
                processLevelData(levels.get(levelStr), levelData, "");
                levelDataMap.put(level, new Pair<>(levelData, true));
            }
        }

        for (int i = 1; i <= ml; i++) {
            if (levelDataMap.containsKey(i)) continue;
            for (var presetEntry : presetLevelData.entrySet()) {
                var data = presetEntry.getValue();
                var levelData = data.get(i);
                if (levelData == null) continue;
                if (levelData.two) {
                    copyLevelGenerators(name, levelDataMap, i, levelData);
                    break;
                }
            }
            // No preset matches, use _DEFAULT_
            if (!levelDataMap.containsKey(i)) {
                var defaultData = cachedPresetData.get(ShipMastery.DEFAULT_PRESET_NAME);
                if (defaultData == null) {
                    continue;
                }
                var levelData = defaultData.get(i);
                if (levelData == null) continue;
                if (levelData.two) {
                    copyLevelGenerators(name, levelDataMap, i, levelData);
                }
            }
        }

        HullMasteryData masteryData = new HullMasteryData(name, ml);
        MasteryInfo defaultInfo = getMasteryInfo("EmptyMastery");
        for (int i = 1; i <= ml; i++) {
            if (levelDataMap.get(i) == null || levelDataMap.get(i).one.getGeneratorsLists().isEmpty()) {
                MasteryLevelData data = new MasteryLevelData(name, i);
                data.addGeneratorToList("", new shipmastery.mastery.data.MasteryGenerator(defaultInfo, null));
                masteryData.setLevelData(i, data);
            } else {
                masteryData.setLevelData(i, levelDataMap.get(i).one);
            }
        }
        masteryMap.put(name, masteryData);
        savedMaxLevel.value = maxLevel;
        presetChain.remove(name);
        cachedPresetData.put(name, levelDataMap);
        return levelDataMap;
    }

    private static void copyLevelGenerators(
            String name,
            Map<Integer, Pair<MasteryLevelData, Boolean>> levelDataMap,
            int level,
            Pair<MasteryLevelData, Boolean> levelData) {
        MasteryLevelData copy = new MasteryLevelData(name, level);
        for (var entry2 : levelData.one.getGeneratorsLists().entrySet()) {
            for (shipmastery.mastery.data.MasteryGenerator generator : entry2.getValue()) {
                copy.addGeneratorToList(entry2.getKey(), generator);
            }
        }
        levelDataMap.put(level, new Pair<>(copy, false));
    }

    static void initMasteries(boolean randomMode) throws JSONException, IOException, ClassNotFoundException, NoSuchMethodException, IllegalAccessException {
        masteryMap.clear();
        presetNameToCheckerMap.clear();

        JSONObject presets = Global.getSettings().getMergedJSON("data/shipmastery/mastery_presets.json");

        // Populate tag and built-in mod to default presets map
        Iterator<String> itr = presets.keys();
        while (itr.hasNext()) {
            String name = itr.next();
            JSONObject obj = presets.optJSONObject(name);
            if (obj == null) continue;
            if (obj.has(ShipMastery.PRESET_CHECK_KEY)) {
                String className = obj.getString(ShipMastery.PRESET_CHECK_KEY);
                presetNameToCheckerMap.put(name,
                        (PresetCheckScript) Utils.instantiateClassNoParams(Global.getSettings().getScriptClassLoader().loadClass(className)));
            } else {
                presetNameToCheckerMap.put(name, null);
            }
        }

        if (!randomMode) {
            masteryAssignments = Global.getSettings().getMergedJSON("data/shipmastery/mastery_assignments.json");
            itr = presets.keys();
            while (itr.hasNext()) {
                String name = itr.next();
                masteryAssignments.put(name, presets.getJSONObject(name));
            }

            for (ShipHullSpecAPI spec : Global.getSettings().getAllShipHullSpecs()) {
                spec = Utils.getRestoredHullSpec(spec);
                String id = spec.getHullId();
                if (!masteryMap.containsKey(id)) {
                    initMasteries(id, new LinkedHashSet<>(), new HashMap<>(), new IntRef());
                }
            }
        }
        else {
            JSONObject defaultPreset = presets.getJSONObject(ShipMastery.DEFAULT_PRESET_NAME);
            int maxLevel = defaultPreset.getInt("maxLevel");
            List<Integer> allLevels = new ArrayList<>();
            for (int i = 1; i <= maxLevel; i++) {
                allLevels.add(i);
            }
            MasteryInfo sModCapacityInfo = getMasteryInfo("SModCapacityAsFractionOfMax");
            MasteryInfo randomInfo = getMasteryInfo("RandomMastery");
            for (ShipHullSpecAPI spec : Global.getSettings().getAllShipHullSpecs()) {
                spec = Utils.getRestoredHullSpec(spec);
                String id = spec.getHullId();
                if (!masteryMap.containsKey(id)) {
                    int seed = (id + "_" + MasteryUtils.getRandomMasterySeed()).hashCode();
                    HullMasteryData data = new HullMasteryData(id, maxLevel);
                    Collections.shuffle(allLevels, new Random(seed));
                    Set<Integer> sModLevels = new HashSet<>();
                    for (int i = 0; i < Math.min(2, maxLevel); i++) {
                        sModLevels.add(allLevels.get(i));
                    }
                    boolean shouldRoundUp = false;
                    for (int i = 1; i <= maxLevel; i++) {
                        MasteryLevelData levelData = new MasteryLevelData(id, i);
                        shipmastery.mastery.data.MasteryGenerator generator;
                        if (sModLevels.contains(i)) {
                            generator = new shipmastery.mastery.data.MasteryGenerator(sModCapacityInfo, new String[] {"0.5", shouldRoundUp ? "ROUND_UP" : "ROUND_DOWN"});
                            shouldRoundUp = true;
                        }
                        else {
                            generator = new shipmastery.mastery.data.MasteryGenerator(randomInfo, new String[] {"1", "9999999"});
                        }
                        levelData.addGeneratorToList("", generator);
                        data.setLevelData(i, levelData);
                    }
                    masteryMap.put(id, data);
                }
            }
        }
    }

    static void loadAliases() throws JSONException, IOException {
        JSONObject aliases = Global.getSettings().getMergedJSON("data/shipmastery/mastery_aliases.json");
        for (Iterator<String> it = aliases.keys(); it.hasNext(); ) {
            String parent = it.next();
            JSONArray array = aliases.getJSONArray(parent);
            for (int i = 0; i < array.length(); i++) {
                String child = array.getString(i);
                masteryAliasMap.put(child, parent);
            }
        }
    }

    static String getParentHullId(String child) {
        return masteryAliasMap.get(child);
    }

    static void loadMasteries() throws JSONException, IOException, ClassNotFoundException, IllegalAccessException, NoSuchMethodException {
        JSONArray masteryList =
                Global.getSettings().getMergedSpreadsheetData("id", "data/shipmastery/mastery_list.csv");
        for (int i = 0; i < masteryList.length(); i++) {
            JSONObject item = masteryList.getJSONObject(i);
            String id = item.getString("id");
            String className = item.getString("script");
            String tags = item.getString("tags");
            int tier = item.optInt("tier", 1);
            int priority = item.optInt("priority", 0);
            float defaultStrength = (float) item.optDouble("default_strength", 0f);
            Class<? extends MasteryEffect> cls =
                    (Class<? extends MasteryEffect>) Global.getSettings().getScriptClassLoader().loadClass(className);

            MasteryInfo info = new MasteryInfo();
            effectToIdMap.put(cls, id);
            info.defaultStrength = defaultStrength;
            info.effectClass = cls;
            info.priority = priority;
            info.tier = tier;
            info.tags = new HashSet<>();
            info.tags.addAll(Arrays.asList(tags.trim().split("\\s+")));
            masteryInfoMap.put(id, info);

            shipmastery.mastery.data.MasteryGenerator dummyGenerator = new shipmastery.mastery.data.MasteryGenerator(info,null);
            Map<String, Float> weights = new HashMap<>();
            for (ShipHullSpecAPI spec : Global.getSettings().getAllShipHullSpecs()) {
                if (spec != Utils.getRestoredHullSpec(spec)) continue;

                MasteryEffect dummy = dummyGenerator.generateDontInit(spec, 1, 0, "A");
                Float weight = dummy.getSelectionWeight(spec);
                weights.put(spec.getHullId(), weight);
            }
            selectionWeightMap.put(id, weights);
        }
    }

    static void generateMasteries(ShipHullSpecAPI spec) throws InstantiationException, IllegalAccessException, NoSuchMethodException {
        spec = Utils.getRestoredHullSpec(spec);
        Set<Integer> levels = new HashSet<>();
        HullMasteryData data = masteryMap.get(spec.getHullId());
        if (data == null) return;
        for (int i = 1; i <= data.getMaxLevel(); i++) {
            levels.add(i);
        }
        generateMasteries(spec, levels, 0, false);

        Map<String, List<Set<Integer>>> rerollMap = (Map<String, List<Set<Integer>>>) Global.getSector().getPersistentData().get(ShipMastery.REROLL_SEQUENCE_MAP);
        if (rerollMap == null) return;
        List<Set<Integer>> rerollSequence = rerollMap.get(spec.getHullId());
        if (rerollSequence == null) return;
        int seedPrefix = 1;
        for (Set<Integer> levelSet : rerollSequence) {
            generateMasteries(spec, levelSet, seedPrefix++, true);
        }
    }

    static void generateMasteries(ShipHullSpecAPI spec, Set<Integer> levels, int seedPrefix, boolean avoidSeen) throws InstantiationException, IllegalAccessException, NoSuchMethodException {
        HullMasteryData data = masteryMap.get(spec.getHullId());
        Set<String> seenParams = new HashSet<>();
        Set<Class<?>> seenEffectClasses = new HashSet<>();
        for (int i : levels) {
            MasteryLevelData levelData = data.getDataForLevel(i);
            if (levelData != null) {
                for (var entry : levelData.getEffectsLists().entrySet()) {
                    for (MasteryEffect effect : entry.getValue()) {
                        seenEffectClasses.add(effect.getClass());
                        String[] args = effect.getArgs();
                        // First arg is strength, that shouldn't be avoided when avoiding repeats
                        seenParams.addAll(Arrays.asList(args).subList(1, args.length));
                    }
                }
                levelData.clear();
            }
        }

        for (int i : levels) {
            MasteryLevelData levelData = data.getDataForLevel(i);
            if (levelData != null) {
                levelData.generateEffects(
                        seedPrefix,
                        avoidSeen ? seenEffectClasses : new HashSet<>(),
                        avoidSeen ? seenParams : new HashSet<>());
            }
        }
    }

    static void clearRerolledMasteries() {
        for (String id : rerolledSpecs) {
            HullMasteryData data = masteryMap.get(id);
            if (data == null) continue;
            for (int i = 1; i <= data.getMaxLevel(); i++) {
                MasteryLevelData levelData = data.getDataForLevel(i);
                if (levelData == null) continue;
                levelData.clear();
            }
            data.setGenerated(false);
        }
    }

    static String getId(Class<?> effectClass) {
        return effectToIdMap.get(effectClass);
    }

    static Float getCachedSelectionWeight(String masteryName, ShipHullSpecAPI spec) {
        spec = Utils.getRestoredHullSpec(spec);
        Map<String, Float> weights = selectionWeightMap.get(masteryName);
        if (weights == null) return null;
        return weights.get(spec.getHullId());
    }

    static ShipStat getStatParams(String id) {
        return statSingletonMap.get(id);
    }

    static Set<String> getAllStatNames() {
        return statSingletonMap.keySet();
    }

    static Set<String> getAllMasteryNames() {
        return masteryInfoMap.keySet();
    }

    static MasteryInfo getMasteryInfo(String name) {
        return masteryInfoMap.get(name);
    }
}