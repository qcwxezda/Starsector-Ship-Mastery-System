package shipmastery.mastery.impl.combat.shipsystems;

import shipmastery.util.Utils;


public class ManeuveringJetsDR extends ShipSystemDR {
    @Override
    protected String getStatusTitle() {
        return Utils.getString("descriptions.ManeuveringJetsDRTitle");
    }

    @Override
    protected boolean affectsFighters() {
        return true;
    }

    @Override
    public String getSystemSpecId() {
        return "maneuveringjets";
    }
}
