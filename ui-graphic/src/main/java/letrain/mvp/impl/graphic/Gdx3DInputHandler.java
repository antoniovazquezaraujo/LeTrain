package letrain.mvp.impl.graphic;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.math.Intersector;
import com.badlogic.gdx.math.Plane;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.scenes.scene2d.Stage;
import letrain.mvp.input.InputEvent;
import letrain.mvp.input.KeyType;
import letrain.audio.AudioController;
import letrain.map.Dir;
import letrain.map.Point;
import letrain.mvp.Model;
import letrain.mvp.impl.RailTrackMaker;
import letrain.planner.RoutePreviewSession;
import letrain.track.CargoTypes;
import letrain.track.RailSemaphore;
import letrain.track.Sensor;
import letrain.track.SpeedSignal;
import letrain.track.Station;
import letrain.track.Track;
import letrain.track.rail.RailTrack;
import letrain.vehicle.rail.Linker;
import letrain.vehicle.rail.impl.Locomotive;
import letrain.vehicle.rail.impl.Train;
import letrain.vehicle.rail.impl.Wagon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Encapsula toda la lógica de entrada de la vista 3D. Traduce eventos de LibGDX a InputEvents y
 * gestiona la lógica de negocio asociada a cada modo de juego.
 */
public class Gdx3DInputHandler implements InputProcessor {
    private static final Logger log = LoggerFactory.getLogger(Gdx3DInputHandler.class);
    private static final Plane GROUND = new Plane(Vector3.Y, 0f);

    private final Model model;
    private final GraphicPresenter view;
    private final CameraController cameraController;
    private final RailTrackMaker trackMaker;
    private final AudioController audioController;

    // Multi-digit selection state
    private final com.badlogic.gdx.utils.IntMap<Long> pressedKeys =
            new com.badlogic.gdx.utils.IntMap<>();
    /** Key auto-repeat timings, shared with the New Game slider repeat (#804). */
    static final long INITIAL_REPEAT_DELAY_MS = 400;
    static final long REPEAT_INTERVAL_MS = 50;

    /**
     * Cover key handling (issue #743): the key that dismisses the title cover and its typed
     * character must not reach the game (e.g. ':' must not open the console).
     */
    private boolean swallowCoverTyped = false;
    private int coverDismissKeycode = -1;

    private int forkIdAccumulator = 0;
    private int semaphoreIdAccumulator = 0;
    private int stationIdAccumulator = 0;
    private int speedSignalId = 0;
    private int locomotiveIdAccumulator = 0;
    private long forkInputTimeout = 0;
    private long semaphoreInputTimeout = 0;
    private long stationInputTimeout = 0;
    private long locomotiveInputTimeout = 0;
    private Locomotive lastCreatedLoco = null;

    public Gdx3DInputHandler(Model model, GraphicPresenter view, CameraController cameraController,
            RailTrackMaker trackMaker, AudioController audioController) {
        this.model = model;
        this.view = view;
        this.cameraController = cameraController;
        this.trackMaker = trackMaker;
        this.audioController = audioController;
    }

    public void update() {
        updateSelectionTimeouts();
        long now = System.currentTimeMillis();
        for (com.badlogic.gdx.utils.IntMap.Entry<Long> entry : pressedKeys.entries()) {
            if (now >= entry.value) {
                entry.value = now + REPEAT_INTERVAL_MS;
                triggerKeyDown(entry.key);
            }
        }
    }

    private void updateSelectionTimeouts() {
        long now = System.currentTimeMillis();
        if (forkInputTimeout > 0 && now > forkInputTimeout) {
            model.selectFork(forkIdAccumulator);
            forkIdAccumulator = 0;
            forkInputTimeout = 0;
        }
        if (semaphoreInputTimeout > 0 && now > semaphoreInputTimeout) {
            model.selectSemaphore(semaphoreIdAccumulator);
            semaphoreIdAccumulator = 0;
            semaphoreInputTimeout = 0;
        }
        if (stationInputTimeout > 0 && now > stationInputTimeout) {
            model.selectStation(stationIdAccumulator);
            stationIdAccumulator = 0;
            stationInputTimeout = 0;
        }
        if (locomotiveInputTimeout > 0 && now > locomotiveInputTimeout) {
            model.selectLocomotive(locomotiveIdAccumulator);
            locomotiveIdAccumulator = 0;
            locomotiveInputTimeout = 0;
        }
    }

    private boolean triggerKeyDown(int keycode) {
        if (model.getMode() == Model.GameMode.TRAINS && isShiftedVimLetter(keycode)) {
            // Shift+H/J/K/L are typed aspect letters here: keyTyped delivers them, so keyDown must
            // neither move the cursor nor repeat them.
            return false;
        }
        InputEvent keyStroke = translateKeyCode(keycode);
        if (keyStroke != null) {
            boolean ctrlPressed = Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                    || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT);
            boolean altPressed = Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT)
                    || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT);
            boolean shiftPressed = Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                    || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);

            view.onChar(new InputEvent(keyStroke.getKeyType(), keyStroke.getCharacter(),
                    ctrlPressed, altPressed, shiftPressed));
            return true;
        }
        return false;
    }

    private boolean isShiftedVimLetter(int keycode) {
        if (keycode != Input.Keys.H && keycode != Input.Keys.J && keycode != Input.Keys.K
                && keycode != Input.Keys.L) {
            return false;
        }
        if (Gdx.input == null) {
            return false;
        }
        return Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);
    }

    @Override
    public boolean keyDown(int keycode) {
        if (view.isCoverActive()) {
            // Cover: any key continues; the keystroke (and its typed character) is consumed so it
            // never reaches the game as an action.
            view.dismissCover();
            swallowCoverTyped = true;
            coverDismissKeycode = keycode;
            return true;
        }
        if (view.isRoutePreviewActive()) {
            // Repeat navigation only. Holding Enter must never set both ends or save a draft.
            if (isArrowOrVim(keycode)) {
                pressedKeys.put(keycode, System.currentTimeMillis() + INITIAL_REPEAT_DELAY_MS);
            }
            triggerKeyDown(keycode);
            return true;
        }
        // Esc must never enter the auto-repeat map: it is used to open/close modal UI, its keyUp
        // is consumed by that UI, and repeating it would keep reopening the file menu.
        if (keycode != Input.Keys.ESCAPE) {
            pressedKeys.put(keycode, System.currentTimeMillis() + INITIAL_REPEAT_DELAY_MS);
        }
        // Ctrl+R -> redo paused editing (ADR-020 item 3). Handled on keyDown because LibGDX does
        // not deliver a typed character for Ctrl+letter combos. Not intercepted while typing in the
        // COMMAND console or the PROGRAM IDE.
        boolean ctrlPressed = Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT);
        // Ctrl+P / Ctrl+N navigate the ':' command history on keyDown (LibGDX does not deliver a
        // typed character for Ctrl+letter combos, so the arrows are the main path).
        if (ctrlPressed && model.getMode() == Model.GameMode.COMMAND
                && !view.isConstructionActive()) {
            if (keycode == Input.Keys.P) {
                String text = view.getCommandHistory().up();
                if (text != null) {
                    model.setCommandText(text);
                    model.setCommandError("");
                    model.setCommandNotice("");
                }
                return true;
            } else if (keycode == Input.Keys.N) {
                String text = view.getCommandHistory().down();
                if (text != null) {
                    model.setCommandText(text);
                    model.setCommandError("");
                    model.setCommandNotice("");
                }
                return true;
            }
        }
        if (ctrlPressed && keycode == Input.Keys.R && model.getMode() != Model.GameMode.COMMAND
                && model.getMode() != Model.GameMode.PROGRAM && !view.isConstructionActive()) {
            view.redo(1);
            return true;
        }
        return triggerKeyDown(keycode);
    }

    @Override
    public boolean keyUp(int keycode) {
        if (keycode == coverDismissKeycode) {
            // The dismissing key produced no keyTyped (arrow, Esc...): drop the swallow guard.
            swallowCoverTyped = false;
            coverDismissKeycode = -1;
        }
        pressedKeys.remove(keycode);
        InputEvent keyStroke = translateKeyCodeForUp(keycode);
        if (keyStroke != null) {
            boolean ctrlPressed = Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                    || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT);
            boolean shiftPressed = Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                    || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);

            view.onKeyUp(new InputEvent(keyStroke.getKeyType(), keyStroke.getCharacter(),
                    ctrlPressed, false, shiftPressed));
            return true;
        }
        return false;
    }

    @Override
    public boolean keyTyped(char character) {
        if (swallowCoverTyped) {
            // Typed character of the key that dismissed the cover: consumed, never acted on.
            swallowCoverTyped = false;
            return true;
        }
        if (view.isRoutePreviewActive()) {
            if (character == '[' || character == ']' || character == ' ') {
                view.handleRoutePreviewKey(new InputEvent(character, false, false));
            }
            return true;
        }
        // 1. Toggle de cámara (en TRAINS la 'z' es una letra de aspecto, como en 2D)
        if ((character == 'z' || character == 'Z') && model.getMode() != Model.GameMode.TRAINS) {
            cameraController.cycleMode(!model.getLocomotives().isEmpty());
            return true;
        }

        // 2. Resto de caracteres -> view.onChar
        boolean ctrlPressed = Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT);
        boolean altPressed = Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT);
        boolean shiftPressed = Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);

        if (!Character.isISOControl(character)) {
            char lower = Character.toLowerCase(character);
            if (lower == 'h' || lower == 'j' || lower == 'k' || lower == 'l') {
                // Lowercase vim keys move and are handled in keyDown; in TRAINS the shifted letter
                // is a typed aspect letter (Shift+H/J/K/L build locomotives).
                if (!(model.getMode() == Model.GameMode.TRAINS
                        && Character.isUpperCase(character))) {
                    return false; // Already handled in keyDown
                }
            }
            view.onChar(new InputEvent(KeyType.Character, character, ctrlPressed, altPressed,
                    shiftPressed));
            return true;
        }
        return false;
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (!view.isRoutePreviewActive() || button != Input.Buttons.LEFT) {
            return false;
        }
        RoutePreviewSession.State state = view.routePreviewSession().state();
        if (state == RoutePreviewSession.State.PICK_START
                || state == RoutePreviewSession.State.PICK_END) {
            Ray ray = cameraController.getCamera().getPickRay(screenX, screenY);
            Vector3 hit = new Vector3();
            if (Intersector.intersectRayPlane(ray, GROUND, hit)) {
                model.getCursor()
                        .setPosition(new Point((int) Math.floor(hit.x), (int) Math.floor(hit.z)));
                view.handleRoutePreviewKey(new InputEvent(KeyType.Enter));
            }
        }
        return true;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        return false;
    }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        return false;
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        return false;
    }

    @Override
    public boolean mouseMoved(int screenX, int screenY) {
        return false;
    }

    @Override
    public boolean scrolled(float amountX, float amountY) {
        Stage stage = view.getStage();
        if (stage != null) {
            com.badlogic.gdx.math.Vector2 stageCoords = stage.screenToStageCoordinates(
                    new com.badlogic.gdx.math.Vector2(Gdx.input.getX(), Gdx.input.getY()));
            if (stage.hit(stageCoords.x, stageCoords.y, true) != null) {
                return true; // Bloquear zoom si el ratón está sobre la UI
            }
        }

        cameraController.zoom(amountY);
        return true;
    }

    private InputEvent translateKeyCode(int keycode) {
        switch (keycode) {
            case Input.Keys.H:
                return new InputEvent(KeyType.Character, 'h', false, false, false);
            case Input.Keys.J:
                return new InputEvent(KeyType.Character, 'j', false, false, false);
            case Input.Keys.K:
                return new InputEvent(KeyType.Character, 'k', false, false, false);
            case Input.Keys.L:
                return new InputEvent(KeyType.Character, 'l', false, false, false);
            case Input.Keys.UP:
                return new InputEvent(KeyType.ArrowUp);
            case Input.Keys.DOWN:
                return new InputEvent(KeyType.ArrowDown);
            case Input.Keys.LEFT:
                return new InputEvent(KeyType.ArrowLeft);
            case Input.Keys.RIGHT:
                return new InputEvent(KeyType.ArrowRight);
            case Input.Keys.ENTER:
            case Input.Keys.NUMPAD_ENTER:
                return new InputEvent(KeyType.Enter);
            case Input.Keys.ESCAPE:
                return new InputEvent(KeyType.Escape);
            case Input.Keys.BACKSPACE:
                return new InputEvent(KeyType.Backspace);
            case Input.Keys.FORWARD_DEL:
                return new InputEvent(KeyType.Delete);
            case Input.Keys.HOME:
                return new InputEvent(KeyType.Home);
            case Input.Keys.END:
                return new InputEvent(KeyType.End);
            case Input.Keys.PAGE_UP:
                return new InputEvent(KeyType.PageUp);
            case Input.Keys.PAGE_DOWN:
                return new InputEvent(KeyType.PageDown);
            case Input.Keys.INSERT:
                return new InputEvent(KeyType.Insert);
            case Input.Keys.TAB:
                return new InputEvent(KeyType.Tab);
            case Input.Keys.F1:
                return new InputEvent(KeyType.F1);
            case Input.Keys.F12:
                return new InputEvent(KeyType.F12);
            default:
                return null;
        }
    }

    private InputEvent translateKeyCodeForUp(int keycode) {
        switch (keycode) {
            case Input.Keys.H:
                return new InputEvent(KeyType.Character, 'h', false, false, false);
            case Input.Keys.J:
                return new InputEvent(KeyType.Character, 'j', false, false, false);
            case Input.Keys.K:
                return new InputEvent(KeyType.Character, 'k', false, false, false);
            case Input.Keys.L:
                return new InputEvent(KeyType.Character, 'l', false, false, false);
            case Input.Keys.UP:
                return new InputEvent(KeyType.ArrowUp);
            case Input.Keys.DOWN:
                return new InputEvent(KeyType.ArrowDown);
            case Input.Keys.LEFT:
                return new InputEvent(KeyType.ArrowLeft);
            case Input.Keys.RIGHT:
                return new InputEvent(KeyType.ArrowRight);
            case Input.Keys.CONTROL_LEFT:
            case Input.Keys.CONTROL_RIGHT:
                return new InputEvent(KeyType.Unknown, true, false, false);
            case Input.Keys.SHIFT_LEFT:
            case Input.Keys.SHIFT_RIGHT:
                return new InputEvent(KeyType.Unknown, false, false, true);
            default:
                return null;
        }
    }

    private static boolean isArrowOrVim(int keycode) {
        return switch (keycode) {
            case Input.Keys.UP, Input.Keys.DOWN, Input.Keys.LEFT, Input.Keys.RIGHT, Input.Keys.H,
                    Input.Keys.J, Input.Keys.K, Input.Keys.L ->
                true;
            default -> false;
        };
    }

    void stopMapInput() {
        pressedKeys.clear();
        trackMaker.onKeyUp(new InputEvent(KeyType.Unknown));
    }

    public void onChar(InputEvent stroke) {
        if (view.isRoutePreviewActive()) {
            KeyType key = getEffectiveKeyType(stroke);
            if (key == KeyType.ArrowUp || key == KeyType.ArrowDown || key == KeyType.ArrowLeft
                    || key == KeyType.ArrowRight) {
                if (stroke.isAltDown()) {
                    adjustCamera(key);
                } else if (view.routePreviewSession()
                        .state() != RoutePreviewSession.State.PLANNING) {
                    // Modifiers normally lay or erase track. Preview navigation is read-only.
                    trackMaker.onChar(new InputEvent(key));
                }
            } else {
                view.handleRoutePreviewKey(stroke);
            }
            return;
        }
        // Global shortcuts run before mode dispatch. Drive only exempts the driving controls.
        boolean constructionLocked = view.isConstructionActive();
        if (model.getMode() == Model.GameMode.COMMAND) {
            if (stroke.getKeyType() == KeyType.Escape) {
                leaveCommandMode();
                return;
            } else if (constructionLocked) {
                return;
            } else if (stroke.getKeyType() == KeyType.Enter) {
                String cmd = model.getCommandText().trim();
                if (cmd.isEmpty()) {
                    leaveCommandMode();
                    return;
                }
                view.getCommandHistory().remember(cmd);
                executeConsoleCommand(model.getCommandText());
                return;
            } else if (stroke.getKeyType() == KeyType.Backspace) {
                String t = model.getCommandText();
                if (t.length() > 0) {
                    model.setCommandText(t.substring(0, t.length() - 1));
                    model.setCommandError("");
                    model.setCommandNotice("");
                }
                return;
            } else if (stroke.getKeyType() == KeyType.Character) {
                Character c = stroke.getCharacter();
                if (c != null && !stroke.isCtrlDown() && !stroke.isAltDown()) {
                    model.setCommandText(model.getCommandText() + c);
                    model.setCommandError("");
                    model.setCommandNotice("");
                }
                return;
            } else if (stroke.getKeyType() == KeyType.ArrowUp) {
                String text = view.getCommandHistory().up();
                if (text != null) {
                    model.setCommandText(text);
                    model.setCommandError("");
                    model.setCommandNotice("");
                }
                return;
            } else if (stroke.getKeyType() == KeyType.ArrowDown) {
                String text = view.getCommandHistory().down();
                if (text != null) {
                    model.setCommandText(text);
                    model.setCommandError("");
                    model.setCommandNotice("");
                }
                return;
            }
            return; // Ignore other keys in COMMAND mode
        }

        // '.' -> repeat the last console command (only outside COMMAND/PROGRAM to avoid stealing
        // a literal '.' typed while editing a program).
        if (getEffectiveKeyType(stroke) == KeyType.Character && stroke.getCharacter() != null
                && stroke.getCharacter() == '.' && model.getMode() != Model.GameMode.PROGRAM
                && !constructionLocked) {
            String last = view.getCommandHistory().last();
            if (last != null) {
                executeConsoleCommand(last);
            }
            return;
        }

        // 'b' opens the Planning window in the map modes, like the 2D planned-works key and the
        // B:Planning menu entry.
        if (getEffectiveKeyType(stroke) == KeyType.Character && stroke.getCharacter() != null
                && (stroke.getCharacter() == 'b' || stroke.getCharacter() == 'B')
                && !stroke.isCtrlDown() && !stroke.isAltDown()
                && (model.getMode() == Model.GameMode.RAILS
                        || model.getMode() == Model.GameMode.MENU)) {
            // Planning is a transient mode, like the 2D list: the window closes back to the map.
            model.setMode(Model.GameMode.PLANNED_WORKS);
            view.showPlanningWindow();
            return;
        }

        // Shift+X toggles experiment mode (live sandbox with in-memory snapshot/restore). Not in
        // TRAINS: there the letter is a locomotive aspect, like in the 2D terminal.
        if (getEffectiveKeyType(stroke) == KeyType.Character && stroke.getCharacter() != null
                && stroke.getCharacter() == 'X' && !stroke.isCtrlDown() && !stroke.isAltDown()
                && !constructionLocked && model.getMode() != Model.GameMode.PROGRAM
                && model.getMode() != Model.GameMode.TRAINS) {
            view.toggleExperimentMode();
            return;
        }

        // Shift+R toggles the Record/edit mode (freeze + instant build + undo/redo + journal).
        // Not in TRAINS, where 'R' builds the locomotive with aspect R.
        if (getEffectiveKeyType(stroke) == KeyType.Character && stroke.getCharacter() != null
                && stroke.getCharacter() == 'R' && !stroke.isCtrlDown() && !stroke.isAltDown()
                && !constructionLocked && model.getMode() != Model.GameMode.PROGRAM
                && model.getMode() != Model.GameMode.TRAINS) {
            togglePauseEditing();
            return;
        }

        if (getEffectiveKeyType(stroke) == KeyType.Character && stroke.getCharacter() != null
                && stroke.getCharacter() == ':') {
            if (constructionLocked) {
                return;
            }
            if (model.getMode() != Model.GameMode.PROGRAM) {
                model.setMode(Model.GameMode.COMMAND);
                model.setCommandText("");
                model.setCommandError("");
                model.setCommandNotice("");
                view.getCommandHistory().resetToNew();
                return;
            }
        }

        if (stroke.getKeyType() == KeyType.F1) {
            log.info("\n" + model.getRailwayGraphReport());
            return;
        }

        // Tab cycles the HUD panel (full / compact / hidden), like the 2D terminal's help levels.
        // Not in PROGRAM, where the IDE uses Tab.
        if (getEffectiveKeyType(stroke) == KeyType.Tab
                && model.getMode() != Model.GameMode.PROGRAM) {
            view.cycleHelpLevel();
            return;
        }

        // Global Camera Zoom/Rotation (Alt + Arrows)
        if (stroke.isAltDown() && adjustCamera(getEffectiveKeyType(stroke))) {
            return;
        }

        // Global Enter to Menu (matches TerminalPresenter)
        if (getEffectiveKeyType(stroke) == KeyType.Enter) {
            if (model.getMode() == Model.GameMode.LINK
                    || model.getMode() == Model.GameMode.UNLINK) {
                model.setMode(model.getPreviousMode());
                return;
            } else if (model.getMode() != Model.GameMode.DRIVE) {
                lastCreatedLoco = null;
                // Finishing a train returns to the editing mode, not the empty main menu.
                model.setMode(model.getMode() == Model.GameMode.TRAINS ? Model.GameMode.RAILS
                        : Model.GameMode.MENU);
                return;
            }
        }

        // Mode Switching Shortcuts
        if (getEffectiveKeyType(stroke) == KeyType.Character && stroke.getCharacter() != ' ') {
            if (model.getMode() != Model.GameMode.TRAINS && model.getMode() != Model.GameMode.ADD) {
                switch (stroke.getCharacter()) {
                    case 'a':
                        model.setMode(Model.GameMode.ADD);
                        return;
                    case 'r':
                        model.setMode(Model.GameMode.RAILS);
                        return;
                    case 'd':
                        if (!model.getLocomotives().isEmpty()) {
                            model.setMode(Model.GameMode.DRIVE);
                        }
                        return;
                    case 'f':
                        if (!model.getForks().isEmpty()) {
                            model.setMode(Model.GameMode.FORKS);
                        }
                        return;
                    case 'g':
                        if (!model.getSpeedSignals().isEmpty())
                            model.setMode(Model.GameMode.SPEED_SIGNALS);
                        return;
                    case 's':
                        if (!model.getSemaphores().isEmpty())
                            model.setMode(Model.GameMode.SEMAPHORES);
                        return;
                    case 't':
                        if (model.getCursorRailTrack() != null) {
                            lastCreatedLoco = null;
                            model.setMode(Model.GameMode.TRAINS);
                        }
                        return;
                    case 'c':
                        if (!constructionLocked && model.canEnterLinkMode()) {
                            model.setMode(Model.GameMode.LINK);
                            if (model.getSelectedLocomotive() != null
                                    && model.getSelectedLocomotive().getTrain() != null) {
                                Train train = model.getSelectedLocomotive().getTrain();
                                train.getTrainCouplingManager().resetLinkState(train);
                            }
                        }
                        return;
                    case 'u':
                        // While pause-editing is on (undo history active), 'u' = undo (vim-like).
                        // Ctrl+Z is avoided because several window managers/toolkits intercept it.
                        if (!constructionLocked && model.isSimulationPaused()) {
                            view.undo(1);
                            return;
                        }
                        if (!constructionLocked && model.canEnterUnlinkMode()) {
                            model.setMode(Model.GameMode.UNLINK);
                            if (model.getSelectedLocomotive() != null
                                    && model.getSelectedLocomotive().getTrain() != null) {
                                Train train = model.getSelectedLocomotive().getTrain();
                                train.getTrainCouplingManager().resetUnlinkState(train);
                            }
                        }
                        return;
                    case 'e':
                        if (!model.getSensors().isEmpty()) {
                            model.setMode(Model.GameMode.SENSORS);
                        }
                        return;
                    case 'n':
                        if (!model.getStations().isEmpty()) {
                            model.setMode(Model.GameMode.STATIONS);
                        }
                        return;
                    case 'p':
                        if (constructionLocked) {
                            return;
                        }
                        model.setMode(Model.GameMode.PROGRAM);
                        view.onGameModeSelected(Model.GameMode.PROGRAM);
                        return;
                    case 'o':
                        handleSnapCursor();
                        return;
                }
            }
        }

        // Esc opens the File menu in the normal modes (COMMAND cancels above; ADD goes back below;
        // PROGRAM is the modal editor, which handles Esc itself). Quit lives inside the menu.
        if (stroke.getKeyType() == KeyType.Escape && model.getMode() != Model.GameMode.ADD
                && model.getMode() != Model.GameMode.PROGRAM) {
            view.showFileMenu();
            return;
        }

        if (constructionLocked) {
            if (model.getMode() == Model.GameMode.DRIVE) {
                handleDriveInput(stroke);
            } else if (model.getMode() == Model.GameMode.ADD
                    && stroke.getKeyType() == KeyType.Escape) {
                handleAddInput(stroke);
            } else if (isConstructionMovement(stroke)) {
                trackMaker.onChar(stroke);
            }
            return;
        }

        switch (model.getMode()) {
            case MENU:
                if (stroke.getKeyType() == KeyType.ArrowUp
                        || stroke.getKeyType() == KeyType.ArrowDown
                        || stroke.getKeyType() == KeyType.ArrowLeft
                        || stroke.getKeyType() == KeyType.ArrowRight) {
                    trackMaker.onChar(stroke);
                } else if (stroke.getKeyType() == KeyType.Character) {
                    Character c = stroke.getCharacter();
                    if (c != null && (c == 'h' || c == 'j' || c == 'k' || c == 'l' || c == 'H'
                            || c == 'J' || c == 'K' || c == 'L')) {
                        trackMaker.onChar(stroke);
                    }
                }
                break;
            case ADD:
                handleAddInput(stroke);
                break;
            case RAILS:
                trackMaker.onChar(stroke);
                break;
            case DRIVE:
                handleDriveInput(stroke);
                break;
            case PROGRAM:
                handleProgramInput(stroke);
                break;
            case LINK:
                handleLinkInput(stroke);
                break;
            case UNLINK:
                handleUnlinkInput(stroke);
                break;
            case FORKS:
                handleForkInput(stroke);
                break;
            case SEMAPHORES:
                handleSemaphoreInput(stroke);
                break;
            case SENSORS:
                handleSensorsInput(stroke);
                break;
            case SPEED_SIGNALS:
                handleSpeedSignalsInput(stroke);
                break;
            case STATIONS:
                handleStationInput(stroke);
                break;
            case TRAINS:
                handleTrainsInput(stroke);
                break;
            default:
                break;
        }
    }

    private boolean adjustCamera(KeyType key) {
        switch (key) {
            case ArrowLeft -> cameraController.rotateOrbit(-15f);
            case ArrowRight -> cameraController.rotateOrbit(15f);
            case ArrowUp -> cameraController.zoomStep(-1f);
            case ArrowDown -> cameraController.zoomStep(1f);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void togglePauseEditing() {
        if (view.getExperimentSession().isActive()) {
            log.info("Experiment ON: press X to exit and restore before pausing");
            return;
        }
        boolean paused = !model.isPauseEditing();
        model.setPauseEditing(paused);
        view.setStatusBarText(
                paused ? "Paused editing: ON (world freezes in edit modes; instant build)"
                        : "Paused editing: OFF");
        view.onPauseEditingChanged(paused);
    }

    /**
     * Executes a console command typed in COMMAND mode (':'): captures the cursor prefix before
     * running (so an undo replay is self-positioned and deterministic), wires the undo/redo DSL
     * callbacks, and auto-captures the successful edit into the paused-editing history exactly like
     * the terminal presenter's funnel.
     */
    private void executeConsoleCommand(String cmd) {
        log.info("Execute command: " + cmd);
        boolean fromConsole = model.getMode() == Model.GameMode.COMMAND;
        Model.GameMode returnMode = model.getPreviousMode();
        String prefix = cursorPrefix();
        String error = letrain.command.PlayerCommandExecutor.execute(cmd, model,
                file -> view.onSaveGame(file), file -> view.onLoadGame(file),
                new letrain.command.TurtleBuilder(model, trackMaker),
                (title, msg) -> view.showMessage(title, msg), () -> view.onExitGame(),
                steps -> view.undo(steps), steps -> view.redo(steps),
                file -> view.onExportScenario(file), file -> view.onImportScenario(file),
                () -> view.onNewGame(), false);

        if (error != null) {
            model.setCommandError(letrain.command.SyntaxMessages.shorten(error));
            return;
        }
        // Use the presenter's live model: an undo/redo typed in the console swaps the model out
        // from under this handler (applyModel rebuilds handler + model), so the cleanup and the
        // auto-capture must target the current model, not the stale one this handler was built on.
        letrain.mvp.Model current = view.getModel();
        // Command journal (ADR-020 item 2): record the canonical, self-positioned form so an
        // exported scenario replays at the right place. Same gate as undo, so both stay 1:1.
        letrain.command.CommandJournal journal = current.getCommandJournal();
        if (current.isSimulationPaused() && journal.isRecording()
                && !letrain.command.EditCommandFilter.isNonRecordable(cmd)) {
            journal.record(prefix + cmd);
        }
        // Auto-capture in pause (ADR-020 item 3): while pause-editing freezes the world, every
        // successful editing command is journaled for undo/redo.
        letrain.command.UndoRedoHistory history = view.getUndoRedoHistory();
        if (history != null && current.isSimulationPaused()
                && !letrain.command.EditCommandFilter.isNonRecordable(cmd)) {
            history.record(prefix + cmd);
        }
        if (fromConsole && current.getMode() == Model.GameMode.COMMAND) {
            // D1 contextual channel: with a console notice the command bar stays open so the
            // player can read it (the input is cleared below); a silent success returns to the
            // mode the player was in.
            String notice = current.getCommandNotice();
            if (notice == null || notice.isEmpty()) {
                current.setMode(returnMode);
            }
        } else if (!fromConsole) {
            // The '.' repeat path keeps the old behaviour of landing in RAILS.
            current.setMode(Model.GameMode.RAILS);
            String notice = current.getCommandNotice();
            if (notice != null && !notice.isEmpty()) {
                // Outside COMMAND mode no command bar is painted: surface the notice in the
                // status bar.
                view.setStatusBarText(notice);
            }
        }
        current.setCommandText("");
        current.setCommandError("");
        if (view.getCameraController() != null) {
            view.getCameraController().forceSnap();
        }
    }

    /**
     * Leaving the console (Esc or an empty Enter) returns to the mode the player was in before
     * opening it, instead of always landing in RAILS.
     */
    private void leaveCommandMode() {
        model.setMode(model.getPreviousMode());
        model.setCommandText("");
        model.setCommandError("");
        model.setCommandNotice("");
    }

    /** Absolute cursor prefix: {@code "go x,y; face d; "} from the current cursor state. */
    private String cursorPrefix() {
        letrain.map.Point pos = model.getCursor().getPosition();
        return "go " + pos.getX() + "," + pos.getY() + "; face "
                + model.getCursor().getDir().name().toLowerCase() + "; ";
    }

    /**
     * Records a keyboard state toggle (signal invert/mode/limit) as a canonical, self-positioned
     * DSL command into the journal and the undo history, exactly like the console funnel. Only
     * while the world is frozen in edit mode, so undo and the exported scenario stay 1:1 with the
     * edits.
     */
    private void recordKeyboardEdit(String action) {
        letrain.mvp.Model current = view.getModel();
        if (current == null || !current.isSimulationPaused()) {
            return;
        }
        String text = cursorPrefix() + action + ";";
        letrain.command.CommandJournal journal = current.getCommandJournal();
        if (journal != null && journal.isRecording()) {
            journal.recordCoalescing(text);
        }
        letrain.command.UndoRedoHistory history = view.getUndoRedoHistory();
        if (history != null) {
            history.recordCoalescing(text);
        }
    }

    public void onKeyUp(InputEvent stroke) {
        if (model.getMode() == Model.GameMode.RAILS) {
            trackMaker.onKeyUp(stroke);
        }
    }

    private void handleSnapCursor() {
        Point targetPos = null;
        switch (model.getMode()) {
            case DRIVE:
            case LINK:
            case UNLINK:
                if (model.getSelectedLocomotive() != null) {
                    targetPos = model.getSelectedLocomotive().getPosition();
                }
                break;
            case FORKS:
                if (model.getSelectedFork() != null) {
                    targetPos = model.getSelectedFork().getPosition();
                }
                break;
            case SEMAPHORES:
                if (model.getSelectedSemaphore() != null) {
                    targetPos = model.getSelectedSemaphore().getPosition();
                }
                break;
            case SENSORS:
                if (model.getSelectedSensor() != null) {
                    targetPos = model.getSelectedSensor().getPosition();
                }
                break;
            case SPEED_SIGNALS:
                if (model.getSelectedSpeedSignal() != null) {
                    targetPos = model.getSelectedSpeedSignal().getPosition();
                }
                break;
            case STATIONS:
                if (model.getSelectedStation() != null) {
                    targetPos = model.getSelectedStation().getPosition();
                }
                break;
            default:
                break;
        }

        if (targetPos != null) {
            model.getCursor().setPosition(targetPos);
        }
    }


    /** Movement/quantifiers that cannot build, erase or edit infrastructure. */
    private static boolean isConstructionMovement(InputEvent stroke) {
        if (stroke.isCtrlDown() || stroke.isAltDown() || stroke.isShiftDown()) {
            return false;
        }
        switch (stroke.getKeyType()) {
            case ArrowUp:
            case ArrowDown:
            case ArrowLeft:
            case ArrowRight:
            case PageUp:
            case PageDown:
                return true;
            case Character:
                Character c = stroke.getCharacter();
                if (c == null) {
                    return false;
                }
                // RailTrackMaker treats uppercase vim letters as Shift even without a modifier.
                return c == 'h' || c == 'j' || c == 'k' || c == 'l' || c == ' '
                        || Character.isDigit(c);
            default:
                return false;
        }
    }

    private KeyType getEffectiveKeyType(InputEvent event) {
        if (event.getKeyType() == KeyType.Character && event.getCharacter() != null) {
            switch (Character.toLowerCase(event.getCharacter())) {
                case 'k':
                    return KeyType.ArrowUp;
                case 'j':
                    return KeyType.ArrowDown;
                case 'h':
                    return KeyType.ArrowLeft;
                case 'l':
                    return KeyType.ArrowRight;
            }
        }
        return event.getKeyType();
    }

    private boolean tryMoveSelectedWithShift(InputEvent event) {
        if (!event.isShiftDown() && !isShiftedVimMoveKey(event)) {
            return false;
        }
        KeyType keyType = getEffectiveKeyType(event);
        if (keyType == KeyType.ArrowUp) {
            moveSelectedElement(true);
            return true;
        }
        if (keyType == KeyType.ArrowDown) {
            moveSelectedElement(false);
            return true;
        }
        return false;
    }

    private boolean isShiftedVimMoveKey(InputEvent event) {
        Character c = event.getCharacter();
        return c != null && (c == 'K' || c == 'J');
    }

    private Dir selectedElementDir() {
        switch (model.getMode()) {
            case STATIONS:
                Station station = model.getSelectedStation();
                return station != null ? station.getCreationDir() : null;
            case SENSORS:
                Sensor sensor = model.getSelectedSensor();
                return sensor != null ? sensor.getCreationDir() : null;
            case SPEED_SIGNALS:
                SpeedSignal signal = model.getSelectedSpeedSignal();
                return signal != null ? signal.getCreationDir() : null;
            case SEMAPHORES:
                RailSemaphore semaphore = model.getSelectedSemaphore();
                return semaphore != null ? semaphore.getCreationDir() : null;
            default:
                return null;
        }
    }

    private void moveSelectedElement(boolean forward) {
        Track destTrack = null;
        switch (model.getMode()) {
            case STATIONS:
                if (model.getSelectedStation() != null) {
                    Station station = model.getSelectedStation();
                    boolean moved = forward ? model.moveSensorForward(station)
                            : model.moveSensorBackward(station);
                    if (moved) {
                        destTrack = station.getTrack();
                    }
                }
                break;
            case SENSORS:
                if (model.getSelectedSensor() != null) {
                    Sensor sensor = model.getSelectedSensor();
                    boolean moved = forward ? model.moveSensorForward(sensor)
                            : model.moveSensorBackward(sensor);
                    if (moved) {
                        destTrack = sensor.getTrack();
                    }
                }
                break;
            case SPEED_SIGNALS:
                if (model.getSelectedSpeedSignal() != null) {
                    SpeedSignal signal = model.getSelectedSpeedSignal();
                    boolean moved = forward ? model.moveSensorForward(signal)
                            : model.moveSensorBackward(signal);
                    if (moved) {
                        destTrack = signal.getTrack();
                    }
                }
                break;
            case SEMAPHORES:
                RailSemaphore semaphore = model.getSelectedSemaphore();
                if (semaphore != null) {
                    boolean moved = forward ? model.moveSensorForward(semaphore)
                            : model.moveSensorBackward(semaphore);
                    if (moved) {
                        destTrack = semaphore.getTrack();
                    }
                }
                break;
            default:
                return;
        }
        if (destTrack == null) {
            return;
        }
        model.getCursor().setPosition(destTrack.getPosition());
        Dir front = selectedElementDir();
        model.getCursor().setDir(front != null ? front : Dir.E);
    }

    private void handleDriveInput(InputEvent stroke) {
        if (getEffectiveKeyType(stroke) == KeyType.ArrowUp) {
            Locomotive loco = model.getSelectedLocomotive();
            if (loco != null && loco.isEngineOn()
                    && !loco.getTrain().getLogisticsManager().isLoading()) {
                loco.incSpeed();
                // Manual acceleration disengages autopilot
                if (loco.getTrain() != null && loco.getTrain().isAutoMode()) {
                    loco.getTrain().toggleAutoMode();
                }
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.ArrowDown) {
            Locomotive loco = model.getSelectedLocomotive();
            if (loco != null && loco.isEngineOn()
                    && !loco.getTrain().getLogisticsManager().isLoading()) {
                loco.decSpeed();
                if (loco.getTrain() != null && loco.getTrain().isAutoMode()) {
                    loco.getTrain().toggleAutoMode();
                }
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.ArrowLeft) {
            model.selectPrevLocomotive();
        } else if (getEffectiveKeyType(stroke) == KeyType.ArrowRight) {
            model.selectNextLocomotive();
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && stroke.getCharacter() == ' ') {
            if (locomotiveIdAccumulator > 0) {
                model.selectLocomotive(locomotiveIdAccumulator);
                locomotiveIdAccumulator = 0;
                locomotiveInputTimeout = 0;
            }
            if (model.getSelectedLocomotive() != null
                    && model.getSelectedLocomotive().getSpeed() == 0) {
                if (model.getSelectedLocomotive().getTrack() != null) {
                    model.getSelectedLocomotive().toggleReversed();
                }
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && Character.isDigit(stroke.getCharacter())) {
            locomotiveIdAccumulator =
                    locomotiveIdAccumulator * 10 + Character.getNumericValue(stroke.getCharacter());
            model.selectLocomotive(locomotiveIdAccumulator);
            locomotiveInputTimeout = System.currentTimeMillis() + 1000;
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && (stroke.getCharacter() == 'a' || stroke.getCharacter() == 'A')) {
            // Toggle autopilot
            if (model.getSelectedLocomotive() != null) {
                Train t = model.getSelectedLocomotive().getTrain();
                if (t != null) {
                    t.toggleAutoMode();
                }
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.Backspace) {
            locomotiveIdAccumulator = locomotiveIdAccumulator / 10;
            model.selectLocomotive(locomotiveIdAccumulator);
            locomotiveInputTimeout = System.currentTimeMillis() + 1000;
        } else if (getEffectiveKeyType(stroke) == KeyType.Enter) {
            if (model.getSelectedLocomotive() != null
                    && model.getSelectedLocomotive().getSpeed() == 0) {
                Train selectedTrain = model.getSelectedLocomotive().getTrain();
                if (selectedTrain != null) {
                    Station station = selectedTrain.getLogisticsManager().getStationAtTrain();
                    if (station != null) {
                        if (selectedTrain.getLogisticsManager().isLoading()) {
                            selectedTrain.getLogisticsManager().endLoadUnloadProcess();
                        } else {
                            if (station.getRole() == CargoTypes.StationRole.CONSUMER) {
                                if (!selectedTrain.getLogisticsManager()
                                        .getCapableWagons(station, true).isEmpty()) {
                                    selectedTrain.getLogisticsManager().startUnloadProcess(station);
                                    selectedTrain.recordStopAtStation();
                                }
                            } else if (station.getRole() == CargoTypes.StationRole.PRODUCER) {
                                if (!selectedTrain.getLogisticsManager()
                                        .getCapableWagons(station, false).isEmpty()) {
                                    selectedTrain.getLogisticsManager().startLoadProcess(station);
                                    selectedTrain.recordStopAtStation();
                                }
                            }
                        }
                        return;
                    }
                }
            }
            model.setMode(Model.GameMode.MENU);
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && stroke.getCharacter() == 'm') {
            Locomotive loco = model.getSelectedLocomotive();
            if (loco != null) {
                if (!loco.isEngineOn()) {
                    audioController.startEngine(loco);
                } else if (loco.getSpeed() == 0 && loco.getTargetSpeed() == 0) {
                    audioController.stopEngineWithSound(loco.getId(), loco);
                }
            }
        }
    }

    private void handleProgramInput(InputEvent stroke) {}

    private void handleLinkInput(InputEvent stroke) {
        if (getEffectiveKeyType(stroke) == KeyType.ArrowUp) {
            if (model.getSelectedLocomotive() != null
                    && model.getSelectedLocomotive().getTrain() != null) {
                Train train = model.getSelectedLocomotive().getTrain();

                train.getTrainCouplingManager().updateLinkersToJoin(train, true);
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.ArrowDown) {
            if (model.getSelectedLocomotive() != null
                    && model.getSelectedLocomotive().getTrain() != null) {
                Train train = model.getSelectedLocomotive().getTrain();

                train.getTrainCouplingManager().updateLinkersToJoin(train, false);
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.ArrowLeft) {
            if (model.getSelectedLocomotive() != null
                    && model.getSelectedLocomotive().getTrain() != null) {
                Train train = model.getSelectedLocomotive().getTrain();
                if (train.getNumLinkersToJoin() > 0) {
                    train.setNumLinkersToJoin(train.getNumLinkersToJoin() - 1);
                }
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.ArrowRight) {
            if (model.getSelectedLocomotive() != null
                    && model.getSelectedLocomotive().getTrain() != null) {
                Train train = model.getSelectedLocomotive().getTrain();
                if (train.getNumLinkersToJoin() < train.getLinkersToJoin().size()) {
                    train.setNumLinkersToJoin(train.getNumLinkersToJoin() + 1);
                }
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && stroke.getCharacter() == ' ') {
            Locomotive loco = model.getSelectedLocomotive();
            if (loco != null && loco.getTrain() != null) {
                Train train = loco.getTrain();
                if (!train.getLinkersToJoin().isEmpty() && train.getNumLinkersToJoin() > 0) {
                    boolean forward = train.isJoinFront();
                    int count = train.getNumLinkersToJoin();
                    train.getTrainCouplingManager().joinLinkers(train);
                    view.journalEditingCommand("train " + loco.getId() + " couple "
                            + (forward ? "forward" : "backward") + " " + count + ";");
                }
                model.setMode(model.getPreviousMode());
            }
        }
    }

    private void handleUnlinkInput(InputEvent stroke) {
        if (model.getSelectedLocomotive() != null
                && model.getSelectedLocomotive().getTrain() != null) {
            Train train = model.getSelectedLocomotive().getTrain();
            if (getEffectiveKeyType(stroke) == KeyType.ArrowUp) {
                train.getTrainCouplingManager().setFrontDivisionSense(train);
            } else if (getEffectiveKeyType(stroke) == KeyType.ArrowDown) {
                train.getTrainCouplingManager().setBackDivisionSense(train);
            } else if (getEffectiveKeyType(stroke) == KeyType.ArrowLeft) {
                train.getTrainCouplingManager().selectPrevDivisionLink(train);
            } else if (getEffectiveKeyType(stroke) == KeyType.ArrowRight) {
                train.getTrainCouplingManager().selectNextDivisionLink(train);
            } else if (getEffectiveKeyType(stroke) == KeyType.Character
                    && stroke.getCharacter() == ' ') {

                Locomotive loco = model.getSelectedLocomotive();
                boolean forward = train.isDivisionFront() != loco.isReversed();
                int count = train.getNumLinkersToRemove();
                train.getTrainCouplingManager().divideTrain(train, () -> model.nextTrainId());
                if (count > 0) {
                    view.journalEditingCommand("train " + loco.getId() + " uncouple "
                            + (forward ? "forward" : "backward") + " " + count + ";");
                }
                audioController.playOneShot("link",
                        (float) model.getSelectedLocomotive().getPosition().getX(),
                        (float) model.getSelectedLocomotive().getPosition().getY());
                model.setMode(model.getPreviousMode());
            }
        }
    }

    private void handleForkInput(InputEvent stroke) {
        if (getEffectiveKeyType(stroke) == KeyType.ArrowLeft) {
            model.selectPrevFork();
        } else if (getEffectiveKeyType(stroke) == KeyType.ArrowRight) {
            model.selectNextFork();
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && stroke.getCharacter() == ' ') {
            if (forkIdAccumulator > 0) {
                model.selectFork(forkIdAccumulator);
                forkIdAccumulator = 0;
                forkInputTimeout = 0;
            }
            if (model.getSelectedFork() != null) {
                letrain.track.rail.ForkRailTrack fork = model.getSelectedFork();
                boolean wasAlternative = fork.isUsingAlternativeRoute();
                fork.flipRoute();
                if (fork.isUsingAlternativeRoute() != wasAlternative) {
                    view.journalEditingCommand("fork " + fork.getId() + " set "
                            + (fork.isUsingAlternativeRoute() ? "curved" : "straight") + ";");
                }
                audioController.playOneShot("fork",
                        (float) model.getSelectedFork().getPosition().getX(),
                        (float) model.getSelectedFork().getPosition().getY());
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && Character.isDigit(stroke.getCharacter())) {
            forkIdAccumulator =
                    forkIdAccumulator * 10 + Character.getNumericValue(stroke.getCharacter());
            model.selectFork(forkIdAccumulator);
            forkInputTimeout = System.currentTimeMillis() + 1000;
        } else if (getEffectiveKeyType(stroke) == KeyType.Backspace) {
            forkIdAccumulator = forkIdAccumulator / 10;
            model.selectFork(forkIdAccumulator);
            forkInputTimeout = System.currentTimeMillis() + 1000;
        }
    }

    private void handleSpeedSignalsInput(InputEvent stroke) {
        if (tryMoveSelectedWithShift(stroke)) {
            return;
        }
        switch (getEffectiveKeyType(stroke)) {
            case Backspace:
                speedSignalId = speedSignalId / 10;
                model.selectSpeedSignal(speedSignalId);
                break;
            case Character:
                if (stroke.getCharacter() == 'm' || stroke.getCharacter() == 'M') {
                    if (model.getSelectedSpeedSignal() != null) {
                        letrain.track.SpeedSignal sig = model.getSelectedSpeedSignal();
                        sig.setMax(!sig.isMax());
                        recordKeyboardEdit("signal " + sig.getId() + " set mode "
                                + (sig.isMax() ? "max" : "min"));
                    }
                } else if (stroke.getCharacter() == ' ') {
                    if (speedSignalId > 0) {
                        model.selectSpeedSignal(speedSignalId);
                        speedSignalId = 0;
                    }
                    if (model.getSelectedSpeedSignal() != null) {
                        letrain.track.SpeedSignal sig = model.getSelectedSpeedSignal();
                        sig.setCreationDir(sig.getCreationDir().inverse());
                        recordKeyboardEdit("signal " + sig.getId() + " invert");
                        cameraController.forceSnap();
                    }
                } else if (stroke.getCharacter() >= '0' && stroke.getCharacter() <= '9') {
                    if (model.getSelectedSpeedSignal() != null) {
                        int val = stroke.getCharacter() - '0';
                        if (val == 0) {
                            val = 10;
                        }
                        model.getSelectedSpeedSignal().setLimit(val);
                        recordKeyboardEdit("signal " + model.getSelectedSpeedSignal().getId()
                                + " set limit " + val);
                    } else {
                        speedSignalId = speedSignalId * 10 + (stroke.getCharacter() - '0');
                    }
                }
                break;
            case ArrowLeft:
                model.selectPrevSpeedSignal();
                break;
            case ArrowRight:
                model.selectNextSpeedSignal();
                break;
            case ArrowUp:
                if (model.getSelectedSpeedSignal() != null) {
                    int l = model.getSelectedSpeedSignal().getLimit();
                    if (l < 10) {
                        model.getSelectedSpeedSignal().setLimit(l + 1);
                        recordKeyboardEdit("signal " + model.getSelectedSpeedSignal().getId()
                                + " set limit " + (l + 1));
                    }
                }
                break;
            case ArrowDown:
                if (model.getSelectedSpeedSignal() != null) {
                    int l = model.getSelectedSpeedSignal().getLimit();
                    if (l > 1) {
                        model.getSelectedSpeedSignal().setLimit(l - 1);
                        recordKeyboardEdit("signal " + model.getSelectedSpeedSignal().getId()
                                + " set limit " + (l - 1));
                    }
                }
                break;
            default:
                break;
        }
    }


    private long sensorInputTimeout = 0;
    private int sensorIdAccumulator = 0;

    private void handleSensorsInput(InputEvent stroke) {
        if (tryMoveSelectedWithShift(stroke)) {
            return;
        }
        if (getEffectiveKeyType(stroke) == KeyType.ArrowLeft) {
            model.selectPrevSensor();
        } else if (getEffectiveKeyType(stroke) == KeyType.ArrowRight) {
            model.selectNextSensor();
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && Character.isDigit(stroke.getCharacter())) {
            sensorIdAccumulator =
                    sensorIdAccumulator * 10 + Character.getNumericValue(stroke.getCharacter());
            model.selectSensor(sensorIdAccumulator);
            sensorInputTimeout = System.currentTimeMillis() + 1000;
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && stroke.getCharacter() == ' ') {
            if (sensorIdAccumulator > 0) {
                model.selectSensor(sensorIdAccumulator);
                sensorIdAccumulator = 0;
                sensorInputTimeout = 0;
            }
            if (model.getSelectedSensor() != null) {
                letrain.track.Sensor sensor = model.getSelectedSensor();
                sensor.setCreationDir(sensor.getCreationDir().inverse());
                view.journalEditingCommand("sensor " + sensor.getId() + " invert;");
            }
        }
    }

    private void handleSemaphoreInput(InputEvent stroke) {
        if (tryMoveSelectedWithShift(stroke)) {
            return;
        }
        if (getEffectiveKeyType(stroke) == KeyType.ArrowLeft) {
            model.selectPrevSemaphore();
        } else if (getEffectiveKeyType(stroke) == KeyType.ArrowRight) {
            model.selectNextSemaphore();
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && (stroke.getCharacter() == 'm' || stroke.getCharacter() == 'M')) {
            RailSemaphore s = model.getSelectedSemaphore();
            if (s != null) {
                s.setOpen(!s.isOpen());
                audioController.playOneShot("construction", (float) s.getPosition().getX(),
                        (float) s.getPosition().getY());
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && stroke.getCharacter() == ' ') {
            if (semaphoreIdAccumulator > 0) {
                model.selectSemaphore(semaphoreIdAccumulator);
                semaphoreIdAccumulator = 0;
                semaphoreInputTimeout = 0;
            }
            RailSemaphore s = model.getSelectedSemaphore();
            if (s != null && s.getCreationDir() != null) {
                s.setCreationDir(s.getCreationDir().inverse());
                view.journalEditingCommand("semaphore " + s.getId() + " invert;");
                if (cameraController != null) {
                    cameraController.forceSnap();
                }
            }

        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && Character.isDigit(stroke.getCharacter())) {
            semaphoreIdAccumulator =
                    semaphoreIdAccumulator * 10 + Character.getNumericValue(stroke.getCharacter());
            model.selectSemaphore(semaphoreIdAccumulator);
            semaphoreInputTimeout = System.currentTimeMillis() + 1000;
        } else if (getEffectiveKeyType(stroke) == KeyType.Backspace) {
            semaphoreIdAccumulator = semaphoreIdAccumulator / 10;
            model.selectSemaphore(semaphoreIdAccumulator);
            semaphoreInputTimeout = System.currentTimeMillis() + 1000;
        }
    }

    private void handleStationInput(InputEvent stroke) {
        if (tryMoveSelectedWithShift(stroke)) {
            return;
        }
        if (getEffectiveKeyType(stroke) == KeyType.ArrowLeft) {
            model.selectPrevStation();
        } else if (getEffectiveKeyType(stroke) == KeyType.ArrowRight) {
            model.selectNextStation();
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && stroke.getCharacter() == ' ') {
            if (stationIdAccumulator > 0) {
                model.selectStation(stationIdAccumulator);
                stationIdAccumulator = 0;
                stationInputTimeout = 0;
            }
            if (model.getSelectedStation() != null
                    && model.getSelectedStation().getTrack() != null) {
                Linker linker = model.getSelectedStation().getTrack().getLinker();
                Station station = model.getSelectedStation();
                if (linker != null && linker.getTrain() != null) {
                    Train train = linker.getTrain();
                    train.getLogisticsManager().performIndustrialAction(station);
                } else if (station.getCreationDir() != null) {
                    station.flipOrientation();
                    view.journalEditingCommand("station " + station.getId() + " invert;");
                    if (cameraController != null) {
                        cameraController.forceSnap();
                    }
                }
            }
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && Character.isDigit(stroke.getCharacter())) {
            stationIdAccumulator =
                    stationIdAccumulator * 10 + Character.getNumericValue(stroke.getCharacter());
            model.selectStation(stationIdAccumulator);
            stationInputTimeout = System.currentTimeMillis() + 1000;
        } else if (getEffectiveKeyType(stroke) == KeyType.Backspace) {
            stationIdAccumulator = stationIdAccumulator / 10;
            model.selectStation(stationIdAccumulator);
            stationInputTimeout = System.currentTimeMillis() + 1000;
        } else if (getEffectiveKeyType(stroke) == KeyType.Character
                && stroke.getCharacter() == '-') {
            Station station = model.getSelectedStation();
            if (station != null) {
                for (Locomotive loco : model.getLocomotives()) {
                    if (loco.getTrain() != null
                            && loco.getTrain().getStationId() == station.getId()) {
                        Train train = loco.getTrain();
                        boolean isLoading = !loco.getTrain().getLogisticsManager().isLoading();
                        train.getLogisticsManager().setLoading(isLoading);
                    }
                }
            }
        }
    }


    private void handleAddInput(InputEvent stroke) {
        if (stroke.getKeyType() == KeyType.Escape) {
            model.setMode(model.getPreviousMode());
            return;
        }
        if (stroke.getKeyType() == KeyType.Character) {
            Character c = stroke.getCharacter();
            if (c != null) {
                switch (Character.toLowerCase(c)) {
                    case 'n':
                        trackMaker.onChar(new InputEvent(KeyType.End, null, false, false, false));
                        model.setMode(model.getPreviousMode());
                        break;
                    case 'e':
                        trackMaker
                                .onChar(new InputEvent(KeyType.Insert, null, false, false, false));
                        model.setMode(model.getPreviousMode());
                        break;
                    case 's':
                        trackMaker.onChar(new InputEvent(KeyType.Home, null, false, false, false));
                        model.setMode(model.getPreviousMode());
                        break;
                    case 'g':
                        trackMaker
                                .onChar(new InputEvent(KeyType.Delete, null, false, false, false));
                        model.setMode(model.getPreviousMode());
                        break;
                    default:
                        break;
                }
            }
        }
    }

    private void handleTrainsInput(InputEvent stroke) {
        if (stroke.getKeyType() == KeyType.Character) {
            char c = stroke.getCharacter();
            if (stroke.isShiftDown() && Character.isLetter(c)) {
                // Some layouts report the unshifted character: Shift means the uppercase aspect.
                c = Character.toUpperCase(c);
            }
            if (Character.isDigit(c)) {
                if (lastCreatedLoco != null) {
                    int colorIdx = c - '0';
                    lastCreatedLoco.setColor(
                            Locomotive.COLOR_PALETTE[colorIdx % Locomotive.COLOR_PALETTE.length]);
                    return;
                }
                if (c == '1') {
                    model.setSelectedWagonType(CargoTypes.GOLD);
                    view.updateHUD();
                } else if (c == '2') {
                    model.setSelectedWagonType(CargoTypes.COAL);
                    view.updateHUD();
                } else if (c == '3') {
                    model.setSelectedWagonType(CargoTypes.RUBY);
                    view.updateHUD();
                }
            } else {
                createVehicle(c);
            }
        } else if (stroke.getKeyType() == KeyType.Backspace) {
            deleteVehicle();
        }
    }

    private void createVehicle(char c) {
        RailTrack track = model.getCursorRailTrack();
        if (track == null || track.getLinker() != null) {
            return;
        }

        Dir cursorDir = model.getCursor().getDir();
        String prefix = cursorPrefix();

        if (Character.isUpperCase(c)) {
            int locoId = model.peekNextLocomotiveId();
            Locomotive locomotive = new Locomotive(locoId, "" + c);
            int trainId = model.peekNextTrainId();
            Train train = new Train(trainId);
            train.pushBack(locomotive);
            train.setDirectorLinker(locomotive);

            track.enterLinkerFromDir(cursorDir.inverse(), locomotive);

            if (locomotive.getDir() == null) {
                track.removeLinker();
                return;
            }

            model.nextLocomotiveId();
            model.nextTrainId();
            model.addLocomotive(locomotive);
            model.selectLocomotive(locoId);

            train.getSafetyManager().claimOccupiedSegments();
            cursorDir = locomotive.getDir();
            lastCreatedLoco = locomotive;
            view.journalEditingCommand(prefix + "new locomotive " + c + " "
                    + locomotive.getColor().toLowerCase() + ";");
        } else {
            Wagon wagon = new Wagon("" + c);
            wagon.setExclusiveCargoType(model.getSelectedWagonType());

            track.enterLinkerFromDir(cursorDir.inverse(), wagon);

            if (wagon.getDir() == null) {
                track.removeLinker();
                return;
            }

            model.addWagon(wagon);

            if (wagon.getTrain() != null) {
                wagon.getTrain().getSafetyManager().claimOccupiedSegments();
            }
            cursorDir = wagon.getDir();
            lastCreatedLoco = null;
            String cargoToken = wagon.getExclusiveCargoType() == null
                    || wagon.getExclusiveCargoType() == CargoTypes.NONE ? ""
                            : " " + wagon.getExclusiveCargoType().name().toLowerCase();
            view.journalEditingCommand(prefix + "new wagon " + c + cargoToken + ";");
        }
        model.getCursor().setDir(cursorDir);
        model.getCursor().getPosition().move(cursorDir);
    }

    private void deleteVehicle() {
        Dir cursorDir = model.getCursor().getDir();
        model.getCursor().getPosition().move(cursorDir.inverse());

        RailTrack track = model.getCursorRailTrack();
        if (track != null && track.getLinker() != null) {
            Linker linker = track.getLinker();
            if (linker instanceof Locomotive) {
                model.removeLocomotive((Locomotive) linker);
                if (lastCreatedLoco == linker) {
                    lastCreatedLoco = null;
                }
            } else if (linker instanceof Wagon) {
                model.removeWagon((Wagon) linker);
            }
            track.removeLinker();

            Dir entryDir = track.getRouter().getDir(cursorDir);
            if (entryDir != null) {
                model.getCursor().setDir(entryDir.inverse());
            }
        } else {
            model.getCursor().getPosition().move(cursorDir);
        }
    }
}
