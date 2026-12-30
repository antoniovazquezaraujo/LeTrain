package letrain.visitor.gdx3d;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import java.util.List;
import letrain.construction.PlannedWork;
import letrain.map.Point;
import letrain.mvp.Presenter.TrackType;
import letrain.planner.RoutePlan;
import letrain.planner.RoutePolicy;
import letrain.planner.RouteStep;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Pure projected-route mapping for the 3D map. */
@DisplayName("3D planned works overlay")
class PlannedWorksOverlayTest {

    private static PlannedWork draft() {
        RoutePlan plan =
                RoutePlan.feasible(List.of(new RouteStep(new Point(1, 2), TrackType.NORMAL_TRACK),
                        new RouteStep(new Point(2, 2), TrackType.NORMAL_TRACK),
                        new RouteStep(new Point(3, 2), TrackType.NORMAL_TRACK)), 300, 30);
        return PlannedWork.draft(1, new Point(1, 2), new Point(3, 2), RoutePolicy.DIRECT, plan, 30);
    }

    @Test
    @DisplayName("Editing hides the saved path only until the preview closes")
    void edit_temporarilyHidesOnePath() {
        PlannedWork work = draft();
        var cache = new PlannedWorksOverlay.Cache();
        var works = List.of(work);
        var path = cache.projected(works).get(0);

        assertTrue(cache.projected(works, work.id()).isEmpty());
        assertSame(path, cache.projected(works).get(0));
    }

    @Test
    @DisplayName("Endpoints stay projected while the planner runs and when a route fails")
    void preview_keepsEndpoints() {
        PlannedWork work = draft();
        assertEquals(1, PlannedWorksOverlay.preview(null, work.start(), null).size());
        assertEquals(2, PlannedWorksOverlay
                .preview(RoutePlan.infeasible("blocked"), work.start(), work.end()).size());
        assertEquals(PlannedWorksOverlay.cells(work),
                PlannedWorksOverlay.preview(work.plan(), work.start(), work.end()));
        assertTrue(PlannedWorksOverlay.preview(null, null, null).isEmpty());
    }

    @Test
    @DisplayName("a draft paints every route cell and both endpoints")
    void should_PaintDraftRoute() {
        List<PlannedWorksOverlay.Cell> cells = PlannedWorksOverlay.cells(draft());

        assertEquals(3, cells.size());
        assertTrue(cells.get(0).endpoint());
        assertTrue(cells.get(2).endpoint());
        assertFalse(cells.get(1).endpoint());
        assertEquals("1,2", cells.get(0).x() + "," + cells.get(0).y());
    }

    @Test
    @DisplayName("only remaining cells are painted for a paused work, but endpoints stay")
    void should_PaintPausedRemainder() {
        PlannedWork paused = draft().withPausedProgress(1, 10, 100);

        List<PlannedWorksOverlay.Cell> cells = PlannedWorksOverlay.cells(paused);

        assertEquals(3, cells.size());
        assertTrue(
                cells.stream().anyMatch(cell -> cell.x() == 1 && cell.y() == 2 && cell.endpoint()));
        assertTrue(cells.stream().anyMatch(cell -> cell.x() == 2 && cell.y() == 2));
        assertTrue(
                cells.stream().anyMatch(cell -> cell.x() == 3 && cell.y() == 2 && cell.endpoint()));
    }

    @Test
    @DisplayName("a progress offset leaves only the pending cells plus both endpoints")
    void should_PaintFromProgressOffset() {
        PlannedWork work = draft();
        List<PlannedWorksOverlay.Cell> cells = PlannedWorksOverlay.cells(work.plan(), 2);

        assertEquals(2, cells.size());
        assertTrue(
                cells.stream().anyMatch(cell -> cell.x() == 1 && cell.y() == 2 && cell.endpoint()));
        assertTrue(
                cells.stream().anyMatch(cell -> cell.x() == 3 && cell.y() == 2 && cell.endpoint()));
    }

    @Test
    @DisplayName("working, done and cancelled works have no projected route")
    void should_HideNonProjectedStates() {
        assertTrue(
                PlannedWorksOverlay.cells(draft().withState(PlannedWork.State.WORKING)).isEmpty());
        assertTrue(PlannedWorksOverlay.cells(draft().withState(PlannedWork.State.DONE)).isEmpty());
        assertTrue(PlannedWorksOverlay.cells(draft().withState(PlannedWork.State.CANCELLED))
                .isEmpty());
        assertTrue(PlannedWorksOverlay.cells(null).isEmpty());
    }

    @Test
    @DisplayName("Frames reuse projections until a work changes, retaining other paths in order")
    void should_RefreshOnlyChangedWorks() {
        var cache = new PlannedWorksOverlay.Cache();
        PlannedWork first = draft();
        PlannedWork second = PlannedWork.draft(2, first.start(), first.end(), RoutePolicy.DIRECT,
                first.plan(), 30);
        var original = cache.projected(List.of(first, second));

        assertSame(original, cache.projected(List.of(first, second)));
        var paused = cache.projected(List.of(first.withPausedProgress(2, 10, 100), second));
        assertEquals(2, paused.get(0).size());
        assertSame(original.get(1), paused.get(1));
        assertTrue(cache.projected(List.of(first.withState(PlannedWork.State.DONE))).isEmpty());
        assertTrue(cache.projected(List.of()).isEmpty());
        assertNotSame(original.get(0), cache.projected(List.of(first)).get(0));
    }

    @Test
    @DisplayName("Pending markers follow progress, replacement and cancellation")
    void should_InvalidatePendingCellsOnChange() {
        var cache = new PlannedWorksOverlay.Cache();
        RoutePlan plan = draft().plan();
        var original = cache.pending(plan, 0);
        assertSame(original, cache.pending(plan, 0));
        assertEquals(2, cache.pending(plan, 2).size());
        assertEquals(3, cache.pending(plan, 0).size());
        assertNotSame(cache.pending(plan, 0), cache.pending(draft().plan(), 0));
        assertTrue(cache.pending(null, 0).isEmpty());
    }
}
