package shipmastery.mastery.impl.combat.shipsystems;

import shipmastery.util.Utils;


public class BurnDriveDR extends ShipSystemDR {

    @Override
    protected String getStatusTitle() {
        return Utils.getString("sms_descriptions.BurnDriveDRTitle");
    }

    @Override
    protected boolean affectsFighters() {
        return true;
    }

    @Override
    public String getSystemSpecId() {
        return "burndrive";
    }
}
