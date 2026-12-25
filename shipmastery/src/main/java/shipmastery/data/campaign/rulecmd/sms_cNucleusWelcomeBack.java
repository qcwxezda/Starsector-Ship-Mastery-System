package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc;

import java.util.List;
import java.util.Map;

@SuppressWarnings("unused")
public class sms_cNucleusWelcomeBack extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        MemoryAPI globalMemory = memoryMap.get(MemKeys.GLOBAL);
        boolean isAdmin = globalMemory != null && globalMemory.getBoolean("$sms_NucleusAdminAccess");
        dialog.getTextPanel().addPara(isAdmin ? "Welcome back, Admin." : "Welcome back, Curator.");
        return true;
    }
}