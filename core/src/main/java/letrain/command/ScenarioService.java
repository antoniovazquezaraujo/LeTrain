package letrain.command;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import letrain.mvp.Model;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared file operations for the console and the scenario editor. */
public final class ScenarioService {
    private static final Logger log = LoggerFactory.getLogger(ScenarioService.class);
    private final BiConsumer<String, String> notify;
    private final Consumer<File> saved;

    public ScenarioService(BiConsumer<String, String> notify, Consumer<File> saved) {
        this.notify = notify;
        this.saved = saved;
    }

    public void exportJournal(File file, Model model, CommandJournal journal) {
        if (file == null) {
            return;
        }
        List<String> entries = journal.appliedEntries();
        if (entries.isEmpty()) {
            notify.accept("Scenario",
                    "Cannot export: nothing recorded yet (toggle Record/edit mode with 'R' and edit).");
            return;
        }
        try {
            exportText(file, ScenarioExporter.render(model, entries));
        } catch (RuntimeException e) {
            reportFailure(file, e);
        }
    }

    /** Preserve manual edits, including comments and whitespace. */
    public void exportText(File file, String text) {
        if (file == null || text == null) {
            return;
        }
        File target = FileNames.withScenarioExtension(file);
        try {
            Files.writeString(target.toPath(), text);
        } catch (IOException | RuntimeException e) {
            reportFailure(target, e);
            return;
        }
        saved.accept(target);
    }

    private void reportFailure(File file, Exception e) {
        log.error("Error saving scenario to {}", file.getAbsolutePath(), e);
        notify.accept("Scenario Error", "Could not save scenario: " + e.getMessage());
    }
}
