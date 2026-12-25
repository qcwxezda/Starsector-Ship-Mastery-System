package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireBest;
import com.fs.starfarer.api.util.Misc;
import shipmastery.data.campaign.procgen.Generator;

import java.util.List;
import java.util.Map;

@SuppressWarnings("unused")
public class sms_cConcealedStationCheckType extends BaseCommandPlugin {

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || dialog.getInteractionTarget() == null) return false;

        var memory = getEntityMemory(memoryMap);
        if (memory == null) return false;

        Generator.StationType type = (Generator.StationType) memory.get("$sms_StationType");
        if (type == null) return false;

        switch (type) {
            case HULLMOD_1 -> {
                memory.set("$sms_HullmodToAdd", 1);
                FireBest.fire(null, dialog, memoryMap, "sms_tConcealedStationHullmod");
            }
            case HULLMOD_2 -> {
                memory.set("$sms_HullmodToAdd", 2);
                FireBest.fire(null, dialog, memoryMap, "sms_tConcealedStationHullmod");
            }
            case HULLMOD_3 -> {
                memory.set("$sms_HullmodToAdd", 3);
                FireBest.fire(null, dialog, memoryMap, "sms_tConcealedStationHullmod");
            }
            case HULLMOD_4 -> {
                memory.set("$sms_HullmodToAdd", 4);
                FireBest.fire(null, dialog, memoryMap, "sms_tConcealedStationHullmod");
            }
            case HULLMOD_5 -> {
                memory.set("$sms_HullmodToAdd", 5);
                FireBest.fire(null, dialog, memoryMap, "sms_tConcealedStationHullmod");
            }
            case SUPERCONSTRUCT_1 -> {
                memory.set("$sms_SuperconstructToAdd", "sms_superconstruct1");
                FireBest.fire(null, dialog, memoryMap, "sms_tConcealedStationSuperconstruct");
            }
            case SUPERCONSTRUCT_2 -> {
                memory.set("$sms_SuperconstructToAdd", "sms_superconstruct2");
                FireBest.fire(null, dialog, memoryMap, "sms_tConcealedStationSuperconstruct");
            }
            case CRYO_OFFICER -> FireBest.fire(null, dialog, memoryMap, "sms_tConcealedStationOfficer");
        }

        return true;
    }
}
