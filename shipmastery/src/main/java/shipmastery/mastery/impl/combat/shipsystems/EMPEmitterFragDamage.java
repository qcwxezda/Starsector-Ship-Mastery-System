package shipmastery.mastery.impl.combat.shipsystems;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.DamageAPI;
import com.fs.starfarer.api.combat.DamageType;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import org.lwjgl.util.vector.Vector2f;
import shipmastery.data.combat.listeners.EMPEmitterDamageListener;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.Utils;

public class EMPEmitterFragDamage extends ShipSystemEffect {
    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        return MasteryDescription.initDefaultHighlight(Utils.getString("descriptions.EMPEmitterFragDamage"))
                                 .params(getSystemName(), Utils.asInt(getStrength(selectedVariant)));
    }

    public void applyEffectsAfterShipCreationIfHasSystem(ShipAPI ship) {
        if (!ship.hasListenerOfClass(EMPEmitterFragDamageScript.class)) {
            ship.addListener(new EMPEmitterFragDamageScript(ship, getStrength(ship)));
        }
    }

    @Override
    public String getSystemSpecId() {
        return "emp";
    }

    record EMPEmitterFragDamageScript(ShipAPI ship, float strength) implements EMPEmitterDamageListener {

        @Override
            public void reportEMPEmitterHit(ShipAPI target, DamageAPI damage, Vector2f point, boolean shieldHit) {
                Global.getCombatEngine().applyDamage(
                        "EMP_SHIP_SYSTEM_PARAM",
                        target,
                        point,
                        strength,
                        DamageType.FRAGMENTATION,
                        0f,
                        false,
                        false,
                        ship,
                        true);
            }
        }
}
