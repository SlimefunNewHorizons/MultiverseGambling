package com.chagui68.multiversegambling.games.group;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.chagui68.multiversegambling.engine.ColorWheel.Outcome;
import com.chagui68.multiversegambling.game.AbstractGroupGame.Phase;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Once a race starts or the roulette wheel starts spinning, nobody can switch to the
 * winning side mid-round.
 */
class GroupPickLockTest {

    private final UUID player = UUID.randomUUID();

    @Test
    void horsePickCanChangeBeforeTheRaceStarts() {
        Map<UUID, Integer> picks = new LinkedHashMap<>();
        picks.put(player, 0);

        assertNull(HorseRaceGame.applyPick(picks, player, true, Phase.WAITING, -1, 8, 2));
        assertEquals(2, picks.get(player));

        assertNull(HorseRaceGame.applyPick(picks, player, true, Phase.BETTING, -1, 8, 5));
        assertEquals(5, picks.get(player));
    }

    @Test
    void horsePickCannotChangeOnceTheRaceHasStarted() {
        Map<UUID, Integer> picks = new LinkedHashMap<>();
        picks.put(player, 1);

        assertTrue(HorseRaceGame.isPickLocked(Phase.IN_GAME, -1));
        assertTrue(HorseRaceGame.isPickLocked(Phase.IN_GAME, 4));
        assertTrue(HorseRaceGame.isPickLocked(Phase.BETTING, 4));
        assertFalse(HorseRaceGame.isPickLocked(Phase.BETTING, -1));

        assertEquals("group.race.already-started",
                HorseRaceGame.applyPick(picks, player, true, Phase.IN_GAME, 4, 8, 4));
        assertEquals(1, picks.get(player), "the bet must stay on the original horse");
    }

    @Test
    void horsePickRejectsNonParticipantsAndInvalidNumbers() {
        Map<UUID, Integer> picks = new LinkedHashMap<>();

        assertEquals("group.not-betting-this-round",
                HorseRaceGame.applyPick(picks, player, false, Phase.IN_GAME, 0, 8, 0));
        assertFalse(picks.containsKey(player));

        picks.put(player, 3);
        assertEquals("group.invalid-horse",
                HorseRaceGame.applyPick(picks, player, true, Phase.BETTING, -1, 8, 8));
        assertEquals("group.invalid-horse",
                HorseRaceGame.applyPick(picks, player, true, Phase.BETTING, -1, 8, -1));
        assertEquals(3, picks.get(player));
    }

    @Test
    void colourChoiceCanChangeUntilTheWheelSpins() {
        Map<UUID, Outcome> choices = new LinkedHashMap<>();
        choices.put(player, Outcome.RED);

        assertNull(ColorRouletteGame.applyChoice(
                choices, player, true, Phase.WAITING, false, null, Outcome.BLACK));
        assertEquals(Outcome.BLACK, choices.get(player));

        // Group rounds give 3 seconds after round start before spinning the wheel.
        assertNull(ColorRouletteGame.applyChoice(
                choices, player, true, Phase.IN_GAME, false, null, Outcome.GREEN));
        assertEquals(Outcome.GREEN, choices.get(player));
    }

    @Test
    void colourChoiceCannotChangeOnceWheelSpinsOrDuelStarts() {
        Map<UUID, Outcome> choices = new LinkedHashMap<>();
        choices.put(player, Outcome.RED);

        assertTrue(ColorRouletteGame.isChoiceLocked(Phase.IN_GAME, false, Outcome.GREEN));
        assertTrue(ColorRouletteGame.isChoiceLocked(Phase.IN_GAME, true, null));
        assertFalse(ColorRouletteGame.isChoiceLocked(Phase.IN_GAME, false, null));

        assertEquals("group.color-roulette.already-spinning",
                ColorRouletteGame.applyChoice(
                        choices, player, true, Phase.IN_GAME, false, Outcome.GREEN, Outcome.GREEN));
        assertEquals(Outcome.RED, choices.get(player));

        assertEquals("group.color-roulette.already-spinning",
                ColorRouletteGame.applyChoice(
                        choices, player, true, Phase.IN_GAME, true, null, Outcome.BLACK));
        assertEquals(Outcome.RED, choices.get(player));
    }

    @Test
    void colourChoiceRejectsNonParticipants() {
        Map<UUID, Outcome> choices = new LinkedHashMap<>();

        assertEquals("group.not-in-color-round",
                ColorRouletteGame.applyChoice(
                        choices, player, false, Phase.IN_GAME, false, Outcome.RED, Outcome.RED));
        assertFalse(choices.containsKey(player));
    }
}
