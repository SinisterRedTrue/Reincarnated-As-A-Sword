package com.intelligentevolution.vfx;

import com.intelligentevolution.IntelligentEvolution;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Ids of named effects. Shared so the server can send them and commands can suggest them; drawn by the client. */
public final class VfxIds {
    public static final ResourceLocation IMPACT_SPARK = IntelligentEvolution.id("impact_spark");
    public static final ResourceLocation CRESCENT_SLASH = IntelligentEvolution.id("crescent_slash");
    public static final ResourceLocation LIGHTNING_STRIKE = IntelligentEvolution.id("lightning_strike");
    public static final ResourceLocation FLAME_BURST = IntelligentEvolution.id("flame_burst");
    public static final ResourceLocation PRESSURE_RING = IntelligentEvolution.id("pressure_ring");
    public static final ResourceLocation DISSOLVE_ORB = IntelligentEvolution.id("dissolve_orb");
    public static final ResourceLocation GROUND_SCORCH = IntelligentEvolution.id("ground_scorch");

    // Phase 9 abilities
    public static final ResourceLocation AIR_SLASH = IntelligentEvolution.id("air_slash");
    public static final ResourceLocation AIR_SLASH_HIT = IntelligentEvolution.id("air_slash_hit");
    public static final ResourceLocation FLAME_CRESCENT = IntelligentEvolution.id("flame_crescent");
    public static final ResourceLocation THUNDER_CHARGE = IntelligentEvolution.id("thunder_charge");
    public static final ResourceLocation THUNDER_DASH = IntelligentEvolution.id("thunder_dash");
    public static final ResourceLocation THUNDER_DISCHARGE = IntelligentEvolution.id("thunder_discharge");
    public static final ResourceLocation THUNDER_ARRIVE = IntelligentEvolution.id("thunder_arrive");
    public static final ResourceLocation THUNDER_AFTERIMAGE = IntelligentEvolution.id("thunder_afterimage");
    public static final ResourceLocation FLAME_AURA = IntelligentEvolution.id("flame_aura");
    /** A resting magic crystal (client-made, follows the entity). */
    public static final ResourceLocation CRYSTAL = IntelligentEvolution.id("crystal");
    public static final ResourceLocation CRYSTAL_CONTACT = IntelligentEvolution.id("crystal_contact");
    /** Core flash on the sword when a crystal is absorbed (scale = rarity size, colour = crystal). */
    public static final ResourceLocation CRYSTAL_ABSORBED = IntelligentEvolution.id("crystal_absorbed");
    /** The sword evolving (follows the owner; colour = stage colour, a = stage reached). */
    public static final ResourceLocation EVOLUTION = IntelligentEvolution.id("evolution");
    public static final ResourceLocation RESONANCE_STEP = IntelligentEvolution.id("resonance_step");
    public static final ResourceLocation RESONANCE_PULSE = IntelligentEvolution.id("resonance_pulse");
    public static final ResourceLocation RESONANCE_RUSH = IntelligentEvolution.id("resonance_rush");
    public static final ResourceLocation RESONANCE_HANDOFF = IntelligentEvolution.id("resonance_handoff");
    public static final ResourceLocation RESONANCE_OVERDRIVE = IntelligentEvolution.id("resonance_overdrive");
    public static final ResourceLocation RESONANCE_COUNTER = IntelligentEvolution.id("resonance_counter");
    public static final ResourceLocation RESONANCE_CLASH = IntelligentEvolution.id("resonance_clash");
    public static final ResourceLocation RESONANCE_REINFORCE = IntelligentEvolution.id("resonance_reinforce");
    public static final ResourceLocation RESONANCE_PARRY = IntelligentEvolution.id("resonance_parry");
    public static final ResourceLocation RESONANCE_WARD = IntelligentEvolution.id("resonance_ward");
    public static final ResourceLocation INFERNAL_TEMPEST = IntelligentEvolution.id("infernal_tempest");
    public static final ResourceLocation THUNDER_SEVERANCE = IntelligentEvolution.id("thunder_severance");
    public static final ResourceLocation PLASMA_EDGE = IntelligentEvolution.id("plasma_edge");
    public static final ResourceLocation PLASMA_DISCHARGE = IntelligentEvolution.id("plasma_discharge");
    public static final ResourceLocation COMBO_WINDUP = IntelligentEvolution.id("combo_windup");
    public static final ResourceLocation TEMPEST_CONTACT = IntelligentEvolution.id("tempest_contact");
    public static final ResourceLocation SEVERANCE_CONTACT = IntelligentEvolution.id("severance_contact");

    public static final List<ResourceLocation> ALL = List.of(IMPACT_SPARK, CRESCENT_SLASH, LIGHTNING_STRIKE, FLAME_BURST,
            PRESSURE_RING, DISSOLVE_ORB, GROUND_SCORCH, AIR_SLASH, AIR_SLASH_HIT, FLAME_CRESCENT, THUNDER_CHARGE, THUNDER_DASH,
            THUNDER_DISCHARGE, THUNDER_ARRIVE, THUNDER_AFTERIMAGE, FLAME_AURA, CRYSTAL, CRYSTAL_ABSORBED, EVOLUTION);

    private VfxIds() {}
}
