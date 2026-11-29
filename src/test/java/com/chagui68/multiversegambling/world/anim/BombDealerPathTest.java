package com.chagui68.multiversegambling.world.anim;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The dealer of the hot bomb walks round the podium, never through it.
 */
class BombDealerPathTest {

    @Test
    void aWalkAcrossTheMiddleCrossesThePodium() {
        assertTrue(BombShow.crossesPodium(-6, 0, 6, 0));
        assertTrue(BombShow.crossesPodium(-4, -4, 4, 4));
    }

    @Test
    void aWalkAlongTheEdgeDoesNot() {
        assertFalse(BombShow.crossesPodium(-6, 4, 6, 4));
        assertFalse(BombShow.crossesPodium(6, 0, 6, 6));
    }

    @Test
    void standingStillCrossesNothing() {
        assertFalse(BombShow.crossesPodium(3, 3, 3, 3));
    }
}
