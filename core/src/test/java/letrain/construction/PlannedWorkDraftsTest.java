package letrain.construction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import letrain.map.Point;
import letrain.mvp.Presenter.TrackType;
import letrain.mvp.impl.Model;
import letrain.planner.RoutePlan;
import letrain.planner.RoutePolicy;
import letrain.planner.RoutePreviewSession;
import letrain.planner.RouteStep;

@DisplayName("Shared route preview draft saving")
class PlannedWorkDraftsTest {
    private final Model model = new Model(1);
    private final ConstructionPlanList works = model.getPlannedWorks();
    private final Point start = new Point(-1, 0);
    private final Point end = new Point(0, 0);
    private final RoutePlan plan =
            RoutePlan.feasible(List.of(new RouteStep(start, TrackType.NORMAL_TRACK),
                    new RouteStep(end, TrackType.NORMAL_TRACK)), 50, 5);
    private final RoutePreviewSession session =
            new RoutePreviewSession(model.getGroundMap(), model.getEconomyManager(), 3);

    private void selectRoute() {
        session.beginEdit(start, end, RoutePolicy.DIRECT, plan);
        session.enter(end);
    }

    @Test
    @DisplayName("Adding stores the full estimate and marks both ends with the assigned id")
    void add_savesBudgetAndMarks() {
        works.restore(List.of(), 24);
        selectRoute();

        PlannedWork added = PlannedWorkDrafts.save(model, session, -1).orElseThrow();

        assertEquals(List.of(added), works.works());
        assertEquals(24, added.id());
        assertEquals(PlannedWork.State.DRAFT, added.state());
        assertEquals(RoutePolicy.DIRECT, added.policy());
        assertEquals(plan, added.plan());
        assertEquals(11, added.estimatedTicks());
        assertEquals(start, model.getMark("Way-24-start"));
        assertEquals(end, model.getMark("Way-24-end"));
    }

    @Test
    @DisplayName("Editing keeps identity and marks and invalidates the previous offer")
    void edit_updatesBudgetInPlace() {
        PlannedWork draft = works.add(start, end, RoutePolicy.CHEAPEST, plan, 7);
        works.replaceQuote(draft.id(), WorkQuote.quote(ConstructionCompanyCatalog.IMPERIAL, plan));
        model.setMark("Way-1-start", new Point(9, 9));
        selectRoute();

        PlannedWork edited = PlannedWorkDrafts.save(model, session, draft.id()).orElseThrow();

        assertEquals(List.of(edited), works.works());
        assertEquals(draft.id(), edited.id());
        assertEquals(RoutePolicy.DIRECT, edited.policy());
        assertEquals(11, edited.estimatedTicks());
        assertTrue(edited.quote().isEmpty());
        assertEquals(new Point(9, 9), model.getMark("Way-1-start"));
    }

    @Test
    @DisplayName("A preview must be confirmed before saving")
    void unconfirmedPreview_leavesNoDraftOrMarks() {
        session.beginEdit(start, end, RoutePolicy.DIRECT, plan);

        assertTrue(PlannedWorkDrafts.save(model, session, -1).isEmpty());
        assertTrue(works.isEmpty());
        assertTrue(model.getMarks().isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = PlannedWork.State.class, mode = EnumSource.Mode.EXCLUDE, names = "DRAFT")
    @DisplayName("An order that has already started cannot be amended")
    void edit_rejectsNonDrafts(PlannedWork.State state) {
        PlannedWork draft = works.add(start, end, RoutePolicy.CHEAPEST, plan, 7);
        PlannedWork order = works.replaceState(draft.id(), state).orElseThrow();
        selectRoute();

        assertTrue(PlannedWorkDrafts.save(model, session, order.id()).isEmpty());
        assertEquals(List.of(order), works.works());
    }

    @Test
    @DisplayName("A stale edit cannot create a work or overwrite another route")
    void edit_rejectsUnknownIdOrMismatchedEndpoints() {
        PlannedWork other = works.add(end, start, RoutePolicy.CHEAPEST, plan, 7);
        selectRoute();

        assertTrue(PlannedWorkDrafts.save(model, session, 99).isEmpty());
        assertTrue(PlannedWorkDrafts.save(model, session, other.id()).isEmpty());
        assertEquals(List.of(other), works.works());
    }
}
