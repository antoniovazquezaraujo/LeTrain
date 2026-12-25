package letrain.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.function.BooleanSupplier;
import letrain.map.Point;
import letrain.mvp.Presenter;
import letrain.mvp.StarterScenario;
import letrain.mvp.View;
import letrain.mvp.impl.Model;
import letrain.mvp.impl.RailTrackMaker;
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
        ScenarioFile.Scenario scenario = ScenarioFile.parse(ScenarioFile
                .compose(parts.scenarioText(), parts.configurationText(), parts.programText()));
        model = new Model(scenario.seed());
        model.applyScenarioConfiguration(scenario.configuration());
        model.postLoadInit();
        model.getEconomyManager().setFreeConstruction(true);
        model.updateGroundMap(new Point(-30, -30), 60, 60);
        model.setMode(Model.GameMode.RAILS);
        Presenter presenter = mock(Presenter.class);
        when(presenter.getModel()).thenReturn(model);
        when(presenter.getView()).thenReturn(mock(View.class));
        TurtleBuilder builder = new TurtleBuilder(model, new RailTrackMaker(presenter));
        for (String command : scenario.buildCommands()) {
            assertNull(PlayerCommandExecutor.execute(command, model, null, null, builder), command);
        }
        for (String command : scenario.startCommands()) {
            assertNull(PlayerCommandExecutor.execute(command, model, null, null, builder), command);
        }
        if (!scenario.program().isBlank()) {
            assertEquals(java.util.List.of(), model.setProgram(scenario.program()));
        }
        assertEquals(1, model.getLocomotives().size());
        assertEquals(-8, position());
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
