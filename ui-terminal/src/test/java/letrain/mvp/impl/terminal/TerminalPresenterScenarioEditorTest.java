package letrain.mvp.impl.terminal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import letrain.audio.AudioController;
import letrain.command.CommandJournal;
import letrain.command.UndoRedoHistory;
import letrain.map.Point;
import letrain.mvp.impl.Model;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("2D terminal: scenario editor backend")
class TerminalPresenterScenarioEditorTest {

    private static TerminalPresenter presenterWith(Model model) {
        TerminalView view = mock(TerminalView.class);
        when(view.getScrollOffset()).thenReturn(new Point(0, 0));
        when(view.getCols()).thenReturn(80);
        when(view.getRows()).thenReturn(24);
        TerminalPresenter presenter = new TerminalPresenter(model, view);
        AudioController realAudio = presenter.audioController;
        presenter.audioController = mock(AudioController.class);
        if (realAudio != null) {
            realAudio.stop();
        }
        return presenter;
    }

    @Test
    @DisplayName("getScenarioText returns the world recipe (journal + on start) without the program")
    void getScenarioText_isRecipeWithoutProgram() {
        Model model = new Model(1);
        model.setProgram("sensor 1 on train enter { semaphore 1 open; }");
        TerminalPresenter presenter = presenterWith(model);
        presenter.getModel().getCommandJournal().record("go 0,0; face e; write 1;");

        String text = presenter.getScenarioText();

        assertTrue(text.contains("seed 1"), text);
        assertTrue(text.contains("go 0,0; face e; write 1;"), text);
        assertFalse(text.contains("program {"), "the recipe must not carry the program: " + text);
        assertFalse(text.contains("sensor 1 on train enter"), text);
    }

    @Test
    @DisplayName("getConfigurationText returns the catalogue section (edited in the Config tab)")
    void getConfigurationText_returnsSection() {
        Model model = new Model(1);
        TerminalPresenter presenter = presenterWith(model);

        String text = presenter.getConfigurationText();

        assertTrue(text.startsWith("configuration {"), text);
        assertTrue(text.contains("terrain.waterPercent="), text);
        assertFalse(text.contains("threshold."),
                "the Config tab must come from the catalogue: " + text);
    }

    @Test
    @DisplayName("onExportScenarioText writes the given text verbatim")
    void exportText_writesFile() throws Exception {
        Model model = new Model(1);
        TerminalPresenter presenter = presenterWith(model);
        java.nio.file.Path file = java.nio.file.Files.createTempFile("exp", ".ltr");
        String text = "# LeTrain scenario v1\nseed 1\non build {\n}\n";
        try {
            presenter.onExportScenarioText(file.toFile(), text);
            assertEquals(text, java.nio.file.Files.readString(file));
        } finally {
            java.nio.file.Files.deleteIfExists(file);
        }
    }

    @Test
    @DisplayName("onLoadCommands installs a valid program file (strict syntax)")
    void loadCommands_installsValidProgram() throws Exception {
        Model model = new Model(1);
        TerminalPresenter presenter = presenterWith(model);
        java.nio.file.Path file = java.nio.file.Files.createTempFile("program", ".txt");
        String program = "create itinerary \"r\" {\n"
                + "  add station 1, arrival 9:20, load, departure 9:30\n}\n";
        java.nio.file.Files.writeString(file, program);
        try {
            presenter.onLoadCommands(file.toFile());

            assertEquals(program, model.getProgram(),
                    "the program file must be installed verbatim");
        } finally {
            java.nio.file.Files.deleteIfExists(file);
        }
    }

    @Test
    @DisplayName("onPlayScenarioText rebuilds the world and installs the program")
    void playText_rebuildsWorld() {
        Model model = new Model(1);
        TerminalPresenter presenter = presenterWith(model);
        String text = "# LeTrain scenario v1\n" + "seed 1\n" + "on build {\n"
                + "go 0,0; face e; write 3;\n" + "}\n" + "program {\n"
                + "sensor 1 on train enter { semaphore 1 open; }\n" + "}\n";

        presenter.onPlayScenarioText(text);

        assertFalse(presenter.getModel().getRailMap().getRails().isEmpty(), "rails must exist");
        assertTrue(presenter.getModel().getProgram().contains("sensor 1 on train enter"),
                presenter.getModel().getProgram());
    }

    @Test
    @DisplayName("onPlayScenarioText applies the scenario configuration (wins over the local file)")
    void playText_appliesConfiguration() {
        Model model = new Model(1);
        TerminalPresenter presenter = presenterWith(model);
        String text = "# LeTrain scenario v1\n" + "seed 1\n" + "configuration {\n"
                + "threshold.WATER=99.5\n" + "threshold.ROCK=199.5\n" + "}\n" + "on build {\n"
                + "go 0,0; face e; write 3;\n" + "}\n";

        presenter.onPlayScenarioText(text);

        assertEquals(99.5f, presenter.getModel().getEconomyManager().getWaterThreshold(), 0.001f);
        assertEquals(199.5f, presenter.getModel().getEconomyManager().getRockThreshold(), 0.001f);
    }

    @Test
    @DisplayName("onPlayScenarioText remembers the configuration keys as scenario-locked (S3a)")
    void playText_recordsScenarioLock() {
        Model model = new Model(1);
        TerminalPresenter presenter = presenterWith(model);
        String text = "# LeTrain scenario v1\n" + "seed 1\n" + "configuration {\n"
                + "time.dayDurationSeconds=720\n" + "world.latitude=10.0\n" + "}\n" + "on build {\n"
                + "go 0,0; face e; write 3;\n" + "}\n";

        presenter.onPlayScenarioText(text);

        assertEquals(java.util.Set.of("time.dayDurationSeconds", "world.latitude"),
                presenter.getModel().getScenarioSettingKeys());
        assertEquals(720, presenter.getModel().getEconomyManager().getDayDurationSeconds());
        assertEquals(10.0, presenter.getModel().getGameClock().getLatitude(), 0.001);
    }

    @Test
    @DisplayName("A failed second build command preserves the editing session")
    void playText_preservesEditingSessionOnBuildFailure() {
        assertEditingSessionPreserved("frobnicate;\n}\n");
    }

    @Test
    @DisplayName("An invalid program preserves the editing session")
    void playText_preservesEditingSessionOnProgramFailure() {
        assertEditingSessionPreserved("}\nprogram {\nfrobnicate;\n}\n");
    }

    private void assertEditingSessionPreserved(String ending) {
        Model model = new Model(1);
        TerminalPresenter presenter = presenterWith(model);
        model.setPauseEditing(true);
        CommandJournal journal = model.getCommandJournal();
        journal.startRecording();
        UndoRedoHistory history = presenter.getUndoRedoHistory();
        history.begin(model);
        String edit = "go 7,7; face w; write 1;";
        journal.record(edit);
        history.record(edit);
        String text =
                "# LeTrain scenario v1\nseed 5\non build {\ngo 0,0; face e; write 2;\n" + ending;

        presenter.onPlayScenarioText(text);

        verify(presenter.view).showMessage(anyString(), anyString());
        assertSame(model, presenter.getModel());
        assertTrue(model.getRailMap().getRails().isEmpty());
        assertSame(journal, model.getCommandJournal());
        assertEquals(List.of(edit), journal.entries());
        assertTrue(journal.isRecording());
        assertSame(history, presenter.getUndoRedoHistory());
        assertSame(model, history.live());
        assertEquals(List.of(edit), history.entries());
        assertEquals(1, history.canUndo());
    }

    @Test
    @DisplayName("Export to an existing directory reports an error without announcing success")
    void exportText_reportsWriteFailure(@TempDir Path directory) throws Exception {
        TerminalPresenter presenter = presenterWith(new Model(1));
        Path target = Files.createDirectory(directory.resolve("blocked.ltr"));

        presenter.onExportScenarioText(target.toFile(), "seed 1\n");

        verify(presenter.view).showMessage(eq("Scenario Error"),
                startsWith("Could not save scenario"));
        verify(presenter.view, never()).setStatusBarText(startsWith("Scenario saved"));
        assertTrue(Files.isDirectory(target));
    }
}
