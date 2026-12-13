package com.intelligentevolution;

import com.intelligentevolution.command.IECommands;
import com.intelligentevolution.config.IEConfig;
import com.intelligentevolution.dev.TestCubeEntity;
import com.intelligentevolution.network.IEPayloads;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.Poise;
import com.intelligentevolution.combat.TrainingDummyEntity;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.registry.IEEffects;
import com.intelligentevolution.registry.IEEntities;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordServerTick;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import org.slf4j.Logger;

@Mod(IntelligentEvolution.MODID)
public final class IntelligentEvolution {
    public static final String MODID = "intelligent_evolution";
    public static final Logger LOGGER = LogUtils.getLogger();

    public IntelligentEvolution(IEventBus modBus, ModContainer container) {
        IEEntities.ENTITY_TYPES.register(modBus);
        IEAttachments.ATTACHMENT_TYPES.register(modBus);
        IEEffects.EFFECTS.register(modBus);
        IEAttacks.register(modBus);
        com.intelligentevolution.skill.IESkills.register(modBus);
        com.intelligentevolution.evolution.IEEvolution.register(modBus);
        com.intelligentevolution.vfx.ImpactLibrary.register(modBus);
        modBus.addListener(IEPayloads::register);
        modBus.addListener(IntelligentEvolution::onAttributes);

        container.registerConfig(ModConfig.Type.SERVER, IEConfig.SPEC);

        NeoForge.EVENT_BUS.addListener(IECommands::register);
        SwordFormRules.register(NeoForge.EVENT_BUS);
        FlightGuard.register(NeoForge.EVENT_BUS);
        SwordServerTick.register(NeoForge.EVENT_BUS);
        com.intelligentevolution.sword.SwordInterrupts.register(NeoForge.EVENT_BUS);
        com.intelligentevolution.resonance.ResonanceService.register(NeoForge.EVENT_BUS);
        com.intelligentevolution.command.LabSnapshot.register(NeoForge.EVENT_BUS);
        com.intelligentevolution.resonance.SoloPartner.register(NeoForge.EVENT_BUS);
        com.intelligentevolution.skill.ComboService.register(modBus);
        Poise.register(NeoForge.EVENT_BUS);
        com.intelligentevolution.skill.AbilityService.register(NeoForge.EVENT_BUS);
        com.intelligentevolution.crystal.CrystalService.register(NeoForge.EVENT_BUS);
        com.intelligentevolution.evolution.EvolutionService.registerGameEvents(NeoForge.EVENT_BUS);
        LOGGER.info("Intelligent Evolution loading");
    }

    private static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(IEEntities.TEST_CUBE.get(), TestCubeEntity.createAttributes().build());
        event.put(IEEntities.TRAINING_DUMMY.get(), TrainingDummyEntity.createAttributes().build());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
