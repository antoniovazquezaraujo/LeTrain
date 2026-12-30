package letrain.mvp.impl.graphic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import letrain.construction.PlannedWork;
import letrain.construction.WorkQuote;
import letrain.ground.GroundMap;
import letrain.map.Point;
import letrain.mvp.impl.Model;
import letrain.mvp.impl.RailTrackMaker;
import letrain.mvp.input.InputEvent;
import letrain.mvp.input.KeyType;
import letrain.planner.RoutePolicy;
import letrain.planner.RoutePreviewSession;
import letrain.track.rail.RailTrack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("3D route preview and planned works")
class GraphicRoutePreviewTest {
    private Model model;
    private GraphicPresenter presenter;
    private Gdx3DHud hud;
    private CameraController camera;
    private Gdx3DInputHandler input;

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        model = Model.newGame(1, Map.of("startingBalance", "1000000"));
        model.setMode(Model.GameMode.RAILS);
        model.updateGroundMap(new Point(-10, -10), 30, 30);
        for (int x = 0; x <= 4; x++) {
            model.getGroundMap().setValueAt(x, 0, GroundMap.GROUND);
        }
        // Avoid the GL and audio setup while exercising the real presenter and planner.
        presenter = mock(GraphicPresenter.class, CALLS_REAL_METHODS);
        hud = mock(Gdx3DHud.class);
        setField("model", model);
        setField("hud", hud);
        camera = mock(CameraController.class);
        setField("cameraController", camera);
        input = new Gdx3DInputHandler(model, presenter, camera, new RailTrackMaker(presenter),
                null);
        setField("inputHandler", input);
    }

    private void setField(String name, Object value) throws ReflectiveOperationException {
        Field field = GraphicPresenter.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(presenter, value);
    }

    private void pickEndpoints() {
        model.getCursor().setPosition(new Point(0, 0));
        presenter.beginRoutePreview(-1);
        assertTrue(presenter.isRoutePreviewActive());
        assertEquals(RoutePreviewSession.State.PICK_START, presenter.routePreviewSession().state());
        presenter.handleRoutePreviewKey(new InputEvent(KeyType.Enter));
        assertEquals(RoutePreviewSession.State.PICK_END, presenter.routePreviewSession().state());
        model.getCursor().setPosition(new Point(4, 0));
        presenter.handleRoutePreviewKey(new InputEvent(KeyType.Enter));
    }

    private void awaitPreview() {
        RoutePreviewSession session = presenter.routePreviewSession();
        assertNotNull(session);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (session.state() == RoutePreviewSession.State.PLANNING
                && System.nanoTime() < deadline) {
            presenter.updateRoutePreview();
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
        assertEquals(RoutePreviewSession.State.PREVIEW, session.state());
        assertTrue(session.lastPlan().orElseThrow().feasible());
    }

    private PlannedWork addDraft() {
        pickEndpoints();
        awaitPreview();
        presenter.handleRoutePreviewKey(new InputEvent(KeyType.Enter));
        return model.getPlannedWorks().works().get(0);
    }

    private WorkQuote selectQuote(PlannedWork draft) {
        WorkQuote quote = presenter.quotesFor(draft).stream().filter(WorkQuote::feasible)
                .findFirst().orElseThrow();
        presenter.selectQuote(draft, quote);
        return quote;
    }

    @Test
    @DisplayName("Accepting a preview saves a draft without laying track or charging the player")
    void acceptPreview_savesDraftWithoutConstruction() {
        float balance = model.getEconomyManager().getBalance();

        PlannedWork draft = addDraft();

        assertFalse(presenter.isRoutePreviewActive());
        assertEquals(Model.GameMode.RAILS, model.getMode());
        assertEquals(1, model.getPlannedWorks().size());
        assertEquals(PlannedWork.State.DRAFT, draft.state());
        assertEquals(new Point(0, 0), draft.start());
        assertEquals(new Point(4, 0), draft.end());
        assertEquals(RoutePolicy.CHEAPEST, draft.policy());
        assertFalse(presenter.isConstructionActive());
        assertTrue(model.getRailMap().getRails().isEmpty());
        assertEquals(balance, model.getEconomyManager().getBalance());
        verify(hud).showPlanningWindow(draft.id());
    }

    @Test
    @DisplayName("Editing keeps the work and endpoints but invalidates the previous quote")
    void changePolicy_replacesDraftInPlace() {
        PlannedWork draft = addDraft();
        selectQuote(draft);
        assertEquals(1, model.getPlannedWorks().quotedCount());

        presenter.beginRoutePreview(draft.id());
        assertEquals(RoutePreviewSession.State.PREVIEW, presenter.routePreviewSession().state());
        presenter.handleRoutePreviewKey(new InputEvent(']', false, false));
        awaitPreview();
        presenter.handleRoutePreviewKey(new InputEvent(KeyType.Enter));

        assertFalse(presenter.isRoutePreviewActive());
        assertEquals(1, model.getPlannedWorks().size());
        PlannedWork edited = model.getPlannedWorks().find(draft.id()).orElseThrow();
        assertEquals(draft.start(), edited.start());
        assertEquals(draft.end(), edited.end());
        assertEquals(RoutePolicy.DIRECT, edited.policy());
        assertTrue(edited.quote().isEmpty());
    }

    @Test
    @DisplayName("Escape during planning prevents a late result from adding a work")
    void cancelPlanning_discardsPendingRoute() {
        pickEndpoints();
        RoutePreviewSession session = presenter.routePreviewSession();
        assertEquals(RoutePreviewSession.State.PLANNING, session.state());

        presenter.handleRoutePreviewKey(new InputEvent(KeyType.Escape));
        presenter.updateRoutePreview();

        assertEquals(RoutePreviewSession.State.CANCELLED, session.state());
        assertFalse(presenter.isRoutePreviewActive());
        assertEquals(Model.GameMode.RAILS, model.getMode());
        assertTrue(model.getPlannedWorks().isEmpty());
        verify(hud).showPlanningWindow(-1);
    }

    @Test
    @DisplayName("Cancelling a policy change preserves the original plan and company quote")
    void cancelEdit_preservesQuotedDraft() {
        PlannedWork draft = addDraft();
        WorkQuote quote = selectQuote(draft);
        presenter.beginRoutePreview(draft.id());
        presenter.handleRoutePreviewKey(new InputEvent(']', false, false));
        awaitPreview();

        presenter.handleRoutePreviewKey(new InputEvent(KeyType.Escape));

        assertFalse(presenter.isRoutePreviewActive());
        PlannedWork unchanged = model.getPlannedWorks().find(draft.id()).orElseThrow();
        assertSame(draft.plan(), unchanged.plan());
        assertEquals(draft.policy(), unchanged.policy());
        assertSame(quote, unchanged.quote().orElseThrow());
    }

    @Test
    @DisplayName("Map clicks floor negative coordinates and cannot overwrite fixed endpoints")
    void mapClicks_pickOnlyDuringSelection() {
        model.getGroundMap().setValueAt(-1, -2, GroundMap.GROUND);
        model.getGroundMap().setValueAt(3, 2, GroundMap.GROUND);
        PerspectiveCamera projection = mock(PerspectiveCamera.class);
        when(camera.getCamera()).thenReturn(projection);
        when(projection.getPickRay(10, 20))
                .thenReturn(new Ray(new Vector3(-0.2f, 4, -1.7f), new Vector3(0, -1, 0)));
        when(projection.getPickRay(30, 40))
                .thenReturn(new Ray(new Vector3(3.2f, 4, 2.8f), new Vector3(0, -1, 0)));
        presenter.beginRoutePreview(-1);
        input.touchDown(10, 20, 0, Input.Buttons.LEFT);
        input.touchDown(30, 40, 0, Input.Buttons.LEFT);
        input.touchDown(10, 20, 0, Input.Buttons.LEFT);

        assertEquals(new Point(-1, -2), presenter.routePreviewSession().start().orElseThrow());
        assertEquals(new Point(3, 2), presenter.routePreviewSession().end().orElseThrow());
        assertEquals(new Point(3, 2), model.getCursor().getPosition());
        input.onChar(new InputEvent(KeyType.Escape));
    }

    @Test
    @DisplayName("Invalid or repeated picks leave the player free to correct that endpoint")
    void invalidPicks_allowRetryWithoutRestarting() {
        model.getGroundMap().setValueAt(5, 0, GroundMap.WATER);
        model.getCursor().setPosition(new Point(5, 0));
        presenter.beginRoutePreview(-1);
        input.onChar(new InputEvent(KeyType.Enter));
        assertEquals(RoutePreviewSession.State.PICK_START, presenter.routePreviewSession().state());

        model.getCursor().setPosition(new Point(0, 0));
        input.onChar(new InputEvent(KeyType.Enter));
        input.onChar(new InputEvent(KeyType.Enter));
        assertEquals(RoutePreviewSession.State.PICK_END, presenter.routePreviewSession().state());
        model.getCursor().setPosition(new Point(4, 0));
        input.onChar(new InputEvent(KeyType.Enter));
        awaitPreview();
        input.onChar(new InputEvent(KeyType.Escape));
    }

    @Test
    @DisplayName("Preview navigation strips edit modifiers and shields the map from shortcuts")
    void previewInput_onlyMovesTheCursor() {
        presenter.beginRoutePreview(-1);
        Point start = new Point(model.getCursor().getPosition());
        input.onChar(new InputEvent(KeyType.ArrowUp, false, false, true));
        assertFalse(start.equals(model.getCursor().getPosition()));
        input.onChar(new InputEvent('j', true, false));
        input.onChar(new InputEvent('p', false, false));
        input.onChar(new InputEvent(KeyType.Insert));

        assertEquals(start, model.getCursor().getPosition());
        assertEquals(Model.GameMode.CONNECT, model.getMode());
        assertTrue(model.getSensors().isEmpty());
        assertTrue(model.getRailMap().getRails().isEmpty());
        input.onChar(new InputEvent(KeyType.Escape));
        assertEquals(Model.GameMode.RAILS, model.getMode());
    }

    @Test
    @DisplayName("An occupied cell warns during preview and prevents charging when Run is pressed")
    void occupiedRoute_warnsButCanBeSaved() {
        model.getRailMap().addTrack(new Point(0, 0), new RailTrack());
        float balance = model.getEconomyManager().getBalance();
        pickEndpoints();
        awaitPreview();
        verify(hud).showRoutePreview(eq(presenter.routePreviewSession()), eq(-1),
                contains("cell (0,0) already has track"));
        input.onChar(new InputEvent(KeyType.Enter));
        PlannedWork draft = model.getPlannedWorks().works().get(0);
        selectQuote(draft);

        presenter.runPlannedWork(draft.id());

        assertFalse(presenter.isConstructionActive());
        assertEquals(balance, model.getEconomyManager().getBalance());
    }

    @Test
    @DisplayName("Space visits both ends and cancelling returns the camera to the cab")
    void cabPreview_visitsEndpointsAndRestoresCamera() {
        when(camera.getMode()).thenReturn(CameraController.CameraMode.CAB);
        pickEndpoints();
        awaitPreview();
        verify(camera).setMode(CameraController.CameraMode.MAP);
        input.keyTyped(' ');
        assertEquals(new Point(0, 0), model.getCursor().getPosition());
        input.keyTyped(' ');
        assertEquals(new Point(4, 0), model.getCursor().getPosition());

        input.onChar(new InputEvent(KeyType.Escape));
        verify(camera).setMode(CameraController.CameraMode.CAB);
    }

    @Test
    @DisplayName("A draft can be planned without funds but its quote cannot start construction")
    void noCash_keepsTheDraft() {
        model.getEconomyManager().charge(model.getEconomyManager().getBalance());
        PlannedWork draft = addDraft();
        selectQuote(draft);

        presenter.runPlannedWork(draft.id());

        assertFalse(presenter.isConstructionActive());
        assertEquals(PlannedWork.State.DRAFT,
                model.getPlannedWorks().find(draft.id()).orElseThrow().state());
        assertEquals(0f, model.getEconomyManager().getBalance());
    }

    @Test
    @DisplayName("Starting a quoted work charges once and blocks route authoring during construction")
    void startWork_blocksPreviewUntilConstructionEnds() {
        PlannedWork draft = addDraft();
        WorkQuote quote = selectQuote(draft);
        float balance = model.getEconomyManager().getBalance();

        presenter.runPlannedWork(draft.id());

        assertTrue(presenter.isConstructionActive());
        assertEquals(PlannedWork.State.WORKING,
                model.getPlannedWorks().find(draft.id()).orElseThrow().state());
        presenter.beginRoutePreview(-1);
        assertFalse(presenter.isRoutePreviewActive());
        presenter.beginRoutePreview(draft.id());
        assertFalse(presenter.isRoutePreviewActive());
        assertEquals(balance - (float) quote.totalCost(), model.getEconomyManager().getBalance());

        presenter.pauseActivePlannedWork(draft.id());
        presenter.beginRoutePreview(-1);
        assertFalse(presenter.isRoutePreviewActive());
        presenter.cancelPlannedWork(draft.id());
        assertFalse(presenter.isConstructionActive());
        presenter.beginRoutePreview(-1);
        assertTrue(presenter.isRoutePreviewActive());
    }
}
