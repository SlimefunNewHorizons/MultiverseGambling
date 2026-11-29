package com.chagui68.multiversegambling.world.board;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

/**
 * The frame of lights, the shock wave of a blast and the colours of risk are what the
 * boards look like: a light painted on a tile or a wave missing a neighbour would show.
 */
class BoardStyleTest {

    @Test
    void theRingGoesOnceRoundTheFrameAndNeverOverTheBoard() {
        BoardGrid grid = BoardGrid.centered(5, 5);
        int[][] ring = grid.ring();
        assertEquals(2 * (5 + 2) + 2 * 5, ring.length);
        Set<String> seen = new HashSet<>();
        for (int[] spot : ring) {
            assertTrue(seen.add(spot[0] + "," + spot[1]), "a frame block is lit twice: " + spot[0] + "," + spot[1]);
            assertEquals(-1, grid.indexAt(spot[0], spot[1]), "a light sits on a tile");
        }
        for (int i = 1; i < ring.length; i++) {
            int step = Math.abs(ring[i][0] - ring[i - 1][0]) + Math.abs(ring[i][1] - ring[i - 1][1]);
            assertEquals(1, step, "the lights must chase from one block to the next");
        }
    }

    @Test
    void theShockWaveReachesEveryNeighbourAndStaysOnTheBoard() {
        BoardGrid grid = BoardGrid.centered(9, 4);
        assertEquals(8, grid.around(10).size(), "a tile in the middle has eight neighbours");
        assertEquals(List.of(1, 9, 10), grid.around(0), "a corner has three");
        assertEquals(5, grid.around(4).size(), "a tile on the edge has five");
    }

    @Test
    void riskClimbsWithTheChanceOfLosing() {
        assertEquals(BoardStyle.Risk.LOW, BoardStyle.Risk.of(1 / 25.0));
        assertEquals(BoardStyle.Risk.MEDIUM, BoardStyle.Risk.of(0.2));
        assertEquals(BoardStyle.Risk.HIGH, BoardStyle.Risk.of(0.4));
        assertEquals(BoardStyle.Risk.DEADLY, BoardStyle.Risk.of(24 / 25.0));
    }

    @Test
    void theCheckerAlternatesLikeAChessboard() {
        assertEquals(Material.STONE, BoardStyle.checker(0, 5, Material.STONE, Material.DIRT));
        assertEquals(Material.DIRT, BoardStyle.checker(1, 5, Material.STONE, Material.DIRT));
        assertEquals(Material.DIRT, BoardStyle.checker(5, 5, Material.STONE, Material.DIRT), "a new row starts on the other shade");
    }

    @Test
    void noSeatIsRedBecauseRedMeansABomb() {
        for (int seat = 0; seat < 24; seat++) {
            assertNotEquals(Material.RED_CONCRETE, BoardStyle.seat(seat));
        }
    }
}
