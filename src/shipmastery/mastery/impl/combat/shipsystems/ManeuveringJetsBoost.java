package shipmastery.mastery.impl.combat.shipsystems;

import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import shipmastery.data.combat.listeners.BaseShipSystemListener;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.Utils;

public class ManeuveringJetsBoost extends ShipSystemEffect {
    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        return MasteryDescription.initDefaultHighlight(Utils.getString("sms_descriptions.ManeuveringJetsBoost")).params(
                getSystemName(), Utils.asInt(getStrength(selectedVariant)));
    }

    @Override
    public void applyEffectsAfterShipCreationIfHasSystem(ShipAPI ship) {
        if (!ship.hasListenerOfClass(ManeuveringJetsBoostScript.class)) {
            ship.addListener(new ManeuveringJetsBoostScript(ship, getStrength(ship), id));
        }
    }

    @Override
    public String getSystemSpecId() {
        return "maneuveringjets";
    }

    static class ManeuveringJetsBoostScript extends BaseShipSystemListener {

        final ShipAPI ship;
        final float boost;
        final String id;

        ManeuveringJetsBoostScript(ShipAPI ship, float boost, String id) {
            this.ship = ship;
            this.boost = boost;
            this.id = id;
        }

        @Override
        public void onFullyDeactivate() {
            ship.getMutableStats().getMaxSpeed().unmodify(id);
        }

        @Override
        public void advanceWhileOn(float amount) {
            float effectLevel = ship.getSystem().getEffectLevel();
            ship.getMutableStats().getMaxSpeed().modifyFlat(id, boost * effectLevel);
            Utils.maintainStatusForPlayerShip(
                    ship,
                    id,
                    "graphics/icons/hullsys/maneuvering_jets.png",
                    Utils.getString("sms_descriptions.ManeuveringJetsBoostTitle"),
                    String.format(Utils.getString("sms_descriptions.ManeuveringJetsBoostDesc1"), Utils.asInt(boost * effectLevel)),
                    false);
        }
    }
}
