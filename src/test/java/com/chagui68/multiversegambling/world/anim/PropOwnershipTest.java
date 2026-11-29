package com.chagui68.multiversegambling.world.anim;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * A prop that no show, board or decoration owns is a leftover and must go, or the next
 * table is built next to an old copy of itself; anything else is never touched.
 */
class PropOwnershipTest {

    private static final UUID OURS = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OLD = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    void aTaggedEntityNobodyOwnsIsALeftover() {
        assertTrue(Props.isOrphan(Set.of(Props.TAG), OLD, Set.of(OURS)));
    }

    @Test
    void aPropOfThisRunIsKept() {
        assertFalse(Props.isOrphan(Set.of(Props.TAG, HoloButton.TAG), OURS, Set.of(OURS)));
    }

    @Test
    void entitiesThatAreNotPropsAreNeverTouched() {
        assertFalse(Props.isOrphan(Set.of(), OLD, Set.of()));
        assertFalse(Props.isOrphan(Set.of("some_other_plugin"), OLD, Set.of()));
    }
}
