package shipmastery.mastery.impl.combat.shipsystems;

import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import shipmastery.data.combat.listeners.BaseShipSystemListener;
import shipmastery.Settings;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.Utils;

@SuppressWarnings("unused")
public class AAFRangeDamage extends ShipSystemEffect {
    static final float[] FLUX_PER_SECOND = new float[] {50f, 100f, 150f, 200f};
    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        return MasteryDescription.initDefaultHighlight(Utils.getString("descriptions.AAFRangeDamage")).params(getSystemName(), Utils.asPercent(getStrengthForPlayer()));
    }

    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipVariantAPI selectedVariant,
                                          FleetMemberAPI selectedFleetMember) {
        tooltip.addPara(Utils.getString("descriptions.AAFRangeDamagePost"), 0f, Settings.NEGATIVE_HIGHLIGHT_COLOR,
                        Utils.asInt(FLUX_PER_SECOND[Utils.hullSizeToInt(selectedVariant.getHullSize())]));
    }

    @Override
    public void applyEffectsAfterShipCreationIfHasSystem(ShipAPI ship) {
        if (!ship.hasListenerOfClass(AAFRangeDamageScript.class)) {
            ship.addListener(new AAFRangeDamageScript(ship, getStrength(ship), id));
        }
    }

    @Override
    public String getSystemSpecId() {
        return "ammofeed";
    }

    @SuppressWarnings("unused")
    static class AAFRangeDamageScript extends BaseShipSystemListener {
        final ShipAPI ship;
        final float mult;
        final String id;

        AAFRangeDamageScript(ShipAPI ship, float mult, String id) {
            this.ship = ship;
            this.mult = mult;
            this.id = id;
            ship.getSystem().setFluxPerSecond(ship.getSystem().getFluxPerSecond() + FLUX_PER_SECOND[Utils.hullSizeToInt(ship.getHullSize())]);
        }

        @Override
        public void onFullyDeactivate() {
            ship.getMutableStats().getBallisticWeaponDamageMult().unmodify(id);
            ship.getMutableStats().getBallisticWeaponRangeBonus().unmodify(id);
        }

        @Override
        public void advanceWhileOn(float amount) {
            float effectLevel = ship.getSystem().getEffectLevel() * mult;
            ship.getMutableStats().getBallisticWeaponRangeBonus().modifyPercent(id, effectLevel * 100f);
            ship.getMutableStats().getBallisticWeaponDamageMult().modifyPercent(id, effectLevel * 100f);
            Utils.maintainStatusForPlayerShip(ship,
                    id,
                    "graphics/icons/hullsys/ammo_feeder.png",
                    Utils.getString("descriptions.AAFRangeDamageTitle"),
                    String.format(Utils.getString("descriptions.AAFRangeDamageDesc1"), Utils.asPercentNoDecimal(effectLevel)),
                    false);
        }
    }
}
