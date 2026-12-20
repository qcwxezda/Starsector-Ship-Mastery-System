package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc;

import java.util.List;
import java.util.Map;
import shipmastery.util.Utils;

@SuppressWarnings("unused")
public class sms_cNucleusAddOptions extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        var mem = memoryMap.get(MemKeys.GLOBAL);
        boolean isAdmin = mem.getBoolean("$sms_NucleusAdminAccess");
        boolean isShutdown = mem.getBoolean("$sms_NucleusShutDown");
        boolean isUnsealed = mem.getBoolean("$sms_NucleusUnsealed");

        dialog.getOptionPanel().clearOptions();
        if (isUnsealed && !getEntityMemory(memoryMap).getBoolean("$sms_NucleusSalvaged")) {
            dialog.getOptionPanel().addOption(Utils.getString("sms_campaign.assessForSalvage"), "sms_oNucleusAssessSalvage");
        }

        dialog.getOptionPanel().addOption(Utils.getString("sms_campaign.checkStatus"), "sms_oNucleusCheckBeacons");
        if (!isShutdown) {
            dialog.getOptionPanel().addOption(Utils.getString("sms_campaign.shutDown"), "sms_oNucleusShutDown");
        }
        else {
            dialog.getOptionPanel().addOption(Utils.getString("sms_campaign.powerOn"), "sms_oNucleusPowerOn");
        }

        if (!isUnsealed) {
            dialog.getOptionPanel().addOption(Utils.getString("sms_campaign.unsealStructure"), "sms_oNucleusOpenStructure");
        } else {
            dialog.getOptionPanel().addOption(Utils.getString("sms_campaign.sealStructure"), "sms_oNucleusCloseStructure");
        }

        if (!isAdmin) {
            dialog.getOptionPanel().addOption(Utils.getString("sms_campaign.elevate"), "sms_oNucleusAdmin");
        }

        dialog.getOptionPanel().addOption(Utils.getString("sms_campaign.leave"), "defaultLeave");
        return true;
    }
}
