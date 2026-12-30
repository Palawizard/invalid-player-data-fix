package fr.palawi.invalidplayerdatafix.core.rescue;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class RescueStateTest {
    private static final UUID PLAYER = UUID.fromString("422e1f9b-773c-337f-ba88-76d471030d8a");

    private final RescueState state = new RescueState();

    @Test
    void aFailureThatIsNotInTheDataStopsTheRescuesOfThatPlayer() {
        Object server = new Object();
        state.markNotDataRelated(server, PLAYER);

        assertTrue(state.skipRescue(server, PLAYER));
        assertFalse(state.skipRescue(server, UUID.fromString("00000000-0000-0000-0000-000000000001")));
    }

    @Test
    void anotherWorldOpenedInTheSameGameStartsAfresh() {
        state.markNotDataRelated(new Object(), PLAYER);

        assertFalse(state.skipRescue(new Object(), PLAYER));
    }
}
