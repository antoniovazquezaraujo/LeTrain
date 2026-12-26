package letrain.mvp.impl.graphic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import letrain.map.Point;
import letrain.mvp.impl.Model;
import letrain.mvp.impl.RailTrackMaker;
import letrain.mvp.input.InputEvent;
import letrain.mvp.input.KeyType;
import letrain.vehicle.rail.impl.Locomotive;
import letrain.vehicle.rail.impl.Train;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Manual-edit lock while the shared construction service is laying a planned work. */
@DisplayName("3D input: construction edit lock")
class Gdx3DInputHandlerConstructionLockTest {

    private Model model;
    private GraphicPresenter view;
    private RailTrackMaker trackMaker;
    private Gdx3DInputHandler handler;

    @BeforeEach
    void setUp() {
        model = new Model();
        model.updateGroundMap(new Point(-30, -30), 60, 60);
        model.setMode(letrain.mvp.Model.GameMode.RAILS);

        view = mock(GraphicPresenter.class);
        when(view.getModel()).thenReturn(model);
        when(view.isConstructionActive()).thenReturn(true);

        trackMaker = mock(RailTrackMaker.class);
        handler = new Gdx3DInputHandler(model, view, new CameraController(model), trackMaker, null);
    }

    private static InputEvent charKey(char c, boolean shift) {
        return new InputEvent(KeyType.Character, c, false, false, shift);
    }

    @Test
    @DisplayName("build/erase keys never reach the track maker while a work runs")
    void should_BlockTrackEditing() {
        handler.onChar(charKey('H', true));
        handler.onChar(charKey('K', false));
        handler.onChar(charKey('J', false));
        handler.onChar(new InputEvent(KeyType.ArrowUp, null, true, false, false));
        handler.onChar(charKey('w', false));

        verifyNoInteractions(trackMaker);
    }

    @Test
    @DisplayName("plain movement and quantifiers still work while a work runs")
    void should_AllowNavigationOnly() {
        handler.onChar(new InputEvent(KeyType.ArrowUp));
        handler.onChar(charKey('j', false));
        handler.onChar(charKey('7', false));
        handler.onChar(charKey(' ', false));

        verify(trackMaker, org.mockito.Mockito.times(4)).onChar(any());
    }

    @Test
    @DisplayName("console, repeat and program/experiment keys are blocked")
    void should_BlockEditShortcuts() {
        handler.onChar(charKey(':', false));
        handler.onChar(charKey('.', false));
        handler.onChar(charKey('p', false));
        handler.onChar(charKey('X', true));
        handler.onChar(charKey('R', true));

        assertEquals(letrain.mvp.Model.GameMode.RAILS, model.getMode());
        assertFalse(model.isPauseEditing());
        verify(view, never()).getCommandHistory();
        verify(view, never()).toggleExperimentMode();
        verify(view, never()).getExperimentSession();
    }

    @Test
    @DisplayName("Drive cannot open the console or editor, repeat, record or experiment")
    void should_BlockEditingFromDrive() {
        model.setMode(Model.GameMode.DRIVE);

        handler.onChar(charKey('.', false));
        handler.onChar(charKey('R', true));
        handler.onChar(charKey('X', true));
        handler.onChar(charKey('p', false));
        handler.onChar(charKey(':', false));

        assertEquals(Model.GameMode.DRIVE, model.getMode());
        assertFalse(model.isPauseEditing());
        verify(view, never()).getCommandHistory();
        verify(view, never()).toggleExperimentMode();
        verify(view, never()).getExperimentSession();
        verify(view, never()).onGameModeSelected(Model.GameMode.PROGRAM);
        verifyNoInteractions(trackMaker);
    }

    @Test
    @DisplayName("Drive still accelerates and returns to map navigation during construction")
    void should_AllowDrivingAndReturningToMap() {
        Train train = new Train(model.nextTrainId());
        Locomotive locomotive = new Locomotive(1, 'A');
        train.pushBack(locomotive);
        train.setDirectorLinker(locomotive);
        train.rebind();
        model.addLocomotive(locomotive);
        locomotive.setEngineOn(true);

        handler.onChar(charKey('d', false));
        handler.onChar(new InputEvent(KeyType.ArrowUp));

        assertEquals(1, train.getProgrammedSpeed());
        verifyNoInteractions(trackMaker);
        handler.onChar(charKey('r', false));
        handler.onChar(new InputEvent(KeyType.ArrowUp));
        verify(trackMaker).onChar(any());
    }

    @Test
    @DisplayName("an already open console cannot execute a pending edit")
    void should_BlockPendingCommandButAllowEscape() {
        model.setMode(Model.GameMode.COMMAND);
        model.setCommandText("write 5;");

        handler.onChar(new InputEvent(KeyType.Enter));
        handler.onChar(new InputEvent(KeyType.Escape));

        assertEquals(Model.GameMode.RAILS, model.getMode());
        verify(view, never()).getCommandHistory();
    }

    @Test
    @DisplayName("switching from Drive to Add cannot edit and Esc returns to Drive")
    void should_BlockEditsAfterModeChange() {
        model.setMode(Model.GameMode.DRIVE);

        handler.onChar(charKey('a', false));
        handler.onChar(charKey('s', false));
        handler.onChar(charKey('.', false));
        handler.onChar(new InputEvent(KeyType.Escape));

        assertEquals(Model.GameMode.DRIVE, model.getMode());
        verifyNoInteractions(trackMaker);
        verify(view, never()).getCommandHistory();
    }

    @Test
    @DisplayName("Planning and mode changes remain available")
    void should_AllowPlanningAndModeChanges() {
        handler.onChar(charKey('b', false));
        assertEquals(letrain.mvp.Model.GameMode.PLANNED_WORKS, model.getMode());
        verify(view).showPlanningWindow();

        model.setMode(letrain.mvp.Model.GameMode.RAILS);
        handler.onChar(charKey('a', false));
        assertEquals(letrain.mvp.Model.GameMode.ADD, model.getMode());
    }
}
