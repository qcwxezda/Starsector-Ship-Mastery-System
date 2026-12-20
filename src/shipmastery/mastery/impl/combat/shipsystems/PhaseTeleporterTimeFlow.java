package shipmastery.mastery.impl.combat.shipsystems;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.MutableStat;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.combat.StatBonus;
import com.fs.starfarer.api.combat.listeners.AdvanceableListener;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import org.jetbrains.annotations.NotNull;
import particleengine.Particles;
import shipmastery.data.combat.listeners.BaseShipSystemListener;
import shipmastery.data.combat.listeners.ShipDestroyedListener;
import shipmastery.Settings;
import shipmastery.fx.JitterEmitter;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.EngineUtils;
import shipmastery.util.Utils;

import java.util.Set;

public class PhaseTeleporterTimeFlow extends ShipSystemEffect {
    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        float strength = getStrength(selectedVariant);
        return MasteryDescription.initDefaultHighlight(Utils.getString("sms_descriptions.PhaseTeleporterTimeFlow"))
                                 .params(getSystemName(), Utils.asPercent(strength), Utils.asFloatOneDecimal(strength * 4f));
    }

    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipVariantAPI selectedVariant,
                                          FleetMemberAPI selectedFleetMember) {
        float strength = getStrength(selectedVariant);
        tooltip.addPara(
                Utils.getString("sms_descriptions.PhaseTeleporterTimeFlowPost"),
                0f,
                Settings.POSITIVE_HIGHLIGHT_COLOR,
                Utils.asFloatOneDecimal(10f*strength),
                Utils.asFloatOneDecimal(20f*strength),
                Utils.asFloatOneDecimal(30f*strength),
                Utils.asFloatOneDecimal(40f*strength));
    }

    @Override
    public void onFlagshipStatusGainedIfHasSystem(PersonAPI commander, MutableShipStatsAPI stats, @NotNull ShipAPI ship) {
        if (!ship.hasListenerOfClass(PhaseTeleporterTimeFlowScript.class)) {
            var str = getStrength(ship);
            ship.addListener(new PhaseTeleporterTimeFlowScript(ship, str, 4f*str, 10f*str));
        }
    }

    @Override
    public void onFlagshipStatusLost(PersonAPI commander, MutableShipStatsAPI stats, @NotNull ShipAPI ship) {
        ship.getMutableStats().getTimeMult().unmodify(id);
        if (ship == Global.getCombatEngine().getPlayerShip()) {
            Global.getCombatEngine().getTimeMult().unmodify(id);
        }
        ship.removeListenerOfClass(PhaseTeleporterTimeFlowScript.class);
    }

    @Override
    public String getSystemSpecId() {
        return "phaseteleporter";
    }

    class PhaseTeleporterTimeFlowScript extends BaseShipSystemListener implements AdvanceableListener,
                                                                                         ShipDestroyedListener {
        final ShipAPI ship;
        final float maxTimeMult;
        final float maxTime;
        final float basePPTAmount;
        float timeLeft = 0f;
        final float particlesPerSecond = 50;
        final int particleCount;
        final JitterEmitter emitter;

        PhaseTeleporterTimeFlowScript(ShipAPI ship, float strength, float maxTime, float basePPTAmount) {
            this.ship = ship;
            this.maxTimeMult = 1f + strength;
            this.maxTime = maxTime;
            this.basePPTAmount = basePPTAmount;
            particleCount = (int) (maxTime * particlesPerSecond);
            emitter = new JitterEmitter(
                    ship,
                    ship.getSpriteAPI(),
                    ship.getSpriteAPI().getAverageColor(),
                    150f,
                    25f,
                    0.7f,
                    true,
                    0.2f,
                    particleCount);
            emitter.setSaturationShift(1.5f);
            emitter.enableDynamicAnchoring();
        }

        @Override
        public void onFullyActivate() {
            timeLeft = maxTime;
            Particles.stream(emitter, 1, particlesPerSecond, maxTime, emitter -> timeLeft > 0f);
        }

        @Override
        public void advance(float amount) {
            if (timeLeft <= 0f) {
                ship.getMutableStats().getTimeMult().unmodify(id);
                if (ship == Global.getCombatEngine().getPlayerShip()) {
                    Global.getCombatEngine().getTimeMult().unmodify(id);
                }
                return;
            }

            float targetTimeMult = maxTimeMult + (1f - maxTimeMult) * (maxTime - timeLeft) / maxTime;
            timeLeft -= amount;
            ship.getMutableStats().getTimeMult().modifyMult(id, targetTimeMult);
            if (ship == Global.getCombatEngine().getPlayerShip()) {
                Global.getCombatEngine().getTimeMult().modifyMult(id, 1f / targetTimeMult);
            }
            Utils.maintainStatusForPlayerShip(ship,
                                              id,
                                              getSystemSpec().getIconSpriteName(),
                                              Utils.getString("sms_descriptions.PhaseTeleporterTimeFlowTitle"),
                                              String.format(Utils.getString("sms_descriptions.PhaseTeleporterTimeFlowDesc1"), Utils.asPercentNoDecimal(targetTimeMult)),
                                              false);
        }

        @Override
        public void reportShipDestroyed(Set<ShipAPI> recentlyDamagedBy, ShipAPI target) {
            boolean countAsKill = false;
            for (ShipAPI source : recentlyDamagedBy) {
                if (EngineUtils.shipIsOwnedBy(source, ship)) {
                    countAsKill = true;
                    break;
                }
            }

            if (timeLeft <= 0f) return;
            if (countAsKill && !target.isFighter()) {
                int size = Utils.hullSizeToInt(target.getHullSize());
                float amount = (size + 1f) * basePPTAmount;
                MutableStat.StatMod current = ship.getMutableStats().getPeakCRDuration().getFlatBonus(id);
                StatBonus peakCR = ship.getMutableStats().getPeakCRDuration();
                if (ship.getPeakTimeRemaining() > 0f) {
                    peakCR.modifyFlat(id, current == null ? amount : current.getValue() + amount);
                }
                else {
                    peakCR.unmodify(id);
                    float peakTime = peakCR.computeEffective(ship.getHullSpec().getNoCRLossTime());
                    float diff = (ship.getTimeDeployedForCRReduction() - peakTime) / peakCR.getMult();
                    if (diff > 0f) {
                        ship.getMutableStats().getPeakCRDuration().modifyFlat(id, diff + amount);
                    }
                }
            }
        }
    }

    @Override
    public float getNPCWeight(FleetMemberAPI fm) {
        return !fm.isFlagship() ? 0f : 10f*super.getNPCWeight(fm);
    }
}
