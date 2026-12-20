package shipmastery.mastery.impl.combat.shipsystems;

import com.fs.starfarer.api.combat.FighterLaunchBayAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import shipmastery.data.combat.listeners.BaseShipSystemListener;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.Utils;

public class TargetingFeedBoost extends ShipSystemEffect {
    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        float strength = getStrength(selectedVariant);
        return MasteryDescription
                .initDefaultHighlight(Utils.getString("sms_descriptions.TargetingFeedBoost"))
                .params(getSystemName(), Utils.asPercent(strength), Utils.asPercent(2f * strength));
    }

    @Override
    public void applyEffectsAfterShipCreationIfHasSystem(ShipAPI ship) {
        ship.getSystem().setFluxPerUse(0f);
        if (!ship.hasListenerOfClass(TargetingFeedBoostScript.class)) {
            ship.addListener(new TargetingFeedBoostScript(ship, getStrength(ship), 2f * getStrength(ship), id));
        }
    }

    @Override
    public String getSystemSpecId() {
        return "targetingfeed";
    }

    static class TargetingFeedBoostScript extends BaseShipSystemListener {
        final ShipAPI ship;
        final float speedIncrease;
        final float damageToFightersIncrease;
        final String id;

        TargetingFeedBoostScript(ShipAPI ship, float speedIncrease, float damageToFightersIncrease, String id) {
            this.ship = ship;
            this.speedIncrease = speedIncrease;
            this.damageToFightersIncrease = damageToFightersIncrease;
            this.id = id;
            ship.getSystem().setFluxPerUse(0f);
        }

        @Override
        public void onFullyDeactivate() {
            for (FighterLaunchBayAPI bay : ship.getLaunchBaysCopy()) {
                if (bay.getWing() == null) continue;
                for (ShipAPI fighter : bay.getWing().getWingMembers()) {
                    fighter.getMutableStats().getMaxSpeed().unmodify(id);
                    fighter.getMutableStats().getDamageToFighters().unmodify(id);
                }
            }
        }

        @Override
        public void advanceWhileOn(float amount) {
            float effectLevel = ship.getSystem().getEffectLevel();
            for (FighterLaunchBayAPI bay : ship.getLaunchBaysCopy()) {
                if (bay.getWing() == null) continue;
                for (ShipAPI fighter : bay.getWing().getWingMembers()) {
                    fighter.getMutableStats().getMaxSpeed().modifyPercent(id, 100f * speedIncrease * effectLevel);
                    fighter.getMutableStats().getDamageToFighters().modifyPercent(id, 100f * damageToFightersIncrease * effectLevel);
                }
            }
            Utils.maintainStatusForPlayerShip(
                    ship,
                    id,
                    "graphics/icons/hullsys/targeting_feed.png",
                    Utils.getString("sms_descriptions.TargetingFeedBoostTitle"),
                    String.format(Utils.getString("sms_descriptions.TargetingFeedBoostDesc1"), Utils.asPercentNoDecimal(speedIncrease)),
                    false);
            Utils.maintainStatusForPlayerShip(
                    ship,
                    id + "2",
                    "graphics/icons/hullsys/targeting_feed.png",
                    Utils.getString("sms_descriptions.TargetingFeedBoostTitle"),
                    String.format(Utils.getString("sms_descriptions.TargetingFeedBoostDesc2"), Utils.asPercentNoDecimal(damageToFightersIncrease)),
                    false);
        }
    }
}
