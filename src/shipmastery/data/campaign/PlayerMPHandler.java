package shipmastery.data.campaign;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCampaignEventListener;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.EngagementResultForFleetAPI;
import com.fs.starfarer.api.campaign.FleetEncounterContextPlugin;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.combat.EngagementResultAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import org.magiclib.achievements.MagicAchievementManager;
import shipmastery.Settings;
import shipmastery.ShipMastery;
import shipmastery.data.campaign.listeners.PlayerGainedMPListener;
import shipmastery.data.campaign.listeners.PlayerGainedXPListener;
import shipmastery.data.campaign.listeners.PlayerStatsListenerHandler;
import shipmastery.integrations.achievements.LotsOfMP;
import shipmastery.integrations.achievements.UnlockAchievementAction;
import shipmastery.plugin.OnGameLoadEffect;
import shipmastery.util.MasteryUtils;
import shipmastery.util.MathUtils;
import shipmastery.util.Utils;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

public class PlayerMPHandler extends BaseCampaignEventListener implements OnGameLoadEffect, PlayerGainedXPListener {

    /** Minimum XP required for a single action to be eligible to give MP to civilian ships. */
    public static final float MIN_XP_CIV = 550f;
    public static final float MAX_DEPLOYMENT_TIME_TO_SCALE_MP = 240f;
    public static final float FULL_DEPLOYMENT_TIME_MULT = 0.2f;
    private static boolean insideBattle;
    /** Fleet member -> how long they were deployed for in the last battle. */
    private final Map<FleetMemberAPI, Float> deployedTimeInLastBattle = new HashMap<>();
    private final Random random = new Random(90706904117206L);
    public static final String DIFFICULTY_PROGRESSION_KEY = "$sms_DifficultyProgression";
    // Attached to player person
    public static final String COMBAT_MP_GAIN_STAT_MULT_KEY = "sms_MPGainMultCombat";
    public static final String CIVILIAN_MP_GAIN_STAT_MULT_KEY = "sms_MPGainMultCivilian";

    public PlayerMPHandler() {
        super(false);
    }

    @Override
    public void onGameLoad() {
        Global.getSector().addTransientListener(this);
        insideBattle = false;
        deployedTimeInLastBattle.clear();
        PlayerStatsListenerHandler.registerListener(PlayerGainedXPListener.class, this);
        PlayerStatsListenerHandler.registerListener(PlayerGainedMPListener.class, new MasterySharingHandler());
    }

    @Override
    public void reportEconomyMonthEnd() {
        Global.getSector().getPlayerFleet().getFleetData()
                .getMembersListCopy()
                .stream()
                .filter(x -> !x.isMothballed())
                .map(x -> Utils.getRestoredHullSpec(x.getHullSpec()))
                .distinct()
                .filter(ShipHullSpecAPI::isCivilianNonCarrier)
                .forEach(x ->
                        ShipMastery.addPlayerMasteryPoints(
                                x,
                                Math.min(50f, 0.025f * (ShipMastery.getPlayerMasteryLevel(x) >= ShipMastery.getMaxMasteryLevel(x)
                                        ? MasteryUtils.getEnhanceMPCost(x)
                                        : MasteryUtils.getUpgradeCost(x))),
                                false,
                                false,
                                ShipMastery.MasteryGainSource.TRICKLE));
    }

    @Override
    public void reportPlayerXPGain(float amount) {
        long xp = (long) amount;
        if (xp <= 0L) return;
        if (insideBattle) {
            if (deployedTimeInLastBattle.isEmpty()) {
                gainMPFromAutoPursuit(xp);
            } else {
                gainMPFromBattle(xp, deployedTimeInLastBattle);
            }
            return;
        }
        if (xp > MIN_XP_CIV) {
            gainMPFromOther(xp);
        }
    }

    private WeightedRandomPicker<ShipHullSpecAPI> makePicker(
            Map<FleetMemberAPI, Float> deployedTime) {
        WeightedRandomPicker<ShipHullSpecAPI> picker = new WeightedRandomPicker<>();
        picker.setRandom(random);
        Map<ShipHullSpecAPI, Integer> counts = new HashMap<>();
        Map<ShipHullSpecAPI, Float> averageTimes = new HashMap<>();
        for (Map.Entry<FleetMemberAPI, Float> entry : deployedTime.entrySet()) {
            FleetMemberAPI fm = entry.getKey();
            ShipHullSpecAPI spec = Utils.getRestoredHullSpec(fm.getHullSpec());
            counts.compute(spec, (k, v) -> v == null ? 1 : v + 1);
            averageTimes.compute(spec, (k, v) -> v == null ? entry.getValue() : v + entry.getValue());
        }
        for (Map.Entry<ShipHullSpecAPI, Float> time : averageTimes.entrySet()) {
            ShipHullSpecAPI spec = time.getKey();
            int count = counts.get(spec);
            time.setValue(time.getValue() / count);
            float weight = time.getValue();
            weight *= 1f + Math.min(0.5f, 0.1f * (count-1));
            if (weight > 0f) {
                picker.add(spec, weight);
            }
        }
        return picker;
    }

    private WeightedRandomPicker<ShipHullSpecAPI> makePicker(
            Collection<FleetMemberAPI> toConsider,
            boolean allowCivilian,
            boolean allowCombat) {
        WeightedRandomPicker<ShipHullSpecAPI> picker = new WeightedRandomPicker<>();
        Map<ShipHullSpecAPI, Integer> counts = new HashMap<>();
        for (FleetMemberAPI fm : toConsider) {
            if (fm.isMothballed()) continue;
            ShipHullSpecAPI spec = Utils.getRestoredHullSpec(fm.getHullSpec());
            if (spec.isCivilianNonCarrier() && !allowCivilian) continue;
            if (!spec.isCivilianNonCarrier() && !allowCombat) continue;
            counts.compute(spec, (k, v) -> v == null ? 1 : v + 1);
        }
        counts.forEach((k, v) -> picker.add(k, 1f + Math.min(0.5f, 0.1f * (v-1))));
        return picker;
    }

    public void gainMPFromBattle(long xpGained, Map<FleetMemberAPI, Float> deployedTime) {
        gainMPFromXP(xpGained, deployedTime, false, false);
    }

    public void gainMPFromAutoPursuit(long xpGained) {
        gainMPFromXP(xpGained, null, false, true);
    }

    public void gainMPFromOther(long xpGained) {
        gainMPFromXP(xpGained, null, true, false);
    }

    private void gainMPFromXP(long xpGained, Map<FleetMemberAPI, Float> deployedTime, boolean isCivilian, boolean isPursuit) {
        WeightedRandomPicker<ShipHullSpecAPI> picker;
        if (deployedTime != null) {
            picker = makePicker(deployedTime);
        } else {
            List<FleetMemberAPI> members = Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy();
            picker = makePicker(members, isCivilian, !isCivilian);
        }
        gainMP(isPursuit ? 0.5f * xpGained : xpGained, picker, isCivilian, isPursuit);
    }

    private void gainMP(float xp, WeightedRandomPicker<ShipHullSpecAPI> picker, boolean isCivilian, boolean isPursuit) {
        if (picker.isEmpty()) return;
        float totalMPGained = (float) Math.pow(xp, 2f/3f) / 10f;
        Set<ShipHullSpecAPI> uniques = new HashSet<>(picker.getItems());
        // Scale MP gains to number of ships deployed
        if (!isPursuit) {
            if (!isCivilian) {
                totalMPGained *= switch (uniques.size()) {
                    case 0 -> 0f;
                    case 1 -> 0.24f;
                    case 2 -> 0.45f;
                    case 3 -> 0.63f;
                    case 4 -> 0.79f;
                    case 5 -> 0.93f;
                    case 6 -> 1.04f;
                    case 7 -> 1.15f;
                    case 8 -> 1.23f;
                    case 9 -> 1.32f;
                    case 10 -> 1.39f;
                    case 11 -> 1.45f;
                    default -> 1.5f;
                };
            }
            else {
                totalMPGained *= switch (uniques.size()) {
                    case 1 -> 0.3f;
                    case 2 -> 0.55f;
                    case 3 -> 0.8f;
                    case 4 -> 1f;
                    default -> 1.2f;
                };
            }
        }

        var stats = Global.getSector().getPlayerStats().getDynamic();
        float additionalCivMult = stats.getStat(CIVILIAN_MP_GAIN_STAT_MULT_KEY).getModifiedValue();
        float additionalCombatMult = stats.getStat(COMBAT_MP_GAIN_STAT_MULT_KEY).getModifiedValue();
        totalMPGained *= (isCivilian ? Settings.CIVILIAN_MP_GAIN_MULTIPLIER * additionalCivMult
                : Settings.COMBAT_MP_GAIN_MULTIPLIER * additionalCombatMult);

        for (var spec : uniques) {
            ShipMastery.addPlayerMasteryPoints(
                    spec,
                    totalMPGained * picker.getWeight(spec) / picker.getTotal(),
                    true,
                    !isCivilian && !spec.isCivilianNonCarrier(),
                    isCivilian ? ShipMastery.MasteryGainSource.NONCOMBAT : ShipMastery.MasteryGainSource.COMBAT);
        }

        if (Settings.COMBAT_MP_GAIN_MULTIPLIER <= 1.001f){
            var achievement = MagicAchievementManager.getInstance().getAchievement("sms_LotsOfMP");
            if (achievement != null) {
                var progress = achievement.getProgress();
                if (progress == null) progress = 0f;
                if (totalMPGained > progress) {
                    achievement.setProgress((float) (int) totalMPGained);
                }
            }
            // Check for achievement completion
            if (!isCivilian && totalMPGained >= LotsOfMP.NUM_NEEDED) {
                UnlockAchievementAction.unlockWhenUnpaused(LotsOfMP.class);
            }
        }
    }

    public static void addTotalCombatMP(float amount) {
        Float previous = (Float) Global.getSector().getPersistentData().get(DIFFICULTY_PROGRESSION_KEY);
        float gain = amount / Math.max(1f, Settings.NPC_TOTAL_PROGRESSION_MP);
        float newAmount = previous == null ? gain : previous + gain;
        newAmount = MathUtils.clamp(newAmount, 0f, 1f);
        Global.getSector().getPersistentData().put(DIFFICULTY_PROGRESSION_KEY, newAmount);
    }

    /** Between 0 and 1 */
    public static float getDifficultyProgression() {
        Float progression = (Float) Global.getSector().getPersistentData().get(DIFFICULTY_PROGRESSION_KEY);
        return progression == null ? 0f : progression;
    }

    @Override
    public void reportBattleFinished(CampaignFleetAPI primaryWinner, BattleAPI battle) {
        if (battle == null || !battle.isPlayerInvolved()) return;

        insideBattle = false;
        deployedTimeInLastBattle.clear();
    }

    @Override
    public void reportPlayerEngagement(EngagementResultAPI result) {
        insideBattle = true;
        EngagementResultForFleetAPI playerResult = result.getLoserResult().isPlayer() ? result.getLoserResult() : result.getWinnerResult();
        EngagementResultForFleetAPI enemyResult = result.getLoserResult().isPlayer() ? result.getWinnerResult() : result.getLoserResult();
        if (enemyResult.getDestroyed().isEmpty() && enemyResult.getDisabled().isEmpty()) return;

        InteractionDialogAPI dialog = Global.getSector().getCampaignUI().getCurrentInteractionDialog();
        if (dialog != null) {
            InteractionDialogPlugin plugin = dialog.getPlugin();
            if (plugin != null && plugin.getContext() instanceof FleetEncounterContextPlugin) {
                // pursuit, no deployed data
                if (playerResult.getAllEverDeployedCopy() == null) {
                    return;
                }

                Set<FleetMemberAPI> playerFleetMembers = new HashSet<>(Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy());
                playerResult.getAllEverDeployedCopy().stream()
                        .filter(x -> !x.isFighterWing() && x.getShip() != null && x.getMember() != null && playerFleetMembers.contains(x.getMember()))
                        .map(x -> {
                            float time = x.getShip().getTimeDeployedForCRReduction();
                            time += (x.getShip().getFullTimeDeployed() - time) * FULL_DEPLOYMENT_TIME_MULT;
                            return Map.entry(x, time);
                        })
                        .collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.collectingAndThen(
                                Collectors.maxBy(Comparator.comparingDouble(Map.Entry::getValue)),
                                x -> x.map(Map.Entry::getValue).orElse(0f))))
                        .forEach((k, v) ->
                                deployedTimeInLastBattle.compute(k.getMember(), (k2, v2) -> v2 == null
                                        ? Math.min(v, MAX_DEPLOYMENT_TIME_TO_SCALE_MP)
                                        : Math.min(v + v2, MAX_DEPLOYMENT_TIME_TO_SCALE_MP)));
            }
        }
    }
}
