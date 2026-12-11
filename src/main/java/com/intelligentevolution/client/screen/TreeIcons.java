package com.intelligentevolution.client.screen;

import net.minecraft.client.gui.GuiGraphics;

import java.util.List;
import java.util.Map;

/**
 * 10×10 pixel icons for passive skill-tree nodes, one per stat, drawn from character maps (original art, no texture
 * files). A node shows the icon of its most characteristic stat ({@link #primary}).
 */
final class TreeIcons {
    static final int SIZE = 10;

    private static final Map<Character, Integer> PALETTE = Map.ofEntries(
            Map.entry('s', 0xFFD8DEE6), Map.entry('S', 0xFF8A93A3), Map.entry('g', 0xFFC89B3C), Map.entry('h', 0xFF6B4423),
            Map.entry('M', 0xFFC9A6FF), Map.entry('W', 0xFFFFFFFF), Map.entry('b', 0xFF4FA8F0), Map.entry('B', 0xFFBFE6FF),
            Map.entry('t', 0xFFB48CFF), Map.entry('T', 0xFFE6D6FF), Map.entry('a', 0xFF8FE3C8), Map.entry('A', 0xFFE4FFF6),
            Map.entry('O', 0xFFE8601C), Map.entry('Y', 0xFFFFD25A));

    /** Which stat's icon a node with several stats shows: elements first, then the rest in this order. */
    private static final List<String> PRIORITY = List.of("wind_affinity", "fire_affinity", "lightning_affinity",
            "attack_power", "magic_power", "max_mana", "mana_regen", "max_telekinesis", "telekinetic_strength",
            "telekinesis_regen", "durability");

    private static final Map<String, String[]> ICONS = Map.ofEntries(
            Map.entry("attack_power", new String[]{ // an upright blade
                    "....ss....", "....ss....", "....ss....", "....ss....", "....ss....",
                    "....ss....", "..gggggg..", "....hh....", "....hh....", "....gg...."}),
            Map.entry("magic_power", new String[]{ // a four-point star
                    "....M.....", "....M.....", "...MMM....", "..MMWMM...", "MMMWWWMMM.",
                    "..MMWMM...", "...MMM....", "....M.....", "....M.....", ".........."}),
            Map.entry("max_mana", new String[]{ // a drop
                    "....bb....", "....bb....", "...bbbb...", "..bbbbbb..", "..bbBbbb..",
                    ".bbBBbbbb.", ".bbBbbbbb.", ".bbbbbbbb.", "..bbbbbb..", "...bbbb..."}),
            Map.entry("mana_regen", new String[]{ // a drop and a plus
                    "...bb.....", "...bb...W.", "..bbbb.WWW", ".bbbbbb.W.", ".bbBbbb...",
                    "bbBbbbbb..", "bbbbbbbb..", "bbbbbbbb..", ".bbbbbb...", "..bbbb...."}),
            Map.entry("max_telekinesis", new String[]{ // concentric rings
                    "...tttt...", "..t....t..", ".t..tt..t.", "t..t..t..t", "t.t.TT.t.t",
                    "t.t.TT.t.t", "t..t..t..t", ".t..tt..t.", "..t....t..", "...tttt..."}),
            Map.entry("telekinesis_regen", new String[]{ // a ring and a plus
                    "..tttt....", ".t....t...", "t......t..", "t..TT..t..", "t..TT..t.W",
                    "t......tWWW", ".t....t..W", "..tttt....", "..........", ".........."}),
            Map.entry("telekinetic_strength", new String[]{ // force pushing outward
                    "....t.....", "...ttt....", "....t.....", ".t.TTT.t..", "tttTTTttt.",
                    ".t.TTT.t..", "....t.....", "...ttt....", "....t.....", ".........."}),
            Map.entry("durability", new String[]{ // a shield
                    ".ssssssss.", ".sSSSSSSs.", ".sSSssSSs.", ".sSSssSSs.", ".sSSSSSSs.",
                    "..sSSSSs..", "..sSSSSs..", "...sSSs...", "....ss....", ".........."}),
            Map.entry("wind_affinity", new String[]{ // a gust curling in
                    "..aaaaa...", ".a.....a..", ".....aa.a.", "...aa..a.a", "..a...a..a",
                    "..a..A...a", "..a......a", "...a....a.", "....aaaa..", ".........."}),
            Map.entry("fire_affinity", new String[]{ // a flame
                    "....O.....", "...OO.....", "...OOO....", "..OOOOO.O.", "..OOYOOOO.",
                    ".OOYYYOOO.", ".OOYYYYOO.", ".OOYYYYOO.", "..OOYYOO..", "...OOOO..."}),
            Map.entry("lightning_affinity", new String[]{ // a bolt
                    ".....YY...", "....YY....", "...YY.....", "..YYYYYY..", ".....YY...",
                    "....YY....", "...YY.....", "..YY......", "..Y.......", ".........."}));

    private TreeIcons() {}

    static String primary(Map<String, Float> stats) {
        for (String s : PRIORITY) if (stats.containsKey(s)) return s;
        return stats.isEmpty() ? "" : stats.keySet().iterator().next();
    }

    static boolean has(String stat) {
        return ICONS.containsKey(stat);
    }

    /** Draws the icon with its top-left at (x, y); runs of one colour are filled as one rectangle. */
    static void draw(GuiGraphics g, String stat, int x, int y) {
        String[] rows = ICONS.get(stat);
        if (rows == null) return;
        for (int py = 0; py < rows.length; py++) {
            String row = rows[py];
            int px = 0;
            while (px < row.length()) {
                char c = row.charAt(px);
                int end = px + 1;
                while (end < row.length() && row.charAt(end) == c) end++;
                Integer color = PALETTE.get(c);
                if (color != null) g.fill(x + px, y + py, x + end, y + py + 1, color);
                px = end;
            }
        }
    }
}
