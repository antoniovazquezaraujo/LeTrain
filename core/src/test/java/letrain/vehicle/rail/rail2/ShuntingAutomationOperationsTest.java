package letrain.vehicle.rail.rail2;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import letrain.segments.BlockManager;
import letrain.segments.Segment;
import letrain.segments.impl.BlockManagerImpl;
import letrain.vehicle.rail.impl.Train;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ShuntingAutomationOperationsTest {

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("A split train blocks other traffic until both halves leave, in either order")
    void should_KeepBlockOccupied_When_OnlyOneHalfLeaves(boolean headFirst) {
        BlockManager blocks = new BlockManagerImpl();
        Segment segment = mock(Segment.class);
        Train head = new Train(1);
        Train tail = new Train(2);
        Train arriving = new Train(3);
        assertTrue(blocks.tryLock(head, segment));
        blocks.addOwner(tail, segment);

        blocks.release(headFirst ? head : tail, segment);
        assertFalse(blocks.tryLock(arriving, segment));

        blocks.release(headFirst ? tail : head, segment);
        assertTrue(blocks.tryLock(arriving, segment));
    }
}
