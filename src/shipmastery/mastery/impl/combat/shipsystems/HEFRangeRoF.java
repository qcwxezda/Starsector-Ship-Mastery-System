package shipmastery.mastery.impl.combat.shipsystems;

import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import shipmastery.data.combat.listeners.BaseShipSystemListener;
import shipmastery.Settings;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.Utils;

public class HEFRangeRoF extends ShipSystemEffect {
    static final float[] FLUX_PER_SECOND = new float[] {100f, 200f, 300f, 400f};
    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        return MasteryDescription.initDefaultHighlight(Utils.getString("sms_descriptions.HEFRangeRoF")).params(getSystemName(), Utils.asPercent(getStrengthForPlayer()));
    }

    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipVariantAPI selectedVariant,
                                          FleetMemberAPI selectedFleetMember) {
        tooltip.addPara(Utils.getString("sms_descriptions.HEFRangeRoFPost"), 0f, Settings.NEGATIVE_HIGHLIGHT_COLOR,
                        Utils.asInt(FLUX_PER_SECOND[Utils.hullSizeToInt(selectedVariant.getHullSize())]));
    }

    @Override
    public void applyEffectsAfterShipCreationIfHasSystem(ShipAPI ship) {
        if (!ship.hasListenerOfClass(HEFRangeRoFScript.class)) {
            ship.addListener(new HEFRangeRoFScript(ship, getStrength(ship), id));
        }
    }

    @Override
    public String getSystemSpecId() {
        return "highenergyfocus";
    }

    static class HEFRangeRoFScript extends BaseShipSystemListener {
        final ShipAPI ship;
        final float mult;
        final String id;

        HEFRangeRoFScript(ShipAPI ship, float mult, String id) {
            this.ship = ship;
            this.mult = mult;
            this.id = id;
            ship.getSystem().setFluxPerSecond(ship.getSystem().getFluxPerSecond() + FLUX_PER_SECOND[Utils.hullSizeToInt(ship.getHullSize())]);
        }

        @Override
        public void onFullyDeactivate() {
            ship.getMutableStats().getEnergyRoFMult().unmodify(id);
            ship.getMutableStats().getEnergyWeaponFluxCostMod().unmodify(id);
            ship.getMutableStats().getEnergyWeaponRangeBonus().unmodify(id);
        }

        @Override
        public void advanceWhileOn(float amount) {
            float effectLevel = ship.getSystem().getEffectLevel() * mult;
            ship.getMutableStats().getEnergyRoFMult().modifyPercent(id, effectLevel * 100f);
            ship.getMutableStats().getEnergyWeaponFluxCostMod().modifyMult(id, 1f - effectLevel);
            ship.getMutableStats().getEnergyWeaponRangeBonus().modifyPercent(id, effectLevel * 100f);
            Utils.maintainStatusForPlayerShip(ship,
                    id,
                    "graphics/icons/hullsys/high_energy_focus.png",
                    Utils.getString("sms_descriptions.HEFRangeRoFTitle"),
                    String.format(Utils.getString("sms_descriptions.HEFRangeRoFDesc1"), Utils.asPercentNoDecimal(effectLevel)),
                    false);
        }
    }
}
