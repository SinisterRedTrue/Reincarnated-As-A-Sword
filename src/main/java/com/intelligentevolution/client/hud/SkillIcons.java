package com.intelligentevolution.client.hud;

import com.intelligentevolution.skill.IESkills;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * 16×16 pixel icons for the skill slots, drawn from character maps (original art, no texture files). Each character
 * is a palette colour, '.' is transparent. A skill without an icon falls back to its 2-letter abbreviation.
 */
public final class SkillIcons {
    public static final int SIZE = 16;

    private static final Map<Character, Integer> PALETTE = Map.ofEntries(
            // air
            Map.entry('a', 0xFF5FB8D8), Map.entry('A', 0xFFE4F8FF), Map.entry('w', 0x9098D8F0),
            // fire
            Map.entry('O', 0xFFE8601C), Map.entry('Y', 0xFFFFD25A),
            // sword
            Map.entry('s', 0xFFD8DEE6), Map.entry('g', 0xFFC89B3C), Map.entry('h', 0xFF6B4423),
            // thunder
            Map.entry('B', 0xFF4F8CE0), Map.entry('W', 0xFFF2F8FF), Map.entry('l', 0x8090B8F0),
            // poison resistance
            Map.entry('P', 0xFF7ED957), Map.entry('p', 0xFF2F7A32), Map.entry('S', 0xFF8A93A3));

    private static final Map<ResourceLocation, String[]> ICONS = Map.of(
            // a crescent of wind thrown to the right, trailing streaks
            IESkills.AIR_SLASH, new String[]{
                    "................",
                    "........aaa.....",
                    "......aaAAa.....",
                    ".....aAAa.......",
                    "....aAAa........",
                    "...aAAa......w..",
                    "...aAa.....www..",
                    "..aAAa..........",
                    "..aAAa...wwwww..",
                    "..aAAa..........",
                    "...aAa.....www..",
                    "...aAAa......w..",
                    "....aAAa........",
                    ".....aAAa.......",
                    "......aaAAa.....",
                    "........aaa.....",
            },
            // an upright blade wrapped in flame
            IESkills.FLAME_BLADE, new String[]{
                    "................",
                    ".......ss.......",
                    "......YssY......",
                    ".....OYssYO.....",
                    "....O.YssY.O....",
                    "...OO.YssY.OO...",
                    "...OY.OssO.YO...",
                    "..OYO..ss..OYO..",
                    "..OYYO.ss.OYYO..",
                    "...OYO.ss.OYO...",
                    "....OO.ss.OO....",
                    "...gggggggggg...",
                    ".......hh.......",
                    ".......hh.......",
                    "......gggg......",
                    "................",
            },
            // a lightning bolt with speed lines
            IESkills.THUNDER_ACCELERATION, new String[]{
                    "..........BBBB..",
                    ".........BWWB...",
                    "..lll...BWWB....",
                    ".......BWWB.....",
                    ".lll..BWWB......",
                    ".....BWWBBBBB...",
                    "....BWWWWWWB....",
                    "...BBBBBWWB.....",
                    ".......BWWB..lll",
                    "......BWWB......",
                    ".....BWWB...lll.",
                    "....BWWB........",
                    "...BWWB.........",
                    "...BWB..........",
                    "..BB............",
                    "................",
            },
            // a shield with a drop of venom held off by it
            IESkills.POISON_RESISTANCE, new String[]{
                    "................",
                    "..SSSSSSSSSSSS..",
                    "..SssssssssssS..",
                    "..Sss..P...ssS..",
                    "..Ss..PPP...sS..",
                    "..Ss..PPP...sS..",
                    "..Ss.PPpPP..sS..",
                    "..Ss.PPppP..sS..",
                    "..Ss..PPP...sS..",
                    "...Ss......sS...",
                    "...Sss....ssS...",
                    "....Sss..ssS....",
                    ".....SssssS.....",
                    "......SssS......",
                    ".......SS.......",
                    "................",
            });

    private SkillIcons() {}

    public static boolean has(ResourceLocation skill) {
        return ICONS.containsKey(skill);
    }

    /** Draws the icon with its top-left at (x, y); runs of one colour are filled as one rectangle. */
    public static void draw(GuiGraphics g, ResourceLocation skill, int x, int y) {
        String[] rows = ICONS.get(skill);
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
