package letrain.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.function.BooleanSupplier;
import letrain.mvp.StarterScenario;
import letrain.mvp.impl.Model;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Starter scenarios replay and run in the simulation")
class StarterScenarioTest {

    private Model model;

    private void load(StarterScenario exercise) throws IOException {
        String text = exercise.text();
        ScenarioCompiler.Result result = ScenarioCompiler.compile(text);
        assertTrue(result.ok(), result.diagnostics().toString());
        ScenarioFile.Parts parts = ScenarioFile.split(text);
        ScenarioReplay replay = ScenarioReplay.build(ScenarioFile.compose(parts.scenarioText(),
                parts.configurationText(), parts.programText()));
        model = replay.model();
        assertEquals(1, model.getLocomotives().size());
        assertEquals(-8, position());
    }

    @Test
    @DisplayName("Scenario commands cannot save, load or quit the running client")
    void rejectsClientCommands() {
        for (String command : List.of("save;", "load;", "quit;")) {
            String text = ScenarioFile.render(1, List.of(), List.of(command));
            IOException failure = assertThrows(IOException.class, () -> ScenarioReplay.build(text));
            assertTrue(failure.getMessage().contains(command), failure.getMessage());
        }
    }

    @Test
    @DisplayName("A malformed program prevents installation of the scenario")
    void rejectsMalformedProgram() {
        String text = ScenarioFile.render(1, List.of(), List.of(), "frobnicate;");
        IOException failure = assertThrows(IOException.class, () -> ScenarioReplay.build(text));
        assertTrue(failure.getMessage().contains("Scenario program"), failure.getMessage());
    }

    @Test
    @DisplayName("An empty build section is a valid starting world")
    void acceptsEmptyBuildSection() throws IOException {
        ScenarioReplay replay = ScenarioReplay.build(ScenarioFile.render(17, List.of()));
        assertEquals(17, replay.model().getSeed());
        CommandJournal journal = new CommandJournal();
        replay.resetJournal(journal);
        assertTrue(journal.entries().isEmpty());
    }

    @Test
    @DisplayName("Replay replaces undo and redo history with the build commands as a fixed base")
    void resetJournal_replacesHistoryWithBuildCommands() throws IOException {
        CommandJournal journal = new CommandJournal();
        journal.record("go 1,1;");
        journal.record("go 2,2;");
        journal.undo(1);
        List<String> build = List.of("go 3,3;", "face e; write 3;");
        ScenarioReplay replay =
                ScenarioReplay.build(ScenarioFile.render(17, build, List.of("go 4,3;")));

        replay.resetJournal(journal);

        assertEquals(build, journal.entries());
        journal.undo(1);
        assertEquals(build, journal.appliedEntries());
    }

    private int position() {
        return model.getLocomotives().get(0).getTrack().getPosition().getX();
    }

    private void advanceUntil(BooleanSupplier reached) {
        for (int tick = 0; tick < 2000 && !reached.getAsBoolean(); tick++) {
            model.getScheduler().tick();
            model.moveLocomotives();
            model.loadAndUnloadTrains();
        }
        assertTrue(reached.getAsBoolean(), () -> "Unexpected final x = " + position());
    }

    @Test
    @DisplayName("The driver can accelerate and brake before the end of the track")
    void drive() throws IOException {
        load(StarterScenario.DRIVE);
        var locomotive = model.getLocomotives().get(0);
        assertTrue(locomotive.isEngineOn());
        locomotive.incSpeed();
        advanceUntil(() -> position() > -8);
        locomotive.decSpeed();
        advanceUntil(() -> locomotive.getSpeed() == 0);
        assertTrue(position() < 12);
    }

    @Test
    @DisplayName("The automatic mission stops at the eastern sensor")
    void stop() throws IOException {
        load(StarterScenario.STOP);
        advanceUntil(() -> position() == 8 && model.getLocomotives().get(0).getSpeed() == 0);
    }

    @Test
    @DisplayName("The shuttle reaches both sensors and sets off again")
    void shuttle() throws IOException {
        load(StarterScenario.SHUTTLE);
        advanceUntil(() -> position() == 8);
        advanceUntil(() -> position() == -8);
        advanceUntil(() -> position() > -8);
    }
}
