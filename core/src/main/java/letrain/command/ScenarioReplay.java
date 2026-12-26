package letrain.command;

import java.io.IOException;
import java.util.List;
import letrain.map.Point;
import letrain.mvp.impl.Model;
import letrain.mvp.impl.RailTrackMaker;

/** A fully built world ready for the client to install, with its exportable recipe. */
public record ScenarioReplay(Model model, List<String> commands) {
    public ScenarioReplay {
        commands = List.copyOf(commands);
    }

    /** Replay without borrowing the running world's presenter, listeners or edit history. */
    public static ScenarioReplay build(String text) throws IOException {
        try {
            ScenarioFile.Scenario scenario = ScenarioFile.parse(text);
            Model model = new Model(scenario.seed());
            model.applyScenarioConfiguration(scenario.configuration());
            model.getEconomyManager().setFreeConstruction(true);
            model.setMode(Model.GameMode.RAILS);
            TurtleBuilder builder = new TurtleBuilder(model, RailTrackMaker.headless(model));
            execute(scenario.buildCommands(), model, builder);
            execute(scenario.startCommands(), model, builder);
            model.getRailMap().forEach(track -> {
                Point p = track.getPosition();
                model.getGroundMap().renderBlock(p.getX() - 2, p.getY() - 2, 5, 5);
            });
            if (scenario.program() != null && !scenario.program().isBlank()) {
                List<String> errors = model.setProgram(scenario.program());
                if (errors != null && !errors.isEmpty()) {
                    throw new IOException("Scenario program: " + String.join("\n", errors));
                }
            }
            return new ScenarioReplay(model, scenario.buildCommands());
        } catch (RuntimeException e) {
            throw new IOException("Cannot build scenario: " + e.getMessage(), e);
        }
    }

    private static void execute(List<String> commands, Model model, TurtleBuilder builder)
            throws IOException {
        for (String command : commands) {
            if (command.isBlank()) {
                continue;
            }
            // Absent file handlers reject file operations. Quit needs an explicit handler
            // because the console defaults to exiting the JVM.
            String error =
                    PlayerCommandExecutor.execute(command, model, null, null, builder, null, () -> {
                        throw new IllegalStateException("Quit is not allowed in a scenario.");
                    }, null, null, false);
            if (error != null) {
                throw new IOException(command + "\n" + error);
            }
        }
    }

    public void resetJournal(CommandJournal journal) {
        journal.clear();
        commands.forEach(journal::record);
        journal.bake();
    }
}
