package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.AttackKind;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.OrientedBox;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.network.UseAbilityPayload;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.skill.AbilityGeometry;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.skill.SkillDefinition;
import com.intelligentevolution.skill.SlashProjectile;
import com.intelligentevolution.skill.ThunderAcceleration;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Phase 9: ability data, hit shapes, server-side cost/cooldown checks and the three abilities' gameplay. Tests that
 * fly or dash use the 12×6×22 {@code arena} structure (the 3×3×3 {@code empty} one is walled in by barriers).
 */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class AbilityGameTests {

    @GameTest(template = "empty")
    public static void skillDefinitionsLoad(GameTestHelper helper) {
        RegistryAccess access = helper.getLevel().registryAccess();
        SkillDefinition air = IESkills.get(access, IESkills.AIR_SLASH);
        SkillDefinition flame = IESkills.get(access, IESkills.FLAME_BLADE);
        SkillDefinition thunder = IESkills.get(access, IESkills.THUNDER_ACCELERATION);
        helper.assertTrue(air != null && flame != null && thunder != null, "all three skills must load from the datapack registry");
        helper.assertTrue(air.manaCost() == 20 && air.cooldownTicks() == 60, "Air Slash: 20 mana, 3 s");
        helper.assertTrue(flame.manaCost() == 35 && flame.cooldownTicks() == 500 && flame.param("duration", 0) == 240, "Flame Blade: 35 mana, 25 s, 12 s buff");
        helper.assertTrue(thunder.manaCost() == 40 && thunder.cooldownTicks() == 160, "Thunder Acceleration: 40 mana, 8 s");
        for (var id : air.attacks()) helper.assertTrue(IEAttacks.get(access, id) != null, "air slash motion " + id + " must exist");
        AttackDefinition dash = IEAttacks.get(access, thunder.attacks().get(0));
        helper.assertTrue(dash != null && dash.dash().isPresent(), "thunder motion must have a dash");
        AttackDefinition.Dash d = dash.dash().get();
        helper.assertTrue(d.start() == 10 && d.end() - d.start() == 4 && d.distance() == 12f, "0.5 s charge, then 12 blocks in 4 ticks");
        helper.succeed();
    }

    private static boolean hits(List<OrientedBox> boxes, Vec3 p) {
        AABB tiny = new AABB(p.subtract(0.01, 0.01, 0.01), p.add(0.01, 0.01, 0.01));
        for (OrientedBox b : boxes) if (b.intersects(tiny)) return true;
        return false;
    }

    @GameTest(template = "empty")
    public static void crescentHitShapeFollowsTheArc(GameTestHelper helper) {
        float r = AbilityGeometry.CRESCENT_RADIUS;
        double tipX = r * Mth.sin(50 * Mth.DEG_TO_RAD), tipZ = r * Mth.cos(50 * Mth.DEG_TO_RAD) - r;
        List<OrientedBox> flat = AbilityGeometry.crescentBoxes(Vec3.ZERO, new Vec3(0, 0, 1), 0f, 1f, 0);
        helper.assertTrue(flat.size() == AbilityGeometry.CRESCENT_BOXES, "five boxes");
        helper.assertTrue(hits(flat, Vec3.ZERO), "the apex is inside");
        helper.assertTrue(hits(flat, new Vec3(tipX, 0, tipZ)) && hits(flat, new Vec3(-tipX, 0, tipZ)), "both tips (trailing behind) are inside");
        helper.assertFalse(hits(flat, new Vec3(0, 0, -1.5)), "the hollow behind the apex is outside");
        helper.assertFalse(hits(flat, new Vec3(0, 1.0, 0)), "a block above a flat crescent is outside");
        List<OrientedBox> upright = AbilityGeometry.crescentBoxes(Vec3.ZERO, new Vec3(0, 0, 1), 90f, 1f, 0);
        helper.assertTrue(hits(upright, new Vec3(0, tipX, tipZ)) || hits(upright, new Vec3(0, -tipX, tipZ)), "rolled 90°: the arc stands up");
        helper.assertFalse(hits(upright, new Vec3(tipX, 0, tipZ)), "rolled 90°: nothing out to the side");
        // Stretched back over the step: a target passed between ticks is still caught.
        List<OrientedBox> moving = AbilityGeometry.crescentBoxes(new Vec3(0, 0, 1.6), new Vec3(0, 0, 1), 0f, 1f, 1.6);
        helper.assertTrue(hits(moving, new Vec3(0, 0, 0.8)), "the swept step is covered");
        helper.succeed();
    }

    private static ServerPlayer sword(GameTestHelper helper, Vec3 relPos, float yaw) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        SwordFormService.reincarnate(player);
        SwordFormRules.reconcile(player);
        Vec3 p = helper.absoluteVec(relPos);
        player.moveTo(p.x, p.y, p.z, yaw, 0);
        return player;
    }

    private static Husk husk(GameTestHelper helper, Vec3 relPos) {
        Husk husk = helper.spawnWithNoFreeWill(EntityType.HUSK, relPos);
        husk.setPos(helper.absoluteVec(relPos));
        return husk;
    }

    private static void remove(GameTestHelper helper, ServerPlayer... players) {
        for (ServerPlayer p : players) helper.getLevel().getServer().getPlayerList().remove(p);
    }

    /** This player's live projectiles (tests share the level, so count only our own). */
    private static List<SlashProjectile> own(GameTestHelper helper, ServerPlayer player) {
        return AbilityService.projectiles(helper.getLevel()).stream().filter(p -> p.owner() == player).toList();
    }

    private static void tick(GameTestHelper helper, ServerPlayer player, int ticks) {
        for (int i = 0; i < ticks; i++) {
            SwordCombat.tick(player);
            AbilityService.tick(player);
            AbilityService.tickProjectiles(helper.getLevel());
        }
    }

    @GameTest(template = "empty")
    public static void costCooldownAndLearningAreEnforcedByTheServer(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5), 0f);
        SwordData data = SwordFormService.data(player);
        helper.assertTrue(AbilityService.use(player, 0, 0f, 0f) == AbilityService.Result.EMPTY_SLOT, "empty slot");
        helper.assertTrue(AbilityService.cast(player, IESkills.AIR_SLASH, 0f, 0f, false) == AbilityService.Result.NOT_LEARNED, "must be learned");
        data.learn(IESkills.AIR_SLASH);
        data.setMana(10f);
        helper.assertTrue(AbilityService.use(player, 0, 0f, 0f) == AbilityService.Result.MANA, "10 mana is not enough for 20");
        helper.assertTrue(data.mana() == 10f, "a refused cast spends nothing");
        data.setMana(100f);
        helper.assertTrue(AbilityService.use(player, 0, 0f, 0f) == AbilityService.Result.OK, "cast with mana");
        long now = player.level().getGameTime();
        helper.assertTrue(data.mana() == 80f, "20 mana spent, have " + data.mana());
        helper.assertTrue(data.cooldownRemaining(IESkills.AIR_SLASH, now) == 60, "3 s cooldown started");
        helper.assertTrue(AbilityService.use(player, 0, 0f, 0f) == AbilityService.Result.COOLDOWN, "second cast refused while cooling down");
        helper.assertTrue(data.mana() == 80f, "the refused cast spent nothing");
        helper.assertTrue(AbilityService.cast(player, IESkills.AIR_SLASH, 0f, 0f, true) == AbilityService.Result.BUSY,
                "even a free cast cannot interrupt the running swing before its cancel point");
        SwordFormService.revert(player);
        helper.assertTrue(AbilityService.cast(player, IESkills.AIR_SLASH, 0f, 0f, true) == AbilityService.Result.NOT_SWORD, "only in sword form");
        remove(helper, player);
        helper.succeed();
    }

    @GameTest(template = "arena")
    public static void airSlashFliesAndPiercesThree(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5), 0f); // yaw 0 faces +Z
        Husk[] row = {husk(helper, new Vec3(1.5, 2, 5.5)), husk(helper, new Vec3(1.5, 2, 7.5)),
                husk(helper, new Vec3(1.5, 2, 9.5)), husk(helper, new Vec3(1.5, 2, 11.5))};
        float full = row[0].getHealth();
        AbilityService.Result r = AbilityService.cast(player, IESkills.AIR_SLASH, 0f, 0f, true);
        helper.assertTrue(r == AbilityService.Result.OK, "cast: " + r);
        helper.assertTrue(own(helper, player).isEmpty(), "nothing flies before the swing releases it");
        tick(helper, player, 6);
        List<SlashProjectile> flying = own(helper, player);
        helper.assertTrue(flying.size() == 1, "one crescent released by the swing (level 1), got " + flying.size());
        SlashProjectile slash = flying.get(flying.size() - 1);
        helper.assertTrue(slash.kind() == SlashProjectile.Kind.WIND && Math.abs(slash.maxDistance() - 16) < 1e-6, "wind crescent, 16 blocks");
        tick(helper, player, 14);
        for (int i = 0; i < 3; i++) {
            helper.assertTrue(row[i].getHealth() < full, "husk " + i + " must be hit");
            helper.assertTrue(full - row[i].getHealth() >= 7.5f * 0.85f, "6 + 1.5 × level 1 damage (less armour), got " + (full - row[i].getHealth()));
        }
        helper.assertTrue(row[3].getHealth() == full, "pierces only three targets");
        helper.assertTrue(slash.hitOrder.size() == 3, "three hits recorded");
        remove(helper, player);
        helper.succeed();
    }

    @GameTest(template = "arena")
    public static void airSlashTwinFromLevelThree(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5), 0f);
        SwordData data = SwordFormService.data(player);
        data.learn(IESkills.AIR_SLASH);
        data.setSkillProgress(IESkills.AIR_SLASH, new com.intelligentevolution.sword.SkillProgress(3, 0));
        AbilityService.Result r = AbilityService.use(player, 0, 0f, 0f);
        helper.assertTrue(r == AbilityService.Result.OK, "cast: " + r);
        tick(helper, player, 6);
        helper.assertTrue(own(helper, player).size() == 2, "level 3: twin crossed crescents, got " + own(helper, player).size());
        remove(helper, player);
        helper.succeed();
    }

    @GameTest(template = "arena")
    public static void thunderRefusesBlockedPaths(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5), 0f);
        for (int x = 0; x <= 3; x++) for (int y = 1; y <= 4; y++) helper.setBlock(new BlockPos(x, y, 3), Blocks.STONE);
        helper.assertTrue(ThunderAcceleration.validatePath(player, ThunderAcceleration.dashDirection(0f, 0f), 12, 2)
                == AbilityService.Result.BLOCKED, "a wall 1.5 blocks ahead leaves no room");
        helper.assertTrue(AbilityService.cast(player, IESkills.THUNDER_ACCELERATION, 0f, 0f, true) == AbilityService.Result.BLOCKED,
                "the cast is refused");
        helper.assertFalse(SwordCombat.state(player).machine().active(), "a refused cast starts no motion");
        for (int x = 0; x <= 3; x++) for (int y = 1; y <= 4; y++) helper.setBlock(new BlockPos(x, y, 3), Blocks.AIR);
        AbilityService.Result open = ThunderAcceleration.validatePath(player, ThunderAcceleration.dashDirection(0f, 0f), 12, 2);
        helper.assertTrue(open == AbilityService.Result.OK, "with the wall gone the path is fine: " + open);
        remove(helper, player);
        helper.succeed();
    }

    @GameTest(template = "arena")
    public static void thunderDashHitsThePathThenDischarges(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5), 0f);
        Husk near = husk(helper, new Vec3(1.5, 2, 5.5));
        Husk far = husk(helper, new Vec3(1.5, 2, 9.5));
        Husk aside = husk(helper, new Vec3(6.5, 2, 7.5));
        float full = near.getHealth();
        AbilityService.Result r = AbilityService.cast(player, IESkills.THUNDER_ACCELERATION, 0f, 0f, true);
        helper.assertTrue(r == AbilityService.Result.OK, "cast: " + r);
        ThunderAcceleration.Cast cast = AbilityService.state(player).thunder();
        helper.assertTrue(cast != null, "cast running");
        // Charge: nothing happens for 10 ticks.
        tick(helper, player, 10);
        helper.assertTrue(near.getHealth() == full, "no damage while charging");
        // The client moves the sword 3 blocks per tick for 4 ticks (simulated here).
        Vec3 dir = ThunderAcceleration.dashDirection(0f, 0f);
        for (int i = 0; i < 4; i++) {
            player.setPos(player.position().add(dir.scale(3.0)));
            tick(helper, player, 1);
        }
        helper.assertTrue(cast.dashHits == 2, "the dash hits both husks on its path, got " + cast.dashHits);
        helper.assertTrue(near.getHealth() < full && far.getHealth() < full, "both damaged");
        helper.assertTrue(aside.getHealth() == full, "the husk 5 blocks to the side is untouched");
        float nearAfterDash = near.getHealth();
        tick(helper, player, 6);
        helper.assertTrue(cast.dischargedFrom != null && cast.dischargedTo != null, "the discharge ran " + (cast.age()) );
        helper.assertTrue(cast.dischargeHits == 2 && near.getHealth() < nearAfterDash, "the discharge hits the path again");
        helper.assertTrue(aside.getHealth() == full, "and still not the side");
        helper.assertTrue(AbilityService.state(player).thunder() == null, "cast finished");
        remove(helper, player);
        helper.succeed();
    }

    @GameTest(template = "arena", timeoutTicks = 320)
    public static void flameBladeBurnsStrikesAndExpires(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5), 0f);
        Husk husk = husk(helper, new Vec3(1.5, 2, 3.3));
        helper.assertTrue(AbilityService.cast(player, IESkills.FLAME_BLADE, 0f, 0f, true) == AbilityService.Result.OK, "cast");
        helper.assertTrue(player.getData(IEAttachments.ABILITY_VISUALS).flameActive(player.level()), "public visuals say the sword burns");
        float full = husk.getHealth();
        AttackDefinition slash = IEAttacks.get(helper.getLevel().registryAccess(), IEAttacks.SLASH_RIGHT);
        SwordCombat.onInput(player, AttackKind.LIGHT, 0f, 0f);
        for (int i = 0; i < slash.totalTicks() + 1; i++) tick(helper, player, 1);
        helper.assertTrue(full - husk.getHealth() >= (slash.damage() + 4f) * 0.85f, "slash + 3 + level fire damage, got " + (full - husk.getHealth()));
        helper.assertTrue(husk.isOnFire(), "the strike sets the target burning");
        helper.assertTrue(AbilityService.state(player).fireTrailSize() > 0, "the swing left a burning trail");
        // Heavy attack releases a flame crescent.
        SwordCombat.onInput(player, AttackKind.HEAVY, 0f, 0f);
        AttackDefinition thrust = IEAttacks.get(helper.getLevel().registryAccess(), IEAttacks.THRUST);
        for (int i = 0; i <= thrust.phases().hitStart(); i++) {
            SwordCombat.tick(player);
            AbilityService.tick(player);
        }
        List<SlashProjectile> list = own(helper, player);
        helper.assertTrue(list.size() == 1 && list.get(list.size() - 1).kind() == SlashProjectile.Kind.FIRE
                && Math.abs(list.get(list.size() - 1).maxDistance() - 6) < 1e-6, "heavy attack releases a 6-block flame crescent");
        helper.onEachTick(() -> AbilityService.tick(player));
        helper.runAfterDelay(245, () -> {
            helper.assertFalse(AbilityService.flameActive(player), "the buff ends after 12 s");
            helper.assertFalse(player.getData(IEAttachments.ABILITY_VISUALS).flameActive(player.level()), "visuals cleared");
            remove(helper, player);
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void useAbilityPayloadRoundTrip(GameTestHelper helper) {
        UseAbilityPayload p = new UseAbilityPayload(2, -135.5f, 12.25f);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        UseAbilityPayload.STREAM_CODEC.encode(buf, p);
        helper.assertTrue(UseAbilityPayload.STREAM_CODEC.decode(buf).equals(p), "round trip");
        helper.succeed();
    }

    private AbilityGameTests() {}
}
