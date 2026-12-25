package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.special.BaseSalvageSpecial;
import com.fs.starfarer.api.util.Misc;
import shipmastery.data.campaign.items.SuperconstructPlugin;
import shipmastery.data.campaign.procgen.Generator;

import java.util.List;
import java.util.Map;

@SuppressWarnings("unused")
public class sms_cConcealedStationAddSuperconstruct extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        var memory = getEntityMemory(memoryMap);
        if (memory.getBoolean("$sms_StationUsed")) return true;

        Generator.StationType type = (Generator.StationType) memory.get("$sms_StationType");
        String itemId;
        if (type == Generator.StationType.SUPERCONSTRUCT_1) {
            itemId = "sms_superconstruct1";
        } else if (type == Generator.StationType.SUPERCONSTRUCT_2) {
            itemId = "sms_superconstruct2";
        } else {
            return false;
        }

        if (dialog.getInteractionTarget() != null) {
            CargoAPI cargo = Global.getFactory().createCargo(true);
            cargo.addSpecial(new SpecialItemData(itemId, SuperconstructPlugin.ACTIVE_STRING), 1f);
            BaseSalvageSpecial.addExtraSalvage(dialog.getInteractionTarget(), cargo);
            memory.set("$sms_StationUsed", true);
            return true;
        }
        return false;
    }
}
