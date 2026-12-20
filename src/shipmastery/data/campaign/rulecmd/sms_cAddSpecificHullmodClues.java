package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc;
import shipmastery.util.Utils;

import java.util.List;
import java.util.Map;

@SuppressWarnings("unused")
public class sms_cAddSpecificHullmodClues extends BaseCommandPlugin {
    private static final String[] HINTS = {
            Utils.getString("sms_campaign.rearrangement1Hint"),
            Utils.getString("sms_campaign.rearrangement2Hint"),
            Utils.getString("sms_campaign.rearrangement3Hint"),
            Utils.getString("sms_campaign.rearrangement4Hint"),
            Utils.getString("sms_campaign.rearrangement5Hint"),
    };

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;

        var memory = getEntityMemory(memoryMap);
        if (memory == null) return false;

        int id = memory.getInt("$sms_HullmodToAdd");
        var panel = dialog.getTextPanel();
        if (id-1 < 0 || id-1 >= HINTS.length) return false;
        panel.addPara(HINTS[id-1]);
        return true;
    }
}
