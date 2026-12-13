package com.intelligentevolution.client.screen;

import com.intelligentevolution.client.hud.SkillIcons;
import com.intelligentevolution.client.render.SwordPreview;
import com.intelligentevolution.evolution.EvolutionStageDefinition;
import com.intelligentevolution.evolution.IEEvolution;
import com.intelligentevolution.evolution.SkillTreeNode;
import com.intelligentevolution.network.SkillTreeActionPayload;
import com.intelligentevolution.sword.SkillProgress;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.SwordStats;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Sword screen (default key K): the skill tree and the evolution interface (master spec §20).
 * <p>
 * Everything shown is derived each frame from the owner-synced {@link SwordData} and the synced skill-tree and stage
 * registries, using the same {@link IEEvolution} rules the server enforces. Clicks only send intent
 * ({@link SkillTreeActionPayload}); the change appears when the server syncs it back.
 */
public final class SwordScreen extends Screen {
    public static final KeyMapping KEY = new KeyMapping("key.intelligent_evolution.sword_screen", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, InputConstants.KEY_K, "key.categories.intelligent_evolution");

    public enum Tab { TREE, EVOLUTION }

    private enum Filter { ALL, ACTIVE, AVAILABLE, LOCKED }

    // layout
    private static final int HEADER = 26, TOOLBAR = 22, MARGIN = 8;
    /** Pixels per grid cell at zoom 1. */
    private static final int CELL = 22;
    private static final float MIN_ZOOM = 0.5f, MAX_ZOOM = 2.2f;

    // palette
    private static final int PANEL = 0xD010121A, PANEL_EDGE = 0xFF2A2E3A, TEXT = 0xFFE6E9F0, TEXT_DIM = 0xFF9AA0AE;
    private static final int GOLD = 0xFFE8C15A, GOOD = 0xFF7EE08A, BAD = 0xFFFF7A6E, LOCK_EDGE = 0xFF3A3D47;
    private static final Map<String, Integer> BRANCH_COLORS = Map.of("core", 0xFFE8C15A, "wind", 0xFF8FE3C8,
            "fire", 0xFFFF8A4C, "lightning", 0xFFFFE66B, "body", 0xFF9FD86A);

    private Tab tab;
    private Filter filter = Filter.ALL;
    private float zoom = 1f, panX, panY;
    private boolean fitted;
    private boolean pressed, dragged;
    private double pressX, pressY;
    // evolution tab
    private boolean previewNext;
    private float yaw = 30f, tilt = 12f;
    private boolean rotating;
    private static boolean diagnostics;
    private long lastFrame = Util.getMillis();

    /** Scripted capture only: show this node's tooltip as if hovered. */
    private @Nullable ResourceLocation debugHover;

    private EditBox search;
    private Button filterButton, recenterButton, treeTab, evolutionTab, evolveButton, previewButton;

    public SwordScreen(Tab tab) {
        super(Component.translatable("screen.intelligent_evolution.title"));
        this.tab = tab;
    }

    public static void enableDiagnostics(boolean enabled) {
        diagnostics = enabled;
    }

    // ------------------------------------------------------------------------------------------------ registration

    public static void registerModEvents(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent e) -> e.register(KEY));
    }

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) -> enableDiagnostics(false));
        gameBus.addListener((ClientTickEvent.Post e) -> {
            Minecraft mc = Minecraft.getInstance();
            while (KEY.consumeClick()) {
                if (mc.screen == null && mc.player != null) mc.setScreen(new SwordScreen(Tab.TREE));
            }
        });
    }

    // ------------------------------------------------------------------------------------------------ widgets

    @Override
    protected void init() {
        int cx = width / 2;
        treeTab = addRenderableWidget(Button.builder(Component.translatable("screen.intelligent_evolution.tab.tree"),
                b -> setTab(Tab.TREE)).bounds(cx - 82, 4, 80, 18).build());
        evolutionTab = addRenderableWidget(Button.builder(Component.translatable("screen.intelligent_evolution.tab.evolution"),
                b -> setTab(Tab.EVOLUTION)).bounds(cx + 2, 4, 80, 18).build());

        String query = search == null ? "" : search.getValue();
        search = addRenderableWidget(new EditBox(font, MARGIN + 2, HEADER + 3, 120, 16, Component.translatable("screen.intelligent_evolution.search")));
        search.setHint(Component.translatable("screen.intelligent_evolution.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setMaxLength(40);
        search.setValue(query);
        filterButton = addRenderableWidget(Button.builder(filterLabel(), b -> {
            filter = Filter.values()[(filter.ordinal() + 1) % Filter.values().length];
            b.setMessage(filterLabel());
        }).bounds(MARGIN + 128, HEADER + 2, 100, 18).build());
        recenterButton = addRenderableWidget(Button.builder(Component.translatable("screen.intelligent_evolution.recenter"),
                b -> fitted = false).bounds(MARGIN + 232, HEADER + 2, 70, 18).build());

        int rightX = width / 2 + 10;
        evolveButton = addRenderableWidget(Button.builder(Component.translatable("screen.intelligent_evolution.evolve"),
                b -> PacketDistributor.sendToServer(SkillTreeActionPayload.of(SkillTreeActionPayload.Action.EVOLVE)))
                .bounds(rightX, evolveButtonY(), 120, 20).build());
        previewButton = addRenderableWidget(Button.builder(Component.empty(), b -> previewNext = !previewNext)
                .bounds(width / 4 - 60, height - 44, 120, 20).build());
        fitted = false;
        updateWidgets();
    }

    private int evolveButtonY() {
        return HEADER + 10 + 12 * 9;
    }

    private Component filterLabel() {
        return Component.translatable("screen.intelligent_evolution.filter",
                Component.translatable("screen.intelligent_evolution.filter." + filter.name().toLowerCase(Locale.ROOT)));
    }

    public void setTab(Tab tab) {
        this.tab = tab;
        updateWidgets();
    }

    public Tab tab() {
        return tab;
    }

    private void updateWidgets() {
        boolean tree = tab == Tab.TREE;
        treeTab.active = !tree;
        evolutionTab.active = tree;
        search.visible = filterButton.visible = recenterButton.visible = tree;
        if (!tree) search.setFocused(false);
        SwordData data = data();
        EvolutionStageDefinition next = data == null ? null : IEEvolution.next(access(), data);
        evolveButton.visible = !tree && next != null;
        evolveButton.active = data != null && IEEvolution.canEvolve(access(), data);
        previewButton.visible = !tree && next != null;
        if (next == null) previewNext = false;
        if (next != null) {
            previewButton.setMessage(previewNext ? Component.translatable("screen.intelligent_evolution.preview_back")
                    : Component.translatable("screen.intelligent_evolution.preview", roman(next.stage())));
        }
    }

    @Override
    public void tick() {
        updateWidgets();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        // the player has now seen everything currently active: clear the "new" rings
        if (minecraft != null && minecraft.getConnection() != null) {
            PacketDistributor.sendToServer(SkillTreeActionPayload.of(SkillTreeActionPayload.Action.MARK_SEEN));
        }
    }

    // ------------------------------------------------------------------------------------------------ data

    private @Nullable SwordData data() {
        return minecraft == null || minecraft.player == null ? null : SwordFormService.data(minecraft.player);
    }

    private @Nullable net.minecraft.core.RegistryAccess access() {
        return minecraft == null || minecraft.player == null ? null : minecraft.player.registryAccess();
    }

    private @Nullable Registry<SkillTreeNode> tree() {
        return IEEvolution.tree(access()).orElse(null);
    }

    private static Component nodeName(ResourceLocation id) {
        return Component.translatable("skill_tree." + id.getNamespace() + "." + id.getPath() + ".name");
    }

    private static Component nodeText(ResourceLocation id, String suffix) {
        return Component.translatable("skill_tree." + id.getNamespace() + "." + id.getPath() + "." + suffix);
    }

    private static int branchColor(SkillTreeNode node) {
        return BRANCH_COLORS.getOrDefault(node.branch(), GOLD);
    }

    static String roman(int n) {
        return switch (n) {
            case 1 -> "I"; case 2 -> "II"; case 3 -> "III"; case 4 -> "IV"; case 5 -> "V"; case 6 -> "VI"; case 7 -> "VII";
            default -> Integer.toString(n);
        };
    }

    private static String number(float v) {
        if (Math.abs(v - Math.round(v)) < 1.0e-3f) return Integer.toString(Math.round(v));
        String s = String.format(Locale.ROOT, "%.2f", v);
        return s.endsWith("0") ? s.substring(0, s.length() - 1) : s;
    }

    private static Component statLine(String stat, float amount) {
        return Component.literal((amount >= 0 ? "+" : "") + number(amount) + " ")
                .append(Component.translatable("stat.intelligent_evolution." + stat)).withColor(rgb(0xFFB7E3FF));
    }

    // ------------------------------------------------------------------------------------------------ rendering

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        long now = Util.getMillis();
        float dt = Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;

        g.fill(0, 0, width, HEADER, PANEL);
        g.fill(0, HEADER - 1, width, HEADER, PANEL_EDGE);
        g.drawString(font, title, MARGIN, 9, GOLD, true);
        // the current tab's button is the disabled one; underline it so it reads as selected
        Button current = tab == Tab.TREE ? treeTab : evolutionTab;
        g.fill(current.getX() + 4, current.getY() + current.getHeight() + 1, current.getX() + current.getWidth() - 4,
                current.getY() + current.getHeight() + 3, GOLD);
        SwordData data = data();
        if (data == null) return;
        Component points = Component.translatable("screen.intelligent_evolution.points", data.growthPoints());
        g.drawString(font, points, width - MARGIN - font.width(points), 9, data.growthPoints() > 0 ? GOOD : TEXT_DIM, true);

        if (tab == Tab.TREE) renderTree(g, data, mouseX, mouseY);
        else renderEvolution(g, data, mouseX, mouseY, dt);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        SwordData data = data();
        if (data != null && tab == Tab.TREE && !pressed) {
            ResourceLocation hovered = nodeAt(mouseX, mouseY);
            if (hovered != null) g.renderTooltip(font, tooltip(hovered, data), mouseX, mouseY);
            else if (debugHover != null && tree() != null && tree().get(debugHover) != null) {
                SkillTreeNode n = tree().get(debugHover);
                g.renderTooltip(font, tooltip(debugHover, data), Math.round(originX() + n.x() * CELL * zoom),
                        Math.round(originY() + n.y() * CELL * zoom));
            }
        }
    }

    // --------------------------------------------------------------------- tree

    private int canvasX0() { return MARGIN; }
    private int canvasY0() { return HEADER + TOOLBAR + 2; }
    private int canvasX1() { return width - MARGIN; }
    private int canvasY1() { return height - 16; }

    private boolean inCanvas(double x, double y) {
        return x >= canvasX0() && x < canvasX1() && y >= canvasY0() && y < canvasY1();
    }

    private float originX() { return (canvasX0() + canvasX1()) / 2f + panX; }
    private float originY() { return (canvasY0() + canvasY1()) / 2f + panY; }

    private static int nodeSize(SkillTreeNode node) {
        return switch (node.type()) {
            case STAGE -> 26;
            case SKILL -> 22;
            case PASSIVE -> 16;
        };
    }

    /** Fits the whole tree into the canvas (on open and on "Re-centre"). */
    private void fit(Registry<SkillTreeNode> tree) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (SkillTreeNode n : tree) {
            minX = Math.min(minX, n.x()); maxX = Math.max(maxX, n.x());
            minY = Math.min(minY, n.y()); maxY = Math.max(maxY, n.y());
        }
        if (minX > maxX) return;
        float w = (maxX - minX + 2) * CELL, h = (maxY - minY + 2) * CELL;
        zoom = Mth.clamp(Math.min((canvasX1() - canvasX0()) / w, (canvasY1() - canvasY0()) / h), MIN_ZOOM, 1.3f);
        panX = -(minX + maxX) / 2f * CELL * zoom;
        panY = -(minY + maxY) / 2f * CELL * zoom;
        fitted = true;
    }

    private boolean matches(ResourceLocation id, IEEvolution.NodeState state) {
        boolean byFilter = switch (filter) {
            case ALL -> true;
            case ACTIVE -> state == IEEvolution.NodeState.ACTIVE;
            case AVAILABLE -> state == IEEvolution.NodeState.AVAILABLE;
            case LOCKED -> state == IEEvolution.NodeState.LOCKED;
        };
        String q = search.getValue().trim().toLowerCase(Locale.ROOT);
        if (!byFilter) return false;
        if (q.isEmpty()) return true;
        return nodeName(id).getString().toLowerCase(Locale.ROOT).contains(q)
                || nodeText(id, "desc").getString().toLowerCase(Locale.ROOT).contains(q);
    }

    private void renderTree(GuiGraphics g, SwordData data, int mouseX, int mouseY) {
        Registry<SkillTreeNode> tree = tree();
        g.fill(canvasX0(), canvasY0(), canvasX1(), canvasY1(), 0xB0080A10);
        g.renderOutline(canvasX0(), canvasY0(), canvasX1() - canvasX0(), canvasY1() - canvasY0(), PANEL_EDGE);
        Component hint = Component.translatable("screen.intelligent_evolution.hint");
        g.drawString(font, hint, (width - font.width(hint)) / 2, height - 12, TEXT_DIM, false);
        if (tree == null) return;
        if (!fitted) fit(tree);

        long now = Util.getMillis();
        float breathe = 0.55f + 0.45f * Mth.sin(now / 420f);
        ResourceLocation hovered = pressed ? null : nodeAt(mouseX, mouseY);
        boolean anyMatch = false;

        g.enableScissor(canvasX0() + 1, canvasY0() + 1, canvasX1() - 1, canvasY1() - 1);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(originX(), originY(), 0);
        pose.scale(zoom, zoom, 1f);

        // stage bands: a faint line and label at each stage node's height
        for (var e : tree.entrySet()) {
            SkillTreeNode n = e.getValue();
            if (n.type() != SkillTreeNode.Type.STAGE) continue;
            int y = n.y() * CELL;
            int color = data.stage() >= n.stage() ? 0x30E8C15A : 0x18FFFFFF;
            g.fill(-14 * CELL, y, 14 * CELL, y + 1, color);
        }

        // connectors (drawn first, under the nodes): vertical from the child to the midpoint, across, up to the parent
        for (var e : tree.entrySet()) {
            ResourceLocation id = e.getKey().location();
            SkillTreeNode n = e.getValue();
            IEEvolution.NodeState childState = IEEvolution.state(tree, id, data);
            boolean faded = !matches(id, childState);
            for (ResourceLocation parentId : n.parents()) {
                SkillTreeNode p = tree.get(parentId);
                if (p == null) continue;
                boolean parentActive = IEEvolution.isActive(tree, parentId, data);
                int color;
                if (childState == IEEvolution.NodeState.ACTIVE && parentActive) color = branchColor(n);
                else if (parentActive) color = withAlpha(branchColor(n), 0.45f);
                else color = 0x40FFFFFF;
                if (faded) color = withAlpha(color, 0.25f);
                connector(g, p.x() * CELL, p.y() * CELL, n.x() * CELL, n.y() * CELL, color);
            }
        }

        // nodes
        for (var e : tree.entrySet()) {
            ResourceLocation id = e.getKey().location();
            SkillTreeNode n = e.getValue();
            IEEvolution.NodeState state = IEEvolution.state(tree, id, data);
            boolean match = matches(id, state);
            anyMatch |= match;
            drawNode(g, id, n, state, data, breathe, id.equals(hovered), match);
        }
        pose.popPose();
        g.disableScissor();

        if (!anyMatch && !search.getValue().isBlank()) {
            Component none = Component.translatable("screen.intelligent_evolution.no_match", search.getValue());
            g.drawString(font, none, (width - font.width(none)) / 2, canvasY0() + 8, BAD, true);
        }
    }

    /** Text colours are RGB; drop the alpha byte of an ARGB constant. */
    private static int rgb(int argb) {
        return argb & 0xFFFFFF;
    }

    private static int withAlpha(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * alpha);
        return (a << 24) | (argb & 0xFFFFFF);
    }

    private static void connector(GuiGraphics g, int px, int py, int cx, int cy, int color) {
        int midY = (py + cy) / 2;
        if (px == cx) {
            g.fill(cx - 1, Math.min(py, cy), cx + 1, Math.max(py, cy), color);
            return;
        }
        g.fill(cx - 1, Math.min(cy, midY), cx + 1, Math.max(cy, midY) + 1, color);
        g.fill(Math.min(px, cx) - 1, midY - 1, Math.max(px, cx) + 1, midY + 1, color);
        g.fill(px - 1, Math.min(py, midY), px + 1, Math.max(py, midY) + 1, color);
    }

    private void drawNode(GuiGraphics g, ResourceLocation id, SkillTreeNode n, IEEvolution.NodeState state, SwordData data,
                          float breathe, boolean hovered, boolean match) {
        int size = nodeSize(n), half = size / 2;
        int x = n.x() * CELL - half, y = n.y() * CELL - half;
        int branch = branchColor(n);
        boolean active = state == IEEvolution.NodeState.ACTIVE;
        boolean available = state == IEEvolution.NodeState.AVAILABLE;

        // body
        int fill = active ? blend(0xFF0E1016, branch, 0.28f) : available ? 0xFF1A1D27 : 0xFF101116;
        g.fill(x, y, x + size, y + size, fill);
        int edge = active ? branch : available ? withAlpha(branch, 0.45f + 0.55f * breathe) : LOCK_EDGE;
        g.renderOutline(x, y, size, size, edge);
        if (n.type() == SkillTreeNode.Type.STAGE) g.renderOutline(x + 2, y + 2, size - 4, size - 4, withAlpha(edge, 0.6f));

        // content
        switch (n.type()) {
            case STAGE -> {
                String s = roman(n.stage());
                g.drawString(font, s, x + half - font.width(s) / 2, y + half - 4, active ? GOLD : TEXT_DIM, false);
            }
            case SKILL -> {
                ResourceLocation skill = n.skill().orElse(null);
                if (skill != null && SkillIcons.has(skill)) SkillIcons.draw(g, skill, x + half - 8, y + half - 8);
                else {
                    String s = n.skill().map(r -> r.getPath().substring(0, 2).toUpperCase(Locale.ROOT)).orElse("?");
                    g.drawString(font, s, x + half - font.width(s) / 2, y + half - 4, TEXT, false);
                }
            }
            case PASSIVE -> {
                String stat = TreeIcons.primary(n.stats());
                if (TreeIcons.has(stat)) TreeIcons.draw(g, stat, x + half - 5, y + half - 5);
            }
        }
        if (!active) g.fill(x + 1, y + 1, x + size - 1, y + size - 1, available ? 0x30000000 : 0x9A000000);
        if (state == IEEvolution.NodeState.LOCKED) lockMark(g, x + size - 6, y + size - 7);

        // restrained highlight for something new: a thin, steady outer ring (no flashing)
        if (active && !data.hasSeen(id)) {
            g.renderOutline(x - 2, y - 2, size + 4, size + 4, 0x90FFFFFF);
            g.fill(x + size - 2, y - 3, x + size + 1, y, 0xFFFFFFFF);
        }
        if (!match) g.fill(x - 3, y - 3, x + size + 3, y + size + 3, 0xB8080A10);
        else if (!search.getValue().isBlank()) g.renderOutline(x - 3, y - 3, size + 6, size + 6, 0xC0FFFFFF);
        if (hovered) g.renderOutline(x - 1, y - 1, size + 2, size + 2, 0xFFFFFFFF);
    }

    private static void lockMark(GuiGraphics g, int x, int y) {
        g.fill(x + 1, y, x + 4, y + 1, 0xFF8A8F9C);
        g.fill(x, y + 1, x + 1, y + 3, 0xFF8A8F9C);
        g.fill(x + 4, y + 1, x + 5, y + 3, 0xFF8A8F9C);
        g.fill(x, y + 3, x + 5, y + 7, 0xFF8A8F9C);
        g.fill(x + 2, y + 4, x + 3, y + 6, 0xFF2A2C33);
    }

    private static int blend(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int gr = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (gr << 8) | bl;
    }

    private @Nullable ResourceLocation nodeAt(double mx, double my) {
        if (tab != Tab.TREE || !inCanvas(mx, my)) return null;
        Registry<SkillTreeNode> tree = tree();
        if (tree == null) return null;
        double lx = (mx - originX()) / zoom, ly = (my - originY()) / zoom;
        for (var e : tree.entrySet()) {
            SkillTreeNode n = e.getValue();
            double half = nodeSize(n) / 2.0 + 1;
            if (Math.abs(lx - n.x() * CELL) <= half && Math.abs(ly - n.y() * CELL) <= half) return e.getKey().location();
        }
        return null;
    }

    private List<FormattedCharSequence> tooltip(ResourceLocation id, SwordData data) {
        Registry<SkillTreeNode> tree = tree();
        List<Component> lines = new ArrayList<>();
        SkillTreeNode n = tree == null ? null : tree.get(id);
        if (n == null) return List.of();
        IEEvolution.NodeState state = IEEvolution.state(tree, id, data);
        lines.add(nodeName(id).copy().withColor(rgb(branchColor(n))));
        lines.add(switch (n.type()) {
            case STAGE -> Component.translatable("screen.intelligent_evolution.node.stage").withStyle(ChatFormatting.GRAY);
            case SKILL -> Component.translatable("screen.intelligent_evolution.node.skill").withStyle(ChatFormatting.GRAY);
            case PASSIVE -> Component.translatable("screen.intelligent_evolution.node.passive", n.cost()).withStyle(ChatFormatting.GRAY);
        });
        lines.add(nodeText(id, "desc").copy().withStyle(ChatFormatting.WHITE));
        if (diagnostics && minecraft != null && minecraft.player != null && minecraft.player.isCreative()) {
            lines.add(Component.literal(id.toString()).withStyle(ChatFormatting.AQUA));
            lines.add(Component.literal(state + "  Cost " + (n.type() == SkillTreeNode.Type.PASSIVE ? n.cost() : 0)));
            for (ResourceLocation parent : n.parents())
                lines.add(Component.literal("Requires " + parent).withColor(rgb(IEEvolution.isActive(tree, parent, data) ? GOOD : BAD)));
            n.skill().ifPresent(skill -> lines.add(Component.literal("Grants " + skill).withColor(rgb(GOLD))));
            var stats = data.stats();
            lines.add(Component.literal("Effective ATK " + stats.attackPower() + "  Magic " + stats.magicPower()
                    + "  Max TK " + stats.maxTelekinesis() + "  Max mana " + stats.maxMana()));
            for (String error : com.intelligentevolution.evolution.TreeDiagnostics.problems(access())) {
                if (error.startsWith(id.toString() + " ")) lines.add(Component.literal(error).withColor(rgb(BAD)));
            }
        }

        Map<String, Float> effects = n.stats();
        if (n.type() == SkillTreeNode.Type.STAGE) {
            EvolutionStageDefinition def = IEEvolution.stage(access(), n.stage());
            effects = def == null ? Map.of() : def.statBonus();
        }
        for (var e : effects.entrySet()) lines.add(statLine(e.getKey(), e.getValue()));

        if (n.type() == SkillTreeNode.Type.SKILL) {
            SkillProgress p = n.skill().map(data::progress).orElse(null);
            if (p != null) {
                lines.add(p.level() >= SkillProgress.MAX_LEVEL
                        ? Component.translatable("screen.intelligent_evolution.node.skill_max", p.level(), SkillProgress.MAX_LEVEL).withColor(rgb(GOLD))
                        : Component.translatable("screen.intelligent_evolution.node.skill_level", p.level(), SkillProgress.MAX_LEVEL,
                        p.xp(), SkillProgress.xpToNext(p.level())).withColor(rgb(GOLD)));
            }
        }

        if (state == IEEvolution.NodeState.ACTIVE) {
            lines.add(Component.translatable(data.hasSeen(id) ? "screen.intelligent_evolution.node.active"
                    : "screen.intelligent_evolution.node.new").withColor(rgb(GOOD)));
        } else switch (n.type()) {
            case STAGE -> lines.add(Component.translatable("screen.intelligent_evolution.req.reach").withColor(rgb(BAD)));
            case SKILL -> {
                lines.add(Component.translatable("screen.intelligent_evolution.req.learn").withColor(rgb(BAD)));
                lines.add(nodeText(id, "hint").copy().withStyle(ChatFormatting.YELLOW));
            }
            case PASSIVE -> {
                for (ResourceLocation parent : n.parents()) {
                    boolean met = IEEvolution.isActive(tree, parent, data);
                    lines.add(Component.translatable("screen.intelligent_evolution.req.parent", nodeName(parent)).withColor(rgb(met ? GOOD : BAD)));
                }
                if (n.requiredStage() > 1) {
                    lines.add(Component.translatable("screen.intelligent_evolution.req.stage", roman(n.requiredStage()))
                            .withColor(rgb(data.stage() >= n.requiredStage() ? GOOD : BAD)));
                }
                lines.add(Component.translatable("screen.intelligent_evolution.req.points", n.cost(), data.growthPoints())
                        .withColor(rgb(data.growthPoints() >= n.cost() ? GOOD : BAD)));
                if (state == IEEvolution.NodeState.AVAILABLE) {
                    lines.add(Component.translatable("screen.intelligent_evolution.node.click").withStyle(ChatFormatting.YELLOW));
                }
            }
        }
        List<FormattedCharSequence> out = new ArrayList<>();
        for (Component line : lines) out.addAll(font.split(line, 220));
        return out;
    }

    // --------------------------------------------------------------------- evolution

    private int previewCx() { return width / 4; }
    private int previewCy() { return (HEADER + height - 50) / 2; }
    private int previewHeight() { return Math.max(60, Math.min(Math.min(320, width / 2 - 40), height - HEADER - 90)); }

    private boolean inPreview(double x, double y) {
        int h = previewHeight();
        return Math.abs(x - previewCx()) < h * 0.45 && Math.abs(y - previewCy()) < h * 0.55;
    }

    private void renderEvolution(GuiGraphics g, SwordData data, int mouseX, int mouseY, float dt) {
        int split = width / 2;
        g.fill(MARGIN, HEADER + 6, split - 4, height - 16, 0xB0080A10);
        g.renderOutline(MARGIN, HEADER + 6, split - 4 - MARGIN, height - 22 - HEADER, PANEL_EDGE);
        g.fill(split + 4, HEADER + 6, width - MARGIN, height - 16, 0xB0080A10);
        g.renderOutline(split + 4, HEADER + 6, width - MARGIN - split - 4, height - 22 - HEADER, PANEL_EDGE);

        EvolutionStageDefinition next = IEEvolution.next(access(), data);
        int shownStage = previewNext && next != null ? next.stage() : data.stage();

        // the sword, turning slowly unless the player is turning it
        if (!rotating) yaw = (yaw + dt * 24f) % 360f;
        int cx = previewCx(), cy = previewCy(), h = previewHeight();
        SwordPreview.render(g, shownStage, cx, cy, h, yaw, tilt);
        if (previewNext && next != null) {
            Component label = Component.translatable("screen.intelligent_evolution.previewing").withStyle(ChatFormatting.ITALIC);
            g.drawString(font, label, cx - font.width(label) / 2, HEADER + 12, TEXT_DIM, false);
        }
        Component rotate = Component.translatable("screen.intelligent_evolution.rotate");
        g.drawString(font, rotate, cx - font.width(rotate) / 2, height - 30 - (next != null ? 26 : 0), TEXT_DIM, false);

        // right panel: stage, level, conditions, attributes
        int x = split + 12, y = HEADER + 14;
        g.drawString(font, Component.translatable("screen.intelligent_evolution.stage_line", roman(data.stage()),
                Component.translatable("stage.intelligent_evolution." + data.stage())), x, y, GOLD, true);
        y += 14;
        int cap = IEEvolution.maxLevel(access(), data.stage());
        g.drawString(font, Component.translatable("screen.intelligent_evolution.level_line", data.level(), cap), x, y, TEXT, false);
        y += 11;
        int barW = Math.min(170, width - MARGIN - x - 8);
        float frac = data.level() >= cap ? 1f : data.evolutionXp() / (float) SwordData.xpToNextLevel(data.level());
        g.fill(x, y, x + barW, y + 5, 0xFF1A1D26);
        g.fill(x, y, x + Math.round(barW * Mth.clamp(frac, 0f, 1f)), y + 5, GOLD);
        y += 8;
        g.drawString(font, data.level() >= cap ? Component.translatable("screen.intelligent_evolution.max_xp")
                : Component.translatable("screen.intelligent_evolution.xp_line", data.evolutionXp(), SwordData.xpToNextLevel(data.level())),
                x, y, TEXT_DIM, false);
        y += 16;
        if (next == null) {
            g.drawString(font, Component.translatable("screen.intelligent_evolution.final"), x, y, TEXT_DIM, false);
        } else {
            g.drawString(font, Component.translatable("screen.intelligent_evolution.next", roman(next.stage()),
                    Component.translatable("stage.intelligent_evolution." + next.stage())), x, y, TEXT, false);
            y += 12;
            for (IEEvolution.Check c : IEEvolution.checks(next, data)) {
                MutableComponent line = Component.literal(c.met() ? "✔ " : "✘ ").append(Component.translatable(
                        "screen.intelligent_evolution.cond." + c.condition().name().toLowerCase(Locale.ROOT),
                        Math.min(c.have(), c.need()), c.need()));
                g.drawString(font, line, x + 4, y, c.met() ? GOOD : BAD, false);
                y += 11;
            }
        }
        evolveButton.setPosition(x, evolveButtonY());

        int ay = evolveButtonY() + 30;
        g.drawString(font, Component.translatable("screen.intelligent_evolution.stats"), x, ay, GOLD, false);
        ay += 12;
        SwordStats s = data.stats();
        float[] values = {s.attackPower(), s.magicPower(), s.maxMana(), s.manaRegenPerSecond(), s.maxTelekinesis(),
                s.telekinesisRegenPerSecond(), s.telekineticStrength(), s.durability(), s.windAffinity(), s.fireAffinity(),
                s.lightningAffinity()};
        int colW = Math.max(110, (width - MARGIN - x) / 2);
        for (int i = 0; i < SwordStats.STAT_NAMES.size(); i++) {
            int col = i % 2, row = i / 2;
            int lx = x + col * colW, ly = ay + row * 10;
            if (ly > height - 26) break;
            String name = Component.translatable("stat.intelligent_evolution." + SwordStats.STAT_NAMES.get(i)).getString();
            String value = number(values[i]);
            g.drawString(font, name, lx, ly, TEXT_DIM, false);
            g.drawString(font, value, lx + colW - 12 - font.width(value), ly, TEXT, false);
        }
    }

    // ------------------------------------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button != 0) return false;
        if (tab == Tab.TREE && inCanvas(mx, my)) {
            setFocused(null);
            search.setFocused(false);
            pressed = true;
            dragged = false;
            pressX = mx;
            pressY = my;
            return true;
        }
        if (tab == Tab.EVOLUTION && inPreview(mx, my)) {
            rotating = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (pressed) {
            if (!dragged && Math.hypot(mx - pressX, my - pressY) > 3) dragged = true;
            if (dragged) {
                panX += (float) dx;
                panY += (float) dy;
            }
            return true;
        }
        if (rotating) {
            yaw = (yaw + (float) dx * 1.4f) % 360f;
            tilt = Mth.clamp(tilt + (float) dy * 0.8f, -40f, 50f);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (pressed && button == 0) {
            pressed = false;
            if (!dragged) clickNode(nodeAt(mx, my));
            return true;
        }
        if (rotating && button == 0) {
            rotating = false;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    private void clickNode(@Nullable ResourceLocation id) {
        if (id != null) requestUnlock(id);
    }

    /** Asks the server to unlock {@code id} if the client sees it as available. Returns whether it asked. */
    public boolean requestUnlock(ResourceLocation id) {
        SwordData data = data();
        Registry<SkillTreeNode> tree = tree();
        if (data == null || tree == null || IEEvolution.state(tree, id, data) != IEEvolution.NodeState.AVAILABLE) return false;
        PacketDistributor.sendToServer(SkillTreeActionPayload.unlock(id));
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.2f));
        return true;
    }

    // ------------------------------------------------------------------------------------------------ capture hooks

    /** Presses Evolve as the player would (only if the button is enabled). */
    public boolean pressEvolve() {
        updateWidgets();
        if (!evolveButton.visible || !evolveButton.active) return false;
        evolveButton.onPress();
        return true;
    }

    public void setSearch(String text) {
        search.setValue(text);
    }

    public void togglePreview() {
        previewNext = !previewNext;
        updateWidgets();
    }

    public void debugHover(@Nullable ResourceLocation id) {
        debugHover = id;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (tab == Tab.TREE && inCanvas(mx, my) && scrollY != 0) {
            float before = zoom;
            zoom = Mth.clamp(zoom * (float) Math.pow(1.15, scrollY), MIN_ZOOM, MAX_ZOOM);
            // keep the point under the cursor fixed
            float ox = originX(), oy = originY();
            float k = zoom / before;
            panX += (float) ((mx - ox) * (1 - k));
            panY += (float) ((my - oy) * (1 - k));
            return true;
        }
        return super.mouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (KEY.matches(keyCode, scanCode) && !search.isFocused()) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
