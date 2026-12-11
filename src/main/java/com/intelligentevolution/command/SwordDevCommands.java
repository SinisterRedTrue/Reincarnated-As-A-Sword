package com.intelligentevolution.command;

import com.intelligentevolution.network.DebugTogglePayload;
import com.intelligentevolution.network.NotifyPayload;
import net.minecraft.server.level.ServerLevel;
import com.intelligentevolution.combat.TrainingDummyEntity;
import com.intelligentevolution.registry.IEEntities;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import com.intelligentevolution.sword.SkillProgress;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.resources.SwordResources;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/** Phase 5 dev commands for skills, resources and cooldowns (names follow plan §6). Act on the caller. */
public final class SwordDevCommands {
    /** The prototype's three abilities; suggestions only (any id is accepted). */
    static final List<String> PROTOTYPE_SKILLS = List.of(
            "intelligent_evolution:air_slash", "intelligent_evolution:flame_blade", "intelligent_evolution:thunder_acceleration",
            "intelligent_evolution:poison_resistance");

    /**
     * {@code /ie crystal spawn <entity> [rarity]}: a crystal 2 blocks ahead, as if you had killed that mob (full potency,
     * claimed by you). {@code /ie crystal clear}: removes crystals within 64 blocks.
     */
    static LiteralArgumentBuilder<CommandSourceStack> crystal() {
        return Commands.literal("crystal")
                .then(Commands.literal("spawn")
                        .then(Commands.argument("entity", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.keySet(), b))
                                .executes(c -> spawnCrystal(c, null))
                                .then(Commands.argument("rarity", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(List.of("common", "uncommon", "rare"), b))
                                        .executes(c -> spawnCrystal(c, com.mojang.brigadier.arguments.StringArgumentType.getString(c, "rarity"))))))
                .then(Commands.literal("clear").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    var list = p.serverLevel().getEntities(com.intelligentevolution.registry.IEEntities.MAGIC_CRYSTAL.get(),
                            p.getBoundingBox().inflate(64), e -> true);
                    list.forEach(net.minecraft.world.entity.Entity::discard);
                    return ok(c, "removed " + list.size() + " crystals");
                }));
    }

    private static int spawnCrystal(CommandContext<CommandSourceStack> c, @org.jetbrains.annotations.Nullable String rarity) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ResourceLocation typeId = ResourceLocationArgument.getId(c, "entity");
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(typeId).orElse(null);
        if (type == null) return fail(c, "unknown entity " + typeId);
        ResourceLocation sourceId = com.intelligentevolution.crystal.CrystalSources.match(type, false);
        var source = com.intelligentevolution.crystal.CrystalSources.get(sourceId);
        if (source == null) return fail(c, typeId + " gives no crystal (no crystal_sources entry)");
        Vec3 at = p.position().add(net.minecraft.world.phys.Vec3.directionFromRotation(0, p.getYRot()).scale(2.0)).add(0, 0.5, 0);
        var crystal = com.intelligentevolution.crystal.CrystalService.spawn(p.serverLevel(), at, sourceId, typeId, source, 1f, p.getUUID());
        if (rarity != null) crystal.setRarity(com.intelligentevolution.crystal.CrystalRarity.byName(rarity));
        return ok(c, "spawned " + crystal.rarity().getSerializedName() + " crystal from " + sourceId);
    }

    static LiteralArgumentBuilder<CommandSourceStack> skill() {
        return Commands.literal("skill")
                .then(Commands.literal("grant")
                        .then(Commands.argument("skill", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(PROTOTYPE_SKILLS, b))
                                .executes(c -> grant(c, 1))
                                .then(Commands.argument("level", IntegerArgumentType.integer(1, 10))
                                        .executes(c -> grant(c, IntegerArgumentType.getInteger(c, "level"))))))
                .then(Commands.literal("revoke")
                        .then(Commands.argument("skill", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(PROTOTYPE_SKILLS, b))
                                .executes(SwordDevCommands::revoke)))
                .then(Commands.literal("list").executes(SwordDevCommands::list))
                .then(Commands.literal("cast")
                        .then(Commands.argument("skill", ResourceLocationArgument.id())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(PROTOTYPE_SKILLS, b))
                                .executes(SwordDevCommands::cast)));
    }

    /** {@code /ie skill cast <skill>}: casts along your look, ignoring learned state, cooldown and mana. */
    private static int cast(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ResourceLocation id = ResourceLocationArgument.getId(c, "skill");
        com.intelligentevolution.skill.AbilityService.Result r =
                com.intelligentevolution.skill.AbilityService.cast(p, id, p.getYRot(), p.getXRot(), true);
        if (r != com.intelligentevolution.skill.AbilityService.Result.OK) {
            c.getSource().sendFailure(Component.translatable(r.key()));
            return 0;
        }
        return ok(c, "cast " + id);
    }

    static LiteralArgumentBuilder<CommandSourceStack> resource() {
        return Commands.literal("resource")
                .then(Commands.literal("set")
                        .then(Commands.literal("mana").then(value(SwordData::setMana)))
                        .then(Commands.literal("tk").then(value(SwordData::setTelekinesis)))
                        .then(Commands.literal("integrity").then(Commands.argument("value", FloatArgumentType.floatArg(0))
                                .executes(c -> {
                                    ServerPlayer p = c.getSource().getPlayerOrException();
                                    p.setHealth(Math.max(0.5f, FloatArgumentType.getFloat(c, "value")));
                                    return ok(c, "integrity = " + p.getHealth());
                                }))))
                .then(Commands.literal("fill").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    SwordFormService.data(p).refill();
                    p.setHealth(p.getMaxHealth());
                    SwordResources.sendNow(p);
                    return ok(c, "mana, telekinesis and integrity refilled");
                }))
                .then(Commands.literal("infinite").then(Commands.argument("enabled", BoolArgumentType.bool())
                        .executes(c -> {
                            ServerPlayer p = c.getSource().getPlayerOrException();
                            boolean on = BoolArgumentType.getBool(c, "enabled");
                            SwordResources.setInfinite(p, on);
                            return ok(c, "infinite resources " + (on ? "on" : "off"));
                        })));
    }

    static LiteralArgumentBuilder<CommandSourceStack> cooldown() {
        return Commands.literal("cooldown")
                .then(Commands.literal("reset").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    SwordFormService.data(p).clearCooldowns();
                    SwordFormService.syncData(p);
                    return ok(c, "cooldowns cleared");
                }))
                .then(Commands.literal("set")
                        .then(Commands.argument("slot", IntegerArgumentType.integer(1, 3))
                                .then(Commands.argument("seconds", FloatArgumentType.floatArg(0, 600))
                                        .executes(SwordDevCommands::setCooldown))));
    }

    static LiteralArgumentBuilder<CommandSourceStack> debug() {
        return Commands.literal("debug")
                .then(Commands.literal("hitboxes").then(Commands.argument("enabled", BoolArgumentType.bool()).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    boolean on = BoolArgumentType.getBool(c, "enabled");
                    PacketDistributor.sendToPlayer(p, new DebugTogglePayload(DebugTogglePayload.HITBOXES, on));
                    return ok(c, "blade hitboxes " + (on ? "shown" : "hidden"));
                })))
                .then(Commands.literal("dummy").executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Vec3 at = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(2.5));
                    spawnDummy(p.serverLevel(), at, p.getYRot() + 180f);
                    return ok(c, "training dummy spawned (never dies; hits show damage and poise in the action bar)");
                }));
    }

    /** {@code /ie impact <monochrome|fire> [tier]}: plays an impact frame on your own client (respects the client config). */
    static LiteralArgumentBuilder<CommandSourceStack> impact() {
        return Commands.literal("impact")
                .then(Commands.literal("monochrome").executes(c -> impactFrame(c, 0, 3))
                        .then(Commands.argument("tier", IntegerArgumentType.integer(1, 3))
                                .executes(c -> impactFrame(c, 0, IntegerArgumentType.getInteger(c, "tier")))))
                .then(Commands.literal("fire").executes(c -> impactFrame(c, 1, 3))
                        .then(Commands.argument("tier", IntegerArgumentType.integer(1, 3))
                                .executes(c -> impactFrame(c, 1, IntegerArgumentType.getInteger(c, "tier")))));
    }

    private static int impactFrame(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, int variant, int tier)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        PacketDistributor.sendToPlayer(p, new com.intelligentevolution.network.FxDebugPayload(
                com.intelligentevolution.network.FxDebugPayload.IMPACT, variant, tier));
        return ok(c, (variant == 0 ? "monochrome" : "fire") + " impact frame, tier " + tier
                + " (silhouettes: you and the nearest living entity within 24 blocks)");
    }

    /** {@code /ie camera impulse <strength> [dir]}: kicks the camera springs (degrees; dir 0 = right, 90 = up). */
    static LiteralArgumentBuilder<CommandSourceStack> camera() {
        return Commands.literal("camera").then(Commands.literal("impulse")
                .then(Commands.argument("strength", FloatArgumentType.floatArg(0f, 20f))
                        .executes(c -> cameraImpulse(c, FloatArgumentType.getFloat(c, "strength"), 0f))
                        .then(Commands.argument("dir", FloatArgumentType.floatArg(-360f, 360f))
                                .executes(c -> cameraImpulse(c, FloatArgumentType.getFloat(c, "strength"),
                                        FloatArgumentType.getFloat(c, "dir"))))));
    }

    private static int cameraImpulse(com.mojang.brigadier.context.CommandContext<CommandSourceStack> c, float strength, float dir)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        PacketDistributor.sendToPlayer(p, new com.intelligentevolution.network.FxDebugPayload(
                com.intelligentevolution.network.FxDebugPayload.CAMERA, strength, dir));
        return ok(c, "camera impulse " + strength + " deg toward " + dir + " deg (scaled by the screenShake setting)");
    }

    static LiteralArgumentBuilder<CommandSourceStack> vfx() {
        return Commands.literal("vfx")
                .then(Commands.literal("list").executes(c -> ok(c, "effects: " + String.join(", ",
                        com.intelligentevolution.vfx.VfxIds.ALL.stream().map(ResourceLocation::getPath).toList()))))
                .then(Commands.literal("play").then(Commands.argument("effect", ResourceLocationArgument.id())
                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(com.intelligentevolution.vfx.VfxIds.ALL, b))
                        .executes(c -> playVfx(c, null, 1f))
                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3())
                                .executes(c -> playVfx(c, net.minecraft.commands.arguments.coordinates.Vec3Argument.getVec3(c, "pos"), 1f))
                                .then(Commands.argument("scale", FloatArgumentType.floatArg(0.1f, 8f))
                                        .executes(c -> playVfx(c, net.minecraft.commands.arguments.coordinates.Vec3Argument.getVec3(c, "pos"),
                                                FloatArgumentType.getFloat(c, "scale")))))))
                .then(Commands.literal("stress").then(Commands.argument("count", IntegerArgumentType.integer(0, 96)).executes(c -> {
                    int n = IntegerArgumentType.getInteger(c, "count");
                    vfxDebug(c, com.intelligentevolution.network.VfxDebugPayload.STRESS, n);
                    return ok(c, n == 0 ? "vfx stress test stopped" : "vfx stress test: keeping " + n + " effects alive around you");
                })))
                .then(Commands.literal("clear").executes(c -> {
                    vfxDebug(c, com.intelligentevolution.network.VfxDebugPayload.CLEAR, 0);
                    return ok(c, "effects cleared");
                }))
                .then(Commands.literal("stats").then(Commands.argument("enabled", BoolArgumentType.bool()).executes(c -> {
                    boolean on = BoolArgumentType.getBool(c, "enabled");
                    vfxDebug(c, com.intelligentevolution.network.VfxDebugPayload.STATS, on ? 1 : 0);
                    return ok(c, "vfx stats overlay " + (on ? "on" : "off"));
                })))
                .then(Commands.literal("quality")
                        .then(Commands.literal("low").executes(c -> vfxQuality(c, 0)))
                        .then(Commands.literal("medium").executes(c -> vfxQuality(c, 1)))
                        .then(Commands.literal("high").executes(c -> vfxQuality(c, 2)))
                        .then(Commands.literal("config").executes(c -> vfxQuality(c, -1))));
    }

    private static int playVfx(CommandContext<CommandSourceStack> c, Vec3 pos, float scale) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(c, "effect");
        if (!com.intelligentevolution.vfx.VfxIds.ALL.contains(id)) {
            c.getSource().sendFailure(Component.literal("unknown effect " + id + " (see /ie vfx list)"));
            return 0;
        }
        CommandSourceStack src = c.getSource();
        Vec3 look = src.getEntity() != null ? Vec3.directionFromRotation(0, src.getEntity().getYRot()) : new Vec3(0, 0, 1);
        Vec3 at = pos != null ? pos : src.getPosition().add(look.scale(3)).add(0, 0.5, 0);
        com.intelligentevolution.vfx.VfxEvents.broadcast(src.getLevel(), id, at, look, scale, -1, src.getEntity());
        return ok(c, "played " + id.getPath());
    }

    private static int vfxQuality(CommandContext<CommandSourceStack> c, int level) throws CommandSyntaxException {
        vfxDebug(c, com.intelligentevolution.network.VfxDebugPayload.QUALITY, level);
        return ok(c, level < 0 ? "effects quality follows the client config" : "effects quality forced to " + new String[]{"low", "medium", "high"}[level]);
    }

    private static void vfxDebug(CommandContext<CommandSourceStack> c, String action, int value) throws CommandSyntaxException {
        PacketDistributor.sendToPlayer(c.getSource().getPlayerOrException(), new com.intelligentevolution.network.VfxDebugPayload(action, value));
    }

    /** Spawns a training dummy (never dies, reports hits in the action bar). */
    public static TrainingDummyEntity spawnDummy(ServerLevel level, Vec3 at, float yaw) {
        TrainingDummyEntity dummy = IEEntities.TRAINING_DUMMY.get().create(level);
        dummy.moveTo(at.x, at.y, at.z, yaw, 0);
        dummy.setYHeadRot(yaw);
        dummy.setYBodyRot(yaw);
        dummy.setCustomName(Component.literal("Training Dummy"));
        dummy.setCustomNameVisible(true);
        level.addFreshEntity(dummy);
        return dummy;
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, Float> value(
            java.util.function.BiConsumer<SwordData, Float> setter) {
        return Commands.argument("value", FloatArgumentType.floatArg(0)).executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            float v = FloatArgumentType.getFloat(c, "value");
            setter.accept(SwordFormService.data(p), v);
            SwordResources.sendNow(p);
            return ok(c, "set to " + v + " (clamped to the maximum)");
        });
    }

    private static int grant(CommandContext<CommandSourceStack> c, int level) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ResourceLocation id = ResourceLocationArgument.getId(c, "skill");
        SwordData data = SwordFormService.data(p);
        var def = com.intelligentevolution.skill.IESkills.get(p.serverLevel().registryAccess(), id);
        boolean isNew = data.learn(id, def == null || !def.passive());
        data.setSkillProgress(id, new SkillProgress(level, 0));
        SwordFormService.syncData(p);
        if (isNew) {
            NotifyPayload.send(p, Component.translatable("notify.intelligent_evolution.skill_acquired",
                    Component.translatable("skill." + id.getNamespace() + "." + id.getPath())));
        }
        return ok(c, (isNew ? "granted " : "set ") + id + " level " + level);
    }

    private static int revoke(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        ResourceLocation id = ResourceLocationArgument.getId(c, "skill");
        SwordFormService.data(p).forget(id);
        SwordFormService.syncData(p);
        return ok(c, "revoked " + id);
    }

    private static int list(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        SwordData d = SwordFormService.data(c.getSource().getPlayerOrException());
        StringBuilder sb = new StringBuilder("skills: ");
        d.learnedSkills().forEach((id, prog) -> sb.append(id).append(" L").append(prog.level()).append("  "));
        sb.append("| slots: ").append(d.equipped(0)).append(", ").append(d.equipped(1)).append(", ").append(d.equipped(2));
        return ok(c, sb.toString());
    }

    private static int setCooldown(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        int slot = IntegerArgumentType.getInteger(c, "slot");
        SwordData d = SwordFormService.data(p);
        ResourceLocation skill = d.equipped(slot - 1);
        if (skill == null) {
            c.getSource().sendFailure(Component.literal("slot " + slot + " is empty; /ie skill grant one first"));
            return 0;
        }
        d.startCooldown(skill, p.level().getGameTime(), Math.round(FloatArgumentType.getFloat(c, "seconds") * 20));
        SwordFormService.syncData(p);
        return ok(c, skill + " on cooldown");
    }

    private static int fail(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendFailure(Component.literal(text));
        return 0;
    }

    private static int ok(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private SwordDevCommands() {}
}
