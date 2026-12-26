package letrain.track.rail;

import static org.junit.jupiter.api.Assertions.assertEquals;

import letrain.map.Dir;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ForkRailTrackTest {

    @ParameterizedTest
    @CsvSource({"W, E, NE", "E, W, SW", "N, S, SE", "S, N, NW"})
    @DisplayName("Switching selects the outgoing branch and preserves both return paths")
    void should_RouteBothBranchesBack_When_ForkIsSwitched(Dir entry, Dir straight, Dir branch) {
        ForkRailTrack fork = new ForkRailTrack(1);
        fork.addRoute(entry, straight);
        fork.addRoute(entry, branch);

        fork.setNormalRoute();
        assertEquals(straight, fork.getDir(entry));
        assertEquals(entry, fork.getDir(branch));

        fork.flipRoute();
        assertEquals(branch, fork.getDir(entry));
        assertEquals(entry, fork.getDir(straight));

        fork.addRoute(entry, straight);
        assertEquals(branch, fork.getDir(entry), "Replaying an existing route must not switch it");
    }
}
