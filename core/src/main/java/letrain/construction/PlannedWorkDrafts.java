package letrain.construction;

import java.util.Optional;
import letrain.map.Point;
import letrain.mvp.Model;
import letrain.planner.RoutePlan;
import letrain.planner.RoutePreviewSession;

/** Saves confirmed route previews in the model without starting construction. */
public final class PlannedWorkDrafts {

    private PlannedWorkDrafts() {}

    /**
     * Adds a draft and its endpoint marks when {@code editingId} is -1. Editing replaces the budget
     * and drops the old quote, keeping the endpoints and marks fixed. Returns empty if the preview
     * has not been accepted or the target is no longer a matching draft.
     */
    public static Optional<PlannedWork> save(Model model, RoutePreviewSession session,
            int editingId) {
        if (session.state() != RoutePreviewSession.State.SELECTED) {
            return Optional.empty();
        }
        RoutePlan plan = session.selectedPlan().orElseThrow();
        Point start = session.start().orElseThrow();
        Point end = session.end().orElseThrow();
        long ticks = session.effectiveConstructionTicks();
        ConstructionPlanList works = model.getPlannedWorks();
        if (editingId != -1) {
            return works.find(editingId).filter(work -> work.state() == PlannedWork.State.DRAFT)
                    .filter(work -> work.start().equals(start) && work.end().equals(end))
                    .flatMap(work -> works.replacePlan(work.id(), session.policy(), plan, ticks));
        }
        PlannedWork work = works.add(start, end, session.policy(), plan, ticks);
        model.setMark(wayMarkName(work.id(), "start"), start);
        model.setMark(wayMarkName(work.id(), "end"), end);
        return Optional.of(work);
    }

    /** Stable mark name for one endpoint of a planned work, e.g. {@code Way-24-end}. */
    public static String wayMarkName(int workId, String endpoint) {
        return "Way-" + workId + "-" + endpoint;
    }
}
