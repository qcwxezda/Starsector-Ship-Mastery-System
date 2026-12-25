package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc;
import shipmastery.integrations.achievements.SalvagedAllStations;
import shipmastery.integrations.achievements.SalvagedStation;
import shipmastery.integrations.achievements.UnlockAchievementAction;
import shipmastery.data.campaign.procgen.Generator;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@SuppressWarnings("unused")
public class sms_cNotifyStationSalvaged extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        int id = getEntityMemory(memoryMap).getInt("$sms_BeaconID");
        var globalMemory = memoryMap.get(MemKeys.GLOBAL);
        //noinspection unchecked
        Set<Integer> ids = (Set<Integer>) globalMemory.get("$sms_SalvagedBeaconIDs");
        if (ids == null) {
            ids = new HashSet<>();
            globalMemory.set("$sms_SalvagedBeaconIDs", ids);
        }
        ids.add(id);

        // Check for achievement completion
        UnlockAchievementAction.unlockWhenUnpaused(SalvagedStation.class);
        if (ids.size() >= Generator.NUM_STATIONS_HULLMOD + Generator.NUM_STATIONS_ITEM) {
            UnlockAchievementAction.unlockWhenUnpaused(SalvagedAllStations.class);
        }

        return true;
    }
}
