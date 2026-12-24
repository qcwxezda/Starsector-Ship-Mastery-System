package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireAll;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireBest;
import com.fs.starfarer.api.util.Misc;
import shipmastery.util.CampaignUtils;

import java.util.List;
import java.util.Map;
import shipmastery.util.Utils;

@SuppressWarnings("unused")
public class sms_cNucleusRequestAdmin extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        String returnTrigger = params.isEmpty() ? "sms_tNucleusSelectOption" : params.get(0).string;
        boolean useFireAll = !params.isEmpty();
        dialog.showCustomDialog(450f, 110f, new RequestAdminDelegate(dialog, memoryMap, returnTrigger, useFireAll));
        return true;
    }

    private static class RequestAdminDelegate extends CampaignUtils.TextFieldDelegate {

        private final InteractionDialogAPI dialog;
        private final Map<String, MemoryAPI> memoryMap;
        private final String returnTrigger;
        private final boolean useFireAll;

        private RequestAdminDelegate(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap,
                                    String returnTrigger, boolean useFireAll) {
            super(Utils.getString("campaign.adminPromptText"));
            this.dialog = dialog;
            this.memoryMap = memoryMap;
            this.returnTrigger = returnTrigger;
            this.useFireAll = useFireAll;
        }

        @Override
        public void onConfirm(String text) {
            if (text.isBlank()) {
                dialog.getTextPanel().addPara(Utils.getString("campaign.passcodeBlank"), Misc.getNegativeHighlightColor());
                return;
            }
            if ("pseudocore7".equals(text)) {
                dialog.getTextPanel().addPara(Utils.getString("campaign.passcodeRight"), Misc.getPositiveHighlightColor());
                memoryMap.get(MemKeys.GLOBAL).set("$sms_NucleusAdminAccess", true);
                if (useFireAll) FireAll.fire(null, dialog, memoryMap, returnTrigger);
                else FireBest.fire(null, dialog, memoryMap, returnTrigger);
            } else {
                dialog.getTextPanel().addPara(Utils.getString("campaign.passcodeWrong"), Misc.getNegativeHighlightColor());
            }
        }
    }
}
