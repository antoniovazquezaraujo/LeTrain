package letrain.mvp.impl.graphic;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute;
import com.badlogic.gdx.graphics.g3d.environment.DirectionalLight;
import com.badlogic.gdx.graphics.g3d.utils.ModelBuilder;
import com.badlogic.gdx.scenes.scene2d.Stage;
import letrain.command.ScenarioReplay;
import letrain.command.ScenarioService;
import letrain.construction.ConstructionCompanyCatalog;
import letrain.construction.ConstructionProgress;
import letrain.construction.ConstructionService;
import letrain.construction.PlannedWork;
import letrain.construction.PlannedWorkDrafts;
import letrain.construction.RailBuildability;
import letrain.construction.RailTrackMaterializer;
import letrain.construction.RouteConstructionJob;
import letrain.construction.RouteConstructionQueue;
import letrain.construction.WorkQuote;
import letrain.mvp.input.InputEvent;
import letrain.mvp.input.KeyType;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import letrain.map.Point;
import letrain.planner.RoutePlan;
import letrain.planner.RoutePlanner;
import letrain.planner.RoutePreviewSession;
import letrain.mvp.Model.GameMode;
import letrain.mvp.Model.GameModeMenuOption;
import letrain.mvp.StarterScenario;
import letrain.palette.VisualPalette;
import letrain.mvp.impl.GameSaveService;
import letrain.mvp.impl.RailTrackMaker;
import letrain.mvp.impl.SimulationController;
import letrain.game.audio.SoundscapeAmbience;
import letrain.utils.FontManager;
import letrain.utils.ValidationUtils;
import letrain.vehicle.rail.CoreTrainEventListener;
import letrain.vehicle.rail.impl.Locomotive;
import letrain.vehicle.rail.impl.Train;
import letrain.visitor.gdx3d.Gdx3DResourceContext;
import letrain.visitor.gdx3d.Gdx3DRenderer;
import letrain.visitor.gdx3d.HeadlightGlowRenderer;
import letrain.visitor.gdx3d.HeadlightGlows;
import letrain.visitor.gdx3d.Headlights;
import letrain.visitor.gdx3d.TailLamps;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GraphicPresenter extends ApplicationAdapter
        implements letrain.mvp.View, letrain.mvp.Presenter, CoreTrainEventListener {
    private static final Logger log = LoggerFactory.getLogger(GraphicPresenter.class);
    private static final String DEFAULT_SAVEGAME_FILENAME = "savegame.json";
    private static final String DEFAULT_SCENARIO_FILENAME = "scenario.ltr";
    private com.badlogic.gdx.graphics.PerspectiveCamera cam;
    private ModelBatch modelBatch;
    private ModelBuilder modelBuilder;
    private com.badlogic.gdx.graphics.g3d.decals.DecalBatch decalBatch;
    private com.badlogic.gdx.graphics.g3d.decals.CameraGroupStrategy cameraGroupStrategy;
    private com.badlogic.gdx.graphics.g3d.decals.CameraGroupStrategy compassCameraGroupStrategy;
    private java.util.Map<Character, com.badlogic.gdx.graphics.g2d.TextureRegion> glyphRegions =
            new java.util.HashMap<>();

    /**
     * Region of a glyph inside its own atlas page. The 128 px font atlas spans several pages and
     * always reading {@code font.getRegion()} (page 0) rendered the wrong characters for every
     * glyph packed on the following pages (bug #603: lowercase wagon aspects showed garbage).
     */
    static com.badlogic.gdx.graphics.g2d.TextureRegion glyphRegion(
            com.badlogic.gdx.graphics.g2d.BitmapFont font,
            com.badlogic.gdx.graphics.g2d.BitmapFont.Glyph glyph) {
        com.badlogic.gdx.graphics.Texture pageTexture =
                font.getRegions().get(glyph.page).getTexture();
        return new com.badlogic.gdx.graphics.g2d.TextureRegion(pageTexture, glyph.u, glyph.v,
                glyph.u2, glyph.v2);
    }

    private com.badlogic.gdx.graphics.g3d.decals.Decal getGlyphDecal(char c) {
        if (!glyphRegions.containsKey(c)) {
            com.badlogic.gdx.graphics.g2d.BitmapFont.Glyph glyph = font.getData().getGlyph(c);
            if (glyph == null) {
                return null;
            }

            com.badlogic.gdx.graphics.g2d.TextureRegion region = glyphRegion(font, glyph);
            region.flip(false, true); // Corregir inversión vertical
            glyphRegions.put(c, region);
        }

        com.badlogic.gdx.graphics.g2d.TextureRegion region = glyphRegions.get(c);
        // Use pooling from resourceContext
        com.badlogic.gdx.graphics.g3d.decals.Decal d =
                renderer.getResourceContext().getDecal(region);
        d.setDimensions(0.5f, 0.5f);
        return d;
    }

    private Environment environment;
    private final VisualPalette palette = new VisualPalette();
    private com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute ambientAttribute;
    private com.badlogic.gdx.graphics.g3d.environment.DirectionalLight sunLight;
    /**
     * Draws the soft ground pools of the nearest locomotive headlights (ADR-022 phase 1e, #690).
     * Replaces the raw {@code PointLight}s, whose per-vertex lighting over the 1x1 ground cells
     * showed up as square patches that traced the cell grid.
     */
    private HeadlightGlowRenderer headlightGlowRenderer;
    private final Color headlightColor = new Color();
    private final Color tailLampColor = new Color();
    // #820: reusable scratch objects for the per-frame decal labels and the glow selection.
    private final com.badlogic.gdx.math.Vector3 labelHorizontal =
            new com.badlogic.gdx.math.Vector3();
    private final com.badlogic.gdx.math.Vector3 labelCharPos = new com.badlogic.gdx.math.Vector3();
    private final com.badlogic.gdx.math.Vector3 labelLookAt = new com.badlogic.gdx.math.Vector3();
    private final java.util.List<Headlights.Source> nearestSources = new java.util.ArrayList<>();
    private com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute tableDiffuse;
    private com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute gridDiffuse;
    private com.badlogic.gdx.graphics.g3d.attributes.ColorAttribute boxDiffuse;
    private final Color skyColor = new Color();
    private final Color voidColor = new Color();

    private letrain.mvp.Model model;
    private Gdx3DRenderer renderer;
    private com.badlogic.gdx.graphics.g3d.Model groundModel;
    private com.badlogic.gdx.graphics.g3d.Model gridModel;
    private com.badlogic.gdx.graphics.g3d.Model boxModel;
    private RailTrackMaker trackMaker;

    private letrain.visitor.gdx3d.Gdx3DResourceContext resourceContext;

    private SpriteBatch spriteBatch;
    private BitmapFont font;

    private Gdx3DHud hud;
    private com.badlogic.gdx.graphics.PerspectiveCamera compassCam;
    private com.badlogic.gdx.graphics.g3d.Model compassModel;
    private com.badlogic.gdx.graphics.g3d.ModelInstance compassInstance;

    // Audio
    private letrain.audio.AudioController audioController;

    /**
     * True while a programmatic replay (scenario import, undo/redo) executes commands. Train-event
     * sounds (link/unlink) are muted then, since the player did not perform those actions.
     */
    private boolean eventSoundsSuppressed = false;

    private SimulationController simulationController;

    /**
     * Shared construction execution state (ADR-037/038). The presenter owns it so the 3D window and
     * the simulation tick drive the same queue. It is recreated on every model swap, since it binds
     * the model's planned works and economy.
     */
    private ConstructionService constructionService;
    private RoutePreviewSession routePreview;
    private int editingWorkId;
    private GameMode previewReturnMode;
    private CameraController.CameraMode previewReturnCamera;
    private boolean focusEnd;

    // Persistence
    private final GameSaveService gameSaveService;

    /**
     * Paused-editing undo/redo session (ADR-020 item 3). Created lazily on the first pause toggle;
     * survives model swaps because it is a field of the presenter, not of the model.
     */
    private letrain.command.UndoRedoHistory undoRedoHistory;

    /**
     * Editing command journal (ADR-020 item 2). Presenter-owned so it survives the model swaps that
     * undo/redo perform (the model field is transient); the model is bound to this instance.
     */
    private final letrain.command.CommandJournal commandJournal =
            new letrain.command.CommandJournal();

    /**
     * Experiment-mode session (ADR-020 item 5): snapshots the world on enter and restores it on
     * exit, so the user can try things in the live simulation without consequences.
     */
    private letrain.command.ExperimentSession experimentSession;

    /**
     * Console (' :') command history. Kept at the presenter so it survives the input-handler
     * recreations an undo/redo performs (each undo rebuilds the handler against the restored
     * model).
     */
    private final CommandHistory commandHistory = new CommandHistory();

    private CameraController cameraController;
    private Gdx3DInputHandler inputHandler;
    private final SoundscapeAmbience ambience;

    /**
     * Title cover (issue #743): shown at startup, any key continues. Kept in the presenter so the
     * key that dismisses the cover is consumed and never reaches the game.
     */
    private boolean coverActive = false;
    private boolean coverEnabled = true;

    /**
     * Interactive boot (D8, #777): mirrors {@link letrain.mvp.impl.terminal.TerminalPresenter}.
     * False while the 3D client sits on the cover/File menu before a game started; New/Load set it
     * true. {@code setCoverEnabled(false)} leaves it true, so a headless/direct-scenario run keeps
     * the world without a boot.
     */
    private boolean gameStarted = true;

    public GraphicPresenter(letrain.mvp.Model model) {
        this(model, null);
    }

    public GraphicPresenter(letrain.mvp.Model model, SoundscapeAmbience ambience) {
        this.model = ValidationUtils.requireNonNull(model, "model");
        wireUserMessageSink();
        this.ambience = ambience;
        this.resourceContext = new letrain.visitor.gdx3d.Gdx3DResourceContext();
        this.renderer = new Gdx3DRenderer(resourceContext);
        this.trackMaker = new RailTrackMaker(this);
        this.audioController = new letrain.audio.AudioController(model);
        this.gameSaveService = new GameSaveService();
        this.cameraController = new CameraController(model);
        this.inputHandler =
                new Gdx3DInputHandler(model, this, cameraController, trackMaker, audioController);
        this.simulationController = new SimulationController(model, audioController, trackMaker);

        // Use the initial cursor position as the center for initial ground loading
        letrain.map.Point startPos = model.getCursor().getPosition();
        model.getGroundMap().renderBlock(startPos.getX() - getCols() / 2,
                startPos.getY() - getRows() / 2, getCols(), getRows());

        // Register as listener for audio events
        model.addCoreTrainEventListener(this);
        model.setCommandJournal(commandJournal);
    }

    public Stage getStage() {
        return hud != null ? hud.getStage() : null;
    }

    @Override
    public int getCols() {
        return 80;
    }

    @Override
    public int getRows() {
        return 24;
    }

    @Override
    public void showMessage(String title, String message) {
        if (hud != null) {
            hud.showMessage(title, message);
        }
    }

    /**
     * Points the model's DSL message sink at the visible message panel (D1). Programs, itineraries
     * and missions then report their problems where the player can see them, not only in the log.
     */
    private void wireUserMessageSink() {
        if (model != null) {
            model.setUserMessageSink((title, message) -> showMessage(title, message));
        }
    }

    @Override
    public void create() {
        resourceContext.init();
        renderer.init();
        headlightGlowRenderer = new HeadlightGlowRenderer();
        headlightGlowRenderer.init();
        modelBatch = new ModelBatch();
        environment = new Environment();
        ambientAttribute = new ColorAttribute(ColorAttribute.AmbientLight, 0.5f, 0.5f, 0.5f, 1f);
        environment.set(ambientAttribute);
        sunLight = new DirectionalLight();
        sunLight.set(0.8f, 0.8f, 0.8f, -1f, -0.8f, -0.2f);
        environment.add(sunLight);

        cam = cameraController.init(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());

        modelBuilder = new ModelBuilder();

        // Suelo de madera o tablero
        tableDiffuse = ColorAttribute.createDiffuse(new Color(0.4f, 0.3f, 0.1f, 1f));
        groundModel = modelBuilder.createRect(-500f, 0, -500f, 500f, 0, -500f, 500f, 0, 500f, -500f,
                0, 500f, 0, 1, 0, new com.badlogic.gdx.graphics.g3d.Material(tableDiffuse),
                Usage.Position | Usage.Normal);

        // Rejilla para orientación (1x1 para coincidir con las celdas)
        modelBuilder.begin();
        gridDiffuse = ColorAttribute.createDiffuse(Color.LIGHT_GRAY);
        com.badlogic.gdx.graphics.g3d.utils.MeshPartBuilder mpb =
                modelBuilder.part("grid", GL20.GL_LINES, Usage.Position | Usage.ColorUnpacked,
                        new com.badlogic.gdx.graphics.g3d.Material(gridDiffuse));
        mpb.setColor(Color.WHITE);
        for (int i = -100; i <= 100; i += 1) {
            mpb.line(i, 0.01f, -100, i, 0.01f, 100);
            mpb.line(-100, 0.01f, i, 100, 0.01f, i);
        }
        gridModel = modelBuilder.end();

        cameraGroupStrategy = new com.badlogic.gdx.graphics.g3d.decals.CameraGroupStrategy(cam);
        decalBatch = new com.badlogic.gdx.graphics.g3d.decals.DecalBatch(cameraGroupStrategy);

        boxDiffuse = ColorAttribute.createDiffuse(Color.FOREST);
        boxModel = modelBuilder.createBox(0.8f, 0.8f, 0.8f,
                new com.badlogic.gdx.graphics.g3d.Material(boxDiffuse),
                Usage.Position | Usage.Normal);

        spriteBatch = new SpriteBatch();
        font = FontManager.loadMonospaceFont(128); // High resolution for 3D Decal
        font.setColor(Color.WHITE);
        font.getData().markupEnabled = true;

        hud = new Gdx3DHud(model, this);
        // 2D parity: start with the full menu/help panel visible (Tab cycles it). The level is
        // kept in the model so both clients share one source of truth.
        model.setHelpLevel(HudHelp.FULL);
        hud.setHelpLevel(model.getHelpLevel());
        createCompassModel();
        updateDayNight();

        InputMultiplexer multiplexer = new InputMultiplexer();
        multiplexer.addProcessor(hud.getStage());
        multiplexer.addProcessor(inputHandler);
        Gdx.input.setInputProcessor(multiplexer);

        // Cover first: the world waits behind the title until the player presses any key.
        // Dismissing the cover enters the interactive boot File menu instead of auto-starting the
        // world (D8).
        if (coverEnabled) {
            gameStarted = false;
            showCover();
        }

        // The app starts fullscreen (no maximize animation), but switch to a normal maximized
        // window
        // right away so the OS/window behaviour (Esc file menu, etc.) is the usual one.
        com.badlogic.gdx.Graphics.DisplayMode dm = Gdx.graphics.getDisplayMode();
        Gdx.graphics.setWindowedMode(dm.width, dm.height);
        if (Gdx.graphics instanceof com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics) {
            ((com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics) Gdx.graphics).getWindow()
                    .maximizeWindow();
        }
    }

    private float stateTime = 0f;

    /** Terrain block (in cells) materialized around the camera target, half the side. */
    private static final int CAMERA_VIEW_RADIUS = 28;

    @Override
    public letrain.audio.AudioController getAudioController() {
        return audioController;
    }

    private com.badlogic.gdx.graphics.g3d.ModelInstance tableInstance;

    /**
     * Skips the title cover. Used by headless runs and direct scenario launches that must land on
     * the world without a splash (issue #743).
     */
    public void setCoverEnabled(boolean enabled) {
        this.coverEnabled = enabled;
    }

    /** True while the title cover is on screen waiting for any key. */
    public boolean isCoverActive() {
        return coverActive;
    }

    /**
     * True once New/Load started a game; the boot File menu disables Save until then (D8, #777).
     */
    @Override
    public boolean hasActiveGame() {
        return gameStarted;
    }

    /** Shows the cover; {@code create()} calls this unless the cover was disabled. */
    public void showCover() {
        coverActive = true;
        if (hud != null) {
            hud.showCover();
        }
    }

    /**
     * Dismisses the cover (any key continues). During the interactive boot (no game yet) it then
     * opens the File menu, exactly like the 2D {@code startupMenuStep} (D8, #777).
     */
    public void dismissCover() {
        endCover();
        if (!gameStarted) {
            showFileMenu();
        }
    }

    /** Ends the title cover without re-entering the boot menu (also used when a game starts). */
    private void endCover() {
        coverActive = false;
        if (hud != null) {
            hud.hideCover();
        }
    }

    @Override
    public void render() {
        // Same frame time for the HUD, the interpolation accumulator and the camera smoothing, so
        // the camera response is identical at 60 and 144 Hz (#820).
        float frameDelta = Gdx.graphics.getDeltaTime();
        if (coverActive) {
            // Title cover: a plain dark frame with the shared title and prompt; the world does not
            // simulate nor render until the player continues.
            Gdx.gl.glViewport(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
            Gdx.gl.glClearColor(0f, 0f, 0f, 1f);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
            if (hud != null) {
                hud.render(frameDelta);
            }
            return;
        }
        updateRoutePreview();
        // Bucle de lógica del juego (aprox 20 tps como en el Presenter original)
        stateTime += frameDelta;
        if (stateTime > 0.05f) {
            // Aseguramos que el terreno bajo el cursor esté renderizado conforme nos
            // movemos
            letrain.map.Point cp = model.getCursor().getPosition();
            int radius = model.getEconomyManager().getViewRadius();
            model.getGroundMap().renderBlock(cp.getX() - radius, cp.getY() - radius, radius * 2 + 1,
                    radius * 2 + 1);

            // La cámara mira mucho más allá del bloque del cursor: materializamos también el
            // terreno que sobrevuela, o su borde se ve como el VOID negro en el horizonte.
            float camTargetX = cameraController.getTargetX();
            float camTargetZ = cameraController.getTargetZ();
            model.getGroundMap().renderBlock(Math.round(camTargetX) - CAMERA_VIEW_RADIUS,
                    Math.round(camTargetZ) - CAMERA_VIEW_RADIUS, CAMERA_VIEW_RADIUS * 2 + 1,
                    CAMERA_VIEW_RADIUS * 2 + 1);

            simulationController.tick();
            tickConstruction();
            if (hud != null) {
                hud.updateClock();
            }
            updateDayNight();
            inputHandler.update();

            stateTime -= 0.05f;
            if (stateTime > 0.05f)
                stateTime = 0.05f; // Evitar espiral de la muerte
        }

        // 1. Calculate factor de interpolación
        float alpha = stateTime / 0.05f;
        if (alpha > 1f) {
            alpha = 1f;
        }
        renderer.setAnimationAlpha(alpha);

        // 2. ACTUALIZAR CÁMARA ANTES QUE EL AUDIO
        cameraController.update(alpha, frameDelta);

        // 3. Sincronizar Audio con la posición REAL de la cámara de este frame
        float camAngle = cameraController.getListenerAngle();
        audioController.setListenerPosition(cam.position.x, cam.position.z, cam.position.y,
                camAngle);
        audioController.update();
        if (ambience != null) {
            ambience.update(model, cameraController.getZoomFactor());
        } else {
            audioController.updateAmbient(
                    cameraController.getMode() == CameraController.CameraMode.MAP,
                    cameraController.getZoomFactor(), cam.position.x, cam.position.z,
                    cam.position.y);
        }

        Gdx.gl.glViewport(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        // Horizon split: sky above, unexplored void below; the world is drawn on top of both.
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        Gdx.gl.glClearColor(voidColor.r, voidColor.g, voidColor.b, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        int horizon = horizonScreenY();
        if (horizon > 0) {
            Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
            Gdx.gl.glScissor(0, horizon, Gdx.graphics.getWidth(),
                    Gdx.graphics.getHeight() - horizon);
            Gdx.gl.glClearColor(skyColor.r, skyColor.g, skyColor.b, 1f);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        }

        // The active work owns the remaining projected cells: keep its ghost in sync with the
        // service before the renderer rebuilds the frame.
        syncConstructionGhost();
        // Actualizar instancias desde el modelo
        renderer.clear();
        renderer.visitModel(model, cam);
        modelBatch.begin(cam);
        modelBatch.render(renderer.getInstances(), environment);
        // Render the background table slightly below ground level
        if (tableInstance == null) {
            tableInstance = new ModelInstance(groundModel);
            tableInstance.transform.setToTranslation(0, -0.02f, 0);
        }
        modelBatch.render(tableInstance, environment);
        modelBatch.end();

        // Ground pools of the headlights: alpha-blended and unlit, after the lit scene.
        renderHeadlightGlows(dayNightRatio());
        // Red pools of the lit tail lamps (#796), their own colour and cap.
        renderTailLampGlows(dayNightRatio());

        // Renderizado de Etiquetas 3D (Decals)
        if (!renderer.getLabels().isEmpty()) {
            for (letrain.visitor.gdx3d.Gdx3DRenderer.VehicleLabel label : renderer.getLabels()) {
                if (label.text == null || label.text.isEmpty()) {
                    continue;
                }

                float baseCharSpacing = 0.50f; // Espaciado base (aumentado para evitar
                                               // solapamiento)
                float charSpacing = baseCharSpacing * label.scale;
                float totalWidth = label.text.length() * charSpacing;
                float startOffset = -totalWidth / 2f + charSpacing / 2f;

                // Comportamiento de orientación:
                // El 'up' vector define la dirección "hacia arriba" del carácter.
                // El 'horizontal' vector define la dirección en la que se disponen los
                // caracteres (el "avance" del texto).

                com.badlogic.gdx.math.Vector3 up =
                        label.up != null ? label.up : com.badlogic.gdx.math.Vector3.Y;

                // Vector horizontal paralelo a la cara (reutilizado: sin allocar por etiqueta).
                com.badlogic.gdx.math.Vector3 horizontal = labelHorizontal;

                // Si la normal es vertical (p.ej. número ID en techo), el horizontal debe ser
                // perpendicular al 'up' vector (que suele ser el forward).
                // Horizontal = Up x Normal
                if (Math.abs(label.normal.y) > 0.9f) {
                    horizontal.set(up).crs(label.normal).nor();
                } else {
                    // Para caras laterales, mantenemos la lógica de ser perpendicular a la normal
                    // en el plano XZ
                    horizontal.set(label.normal.z, 0, -label.normal.x).nor();
                    if (horizontal.len() < 0.1f) {
                        horizontal.set(1, 0, 0);
                    }
                }

                for (int i = 0; i < label.text.length(); i++) {
                    char c = label.text.charAt(i);
                    com.badlogic.gdx.graphics.g3d.decals.Decal d = getGlyphDecal(c);
                    if (d != null) {
                        d.setColor(label.color != null ? label.color
                                : com.badlogic.gdx.graphics.Color.WHITE);
                        d.setScale(label.scale);

                        // Posición con desplazamiento horizontal para centrar el texto
                        float offset = startOffset + i * charSpacing;
                        com.badlogic.gdx.math.Vector3 charPos = labelCharPos;
                        charPos.set(label.pos).add(horizontal.x * offset, horizontal.y * offset,
                                horizontal.z * offset);
                        d.setPosition(charPos);

                        // Orientar el decal para que mire hacia afuera de la superficie
                        // (up ya ha sido definido arriba del bucle de glifos)

                        // Si la normal es vertical (0,1,0) y el up también es Y o paralelo, lookAt
                        // fallará.
                        // En ese caso, necesitamos un 'up' que esté en el plano horizontal si
                        // estamos
                        // mirando arriba.
                        labelLookAt.set(charPos).add(label.normal);
                        d.lookAt(labelLookAt, up);
                        decalBatch.add(d);
                    }
                }
            }
            Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
            Gdx.gl.glDepthFunc(GL20.GL_LEQUAL);
            Gdx.gl.glDepthMask(false);
            decalBatch.flush();
            Gdx.gl.glDepthMask(true); // Restore depth writing
        }

        // 2-PASS SHELL RENDERING for Transparent World (Mountains/Tunnels)
        if (!renderer.getTransparentInstances().isEmpty()) {
            // PASS 1: Depth only (Fill Z-buffer with the closest surface)
            Gdx.gl.glColorMask(false, false, false, false);
            Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
            Gdx.gl.glDepthFunc(GL20.GL_LESS);
            Gdx.gl.glDepthMask(true);

            modelBatch.begin(cam);
            modelBatch.render(renderer.getTransparentInstances(), environment);
            modelBatch.end();

            // PASS 2: Color only (Draw the closest surface only)
            Gdx.gl.glColorMask(true, true, true, true);
            Gdx.gl.glDepthMask(false); // No more depth writing
            Gdx.gl.glDepthFunc(GL20.GL_LEQUAL); // Only draw what matches the Z-buffer

            modelBatch.begin(cam);
            modelBatch.render(renderer.getTransparentInstances(), environment);
            modelBatch.end();

            // Reset states
            Gdx.gl.glDepthMask(true);
            Gdx.gl.glDepthFunc(GL20.GL_LESS);
        }

        spriteBatch.begin();
        // (Labels 2D removidos)
        spriteBatch.end();

        renderCompass();

        // Renderizado de UI (Menú)
        hud.render(Gdx.graphics.getDeltaTime());
    }

    public CameraController getCameraController() {
        return cameraController;
    }

    // Presenter implementation
    @Override
    public letrain.mvp.View getView() {
        return this;
    }

    @Override
    public letrain.mvp.Model getModel() {
        return model;
    }

    @Override
    public letrain.command.UndoRedoHistory getUndoRedoHistory() {
        if (undoRedoHistory == null) {
            undoRedoHistory = new letrain.command.UndoRedoHistory(
                    new letrain.command.UndoRedoHistory.Codec() {
                        @Override
                        public byte[] toBytes(letrain.mvp.Model m) {
                            return gameSaveService.toBytes(m);
                        }

                        @Override
                        public letrain.mvp.Model fromBytes(byte[] data) {
                            return gameSaveService.fromBytes(data);
                        }
                    });
        }
        return undoRedoHistory;
    }

    /** Experiment-mode session (ADR-020 item 5), created lazily with the same in-memory codec. */
    public letrain.command.ExperimentSession getExperimentSession() {
        if (experimentSession == null) {
            experimentSession = new letrain.command.ExperimentSession(
                    new letrain.command.ExperimentSession.Codec() {
                        @Override
                        public byte[] toBytes(letrain.mvp.Model m) {
                            return gameSaveService.toBytes(m);
                        }

                        @Override
                        public letrain.mvp.Model fromBytes(byte[] data) {
                            return gameSaveService.fromBytes(data);
                        }
                    });
        }
        return experimentSession;
    }

    /**
     * Toggles experiment mode (ADR-020 item 5). Entering turns paused editing off and snapshots the
     * live world; leaving restores that snapshot. While active the simulation runs (no journal, no
     * undo), exactly like a "try things freely" sandbox.
     */
    public void toggleExperimentMode() {
        letrain.command.ExperimentSession session = getExperimentSession();
        if (session.isActive()) {
            letrain.mvp.Model restored = session.end();
            if (restored != null) {
                applyModel(restored);
            }
            log.info("Experiment mode: OFF (state restored)");
        } else {
            if (model.isPauseEditing()) {
                model.setPauseEditing(false);
                getUndoRedoHistory().end();
            }
            session.begin(model);
            log.info("Experiment mode: ON (live simulation; press X to discard and restore)");
        }
    }

    /**
     * Tab parity with the 2D terminal: cycles the HUD bottom panel between full, compact and
     * hidden, so the map can be seen without the panel. The level lives in the model (as in the 2D
     * presenter) so both clients share one source of truth.
     */
    public void cycleHelpLevel() {
        if (hud == null) {
            return;
        }
        int next = HudHelp.cycle(model.getHelpLevel());
        model.setHelpLevel(next);
        hud.setHelpLevel(next);
    }

    /**
     * Starts/clears the paused-editing undo/redo session when the editing pause is toggled (called
     * by the input handler on {@code x}), mirroring TerminalPresenter.togglePauseEditing.
     */
    public void onPauseEditingChanged(boolean paused) {
        if (paused) {
            getUndoRedoHistory().begin(model);
            commandJournal.startRecording();
        } else {
            getUndoRedoHistory().end();
            commandJournal.stopRecording();
            commandJournal.bake();
        }
    }

    /** Console (' :') command history, shared by the (recreated) input handlers. */
    public CommandHistory getCommandHistory() {
        return commandHistory;
    }

    /**
     * Atomically swaps the live model for {@code newModel} while keeping the presenter running, in
     * a lightweight way: audio is re-pointed in place (no sample reload / mixer restart), the
     * renderer/resources/camera pose are kept and the HUD + input handler are recreated against the
     * new model. Used by the undo/redo path (ADR-020 item 3). Unlike {@link #applyLoadedModel} it
     * does not reset the camera nor reload audio, so an undo is seamless (the frozen world looks
     * identical).
     */
    void applyModel(letrain.mvp.Model newModel) {
        clearRoutePreview();
        if (newModel == null) {
            return;
        }
        int helpLevel = model.getHelpLevel();
        boolean wasPaused = model.isPauseEditing();
        this.model = newModel;
        // The sink is wired after the new HUD exists (see applyLoadedModel): wiring flushes the
        // notices queued by a snapshot restore (D1/O3) into the visible panel.
        if (audioController == null) {
            this.audioController = new letrain.audio.AudioController(newModel);
        } else {
            this.audioController.retarget(newModel);
        }
        // CRITICAL for deterministic undo/redo replay: RailTrackMaker keeps per-model internal
        // state
        // (oldTrack, oldGroundType, dir, makingTracks...), so recreate it bound to the restored
        // model exactly as applyLoadedModel does on a load.
        this.trackMaker = new RailTrackMaker(this);
        this.cameraController.rebind(newModel);
        this.inputHandler = new Gdx3DInputHandler(newModel, this, cameraController, trackMaker,
                audioController);
        this.simulationController = new SimulationController(newModel, audioController, trackMaker);
        // The construction queue binds the previous model's works and economy; drop it so the new
        // model starts without a stale active job.
        this.constructionService = null;
        // The HUD keeps a direct reference to the model, so rebuild it against the restored one.
        if (hud != null) {
            hud.dispose();
        }
        this.hud = new Gdx3DHud(newModel, this);
        // The panel visibility survives the model swap, like the 2D view keeps its help level.
        newModel.setHelpLevel(helpLevel);
        hud.setHelpLevel(helpLevel);
        wireUserMessageSink();
        com.badlogic.gdx.InputMultiplexer multiplexer =
                Gdx.input.getInputProcessor() instanceof com.badlogic.gdx.InputMultiplexer
                        ? (com.badlogic.gdx.InputMultiplexer) Gdx.input.getInputProcessor()
                        : null;
        if (multiplexer != null) {
            multiplexer.getProcessors().clear();
            multiplexer.addProcessor(hud.getStage());
            multiplexer.addProcessor(inputHandler);
        }
        newModel.addCoreTrainEventListener(this);
        newModel.setPauseEditing(wasPaused);
        newModel.setCommandJournal(commandJournal);
        if (wasPaused) {
            commandJournal.startRecording();
        } else {
            commandJournal.stopRecording();
        }
        letrain.map.Point startPos = newModel.getCursor().getPosition();
        newModel.getGroundMap().renderBlock(startPos.getX() - getCols() / 2,
                startPos.getY() - getRows() / 2, getCols(), getRows());
        cameraController.forceSnap();
    }

    @Override
    public void onMapPageChanged(letrain.map.Point pos, int cols, int rows) {}

    @Override
    public void onScreenResized(int cols, int rows) {}

    @Override
    public void onChar(InputEvent stroke) {
        // While the PROGRAM editor is open only the editor/buttons handle keys; game shortcuts off.
        if (hud != null && hud.isIDEOpen()) {
            return;
        }
        inputHandler.onChar(stroke);
    }

    @Override
    public void onKeyUp(InputEvent stroke) {
        if (hud != null && hud.isIDEOpen()) {
            return;
        }
        inputHandler.onKeyUp(stroke);
    }

    @Override
    public void onEditCommands(String program) {
        List<String> errors = model.setProgram(program);
        handleScriptErrors(errors);
    }

    private void handleScriptErrors(List<String> errors) {
        if (errors != null && !errors.isEmpty()) {
            String combinedErrors = String.join("\n", errors);
            showMessage("Script Errors", combinedErrors);
        }
    }

    @Override
    public String getProgram() {
        return model.getProgram();
    }

    @Override
    public void onGameModeSelected(letrain.mvp.Model.GameMode mode) {
        if (mode == letrain.mvp.Model.GameMode.PROGRAM) {
            hud.showIDE();
        } else if (mode == letrain.mvp.Model.GameMode.PLANNED_WORKS) {
            showPlanningWindow();
        }
    }

    /** Opens the 3D Planning window (menu {@code B:Planning} or the {@code b} key). */
    public void showPlanningWindow() {
        if (inputHandler != null) {
            inputHandler.stopMapInput();
        }
        if (hud != null) {
            hud.showPlanningWindow();
        }
    }

    /** The planning window has restored the map mode before handing us the cursor. */
    void beginRoutePreview(int workId) {
        if (isRoutePreviewActive() || isConstructionActive()
                || PlanningTableModel.hasBlockingWork(model.getPlannedWorks().works())) {
            return;
        }
        PlannedWork work = model.getPlannedWorks().find(workId).orElse(null);
        if (workId != -1 && !PlanningTableModel.canEdit(work)) {
            return;
        }
        editingWorkId = workId;
        previewReturnMode = model.getMode();
        previewReturnCamera = cameraController.getMode();
        if (previewReturnCamera == CameraController.CameraMode.CAB) {
            cameraController.setMode(CameraController.CameraMode.MAP);
        }
        routePreview = new RoutePreviewSession(model.getGroundMap(), model.getEconomyManager());
        model.setMode(GameMode.CONNECT);
        focusEnd = work != null;
        if (work == null) {
            routePreview.begin(model.getCursor().getPosition());
        } else {
            routePreview.beginEdit(work.start(), work.end(), work.policy(), work.plan());
            model.getCursor().setPosition(new Point(work.start()));
        }
        refreshRoutePreview();
    }

    boolean isRoutePreviewActive() {
        return routePreview != null;
    }

    RoutePreviewSession routePreviewSession() {
        return routePreview;
    }

    /** Only poll the background planner. Rebuild markers and check occupancy on changes. */
    void updateRoutePreview() {
        if (routePreview == null || routePreview.state() != RoutePreviewSession.State.PLANNING) {
            return;
        }
        switch (routePreview.poll()) {
            case PREVIEW -> refreshRoutePreview();
            case CANCELLED -> finishRoutePreview(editingWorkId);
            default -> {
            }
        }
    }

    void handleRoutePreviewKey(InputEvent stroke) {
        if (routePreview == null) {
            return;
        }
        KeyType key = stroke.getKeyType();
        if (key == KeyType.Escape) {
            finishRoutePreview(editingWorkId);
            return;
        }
        if (routePreview.state() == RoutePreviewSession.State.PLANNING) {
            return;
        }
        char c = stroke.getCharacter() == null ? 0 : stroke.getCharacter();
        if (key == KeyType.Enter) {
            Point cursor = model.getCursor().getPosition();
            if (routePreview.state() == RoutePreviewSession.State.PICK_START
                    || routePreview.state() == RoutePreviewSession.State.PICK_END) {
                Optional<String> problem = routePreview.start().filter(cursor::equals).isPresent()
                        ? Optional.of("Choose a destination different from A")
                        : RoutePlanner.endpointProblem(model.getGroundMap(), cursor);
                if (problem.isPresent()) {
                    hud.showRoutePreview(routePreview, editingWorkId, problem.get());
                    return;
                }
            }
            if (routePreview.enter(cursor) == RoutePreviewSession.State.SELECTED) {
                Optional<PlannedWork> saved =
                        PlannedWorkDrafts.save(model, routePreview, editingWorkId);
                finishRoutePreview(saved.map(PlannedWork::id).orElse(editingWorkId));
                if (saved.isEmpty()) {
                    showMessage("Planning", "Could not save this draft");
                }
                return;
            }
        } else if (key == KeyType.PageUp || c == '[') {
            routePreview.previousPolicy();
        } else if (key == KeyType.PageDown || c == ']') {
            routePreview.nextPolicy();
        } else if (c == ' ' && routePreview.state() == RoutePreviewSession.State.PREVIEW) {
            (focusEnd ? routePreview.end() : routePreview.start())
                    .ifPresent(model.getCursor()::setPosition);
            focusEnd = !focusEnd;
            cameraController.forceSnap();
            return;
        } else {
            return;
        }
        refreshRoutePreview();
    }

    private void refreshRoutePreview() {
        RoutePlan plan = routePreview.lastPlan().orElse(null);
        String warning = RailBuildability.check(model, plan)
                .map(RailBuildability.Issue::description).orElse("");
        if (renderer != null) {
            renderer.setRoutePreview(editingWorkId, plan, routePreview.start().orElse(null),
                    routePreview.end().orElse(null));
        }
        hud.showRoutePreview(routePreview, editingWorkId, warning);
    }

    private void finishRoutePreview(int selectedId) {
        if (inputHandler != null) {
            inputHandler.stopMapInput();
        }
        clearRoutePreview();
        model.setMode(previewReturnMode);
        hud.hideRoutePreview();
        hud.showPlanningWindow(selectedId);
    }

    private void clearRoutePreview() {
        if (routePreview != null) {
            routePreview.escape();
            routePreview = null;
            cameraController.setMode(previewReturnCamera);
            if (renderer != null) {
                renderer.setRoutePreview(-1, null, null, null);
            }
        }
    }

    /** Shared confirmation dialog used by the Planning window before destructive actions. */
    void showConfirmDialog(String title, String message, String confirmLabel, Runnable onConfirm) {
        if (hud != null) {
            hud.showConfirmDialog(title, message, confirmLabel, onConfirm);
        }
    }

    /**
     * Confirmation with a cancel callback, so the Planning window can restore its keyboard focus.
     */
    void showConfirmDialog(String title, String message, String confirmLabel, Runnable onConfirm,
            Runnable onCancel) {
        if (hud != null) {
            hud.showConfirmDialog(title, message, confirmLabel, onConfirm, onCancel);
        }
    }

    private ConstructionService constructionService() {
        if (constructionService == null) {
            constructionService =
                    new ConstructionService(model.getPlannedWorks(), model.getEconomyManager());
        }
        return constructionService;
    }

    /**
     * Advances the shared construction queue once per simulation tick. The service is only created
     * when a work has been started, so an idle game never allocates it.
     */
    void tickConstruction() {
        if (constructionService == null) {
            return;
        }
        ConstructionService.Outcome outcome = constructionService.tick();
        if (outcome.status() == ConstructionService.Status.DONE) {
            showMessage("Planning", "Construction complete");
        } else if (outcome.status() == ConstructionService.Status.CANCELLED) {
            showMessage("Planning", cancelledMessage(outcome.spent()));
        }
    }

    /** Runs a draft with its chosen feasible quote, charging the company price once. */
    void runPlannedWork(int id) {
        PlannedWork work = model.getPlannedWorks().find(id).orElse(null);
        if (work == null) {
            return;
        }
        if (work.state() != PlannedWork.State.DRAFT) {
            showMessage("Planning",
                    "This work is already " + PlanningTableModel.stateLabel(work.state()));
            return;
        }
        WorkQuote quote = work.quote().orElse(null);
        if (quote == null) {
            showMessage("Planning", "Select a company quote before running the work");
            return;
        }
        ConstructionService.Outcome outcome =
                constructionService().start(work, quote, new RailTrackMaterializer(this, false));
        applyConstructionOutcome(outcome, quote);
    }

    /** Resumes a paused work from its saved step, without charging the quote again. */
    void resumePlannedWork(int id) {
        PlannedWork work = model.getPlannedWorks().find(id).orElse(null);
        if (work == null) {
            return;
        }
        ConstructionService.Outcome outcome =
                constructionService().resume(work, new RailTrackMaterializer(this, false));
        applyConstructionOutcome(outcome, work.quote().orElse(null));
    }

    /** Pauses the selected automatic work, keeping its progress and prepaid cash. */
    void pauseActivePlannedWork(int id) {
        if (constructionService == null || !constructionService.isAutomatic()
                || constructionService.activeWorkId().orElse(-1) != id) {
            showMessage("Planning", "Select the active work to pause it");
            return;
        }
        ConstructionService.Outcome outcome = constructionService.pause();
        if (outcome.status() == ConstructionService.Status.PAUSED) {
            showMessage("Planning", "Work paused");
        } else {
            showMessage("Planning", "The active work cannot be paused");
        }
    }

    /** True while the shared service is laying planned track. */
    boolean isConstructionActive() {
        return constructionService != null && constructionService.isActive();
    }

    /** Feeds the pending cells of the active work to the 3D renderer. */
    private void syncConstructionGhost() {
        if (renderer == null) {
            return;
        }
        if (constructionService == null || !constructionService.isActive()) {
            renderer.setActiveConstruction(null, 0);
            return;
        }
        ConstructionProgress progress = constructionService.progress();
        RoutePlan plan = constructionService.queue().flatMap(RouteConstructionQueue::job)
                .map(RouteConstructionJob::plan).orElse(null);
        renderer.setActiveConstruction(plan, progress.builtSteps());
    }

    /** Cancels a working or paused work, refunding the unbuilt budget minus the penalty. */
    void cancelPlannedWork(int id) {
        PlannedWork work = model.getPlannedWorks().find(id).orElse(null);
        if (work == null) {
            return;
        }
        ConstructionService.Outcome outcome;
        if (work.state() == PlannedWork.State.PAUSED) {
            outcome = constructionService().cancelPaused(work);
        } else if (work.state() == PlannedWork.State.WORKING
                && constructionService().activeWorkId().orElse(-1) == id) {
            outcome = constructionService().cancelActive();
        } else {
            showMessage("Planning", "Select a Working or Paused work to cancel it");
            return;
        }
        if (outcome.status() == ConstructionService.Status.CANCELLED) {
            showMessage("Planning", cancelledMessage(outcome.spent()));
        } else {
            showMessage("Planning", "Could not cancel the work");
        }
    }

    /**
     * Removes a draft, done or cancelled work; working and paused works must be cancelled first.
     */
    void deletePlannedWork(int id) {
        PlannedWork work = model.getPlannedWorks().find(id).orElse(null);
        if (work == null) {
            return;
        }
        if (!PlanningTableModel.canDelete(work)) {
            showMessage("Planning", "Cancel the work before deleting it");
            return;
        }
        model.getPlannedWorks().remove(id);
    }

    /** Quotes every catalogue company for the selected work. */
    java.util.List<WorkQuote> quotesFor(PlannedWork work) {
        if (work == null) {
            return java.util.List.of();
        }
        return ConstructionCompanyCatalog.all().stream()
                .map(company -> WorkQuote.quote(company, work.plan(),
                        WorkQuote.DEFAULT_BASE_DELAY_TICKS_PER_CELL, model.getEconomyManager()))
                .toList();
    }

    /** Stores a feasible quote for a draft. */
    void selectQuote(PlannedWork work, WorkQuote quote) {
        if (work == null || quote == null || !quote.feasible()
                || work.state() != PlannedWork.State.DRAFT) {
            return;
        }
        model.getPlannedWorks().replaceQuote(work.id(), quote);
    }

    private void applyConstructionOutcome(ConstructionService.Outcome outcome, WorkQuote quote) {
        switch (outcome.status()) {
            case STARTED, RESUMED -> showMessage("Planning", "Work started");
            case ACTIVE -> showMessage("Planning", "Another construction is already active");
            case NO_QUOTE ->
                showMessage("Planning", "Select a company quote before running the work");
            case NO_CASH -> showMessage("Planning", "Not enough cash: need "
                    + PlanningTableModel.formatCost(quote == null ? 0 : quote.totalCost()));
            case PREFLIGHT -> showMessage("Planning", "Work cannot start: " + outcome.detail());
            case REJECTED -> showMessage("Planning", "Work rejected: " + outcome.detail());
            case DONE -> showMessage("Planning", "Construction complete");
            case WRONG_STATE -> showMessage("Planning", "This action does not fit the selection");
            case IDLE, PAUSED, CANCELLED -> {
                // No user-facing notice for these outcomes in the 3D window.
            }
        }
    }

    private static String cancelledMessage(double spent) {
        return spent > 0 ? "Work cancelled · spent " + PlanningTableModel.formatCost(spent)
                : "Work cancelled";
    }

    @Override
    public void onNewGame() {
        Map<String, String> currentSettings =
                model.getEconomyManager() != null ? model.getEconomyManager().effectiveConfig()
                        : Map.of();
        onNewGame(currentSettings);
    }

    /**
     * New Game flow with explicit prefill (File → New and the console {@code new game;}, D1). With
     * a game in progress it first confirms the discard; at boot (no game yet) it opens the dialog
     * straight away (S4, #777).
     */
    void onNewGame(Map<String, String> prefill) {
        if (gameStarted) {
            if (hud == null) {
                return;
            }
            hud.showConfirmDialog(letrain.mvp.NewGameText.CONFIRM_TITLE,
                    letrain.mvp.NewGameText.CONFIRM_MESSAGE, letrain.mvp.NewGameText.START,
                    () -> openNewGameDialog(prefill));
            return;
        }
        openNewGameDialog(prefill);
    }

    /** Opens the 3D New Game dialog with a form prefilled from the effective configuration. */
    private void openNewGameDialog(Map<String, String> prefill) {
        if (hud == null) {
            return;
        }
        letrain.settings.NewGameForm form =
                letrain.settings.NewGameForm.forNewGame(prefill, new java.util.Random());
        hud.showNewGameDialog(form, this::startNewGame, this::onBootFlowCancelled);
    }

    /** A boot flow (New/Load) was cancelled: with no game yet the cover comes back (D8, #777). */
    void onBootFlowCancelled() {
        returnToCoverIfBooting();
    }

    /** Esc on the File menu during the boot returns to the cover; in-game it does nothing (D8). */
    void onFileMenuDismissed() {
        returnToCoverIfBooting();
    }

    private void returnToCoverIfBooting() {
        if (!gameStarted && !coverActive) {
            showCover();
        }
    }

    /**
     * File → Settings (S4b, #778): opens the 3D in-game Settings dialog with the current effective
     * values (plus the world seed), the scenario-locked keys and a port that applies settings to
     * the running game and writes {@code letrain.cfg} defaults (D4). Choosing "New game" closes the
     * dialog and re-enters the New Game flow with the form prefilled (same discard confirmation as
     * 2D, S4a).
     */
    @Override
    public void onSettings() {
        if (model.getEconomyManager() == null || hud == null) {
            return;
        }
        Map<String, String> current =
                new java.util.LinkedHashMap<>(model.getEconomyManager().effectiveConfig());
        current.put(letrain.settings.NewGameForm.SEED_KEY, String.valueOf(model.getSeed()));
        hud.showSettingsDialog(current, model.getScenarioSettingKeys(),
                new Gdx3DHud.SettingsPort() {
                    @Override
                    public letrain.settings.SettingsApplyResult apply(Map<String, String> values) {
                        return model.applyLiveSettings(values);
                    }

                    @Override
                    public String saveDefaults(Map<String, String> values) {
                        return saveSettingsAsDefaults(values);
                    }
                }, this::onNewGame);
    }

    /**
     * Writes the form values into the game's {@code letrain.cfg} (D4); when the game found no file
     * it creates one in the working directory. Returns {@code null} on success or the failure
     * message the dialog shows. Shares the write with the 2D presenter through
     * {@link letrain.settings.ConfigFileWriter#writeDefaultsOrMessage}.
     */
    String saveSettingsAsDefaults(Map<String, String> values) {
        return letrain.settings.ConfigFileWriter
                .writeDefaultsOrMessage(model.getEconomyManager().getConfigFile(), values);
    }

    /** Writes the values into {@code target}; {@code null} on success or the failure message. */
    static String writeDefaults(File target, Map<String, String> values) {
        return letrain.settings.ConfigFileWriter.writeDefaultsOrMessage(target, values);
    }

    /**
     * Builds a fresh world from the dialog settings (S2) and swaps it in, reusing
     * {@link #applyLoadedModel} so the camera, HUD, input handler and journal rebind exactly like a
     * load (S4, #777). The seed text goes through the shared
     * {@link letrain.settings.NewGameForm#resolveSeed(String)}.
     */
    void startNewGame(Map<String, String> settings) {
        int seed = letrain.settings.NewGameForm
                .resolveSeed(settings.get(letrain.settings.NewGameForm.SEED_KEY));
        letrain.mvp.impl.Model fresh = letrain.mvp.impl.Model.newGame(seed, settings);
        applyLoadedModel(fresh, null);
        gameStarted = true;
        endCover();
        model.setMode(letrain.mvp.Model.GameMode.RAILS);
        letrain.map.Point center = model.getCursor().getPosition();
        model.getGroundMap().renderBlock(center.getX() - getCols() / 2,
                center.getY() - getRows() / 2, getCols(), getRows());
        log.info("New game started (seed {})", seed);
    }

    @Override
    public void onPlay() {
        // Not used in 3D view (handled by presenter/model directly).
    }

    @Override
    public void setProgram(String program) {
        // Not used in 3D view (program is set via onEditCommands/onLoadCommands).
    }

    @Override
    public void onSaveCommands(java.io.File file) {
        if (file != null) {
            try (java.io.FileWriter writer = new java.io.FileWriter(file)) {
                writer.write(model.getProgram());
                log.info("Commands saved successfully to {}", file.getAbsolutePath());
            } catch (java.io.IOException e) {
                log.error("Error saving commands to {}", file.getAbsolutePath(), e);
            }
        }
    }

    @Override
    public void onLoadCommands(java.io.File file) {
        if (file != null && file.exists()) {
            try (java.util.Scanner scanner = new java.util.Scanner(file)) {
                StringBuilder sb = new StringBuilder();
                while (scanner.hasNextLine()) {
                    sb.append(scanner.nextLine()).append("\n");
                }
                // Program file from disk: the model's load path (strict, like every other
                // entry point).
                String text = sb.toString();
                List<String> errors = model.setProgramFromDisk(text);
                handleScriptErrors(errors);
                log.info("Commands loaded successfully from {}", file.getAbsolutePath());
            } catch (java.io.FileNotFoundException e) {
                log.error("Error loading commands from {}", file.getAbsolutePath(), e);
            }
        }
    }

    // View implementation
    @Override
    public Point getMapScrollPage() {
        return new Point(0, 0);
    }

    @Override
    public void setMapScrollPage(Point pos) {
        // Not used in 3D view.
    }

    @Override
    public void paint() {
        // Not used in 3D view (LibGDX render loop drives drawing).
    }

    @Override
    public void clear() {
        // Not used in 3D view.
    }

    @Override
    public void set(int x, int y, String c) {
        // Not used in 3D view.
    }



    @Override
    public void setPageOfPos(int x, int y) {
        // Not used in 3D view.
    }

    @Override
    public void clear(int x, int y) {
        // Not used in 3D view.
    }

    @Override
    public void fill(int x, int y, int width, int height, String c) {
        // Not used in 3D view.
    }

    @Override
    public void box(int x, int y, int width, int height) {
        // Not used in 3D view.
    }

    @Override
    public void setStatusBarText(String info) {
        // Not used in 3D view.
    }

    @Override
    public void setInfoBarText(String info) {
        // Not used in 3D view.
    }

    @Override
    public void setMenu(List<GameModeMenuOption> options) {
        // Not used in 3D view (menu is rendered via Scene2D).
        if (hud != null) {
            hud.updateMenuButtons();
        }
    }

    @Override
    public void setHelpBarText(String info) {
        // Not used in 3D view.
    }

    public boolean isEndOfGame(InputEvent stroke) {
        return false;
    }

    public InputEvent readKey() {
        // Not used in 3D view (input handled by LibGDX).
        return null;
    }



    @Override
    public void onSaveGame(File file) {
        if (file == null) {
            log.warn("Ignoring save request with null file");
            return;
        }
        if (isConstructionActive()) {
            showMessage("Save", "Finish or cancel the active work before saving.");
            return;
        }
        file = letrain.command.FileNames.withSavegameExtension(file);
        boolean ok = gameSaveService.save(model, file);
        if (!ok) {
            showMessage("Save Error", "Could not save game to\n" + file.getAbsolutePath());
        }
    }

    private ScenarioService scenarioService() {
        return new ScenarioService(this::showMessage,
                file -> log.info("Scenario saved to {}", file.getAbsolutePath()));
    }

    /**
     * Generates the world recipe (seed + on build + on start, no settings/program) for the editor.
     */
    @Override
    public String getScenarioText() {
        return letrain.command.ScenarioExporter.renderWorld(model, commandJournal.appliedEntries());
    }

    /** Generates the scenario's settings section from the settings catalogue. */
    @Override
    public String getConfigurationText() {
        return letrain.command.ScenarioExporter.configurationText(model);
    }

    @Override
    public void onExportScenarioText(File file, String text) {
        scenarioService().exportText(file, text);
    }

    /**
     * Rebuilds a fresh same-seed world and replays the scenario commands on it (free constructor).
     */
    private void playScenario(File file) {
        try {
            playScenarioText(java.nio.file.Files.readString(file.toPath()), file);
        } catch (Exception e) {
            log.error("Error reading scenario from {}", file.getAbsolutePath(), e);
            showMessage("Scenario Error", "Could not play scenario: " + e.getMessage());
        }
    }

    /** Plays a scenario from its text (used by the editor's Play button). */
    @Override
    public void onPlayScenarioText(String text) {
        playScenarioText(text, null);
    }

    @Override
    public void onStarterScenario(StarterScenario scenario) {
        if (gameStarted) {
            if (hud != null) {
                hud.showConfirmDialog("Scenarios", scenario.confirmationMessage(), "Start",
                        () -> startScenario(scenario));
            }
            return;
        }
        startScenario(scenario);
    }

    private void startScenario(StarterScenario scenario) {
        try {
            if (!playScenarioText(scenario.text(), null)) {
                showFileMenu();
                return;
            }
        } catch (IOException e) {
            showMessage("Scenario Error", e.getMessage());
            showFileMenu();
            return;
        }
        gameStarted = true;
        endCover();
        model.setPauseEditing(false);
        onPauseEditingChanged(false);
        model.setMode(letrain.mvp.Model.GameMode.DRIVE);
        model.selectLocomotive(1);
        hud.showStarterHelp(scenario);
    }

    boolean playScenarioText(String text, File file) {
        try {
            ScenarioReplay replay = ScenarioReplay.build(text);
            applyLoadedModel(replay.model(), file);
            model.getEconomyManager().setFreeConstruction(true);
            replay.resetJournal(commandJournal);
            // Scenario = free construction mode: enter the Record/edit mode (frozen, instant,
            // undo).
            model.setPauseEditing(true);
            commandJournal.startRecording();
            getUndoRedoHistory().begin(model);
            log.info("Scenario played from {}", file != null ? file.getAbsolutePath() : "(editor)");
            return true;
        } catch (Exception e) {
            log.error("Error playing scenario", e);
            showMessage("Scenario Error", "Could not play scenario: " + e.getMessage());
            return false;
        }
    }

    void applyLoadedModel(letrain.mvp.impl.Model loadedModel, File file) {
        clearRoutePreview();
        int helpLevel = this.model != null ? this.model.getHelpLevel() : HudHelp.FULL;
        this.model = ValidationUtils.requireNonNull(loadedModel, "loadedModel");
        // The message sink is wired only after the new HUD exists: setUserMessageSink flushes the
        // notices queued while the savegame was replayed (D1/O3), and they must reach the visible
        // panel, not the old HUD this method is about to dispose.

        log.info("Game loaded successfully from {}",
                file != null ? file.getAbsolutePath() : "(editor)");

        // Stop previous sounds
        if (this.audioController != null) {
            this.audioController.stop();
        }

        // Dispose old HUD and decalBatch to prevent leaks
        if (this.hud != null) {
            this.hud.dispose();
        }
        if (this.decalBatch != null) {
            this.decalBatch.dispose();
        }

        // Refresh all references that depend on the model
        this.trackMaker = new RailTrackMaker(this);
        this.audioController = new letrain.audio.AudioController(model);
        this.cameraController = new CameraController(model);
        this.cam = cameraController.init(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        this.inputHandler =
                new Gdx3DInputHandler(model, this, cameraController, trackMaker, audioController);
        this.simulationController = new SimulationController(model, audioController, trackMaker);
        // A loaded game is a different model: the shared construction service must bind its works
        // and economy instead of keeping the previous world's queue.
        this.constructionService = null;
        this.renderer = new letrain.visitor.gdx3d.Gdx3DRenderer(resourceContext);
        this.cameraGroupStrategy =
                new com.badlogic.gdx.graphics.g3d.decals.CameraGroupStrategy(cam);
        this.decalBatch = new com.badlogic.gdx.graphics.g3d.decals.DecalBatch(cameraGroupStrategy);

        // Re-initialize HUD with new model
        this.hud = new Gdx3DHud(model, this);
        // The panel visibility survives the load, like the 2D view keeps its help level.
        model.setHelpLevel(helpLevel);
        hud.setHelpLevel(helpLevel);
        wireUserMessageSink();
        InputMultiplexer multiplexer = (InputMultiplexer) Gdx.input.getInputProcessor();
        multiplexer.getProcessors().clear();
        multiplexer.addProcessor(hud.getStage());
        multiplexer.addProcessor(inputHandler);

        // Register View as listener
        model.addCoreTrainEventListener(this);

        // Render initial ground around cursor
        letrain.map.Point startPos = model.getCursor().getPosition();
        model.getGroundMap().renderBlock(startPos.getX() - getCols() / 2,
                startPos.getY() - getRows() / 2, getCols(), getRows());
        // Loading a savegame uses normal economy (scenario import re-enables free construction).
        model.getEconomyManager().setFreeConstruction(false);
        // Normal play: no recipe yet; bind the presenter-owned journal.
        commandJournal.clear();
        commandJournal.stopRecording();
        model.setCommandJournal(commandJournal);
    }

    @Override
    public void onLoadGame(File file) {
        Optional<letrain.mvp.impl.Model> maybeModel = gameSaveService.load(file);
        if (maybeModel.isEmpty()) {
            if (file != null) {
                showMessage("Load Error", "Could not load game from\n" + file.getAbsolutePath());
            } else {
                showMessage("Load Error", "Could not load game: invalid file");
            }
            return;
        }

        letrain.mvp.impl.Model loadedModel = maybeModel.get();
        try {
            applyLoadedModel(loadedModel, file);
            // A successful load starts a game too: end the boot flow (S4, #777).
            gameStarted = true;
            endCover();
        } catch (Exception e) {
            log.error("Critical error updating model reference after loading game from {}",
                    file != null ? file.getAbsolutePath() : "<null>", e);
            showMessage("Load Error",
                    "A critical error occurred while applying loaded game state.");
        }
    }

    /**
     * Records a canonical editing command (e.g. a coupling) into the command journal while
     * recording and into the paused-editing undo history. Coupling commands are id-based, so no
     * cursor prefix.
     */
    public void journalEditingCommand(String command) {
        letrain.command.CommandJournal journal = model.getCommandJournal();
        if (journal != null && journal.isRecording()) {
            journal.recordCoalescing(command);
        }
        if (model.isSimulationPaused()) {
            letrain.command.UndoRedoHistory history = getUndoRedoHistory();
            if (history != null) {
                history.recordCoalescing(command);
            }
        }
    }

    /** Undoes {@code steps} editing commands (ADR-020 item 3). */
    public void undo(int steps) {
        if (!model.isSimulationPaused()) {
            showEditFeedback("Undo", "Undo needs the Record/edit mode (R)");
            return;
        }
        letrain.command.UndoRedoHistory history = getUndoRedoHistory();
        letrain.command.UndoRedoHistory.UndoPlan plan = history.planUndo(steps);
        if (plan == null) {
            showEditFeedback("Undo", "Nothing to undo");
            return;
        }
        applyPlan(history, plan, true);
    }

    /** Redoes {@code steps} editing commands (ADR-020 item 3). */
    public void redo(int steps) {
        if (!model.isSimulationPaused()) {
            showEditFeedback("Redo", "Redo needs the Record/edit mode (R)");
            return;
        }
        letrain.command.UndoRedoHistory history = getUndoRedoHistory();
        letrain.command.UndoRedoHistory.UndoPlan plan = history.planRedo(steps);
        if (plan == null) {
            showEditFeedback("Redo", "Nothing to redo");
            return;
        }
        applyPlan(history, plan, false);
    }

    /**
     * Visible feedback for a no-op undo/redo (#819), with the exact wording the 2D status bar uses.
     * Uses the HUD message panel (non-modal, does not steal the keyboard); the log line is kept for
     * diagnostics.
     */
    private void showEditFeedback(String title, String message) {
        log.info(message);
        if (hud != null) {
            hud.showMessage(title, message);
        }
    }

    /**
     * Runs {@code action} with train-event sounds muted, for programmatic replays (scenario import,
     * undo/redo): replayed commands must not play the sounds of the user actions they represent.
     */
    private void runWithoutEventSounds(Runnable action) {
        boolean previous = eventSoundsSuppressed;
        eventSoundsSuppressed = true;
        try {
            action.run();
        } finally {
            eventSoundsSuppressed = previous;
        }
    }

    /**
     * Applies an undo/redo plan: restore the checkpoint base (undo) via {@link #applyModel}, then
     * re-execute the recorded command slice on the restored world through the console path. Mirrors
     * TerminalPresenter.applyPlan; before replaying it re-seeds the fresh maker from the recorded
     * resume origin so a slice starting mid-gesture keeps the rail connected.
     */
    private void applyPlan(letrain.command.UndoRedoHistory history,
            letrain.command.UndoRedoHistory.UndoPlan plan, boolean restoring) {
        log.info("[undoredo] {} from={} to={} target={} appliedBefore={} size={}",
                restoring ? "UNDO" : "REDO", plan.fromIndex(), plan.toIndex(), plan.target(),
                history.applied(), history.size());
        if (restoring) {
            letrain.mvp.Model restored = history.restore(plan);
            if (restored == null) {
                showMessage("Undo", "Undo failed: could not restore checkpoint");
                return;
            }
            applyModel(restored);
            history.bind(model);
        }
        letrain.map.Point resumeOrigin = history.resumeFrom(plan.fromIndex());
        if (resumeOrigin != null) {
            letrain.track.Track predecessor =
                    model.getRailMap().getTrackAt(resumeOrigin.getX(), resumeOrigin.getY());
            if (predecessor != null) {
                trackMaker.resumeChainFrom(predecessor);
            }
        }
        int[] progress = {plan.fromIndex(), 0};
        runWithoutEventSounds(() -> {
            for (String cmd : plan.commandsToReplay(history.entries())) {
                String error = letrain.command.PlayerCommandExecutor.execute(cmd, model,
                        file -> onSaveGame(file), file -> onLoadGame(file),
                        new letrain.command.TurtleBuilder(model, trackMaker),
                        (title, msg) -> showMessage(title, msg), () -> onExitGame(), null, null,
                        false);
                if (error != null) {
                    log.error("Undo/redo replay failed on '{}': {}", cmd, error);
                    showMessage("Undo/Redo", "Replay error: " + error);
                    break;
                }
                // Reproduce the terrain materialization the live session performed between edits
                // (the
                // render loop generates ground blocks around the cursor each frame). Replay runs
                // with
                // no frames, so without this, painting beyond the blocks stored in the checkpoint
                // would
                // hit void (-1) terrain and silently fail to lay rails.
                letrain.map.Point cp = model.getCursor().getPosition();
                int radius = model.getEconomyManager().getViewRadius();
                model.getGroundMap().renderBlock(cp.getX() - radius, cp.getY() - radius,
                        radius * 2 + 1, radius * 2 + 1);
                progress[0]++;
                progress[1]++;
            }
        });
        int replayedTo = progress[0];
        int count = progress[1];
        log.info("[undoredo] replayed={} replayedTo={} committing", count, replayedTo);
        history.commit(replayedTo);
        // Keep the export journal cursor in sync with the applied edits of this session.
        commandJournal.setApplied(commandJournal.base() + replayedTo);
        cameraController.forceSnap();
    }

    @Override
    public void showSaveDialog() {
        hud.showFileDialog("Save Game", Gdx3DFileDialog.Mode.SAVE, DEFAULT_SAVEGAME_FILENAME,
                (text) -> {
                    if (text != null && !text.trim().isEmpty()) {
                        File file = new File(text);
                        log.info("Saving game to {}", file.getAbsolutePath());
                        onSaveGame(file);
                    }
                });
    }

    @Override
    public void showLoadDialog() {
        boolean booting = !gameStarted;
        hud.showFileDialog("Load Game", Gdx3DFileDialog.Mode.OPEN, DEFAULT_SAVEGAME_FILENAME,
                new String[] {"json", "ltr"}, (text) -> {
                    if (text != null && !text.trim().isEmpty()) {
                        File file = new File(text);
                        log.info("Loading game from {}", file.getAbsolutePath());
                        if (file.exists()) {
                            onLoadGame(file);
                        } else {
                            log.warn("Savegame file not found: {}", text);
                        }
                    }
                }, () -> {
                    // Boot Load cancelled: return to the cover instead of leaving an empty world
                    // (2D parity, S4 #777).
                    if (booting) {
                        onBootFlowCancelled();
                    }
                });
    }

    @Override
    public String getGameObjectsReport() {
        return model.getGameObjectsReport();
    }

    @Override
    public java.util.List<String> getEventLogEntries() {
        return model.getEventLogManager().getEntries();
    }

    @Override
    public void showIDE() {
        hud.showIDE();
    }

    /**
     * Opens the File menu (Esc): shared wording/structure with the 2D terminal (issue #743). The 3D
     * client reaches it from the interactive boot too (cover dismissed, no game yet); Esc there
     * returns to the cover (D8, #777).
     */
    @Override
    public void showFileMenu() {
        if (hud != null) {
            hud.showFileMenu(hasActiveGame(), this::onFileMenuDismissed);
        }
    }

    /** Exports the current editing journal as a scenario file (called by the DSL and the UI). */
    public void onExportScenario(File file) {
        scenarioService().exportJournal(file, model, commandJournal);
    }

    /** Imports (plays) a scenario file: fresh same-seed world + replayed commands. */
    public void onImportScenario(File file) {
        if (file != null) {
            playScenario(file);
        }
    }

    public void showExportDialog() {
        hud.showFileDialog("Export Scenario", Gdx3DFileDialog.Mode.SAVE, DEFAULT_SCENARIO_FILENAME,
                new String[] {"ltr"}, (text) -> {
                    if (text != null && !text.trim().isEmpty()) {
                        File file = new File(text);
                        log.info("Exporting scenario to {}", file.getAbsolutePath());
                        onExportScenario(file);
                    }
                });
    }

    public void showImportDialog() {
        hud.showFileDialog("Import Scenario", Gdx3DFileDialog.Mode.OPEN, DEFAULT_SCENARIO_FILENAME,
                new String[] {"ltr"}, (text) -> {
                    if (text != null && !text.trim().isEmpty()) {
                        File file = new File(text);
                        if (file.exists()) {
                            log.info("Importing scenario from {}", file.getAbsolutePath());
                            onImportScenario(file);
                        } else {
                            showMessage("Import Error", "Scenario not found:\n" + text);
                        }
                    }
                });
    }

    @Override
    public void resize(int width, int height) {
        hud.resize(width, height);
        cameraController.resize(width, height);
    }

    @Override
    public void dispose() {
        clearRoutePreview();
        if (audioController != null) {
            audioController.stop();
        }
        if (headlightGlowRenderer != null) {
            headlightGlowRenderer.dispose();
        }
        if (resourceContext != null) {
            resourceContext.dispose();
        }
        if (modelBatch != null) {
            modelBatch.dispose();
        }
        if (decalBatch != null) {
            decalBatch.dispose();
        }
        if (spriteBatch != null) {
            spriteBatch.dispose();
        }
        if (font != null) {
            font.dispose();
        }
        if (hud != null) {
            hud.dispose();
        }
        if (groundModel != null) {
            groundModel.dispose();
        }
        if (gridModel != null) {
            gridModel.dispose();
        }
        if (boxModel != null) {
            boxModel.dispose();
        }
        if (compassModel != null) {
            compassModel.dispose();
        }

        // Force exit to ensure no lingering threads (e.g. console input) keep JVM alive
        System.exit(0);
    }

    @Override
    public void onSpeedChanged(int speed) {
        // GraphicPresenter handles speed changes via polling/sync in render loop
    }

    @Override
    public void onSenseChanged(boolean forward) {
        // GraphicPresenter handles sense changes via polling/sync in render loop
    }

    @Override
    public void onCrash(Train train, Point pos, int speed) {
        audioController.playOneShot("explosion", pos.getX(), pos.getY());
    }

    @Override
    public void onContact(Train train, Point pos, int speed) {
        if (audioController != null && pos != null) {
            audioController.playOneShot("contact", (float) pos.getX(), (float) pos.getY());
            // Immediately stop audio for all locomotives in the train that hit something
            // This forces them to 'stall' and stop moving sounds instantly.
            for (Locomotive loco : model.getLocomotives()) {
                if (loco.getTrain() != null && Point.distance(loco.getPosition(), pos) < 2.0) {
                    audioController.stopSynthesizer(loco.getId());
                }
            }
        }
    }

    @Override
    public void onLink(Train train) {
        if (eventSoundsSuppressed) {
            return;
        }
        audioController.playOneShot("link", model.getCursor().getPosition().getX(),
                model.getCursor().getPosition().getY());
    }

    @Override
    public void onUnlink(Train train) {
        if (eventSoundsSuppressed) {
            return;
        }
        audioController.playOneShot("link", model.getCursor().getPosition().getX(),
                model.getCursor().getPosition().getY());
    }

    public void updateHUD() {
        if (hud != null) {
            hud.updateHUD();
        }
    }

    /**
     * Applies the day/night palette (ADR-022 phase 1) to the ambient light, the sun, the sky colour
     * and the board; the sun direction follows {@code SolarModel} for the world latitude.
     */
    private void updateDayNight() {
        if (model == null || model.getGameClock() == null) {
            return;
        }
        letrain.time.GameClock clock = model.getGameClock();
        letrain.time.GameTime now = clock.now();
        double ratio = clock.getDayNightRatio();
        setColor(ambientAttribute.color, palette.color(VisualPalette.Token.AMBIENT_LIGHT, ratio));
        setColor(sunLight.color, palette.color(VisualPalette.Token.SUN_LIGHT, ratio));
        setColor(tableDiffuse.color, palette.color(VisualPalette.Token.TABLE_BOARD, ratio));
        setColor(skyColor, palette.color(VisualPalette.Token.SKY, ratio));
        setColor(voidColor, palette.color(VisualPalette.Token.VOID, ratio));
        setColor(gridDiffuse.color, palette.color(VisualPalette.Token.TABLE_GRID, ratio));
        setColor(boxDiffuse.color, palette.color(VisualPalette.Token.DECOR_BOX, ratio));
        resourceContext.applyTerrainPalette(palette, ratio);

        int dayOfYear = letrain.time.SolarModel.dayOfYear(now.day());
        double hour = now.hour() + now.minute() / 60.0;
        double latitude = clock.getLatitude();
        double elevation =
                Math.max(2.0, letrain.time.SolarModel.elevationDegrees(dayOfYear, hour, latitude));
        double azimuth = letrain.time.SolarModel.azimuthDegrees(dayOfYear, hour, latitude);
        double e = Math.toRadians(elevation);
        double a = Math.toRadians(azimuth);
        sunLight.direction.set((float) (-Math.cos(e) * Math.sin(a)), (float) -Math.sin(e),
                (float) (Math.cos(e) * Math.cos(a))).nor();
    }

    /** Clock day/night ratio, or 0 (day) when there is no clock. */
    private double dayNightRatio() {
        if (model == null || model.getGameClock() == null) {
            return 0.0;
        }
        return model.getGameClock().getDayNightRatio();
    }

    /**
     * Draws the soft ground pools of the nearest locomotive headlights; off while the sun is up
     * (phase 1e). Positions come from the rendered sources collected by the vehicle renderer this
     * frame, so the pool glides with the train instead of jumping cell by cell. The falloff is
     * computed per fragment (#690) and the plane sits above the per-cell ballast boxes, so no cell
     * structure is visible.
     */
    private void renderHeadlightGlows(double ratio) {
        if (headlightGlowRenderer == null || cam == null
                || VisualPalette.lightsOnFactor(ratio) <= 0f) {
            return;
        }
        setColor(headlightColor, palette.color(VisualPalette.Token.EMISSIVE_HEADLIGHT, ratio));
        List<Headlights.Source> nearest = Headlights.nearestTo(renderer.getHeadlightSources(),
                cam.position, HeadlightGlows.MAX_SOURCES, nearestSources);
        headlightGlowRenderer.render(cam, nearest, headlightColor, ratio);
    }

    /**
     * Draws the red ground pools of the lit tail lamps (#796), reusing the headlight pool renderer
     * with a red tint and its own cap. The sources only exist while a lamp is lit and blinking on,
     * so the pool glides and vanishes with its lamp; off by day, like the headlights.
     */
    private void renderTailLampGlows(double ratio) {
        List<Headlights.Source> sources = renderer.getTailLampSources();
        if (headlightGlowRenderer == null || cam == null || sources.isEmpty()
                || VisualPalette.lightsOnFactor(ratio) <= 0f) {
            return;
        }
        setColor(tailLampColor, Gdx3DResourceContext.LAMP_RED_RGB);
        List<Headlights.Source> nearest =
                Headlights.nearestTo(sources, cam.position, TailLamps.MAX_SOURCES, nearestSources);
        headlightGlowRenderer.render(cam, nearest, tailLampColor, ratio);
    }

    /**
     * Screen Y (from the bottom, like glScissor) of the horizon: the camera pitch projected with
     * the vertical FOV. Looking down, the horizon sits above the centre; looking up, below.
     */
    private int horizonScreenY() {
        double halfFov = Math.toRadians(cam.fieldOfView / 2.0);
        double pitch = Math.asin(Math.max(-1.0, Math.min(1.0, -cam.direction.y)));
        double ndc = Math.tan(pitch) / Math.tan(halfFov);
        int height = Gdx.graphics.getHeight();
        return (int) Math.max(0, Math.min(height, Math.round(height * (1 + ndc) / 2.0)));
    }

    private static void setColor(Color target, int rgb) {
        target.set(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f,
                1f);
    }

    @Override
    public void onExitGame() {
        dispose();
        Gdx.app.exit();
        System.exit(0);
    }

    private void createCompassModel() {
        ModelBuilder mb = new ModelBuilder();
        mb.begin();

        // Base Circle
        com.badlogic.gdx.graphics.g3d.utils.MeshPartBuilder mpb = mb.part("base", GL20.GL_LINES,
                Usage.Position | Usage.ColorUnpacked, new com.badlogic.gdx.graphics.g3d.Material());
        mpb.setColor(Color.WHITE);
        float radius = 0.8f;
        int segments = 32;
        for (int i = 0; i < segments; i++) {
            float a1 = (float) i / segments * com.badlogic.gdx.math.MathUtils.PI2;
            float a2 = (float) (i + 1) / segments * com.badlogic.gdx.math.MathUtils.PI2;
            mpb.line(com.badlogic.gdx.math.MathUtils.cos(a1) * radius, 0,
                    com.badlogic.gdx.math.MathUtils.sin(a1) * radius,
                    com.badlogic.gdx.math.MathUtils.cos(a2) * radius, 0,
                    com.badlogic.gdx.math.MathUtils.sin(a2) * radius);
        }

        // Needle North (Red)
        mpb = mb.part("needleN", GL20.GL_TRIANGLES, Usage.Position | Usage.ColorUnpacked,
                new com.badlogic.gdx.graphics.g3d.Material());
        mpb.setColor(Color.RED);
        float needleLength = 0.45f;
        float needleWidth = 0.10f;
        mpb.triangle(new com.badlogic.gdx.math.Vector3(-needleWidth, 0, 0),
                new com.badlogic.gdx.math.Vector3(needleWidth, 0, 0),
                new com.badlogic.gdx.math.Vector3(0, 0, -needleLength));

        // Needle South (White)
        mpb = mb.part("needleS", GL20.GL_TRIANGLES, Usage.Position | Usage.ColorUnpacked,
                new com.badlogic.gdx.graphics.g3d.Material());
        mpb.setColor(Color.WHITE);
        mpb.triangle(new com.badlogic.gdx.math.Vector3(-needleWidth, 0, 0),
                new com.badlogic.gdx.math.Vector3(needleWidth, 0, 0),
                new com.badlogic.gdx.math.Vector3(0, 0, needleLength));

        compassModel = mb.end();
        compassInstance = new ModelInstance(compassModel);
    }

    private void renderCompass() {
        int size = 150;
        int padding = 20;
        int x = Gdx.graphics.getWidth() - size - padding;
        int y = Gdx.graphics.getHeight() - size - padding;

        if (compassCam == null) {
            compassCam = new com.badlogic.gdx.graphics.PerspectiveCamera(45, size, size);
            compassCam.near = 0.1f;
            compassCam.far = 10f;
        }

        compassCam.viewportWidth = size;
        compassCam.viewportHeight = size;

        // Sync compass camera with main camera rotation
        compassCam.direction.set(cam.direction);
        compassCam.up.set(cam.up);
        compassCam.position.set(cam.direction).scl(-2.5f);
        compassCam.update();

        Gdx.gl.glViewport(x, y, size, size);
        Gdx.gl.glClear(GL20.GL_DEPTH_BUFFER_BIT);

        modelBatch.begin(compassCam);
        modelBatch.render(compassInstance);
        modelBatch.end();

        // 3D Labels (Decals)
        float labelRadius = 0.55f; // Inside 0.8f circle
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        if (compassCameraGroupStrategy == null) {
            compassCameraGroupStrategy =
                    new com.badlogic.gdx.graphics.g3d.decals.CameraGroupStrategy(compassCam);
        }
        decalBatch.setGroupStrategy(compassCameraGroupStrategy);

        addCompassDecal("N", 0, 0.02f, -labelRadius);
        addCompassDecal("S", 0, 0.02f, labelRadius);
        addCompassDecal("E", labelRadius, 0.02f, 0);
        addCompassDecal("W", -labelRadius, 0.02f, 0);

        decalBatch.flush();

        // Restore main scene strategy
        decalBatch.setGroupStrategy(cameraGroupStrategy);

        // Restore global viewport
        Gdx.gl.glViewport(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    private void addCompassDecal(String text, float x, float y, float z) {
        com.badlogic.gdx.graphics.g3d.decals.Decal d = getGlyphDecal(text.charAt(0));
        if (d != null) {
            d.setPosition(x, y, z);
            d.setScale(0.4f);
            d.setColor(com.badlogic.gdx.graphics.Color.WHITE);
            // Flat on the compass floor, North is -Z
            d.lookAt(new com.badlogic.gdx.math.Vector3(x, y + 1, z),
                    new com.badlogic.gdx.math.Vector3(0, 0, -1));
            decalBatch.add(d);
        }
    }
}
