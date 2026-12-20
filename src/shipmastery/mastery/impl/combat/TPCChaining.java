package shipmastery.mastery.impl.combat;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.DamageAPI;
import com.fs.starfarer.api.combat.DamageType;
import com.fs.starfarer.api.combat.DamagingProjectileAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.combat.listeners.DamageDealtModifier;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.util.vector.Vector2f;
import shipmastery.Settings;
import shipmastery.mastery.BaseMasteryEffect;
import shipmastery.mastery.MasteryDescription;
import shipmastery.util.EngineUtils;
import shipmastery.util.Utils;

import java.awt.Color;
import java.util.Collection;

public class TPCChaining extends BaseMasteryEffect {

    static final float CHAIN_DAMAGE_FRAC = 0.5f;
    public static final int CHAIN_COUNT = 2;

    @Override
    public MasteryDescription getDescription(ShipVariantAPI selectedVariant, FleetMemberAPI selectedFleetMember) {
        return MasteryDescription.initDefaultHighlight(Utils.getString("sms_descriptions.TPCChaining"))
                                 .params(Utils.getString("sms_descriptions.TPCName"));
    }

    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipVariantAPI selectedVariant,
                                          FleetMemberAPI selectedFleetMember) {
        float strength = getStrengthForPlayer();
        tooltip.addPara(Utils.getString("sms_descriptions.TPCChainingPost"), 0f, new Color[] {
                Settings.POSITIVE_HIGHLIGHT_COLOR,
                Misc.getTextColor(),
                Settings.POSITIVE_HIGHLIGHT_COLOR
        }, Utils.asPercent(strength), Utils.asInt(CHAIN_COUNT), Utils.asInt((strength * 2500f)));
    }

    @Override
    public void onFlagshipStatusGained(PersonAPI commander, MutableShipStatsAPI stats, @Nullable ShipAPI ship) {
        if (ship != null && !ship.hasListenerOfClass(TPCChainingScript.class)) {
            float strength = getStrengthForPlayer();
            ship.addListener(new TPCChainingScript(ship, strength, CHAIN_COUNT, strength * 2500f, id));
        }
    }

    @Override
    public void onFlagshipStatusLost(PersonAPI commander, MutableShipStatsAPI stats, @NotNull ShipAPI ship) {
        ship.removeListenerOfClass(TPCChainingScript.class);
    }

    static class TPCChainingScript implements DamageDealtModifier {

        final ShipAPI ship;
        final float damageBonus;
        final int chainCount;
        final float chainRange;
        final String id;
        final Color color = new Color(1f, 0.5f, 0.5f, 1f);

        TPCChainingScript(ShipAPI ship, float damageBonus, int chainCount, float chainRange, String id) {
            this.ship = ship;
            this.chainCount = chainCount;
            this.damageBonus = damageBonus;
            this.chainRange = chainRange;
            this.id = id;
        }

        @Override
        public String modifyDamageDealt(Object param, final CombatEntityAPI target, final DamageAPI damage, final Vector2f pt, boolean shieldHit) {
            if (!(param instanceof DamagingProjectileAPI proj)) return null;
            if (!"tpc_shot".equals(proj.getProjectileSpecId())) return null;

            damage.getModifier().modifyPercent(id, 100f * damageBonus);

            final Collection<CombatEntityAPI> targets = EngineUtils.getKNearestEntities(
                    chainCount,
                    pt,
                    null,
                    true,
                    chainRange,
                    true,
                    entity -> entity != null
                            && entity != target
                            && Global.getCombatEngine().isEntityInPlay(entity)
                            && entity.getHitpoints() > 0
                            && entity.getOwner() != proj.getOwner()
                            && entity.getOwner() != 100);

            for (CombatEntityAPI entity : targets) {
                Global.getCombatEngine().spawnEmpArc(proj.getSource(), pt, target, entity,
                    DamageType.ENERGY,
                    damage.getDamage() * CHAIN_DAMAGE_FRAC, // damage
                    0, // emp
                    100000f, // max range
                    "tachyon_lance_emp_impact",
                    30f, // thickness
                    color,
                    Color.WHITE);
            }

            return null;
        }
    }

    @Override
    public Float getSelectionWeight(ShipHullSpecAPI spec) {
        return TPCUpgrade.getTPCMasterySelectionWeight(spec);
    }
}
