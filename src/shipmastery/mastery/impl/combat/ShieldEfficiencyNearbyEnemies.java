package shipmastery.mastery.impl.combat;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.combat.listeners.AdvanceableListener;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;
import shipmastery.Settings;
import shipmastery.mastery.BaseMasteryEffect;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.MathUtils;
import shipmastery.util.Utils;

import java.awt.Color;

public class ShieldEfficiencyNearbyEnemies extends BaseMasteryEffect {

    public static final int MAX_EFFECT_STACKS = 10;
    public static final float[] EFFECT_RANGE = new float[] {750f, 900f, 1200f, 1500f};

    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        return MasteryDescription
                .init(Utils.getString("sms_descriptions.ShieldEfficiencyNearbyEnemies"))
                .params(Utils.asPercent(getStrength(selectedVariant)), Utils.asInt(getRange(selectedVariant)))
                .colors(Settings.POSITIVE_HIGHLIGHT_COLOR, Misc.getTextColor());
    }

    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipVariantAPI selectedVariant,
                                          FleetMemberAPI selectedFleetMember) {
        tooltip.addPara(
                Utils.getString("sms_descriptions.ShieldEfficiencyNearbyEnemiesPost"),
                0f,
                new Color[] {Misc.getTextColor(), Settings.POSITIVE_HIGHLIGHT_COLOR},
                "" + MAX_EFFECT_STACKS,
                Utils.asPercent(getStrength(selectedVariant) * MAX_EFFECT_STACKS));
    }

    public float getRange(ShipVariantAPI variant) {
        return EFFECT_RANGE[Utils.hullSizeToInt(variant.getHullSize())];
    }

    @Override
    public void applyEffectsAfterShipCreation(ShipAPI ship) {
        if (!ship.hasListenerOfClass(ShieldEfficiencyNearbyEnemiesScript.class)) {
            ship.addListener(new ShieldEfficiencyNearbyEnemiesScript(ship, getRange(ship.getVariant()), getStrength(ship), id));
        }
    }

    static class ShieldEfficiencyNearbyEnemiesScript implements AdvanceableListener {

        final ShipAPI ship;
        final float range;
        final float effectPerShip;
        final String id;
        final IntervalUtil checkInterval = new IntervalUtil(1f, 1f);
        int curCount = 0;

        ShieldEfficiencyNearbyEnemiesScript(ShipAPI ship, float range, float effectPerShip, String id) {
            this.ship = ship;
            this.range = range;
            this.effectPerShip = effectPerShip;
            this.id = id;
        }

        @Override
        public void advance(float amount) {
            checkInterval.advance(amount);
            if (checkInterval.intervalElapsed()) {
                int count = 0;
                for (ShipAPI otherShip : Global.getCombatEngine().getShips()) {
                    if (otherShip.isFighter()) continue;
                    if (otherShip.getOwner() == ship.getOwner()) continue;
                    if (otherShip.getHitpoints() <= 0f) continue;
                    if (MathUtils.dist(ship.getLocation(), otherShip.getLocation()) > range + ship.getCollisionRadius() + otherShip.getCollisionRadius()) continue;
                    count++;
                    if (count == MAX_EFFECT_STACKS) break;
                }

                if (count > 0) {
                    ship.getMutableStats().getShieldDamageTakenMult().modifyMult(id, 1f - count * effectPerShip);
                }
                else {
                    ship.getMutableStats().getShieldDamageTakenMult().unmodify(id);
                }
                curCount = count;
            }

            if (curCount > 0) {
                Utils.maintainStatusForPlayerShip(
                        ship,
                        id,
                        "graphics/icons/hullsys/fortress_shield.png",
                        Utils.getString("sms_descriptions.ShieldEfficiencyNearbyEnemiesTitle"),
                        String.format(Utils.getString("sms_descriptions.ShieldEfficiencyNearbyEnemiesDesc1"), Utils.asPercentNoDecimal(curCount * effectPerShip)),
                        false);
            }
        }
    }

    @Override
    public Float getSelectionWeight(ShipHullSpecAPI spec) {
        if (spec.isCivilianNonCarrier()) return null;
        if (!Utils.hasShield(spec)) return null;
        return 1f;
    }
}
