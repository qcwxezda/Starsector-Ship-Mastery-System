package shipmastery.data.campaign.rulecmd;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.FleetMemberPickerListener;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireBest;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.special.BaseSalvageSpecial;
import com.fs.starfarer.api.impl.hullmods.Automated;
import com.fs.starfarer.api.util.Misc;
import shipmastery.data.hullmods.ExtradimensionalRearrangement4;
import shipmastery.util.Utils;

import java.util.List;
import java.util.Map;
import java.util.Random;

@SuppressWarnings("unused")
public class sms_cConcealedStationAddHullmod extends BaseCommandPlugin {
    public static final String SMS_SHIP_NAME = "$sms_ShipName";

    @Override
    public boolean execute(final String ruleId, final InteractionDialogAPI dialog, final List<Misc.Token> params,
                           final Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        var memory = getEntityMemory(memoryMap);
        int num = memory.getInt("$sms_HullmodToAdd");
        var members = Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy();
        // Since automating a ship will remove the human captain, an edge case may occur if said captain is the player
        // and there's no other non-automated ship for the game to automatically move the player to.
        // In this case we must prevent the flagship from being chosen
        boolean canPickFlagshipForAutomation;
        int nonAutomatedCount = (int) members.stream().filter(fm -> !Misc.isAutomated(fm)).count();
        canPickFlagshipForAutomation = nonAutomatedCount > 1;
        List<FleetMemberAPI> selectable = members.stream().filter(fm -> {
                    var variant = fm.getVariant();
                    if (variant.hasHullMod("sms_extradimensional_rearrangement1")) return false;
                    if (variant.hasHullMod("sms_extradimensional_rearrangement2")) return false;
                    if (variant.hasHullMod("sms_extradimensional_rearrangement3")) return false;
                    if (variant.hasHullMod("sms_extradimensional_rearrangement4")) return false;
                    if (num == 4 && !canPickFlagshipForAutomation && (fm.isFlagship() || (fm.getCaptain() != null && fm.getCaptain().isPlayer()))) return false;
                    return !variant.hasHullMod("sms_extradimensional_rearrangement5");
                }
        ).toList();

        dialog.showFleetMemberPickerDialog(
                Utils.getString("sms_misc.selectAShip"),
                Utils.getString("sms_misc.confirm"),
                Utils.getString("sms_misc.cancel"),
                4,
                6,
                80f,
                true,
                false,
                selectable,
                new FleetMemberPickerListener() {
                    @Override
                    public void cancelledFleetMemberPicking() {
                    }

                    @Override
                    public void pickedFleetMembers(List<FleetMemberAPI> fleetMembers) {
                        if (fleetMembers == null || fleetMembers.isEmpty()) {
                            return;
                        }
                        FleetMemberAPI picked = fleetMembers.get(0);
                        picked.getVariant().addPermaMod("sms_extradimensional_rearrangement" + num);
                        // Rearrangement 4 (the one that automates the ship) needs most of it done here
                        if (num == 4) {
                            picked.getVariant().addTag(Tags.AUTOMATED);
                            if (!Automated.isAutomatedNoPenalty(picked)) {
                                picked.getVariant().addTag(Tags.TAG_AUTOMATED_NO_PENALTY);
                                picked.getVariant().addTag(ExtradimensionalRearrangement4.TAG_WASNT_ALREADY_AUTOMATEDNOPENALTY);
                            }
                            if (picked.getCaptain() != null && !picked.getCaptain().isAICore()) {
                                picked.setCaptain(null);
                                picked.setFlagship(false);
                            }
                        }

                        Random random = new Random((num + picked.getId()).hashCode());
                        int dNum = 1 + random.nextInt(4);
                        picked.getVariant().addPermaMod("sms_extradimensional_rearrangement_d" + dNum);

                        picked.getRepairTracker().setCR(0);
                        memory.set("$sms_StationUsed", true);
                        memory.set(SMS_SHIP_NAME, picked.getShipName());
                        if (dialog.getInteractionTarget() != null) {
                            CargoAPI cargo = Global.getFactory().createCargo(true);
                            cargo.addSpecial(
                                    new SpecialItemData("sms_construct", Utils.getRestoredHullSpecId(picked.getHullSpec())),
                                    4 + Misc.random.nextInt(3)); // 4-6
                            BaseSalvageSpecial.addExtraSalvage(dialog.getInteractionTarget(), cargo);
                        }

                        FireBest.fire(null, dialog, memoryMap, "sms_tConcealedStationAddedHullmod");
                    }
                });
        return true;
    }
}
