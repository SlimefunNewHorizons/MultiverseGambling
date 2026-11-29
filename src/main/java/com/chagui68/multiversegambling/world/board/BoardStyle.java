package com.chagui68.multiversegambling.world.board;

import org.bukkit.Material;

/**
 * The look shared by the boards played on the arena floor: the colours that say how risky
 * the next pick is, the lights of the frame and the colour of each player on a shared
 * board. Kept apart from the boards so the same palette paints the menus too.
 */
public final class BoardStyle {

    /**
     * How dangerous the next pick is, from calm to deadly, with the colours of each step.
     */
    public enum Risk {
        LOW(Material.LIME_CONCRETE, Material.VERDANT_FROGLIGHT, Material.LIME_STAINED_GLASS_PANE, "&a"),
        MEDIUM(Material.YELLOW_CONCRETE, Material.OCHRE_FROGLIGHT, Material.YELLOW_STAINED_GLASS_PANE, "&e"),
        HIGH(Material.ORANGE_CONCRETE, Material.SHROOMLIGHT, Material.ORANGE_STAINED_GLASS_PANE, "&6"),
        DEADLY(Material.RED_CONCRETE, Material.REDSTONE_BLOCK, Material.RED_STAINED_GLASS_PANE, "&c");

        private final Material body;
        private final Material bulb;
        private final Material pane;
        private final String colour;

        Risk(Material body, Material bulb, Material pane, String colour) {
            this.body = body;
            this.bulb = bulb;
            this.pane = pane;
            this.colour = colour;
        }

        public Material body() {
            return body;
        }

        public Material bulb() {
            return bulb;
        }

        /** Glass pane of the same colour, for the menus. */
        public Material pane() {
            return pane;
        }

        /** Legacy colour code of the step, for text. */
        public String colour() {
            return colour;
        }

        /**
         * Step of a chance of losing on the next pick: under 15% is calm, under 30% worth
         * a thought, under 50% risky and anything above deadly.
         */
        public static Risk of(double chanceToLose) {
            if (chanceToLose < 0.15) {
                return LOW;
            }
            if (chanceToLose < 0.30) {
                return MEDIUM;
            }
            if (chanceToLose < 0.50) {
                return HIGH;
            }
            return DEADLY;
        }
    }

    /**
     * Colours of the players on a shared board, in seat order. Red is left out: on a board
     * red means a bomb went off.
     */
    private static final Material[] SEATS = {
            Material.LIME_CONCRETE, Material.LIGHT_BLUE_CONCRETE, Material.YELLOW_CONCRETE,
            Material.MAGENTA_CONCRETE, Material.CYAN_CONCRETE, Material.ORANGE_CONCRETE,
            Material.PURPLE_CONCRETE, Material.PINK_CONCRETE, Material.WHITE_CONCRETE,
            Material.BLUE_CONCRETE, Material.GREEN_CONCRETE, Material.BROWN_CONCRETE
    };

    private static final String[] SEAT_COLOURS = {
            "&a", "&b", "&e", "&d", "&3", "&6", "&5", "&d", "&f", "&9", "&2", "&6"
    };

    private BoardStyle() {
    }

    /** Concrete of the player in that seat. */
    public static Material seat(int index) {
        return SEATS[Math.floorMod(index, SEATS.length)];
    }

    /** Legacy colour code of the player in that seat, for their name. */
    public static String seatColour(int index) {
        return SEAT_COLOURS[Math.floorMod(index, SEAT_COLOURS.length)];
    }

    /** Glass pane of the same colour as a seat, for the menus. */
    public static Material seatPane(int index) {
        Material pane = Material.matchMaterial(seat(index).name().replace("_CONCRETE", "_STAINED_GLASS_PANE"));
        return pane == null ? Material.WHITE_STAINED_GLASS_PANE : pane;
    }

    /**
     * Two shades for the hidden tiles, laid like a chessboard so every tile reads as its
     * own button even though the blocks touch.
     */
    public static Material checker(int cell, int columns, Material even, Material odd) {
        return ((cell % columns) + (cell / columns)) % 2 == 0 ? even : odd;
    }
}
