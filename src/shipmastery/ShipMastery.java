package shipmastery;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.util.Pair;
import org.json.JSONException;
import shipmastery.aicoreinterface.AICoreInterfacePlugin;
import shipmastery.data.campaign.DeferredActionPlugin;
import shipmastery.data.campaign.PlayerMPHandler;
import shipmastery.data.campaign.listeners.PlayerGainedMPListenerHandler;
import shipmastery.integrations.achievements.LevelUp;
import shipmastery.integrations.achievements.MasteredMany;
import shipmastery.integrations.achievements.MaxLevel;
import shipmastery.integrations.achievements.UnlockAchievementAction;
import shipmastery.mastery.MasteryEffect;
import shipmastery.mastery.data.MasteryInfo;
import shipmastery.mastery.data.MasteryLevelData;
import shipmastery.mastery.data.SaveData;
import shipmastery.mastery.stats.ShipStat;
import shipmastery.util.MasteryUtils;
import shipmastery.util.Utils;

import java.io.IOException;
import java.util.*;

public abstract class ShipMastery {

    public static final String REROLL_SEQUENCE_MAP = "$sms_RerollMapV3";

    /**
     * Maps base hull spec ids to structure containing mastery data for that hull spec
     */
    public static class SaveDataTable extends HashMap<String, SaveData> {}

    public static final String MASTERY_KEY = "shipmastery_Mastery";
    public static final String DEFAULT_PRESET_NAME = "_DEFAULT_";
    public static final String PRESET_CHECK_KEY = "presetCheckScript";
    private static SaveDataTable SAVE_DATA_TABLE;

    public static void addRerolledSpecThisSave(ShipHullSpecAPI spec) {
        Internals.addRerolledSpecThisSave(spec);
    }

    public static void clearRerolledSpecsThisSave() {
        Internals.clearRerolledSpecsThisSave();
    }

    public static int getMaxMasteryLevel(ShipHullSpecAPI spec) {
        return Internals.getMaxMasteryLevel(spec);
    }

    public static int getPlayerMasteryLevel(ShipHullSpecAPI spec) {
        if (SAVE_DATA_TABLE == null) return 0;

        SaveData data = SAVE_DATA_TABLE.get(Utils.getRestoredHullSpecId(spec));
        return data == null ? 0 : Math.min(data.level, getMaxMasteryLevel(spec));
    }

    public static void advancePlayerMasteryLevel(ShipHullSpecAPI spec) {
        String id = Utils.getRestoredHullSpecId(spec);
        SaveData data = SAVE_DATA_TABLE.get(id);

        if (data == null) {
            data = new SaveData(0, 1);
            SAVE_DATA_TABLE.put(id, data);
        } else {
            if (data.level >= getMaxMasteryLevel(spec)) return;
            data.level++;
        }

        List<String> optionIds = getMasteryOptionIds(spec, data.level);
        if (optionIds.size() == 1) {
            boolean autoActivate = true;
            String optionId = optionIds.get(0);
            for (MasteryEffect effect : getMasteryEffects(spec, data.level, optionId)) {
                if (!MasteryUtils.isAutoActivate(effect)) {
                    autoActivate = false;
                    break;
                }
            }
            if (autoActivate) {
                activatePlayerMastery(spec, data.level, optionId);
            }
        }

        UnlockAchievementAction.unlockWhenUnpaused(LevelUp.class);

        if (getPlayerMasteryLevel(spec) >= getMaxMasteryLevel(spec)) {
            MasteredMany.refreshPlayerMasteredCount();
            UnlockAchievementAction.unlockWhenUnpaused(MaxLevel.class);
            Integer count = (Integer) Global.getSector().getPlayerPerson().getMemoryWithoutUpdate().get(MasteredMany.MASTERED_COUNT_KEY);
            if (count != null && count >= MasteredMany.NUM_NEEDED) {
                UnlockAchievementAction.unlockWhenUnpaused(MasteredMany.class);
            }
        }
    }

    public static float getPlayerMasteryPoints(ShipHullSpecAPI spec) {
        if (SAVE_DATA_TABLE == null) return 0f;

        SaveData data = SAVE_DATA_TABLE.get(Utils.getRestoredHullSpecId(spec));
        return data == null ? 0 : data.points;
    }

    public enum MasteryGainSource {
        COMBAT,
        NONCOMBAT,
        ITEM,
        TRICKLE,
        OTHER
    }

    public static void addPlayerMasteryPoints(
            ShipHullSpecAPI spec,
            float amount,
            boolean trickleToSkins,
            boolean countsForDifficultyProgression,
            MasteryGainSource source) {
        ShipHullSpecAPI restored = Utils.getRestoredHullSpec(spec);
        String baseHullId = restored.getBaseHullId();
        Set<String> allSkins = Utils.baseHullToAllSkinsMap.getOrDefault(baseHullId, new HashSet<>());

        String restoredId = restored.getHullId();
        List<Pair<String, Float>> toAdd = new ArrayList<>();
        toAdd.add(new Pair<>(restoredId, 1f));

        if (trickleToSkins) {
            for (String skinId : allSkins) {
                if (Objects.equals(restoredId, skinId)) continue;
                toAdd.add(new Pair<>(skinId, 0.5f));
            }
        }

        amount = PlayerGainedMPListenerHandler.modifyPlayerMPGain(spec, amount, source);

        if (countsForDifficultyProgression) {
            PlayerMPHandler.addTotalCombatMP(amount);
        }

        // Gaining mastery points for a ship type also gains mastery points for all skins that share the same
        // base ship; the other skins will gain half the mastery points.
        for (Pair<String, Float> elem : toAdd) {
            SaveData data = SAVE_DATA_TABLE.get(elem.one);
            if (data == null) {
                SAVE_DATA_TABLE.put(elem.one, new SaveData(amount * elem.two, 0));
            } else {
                data.points += amount * elem.two;
            }
        }

        PlayerGainedMPListenerHandler.reportPlayerMPGain(spec, amount, source);
    }

    public static void spendPlayerMasteryPoints(ShipHullSpecAPI spec, float amount) {
        String id = Utils.getRestoredHullSpecId(spec);
        SaveData data = SAVE_DATA_TABLE.get(id);
        if (data == null) return;

        data.points -= amount;
        data.points = Math.max(0f, data.points);
    }

    public static void activatePlayerMastery(ShipHullSpecAPI spec, int level, String optionId) {
        String id = Utils.getRestoredHullSpecId(spec);
        SaveData data = SAVE_DATA_TABLE.computeIfAbsent(id, k -> new SaveData(0, 0));

        if (!data.activateLevel(level, optionId)) return;
        List<MasteryEffect> effects = getMasteryEffects(spec, level, optionId);
        for (MasteryEffect effect : effects) {
            effect.onActivate(Global.getSector().getPlayerPerson());
        }
        DeferredActionPlugin.performLater(Utils::fixPlayerFleetInconsistencies, 0f);
    }

    public static void deactivatePlayerMastery(ShipHullSpecAPI spec, int level, String optionId) {
        String id = Utils.getRestoredHullSpecId(spec);
        SaveData data = SAVE_DATA_TABLE.computeIfAbsent(id, k -> new SaveData(0, 0));

        if (!data.deactivateLevel(level)) return;
        List<MasteryEffect> effects = getMasteryEffects(spec, level, optionId);
        for (MasteryEffect effect : effects) {
            effect.onDeactivate(Global.getSector().getPlayerPerson());
        }
        DeferredActionPlugin.performLater(Utils::fixPlayerFleetInconsistencies, 0f);
    }

    /**
     * Returns a copy of the original data
     */
    public static NavigableMap<Integer, String> getPlayerActiveMasteriesCopy(ShipHullSpecAPI spec) {
        if (SAVE_DATA_TABLE == null || spec == null) return new TreeMap<>();

        SaveData data = SAVE_DATA_TABLE.get(Utils.getRestoredHullSpecId(spec));
        return data == null ? new TreeMap<>() : new TreeMap<>(data.activeLevels);
    }

    public static List<String> getMasteryOptionIds(ShipHullSpecAPI spec, int level) {
        MasteryLevelData levelData = Internals.getLevelData(spec, level);
        if (levelData == null) return new ArrayList<>();
        return new ArrayList<>(levelData.getGeneratorsLists().keySet());
    }

    /**
     * This function is 1-indexed
     */
    public static List<MasteryEffect> getMasteryEffects(ShipHullSpecAPI spec, int level, String optionId) {
        MasteryLevelData levelData = Internals.getLevelData(spec, level);
        if (levelData == null) return new ArrayList<>();
        var res = levelData.getEffectsLists().get(optionId);
        return res == null ? new ArrayList<>() : res;
    }

    public static List<shipmastery.mastery.data.MasteryGenerator> getGenerators(ShipHullSpecAPI spec, int level, String optionId) {
        MasteryLevelData levelData = Internals.getLevelData(spec, level);
        if (levelData == null) return new ArrayList<>();
        var res = levelData.getGeneratorsLists().get(optionId);
        return res == null ? new ArrayList<>() : res;
    }

    public static void loadStats() throws NoSuchMethodException, IllegalAccessException, JSONException, IOException, ClassNotFoundException {
        Internals.loadStats();
    }

    public static AICoreInterfacePlugin getAICoreInterfacePlugin(String coreId) {
        return Internals.getAICoreInterfacePlugin(coreId);
    }

    public static Map<String, AICoreInterfacePlugin> getAICoreInterfaceSingletonMap() {
        return Internals.getAICoreInterfaceSingletonMap();
    }

    public static void loadAICoreInterfaces() throws NoSuchMethodException, IllegalAccessException, JSONException, IOException, ClassNotFoundException, InstantiationException {
        Internals.loadAICoreInterfaces();
    }

    public static void initMasteries(boolean randomMode) throws JSONException, IOException, ClassNotFoundException, NoSuchMethodException, IllegalAccessException {
        Internals.initMasteries(randomMode);
    }

    public static void loadAliases() throws JSONException, IOException {
        Internals.loadAliases();
    }

    public static String getParentHullId(String child) {
        return Internals.getParentHullId(child);
    }

    public static void loadMasteries() throws JSONException, IOException, ClassNotFoundException, IllegalAccessException, NoSuchMethodException {
        Internals.loadMasteries();
    }

    public static void generateMasteries(ShipHullSpecAPI spec, Set<Integer> levels, int seedPrefix, boolean avoidSeen) throws InstantiationException, IllegalAccessException, NoSuchMethodException {
        Internals.generateMasteries(spec, levels, seedPrefix, avoidSeen);
    }

    public static void activatePlayerMasteries() {
        for (ShipHullSpecAPI spec : Global.getSettings().getAllShipHullSpecs()) {
            ShipHullSpecAPI restoredSpec = Utils.getRestoredHullSpec(spec);
            if (spec != restoredSpec) continue;
            clearInvalidActiveLevels(spec);
            MasteryUtils.applyAllActiveMasteryEffects(
                    Global.getSector().getPlayerPerson(), spec, effect -> effect.onActivate(Global.getSector().getPlayerPerson()));
        }
    }

    public static void clearRerolledMasteries() {
        Internals.clearRerolledMasteries();
    }

    static void clearInvalidActiveLevels(ShipHullSpecAPI spec) {
        spec = Utils.getRestoredHullSpec(spec);
        SaveData data = SAVE_DATA_TABLE.get(spec.getHullId());
        if (data == null) return;
        Iterator<Map.Entry<Integer, String>> itr = data.activeLevels.entrySet().iterator();
        while (itr.hasNext()) {
            Map.Entry<Integer, String> next = itr.next();
            if (next.getKey() > getMaxMasteryLevel(spec)) {
                itr.remove();
                continue;
            }
            // clear nonexistent mastery selections
            MasteryLevelData levelData = Internals.getLevelDataNoGenerate(spec, next.getKey());
            if (levelData == null || (levelData.getGenerators(next.getValue()).isEmpty())) {
                itr.remove();
            }
        }
    }

    public static void loadMasteryTable() {
        Map<String, Object> persistentData = Global.getSector().getPersistentData();
        if (!persistentData.containsKey(MASTERY_KEY)) {
            SAVE_DATA_TABLE = new SaveDataTable();
            persistentData.put(MASTERY_KEY, SAVE_DATA_TABLE);
        } else {
            SAVE_DATA_TABLE = (SaveDataTable) persistentData.get(MASTERY_KEY);
        }
    }

    public static String getId(Class<?> effectClass) {
        return Internals.getId(effectClass);
    }

    public static Float getCachedSelectionWeight(String masteryName, ShipHullSpecAPI spec) {
        return Internals.getCachedSelectionWeight(masteryName, spec);
    }

    public static ShipStat getStatParams(String id) {
        return Internals.getStatParams(id);
    }

    public static Set<String> getAllStatNames() {
        return Internals.getAllStatNames();
    }

    public static Set<String> getAllMasteryNames() {
        return Internals.getAllMasteryNames();
    }

    public static MasteryInfo getMasteryInfo(String name) {
        return Internals.getMasteryInfo(name);
    }
}
