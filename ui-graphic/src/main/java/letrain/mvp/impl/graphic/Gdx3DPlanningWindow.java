package letrain.mvp.impl.graphic;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.HorizontalGroup;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.Window;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import letrain.construction.PlannedWork;
import letrain.construction.WorkQuote;
import letrain.mvp.Model;

/**
 * Scene2D Planning window of the 3D client.
 *
 * <p>
 * It is the view counterpart of the 2D {@code ConstructionPlansDialog}: it shows the existing
 * planned works, keeps the selected row across refreshes and translates the action buttons into
 * {@link GraphicPresenter} calls. Add and Edit return control to the map for route preview.
 *
 * <p>
 * The table formatting lives in {@link PlanningTableModel}; this class only builds actors and wires
 * input. All decisions about lifecycle, cash and quotes stay in the presenter.
 */
final class Gdx3DPlanningWindow {

    private static final float WINDOW_MAX_WIDTH = 1280f;
    private static final float WINDOW_MAX_HEIGHT = 620f;
    private static final Color ROW_BG = new Color(0.12f, 0.12f, 0.12f, 1f);

    private final Stage stage;
    private final Skin skin;
    private final Model model;
    private final GraphicPresenter view;

    private Window window;
    private boolean openScheduled;
    private boolean disposed;
    private Actor blocker;
    private Table rowsTable;
    private ScrollPane rowsScroll;
    private Label totalLabel;
    private float rowScale;
    private TextButton addButton;
    private TextButton editButton;
    private TextButton runButton;
    private TextButton pauseButton;
    private TextButton resumeButton;
    private TextButton cancelButton;
    private TextButton deleteButton;
    private TextButton quotesButton;
    private final List<TextButton> actionButtons = new ArrayList<>();
    private final Map<TextButton, Runnable> actionRunnables = new LinkedHashMap<>();
    private final Map<Character, TextButton> hotkeyButtons = new LinkedHashMap<>();

    private List<PlannedWork> works = List.of();
    private final Map<Integer, Table> rowButtons = new LinkedHashMap<>();
    private int selectedId = -1;
    private String lastSignature = "";
    private Model.GameMode returnMode;
    private Dialog quoteDialog;
    private Actor quoteBlocker;
    private PlannedWork quoteWork;
    private List<WorkQuote> quoteOptions = List.of();
    private final List<Table> quoteRowTables = new ArrayList<>();
    private int quoteSelectedIndex = -1;

    Gdx3DPlanningWindow(Stage stage, Skin skin, Model model, GraphicPresenter view) {
        this.stage = stage;
        this.skin = skin;
        this.model = model;
        this.view = view;
    }

    boolean isOpen() {
        return window != null || openScheduled;
    }

    /** Creates and centres the window on the first call; brings it back to front afterwards. */
    void open() {
        open(-1);
    }

    /** A route just saved or edited should be in view and ready for the Quotes action. */
    void open(int workId) {
        if (disposed) {
            return;
        }
        if (workId >= 0) {
            selectedId = workId;
        }
        if (window != null) {
            window.toFront();
            if (workId >= 0) {
                refresh();
            }
            return;
        }
        if (openScheduled) {
            return;
        }
        openScheduled = true;
        Gdx.app.postRunnable(this::build);
    }

    void toFront() {
        if (window != null) {
            window.toFront();
        }
    }

    private void build() {
        openScheduled = false;
        if (disposed || window != null) {
            return;
        }
        returnMode = model.getMode() == Model.GameMode.PLANNED_WORKS ? model.getPreviousMode()
                : model.getMode();

        window = new Window("Planning", skin.get("dialog", Window.WindowStyle.class));
        window.setModal(true);
        window.setMovable(true);
        window.setResizable(false);
        window.padTop(35f);

        Table root = new Table();
        root.pad(10f);
        root.defaults().space(6f);

        Table headerRow = new Table();
        headerRow.setBackground(skin.newDrawable("white", Color.CYAN));
        float width = Math.min(WINDOW_MAX_WIDTH, stage.getWidth() * 0.94f);
        Label header = new Label(PlanningTableModel.HEADER, skin, "monospace");
        // Fit all columns down to a readable minimum. Narrower screens can pan the rows.
        rowScale = Math.max(0.8f, Math.min(1f, (width - 56f) / header.getPrefWidth()));
        header.setFontScale(rowScale);
        header.setColor(Color.BLACK);
        header.setEllipsis(true);
        // No extra horizontal padding: the header and every data row start at the same x, so the
        // fixed-width columns line up exactly as they do in the 2D terminal.
        headerRow.add(header).minWidth(0).growX().pad(2f, 0f, 2f, 0f);
        root.add(headerRow).growX().row();

        rowsTable = new Table();
        rowsTable.top().left();
        rowsTable.defaults().space(2f);
        rowsScroll = new ScrollPane(rowsTable, skin);
        rowsScroll.setFadeScrollBars(false);
        // A very narrow window can still show the whole fixed-width table by scrolling sideways.
        rowsScroll.setScrollingDisabled(false, false);
        rowsScroll.setScrollbarsOnTop(true);
        root.add(rowsScroll).grow().row();

        totalLabel = new Label("", skin, "monospace");
        totalLabel.setColor(Color.WHITE);
        root.add(totalLabel).left().row();

        HorizontalGroup actions =
                new HorizontalGroup().wrap().left().rowLeft().space(8f).wrapSpace(6f);
        actionButtons.clear();
        actionRunnables.clear();
        hotkeyButtons.clear();
        addButton = actionButton('A', "Add", () -> previewRoute(-1));
        editButton = actionButton('E', "Edit", () -> previewRoute(selectedId));
        quotesButton = actionButton('Q', "Quotes", this::chooseQuote);
        runButton = actionButton('R', "Run", this::runSelected);
        pauseButton = actionButton('P', "Pause", this::pauseSelected);
        resumeButton = actionButton('S', "Resume", this::resumeSelected);
        cancelButton = actionButton('X', "Cancel", this::cancelSelected);
        deleteButton = actionButton('D', "Delete", this::deleteSelected);
        actionButton('C', "Close", this::close);
        actionButtons.forEach(actions::addActor);
        root.add(actions).growX().row();

        Label hint = new Label("[j/k] Select  [Tab] Focus  [Enter] Activate  [Esc] Close", skin,
                "monospace");
        hint.setColor(Color.LIGHT_GRAY);
        hint.setWrap(true);
        root.add(hint).growX().row();

        window.add(root).grow();
        installKeyboard();

        window.pack();
        float height = Math.min(WINDOW_MAX_HEIGHT, stage.getHeight() * 0.9f);
        window.setSize(width, height);
        window.setPosition((stage.getWidth() - width) / 2f, (stage.getHeight() - height) / 2f);
        blocker = new Actor();
        blocker.setBounds(0, 0, stage.getWidth(), stage.getHeight());
        blocker.addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                return true;
            }
        });
        stage.addActor(blocker);
        stage.addActor(window);
        stage.setKeyboardFocus(rowsTable);

        refresh();
    }

    private void previewRoute(int workId) {
        close();
        view.beginRoutePreview(workId);
    }

    private TextButton actionButton(char hotkey, String label, Runnable action) {
        TextButton button =
                new TextButton("[" + Character.toUpperCase(hotkey) + "] " + label, skin);
        button.pad(4f, 5f, 4f, 5f);
        actionButtons.add(button);
        actionRunnables.put(button, action);
        hotkeyButtons.put(Character.toLowerCase(hotkey), button);
        button.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                if (!button.isDisabled()) {
                    stage.setKeyboardFocus(button);
                    paintActionFocus();
                    action.run();
                }
            }
        });
        return button;
    }

    /**
     * Window-level keys: j/k and arrows move the selection, letter mnemonics run the available
     * actions and Esc closes. The listener lives on the window, so it also receives the events
     * bubbled from the focused row or footer button.
     */
    private void installKeyboard() {
        window.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ESCAPE) {
                    close();
                    return true;
                }
                if (keycode == Input.Keys.TAB) {
                    moveActionFocus(isShiftPressed() ? -1 : 1);
                    return true;
                }
                if (keycode == Input.Keys.UP || keycode == Input.Keys.K) {
                    moveSelection(-1);
                    return true;
                }
                if (keycode == Input.Keys.DOWN || keycode == Input.Keys.J) {
                    moveSelection(1);
                    return true;
                }
                if (isAltPressed() && keycode >= Input.Keys.A && keycode <= Input.Keys.Z) {
                    char letter = (char) ('a' + keycode - Input.Keys.A);
                    if (triggerHotkey(letter)) {
                        return true;
                    }
                }
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER
                        || keycode == Input.Keys.SPACE) {
                    activateFocusedAction();
                    return true;
                }
                return true;
            }

            @Override
            public boolean keyTyped(InputEvent event, char character) {
                if (!isAltPressed()) {
                    triggerHotkey(Character.toLowerCase(character));
                }
                // The window is modal: it consumes every typed key, even when no shortcut matches.
                return true;
            }
        });
    }

    /** Runs the action attached to a visible hotkey; disabled actions are ignored. */
    private boolean triggerHotkey(char hotkey) {
        TextButton button = hotkeyButtons.get(Character.toLowerCase(hotkey));
        if (button == null || button.isDisabled()) {
            return false;
        }
        Runnable action = actionRunnables.get(button);
        if (action == null) {
            return false;
        }
        stage.setKeyboardFocus(button);
        paintActionFocus();
        action.run();
        return true;
    }

    /** Tab/Shift+Tab progress through the enabled action buttons; the row is the fallback. */
    private void moveActionFocus(int delta) {
        List<TextButton> enabled =
                actionButtons.stream().filter(button -> !button.isDisabled()).toList();
        if (enabled.isEmpty()) {
            focusSelectedRow();
            return;
        }
        Actor focused = stage.getKeyboardFocus();
        int current = enabled.indexOf(focused);
        int next = current < 0 ? (delta > 0 ? 0 : enabled.size() - 1)
                : Math.floorMod(current + delta, enabled.size());
        stage.setKeyboardFocus(enabled.get(next));
        paintActionFocus();
    }

    /** Enter/Space activates the focused button; on a data row it falls back to Run. */
    private void activateFocusedAction() {
        Actor focused = stage.getKeyboardFocus();
        if (focused instanceof TextButton button && actionButtons.contains(button)) {
            if (!button.isDisabled()) {
                actionRunnables.get(button).run();
            }
            return;
        }
        if (!runButton.isDisabled()) {
            runSelected();
        }
    }

    /** Paints the focused button with the HUD's blue block style. */
    private void paintActionFocus() {
        Actor focused = stage.getKeyboardFocus();
        for (TextButton button : actionButtons) {
            button.setStyle(skin.get(focused == button ? "focused" : "default",
                    TextButton.TextButtonStyle.class));
            button.getLabel().setColor(button.isDisabled() ? Color.GRAY : Color.WHITE);
        }
    }

    /** If the focused action became disabled, return the focus to the selected row. */
    private void ensureActionFocusValid() {
        Actor focused = stage.getKeyboardFocus();
        if (focused instanceof TextButton button && actionButtons.contains(button)
                && button.isDisabled()) {
            focusSelectedRow();
        }
    }

    private static boolean isShiftPressed() {
        return Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);
    }

    private static boolean isAltPressed() {
        return Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT);
    }

    private void pauseSelected() {
        PlannedWork work = selected();
        if (work != null) {
            view.pauseActivePlannedWork(work.id());
            refresh();
        }
    }

    /**
     * Refreshes the table only when the works list or its states/quotes changed, so ticking the
     * simulation while the window is open does not rebuild the actors every frame.
     */
    void update() {
        if (window == null) {
            return;
        }
        String signature = signature();
        if (!signature.equals(lastSignature)) {
            refresh();
        }
    }

    private String signature() {
        StringBuilder builder = new StringBuilder();
        for (PlannedWork work : model.getPlannedWorks().works()) {
            builder.append(work.id()).append(':').append(work.state()).append(':')
                    .append(work.quote()
                            .map(quote -> quote.company().id() + "/" + quote.totalCost())
                            .orElse("-"))
                    .append(':')
                    .append(work.spentCost().isPresent() ? work.spentCost().getAsDouble() : -1)
                    .append(';');
        }
        return builder.toString();
    }

    private void refresh() {
        works = List.copyOf(model.getPlannedWorks().works());
        int selectedIndex = indexOfSelected();
        if (selectedIndex < 0) {
            selectedIndex = PlanningTableModel.clampIndex(0, works.size());
        }
        selectedId = selectedIndex >= 0 ? works.get(selectedIndex).id() : -1;

        rowsTable.clearChildren();
        rowButtons.clear();
        for (int index = 0; index < works.size(); index++) {
            PlannedWork work = works.get(index);
            String text = PlanningTableModel.formatRow(PlanningTableModel.row(work));
            Label label = new Label(text, skin, "monospace");
            label.setFontScale(rowScale);
            label.setAlignment(com.badlogic.gdx.utils.Align.left);
            Table row = new Table();
            row.setTouchable(Touchable.enabled);
            row.add(label).left().expandX().pad(2f, 0f, 2f, 0f);
            row.setBackground(skin.newDrawable("white",
                    work.id() == selectedId ? Gdx3DHud.SELECTED_BG : ROW_BG));
            final int rowIndex = index;
            row.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    select(rowIndex);
                }
            });
            rowsTable.add(row).growX().row();
            rowButtons.put(work.id(), row);
        }
        if (works.isEmpty()) {
            rowsTable.add(new Label("No planned works yet. Press [A] to plan a route.", skin,
                    "monospace")).left().row();
        }
        totalLabel.setText(PlanningTableModel.totalLine(model.getPlannedWorks()));
        updateButtons();
        ensureActionFocusValid();
        lastSignature = signature();
        revealSelectedRow();
        Actor focus = stage.getKeyboardFocus();
        if (!isActionFocused() && (focus == null || isFocusInsideWindow())) {
            if (!works.isEmpty() && selectedId >= 0 && rowButtons.containsKey(selectedId)) {
                stage.setKeyboardFocus(rowButtons.get(selectedId));
            } else {
                // Keep the window-level shortcuts alive after deleting the last row: a removed
                // actor can no longer receive keyboard events.
                stage.setKeyboardFocus(rowsTable);
            }
        }
        paintActionFocus();
    }

    private boolean isActionFocused() {
        return actionButtons.contains(stage.getKeyboardFocus());
    }

    /** True when the stage focus belongs to this window, not to a nested HUD dialog. */
    private boolean isFocusInsideWindow() {
        Actor focus = stage.getKeyboardFocus();
        return focus == window || focus != null && focus.isDescendantOf(window);
    }

    private void updateButtons() {
        PlannedWork selected = selected();
        // Match the 2D list: while a work is running or paused, the list actions that would
        // change another row stay disabled; Resume/Cancel are the only way forward.
        boolean blockingWork = PlanningTableModel.hasBlockingWork(works);
        addButton.setDisabled(blockingWork);
        editButton.setDisabled(blockingWork || !PlanningTableModel.canEdit(selected));
        runButton.setDisabled(blockingWork || !PlanningTableModel.canRun(selected));
        pauseButton.setDisabled(!PlanningTableModel.canPause(selected));
        resumeButton.setDisabled(!PlanningTableModel.canResume(selected));
        cancelButton.setDisabled(!PlanningTableModel.canCancel(selected));
        deleteButton.setDisabled(blockingWork || !PlanningTableModel.canDelete(selected));
        quotesButton.setDisabled(blockingWork || !PlanningTableModel.canChooseQuote(selected));
        for (TextButton button : actionButtons) {
            button.getLabel().setColor(button.isDisabled() ? Color.GRAY : Color.WHITE);
        }
    }

    private PlannedWork selected() {
        return model.getPlannedWorks().find(selectedId).orElse(null);
    }

    private int indexOfSelected() {
        for (int index = 0; index < works.size(); index++) {
            if (works.get(index).id() == selectedId) {
                return index;
            }
        }
        return -1;
    }

    private void select(int index) {
        if (index < 0 || index >= works.size()) {
            return;
        }
        selectedId = works.get(index).id();
        for (Map.Entry<Integer, Table> entry : rowButtons.entrySet()) {
            entry.getValue().setBackground(skin.newDrawable("white",
                    entry.getKey() == selectedId ? Gdx3DHud.SELECTED_BG : ROW_BG));
        }
        updateButtons();
        Table row = rowButtons.get(selectedId);
        if (row != null) {
            stage.setKeyboardFocus(row);
            revealSelectedRow();
        }
        paintActionFocus();
    }

    private void revealSelectedRow() {
        Table row = rowButtons.get(selectedId);
        if (row != null) {
            window.validate();
            rowsScroll.validate();
            rowsTable.validate();
            // Preserve horizontal scrolling when a row is wider than the viewport.
            rowsScroll.scrollTo(rowsScroll.getScrollX(), row.getY(), 0, row.getHeight());
            rowsScroll.updateVisualScroll();
        }
    }

    private void moveSelection(int delta) {
        if (works.isEmpty()) {
            return;
        }
        int index = PlanningTableModel.moveIndex(indexOfSelected(), works.size(), delta);
        select(index);
    }

    private void runSelected() {
        PlannedWork work = selected();
        if (work == null) {
            return;
        }
        view.runPlannedWork(work.id());
        refresh();
    }

    private void resumeSelected() {
        PlannedWork work = selected();
        if (work == null) {
            return;
        }
        view.resumePlannedWork(work.id());
        refresh();
    }

    private void cancelSelected() {
        PlannedWork work = selected();
        if (work == null) {
            return;
        }
        view.showConfirmDialog("Cancel work", "Cancel work #" + work.id()
                + "? Built track remains and the unused budget is refunded minus the cancellation"
                + " penalty.", "Cancel work", () -> {
                    view.cancelPlannedWork(work.id());
                    refresh();
                    focusSelectedRow();
                }, this::focusSelectedRow);
    }

    private void deleteSelected() {
        PlannedWork work = selected();
        if (work == null) {
            return;
        }
        view.deletePlannedWork(work.id());
        refresh();
    }

    private void chooseQuote() {
        PlannedWork work = selected();
        if (work == null) {
            return;
        }
        List<WorkQuote> quotes = view.quotesFor(work);
        if (quoteDialog != null) {
            closeQuoteDialog();
        }
        quoteWork = work;
        quoteOptions = List.copyOf(quotes);
        quoteSelectedIndex = indexOfQuote(work, quoteOptions);
        quoteRowTables.clear();

        quoteDialog = new Dialog("Company quotes", skin.get("dialog", Window.WindowStyle.class));
        quoteDialog.setModal(true);
        quoteDialog.setMovable(true);
        quoteDialog.padTop(35f);

        Table headerRow = new Table();
        headerRow.setBackground(skin.newDrawable("white", Color.CYAN));
        Label header = new Label(PlanningTableModel.quoteHeader(), skin, "monospace");
        header.setColor(Color.BLACK);
        headerRow.add(header).left().expandX().pad(2f, 0f, 2f, 0f);
        quoteDialog.getContentTable().add(headerRow).growX().pad(0f, 12f, 6f, 12f).row();

        Table quoteRows = new Table();
        quoteRows.top().left();
        quoteRows.defaults().space(2f);
        for (int index = 0; index < quoteOptions.size(); index++) {
            WorkQuote quote = quoteOptions.get(index);
            Label label = new Label(PlanningTableModel.formatQuoteRow(quote), skin, "monospace");
            label.setAlignment(com.badlogic.gdx.utils.Align.left);
            label.setColor(quote.feasible() ? Color.WHITE : Color.GRAY);
            Table row = new Table();
            row.setTouchable(Touchable.enabled);
            row.add(label).left().expandX().pad(2f, 0f, 2f, 0f);
            row.setBackground(skin.newDrawable("white",
                    index == quoteSelectedIndex ? Gdx3DHud.SELECTED_BG : ROW_BG));
            final int quoteIndex = index;
            row.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    selectQuoteRow(quoteIndex);
                    activateQuoteSelection();
                }
            });
            quoteRows.add(row).growX().row();
            quoteRowTables.add(row);
        }
        if (quoteOptions.isEmpty()) {
            quoteRows.add(new Label("No companies available.", skin, "monospace")).left().row();
        }
        ScrollPane scroll = new ScrollPane(quoteRows, skin);
        scroll.setFadeScrollBars(false);
        scroll.setScrollingDisabled(false, false);
        scroll.setScrollbarsOnTop(true);
        quoteDialog.getContentTable().add(scroll).grow().pad(0f, 12f, 8f, 12f).row();

        Label hint = new Label("[j/k] Select  [Enter] Choose  [C] Close", skin, "monospace");
        hint.setColor(Color.LIGHT_GRAY);
        quoteDialog.getContentTable().add(hint).left().pad(0f, 12f, 4f, 12f).row();

        TextButton close = new TextButton("[C] Close", skin);
        close.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                closeQuoteDialog();
            }
        });
        quoteDialog.getButtonTable().add(close).width(140f).height(40f).pad(8f);
        quoteBlocker = new Actor();
        quoteBlocker.setBounds(0, 0, stage.getWidth(), stage.getHeight());
        quoteBlocker.addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                return true;
            }
        });
        stage.addActor(quoteBlocker);
        // The chooser is modal: arrows/j/k move the highlighted quote, Enter chooses it and
        // Esc/C closes. Focus stays on Close so the ScrollPane never consumes the arrow keys.
        quoteDialog.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ESCAPE || keycode == Input.Keys.C) {
                    closeQuoteDialog();
                    return true;
                }
                if (keycode == Input.Keys.UP || keycode == Input.Keys.K) {
                    moveQuoteSelection(-1);
                    return true;
                }
                if (keycode == Input.Keys.DOWN || keycode == Input.Keys.J) {
                    moveQuoteSelection(1);
                    return true;
                }
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER
                        || keycode == Input.Keys.SPACE) {
                    activateQuoteSelection();
                    return true;
                }
                return true;
            }

            @Override
            public boolean keyTyped(InputEvent event, char character) {
                return true;
            }
        });
        quoteDialog.show(stage);
        quoteDialog.setWidth(Math.min(WINDOW_MAX_WIDTH, Math.max(720f, stage.getWidth() - 160f)));
        quoteDialog.setHeight(Math.min(420f, Math.max(240f, stage.getHeight() - 160f)));
        quoteDialog.setPosition((stage.getWidth() - quoteDialog.getWidth()) / 2f,
                (stage.getHeight() - quoteDialog.getHeight()) / 2f);
        stage.setKeyboardFocus(close);
        close.setStyle(skin.get("focused", TextButton.TextButtonStyle.class));
    }

    /** Index of the work's current company, or the first quote when there is no current match. */
    private static int indexOfQuote(PlannedWork work, List<WorkQuote> quotes) {
        if (quotes.isEmpty()) {
            return -1;
        }
        String currentCompany = work.quote().map(quote -> quote.company().id()).orElse(null);
        if (currentCompany != null) {
            for (int index = 0; index < quotes.size(); index++) {
                if (currentCompany.equals(quotes.get(index).company().id())) {
                    return index;
                }
            }
        }
        return 0;
    }

    /** Highlights one quote row without choosing it yet. */
    private void selectQuoteRow(int index) {
        if (index < 0 || index >= quoteOptions.size()) {
            return;
        }
        quoteSelectedIndex = index;
        for (int rowIndex = 0; rowIndex < quoteRowTables.size(); rowIndex++) {
            quoteRowTables.get(rowIndex).setBackground(skin.newDrawable("white",
                    rowIndex == quoteSelectedIndex ? Gdx3DHud.SELECTED_BG : ROW_BG));
        }
    }

    private void moveQuoteSelection(int delta) {
        if (quoteOptions.isEmpty()) {
            return;
        }
        selectQuoteRow(
                PlanningTableModel.moveIndex(quoteSelectedIndex, quoteOptions.size(), delta));
    }

    /** Chooses the highlighted quote when it is feasible. */
    private void activateQuoteSelection() {
        if (quoteWork == null || quoteSelectedIndex < 0
                || quoteSelectedIndex >= quoteOptions.size()) {
            return;
        }
        WorkQuote quote = quoteOptions.get(quoteSelectedIndex);
        if (!quote.feasible()) {
            return;
        }
        view.selectQuote(quoteWork, quote);
        closeQuoteDialog();
        refresh();
    }

    private void closeQuoteDialog() {
        if (quoteBlocker != null) {
            quoteBlocker.remove();
            quoteBlocker = null;
        }
        if (quoteDialog != null) {
            quoteDialog.hide();
            quoteDialog.remove();
            quoteDialog = null;
        }
        quoteWork = null;
        quoteOptions = List.of();
        quoteRowTables.clear();
        quoteSelectedIndex = -1;
        focusSelectedRow();
    }

    private void focusSelectedRow() {
        Table row = rowButtons.get(selectedId);
        stage.setKeyboardFocus(row != null ? row : rowsTable);
        paintActionFocus();
    }

    /** Closes the window and restores the mode the player had before opening it. */
    private void close() {
        openScheduled = false;
        closeQuoteDialog();
        if (blocker != null) {
            blocker.remove();
            blocker = null;
        }
        if (window != null) {
            window.remove();
            window = null;
        }
        rowButtons.clear();
        if (model.getMode() == Model.GameMode.PLANNED_WORKS) {
            model.setMode(returnMode);
        }
        stage.setKeyboardFocus(null);
    }

    void dispose() {
        disposed = true;
        openScheduled = false;
        closeQuoteDialog();
        if (blocker != null) {
            blocker.remove();
            blocker = null;
        }
        if (window != null) {
            window.remove();
            window = null;
        }
        rowButtons.clear();
    }
}
