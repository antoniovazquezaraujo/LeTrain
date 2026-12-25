package letrain.mvp;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Built-in exercises shared by both clients. */
public enum StarterScenario {
    DRIVE("01-drive.ltr", "1. Drive a train",
            "Drive mode (d) | Up once to start | Down once to stop"), STOP("02-stop.ltr",
                    "2. Stop at a sensor",
                    "Watch the train brake at the sensor on the right."), SHUTTLE("03-shuttle.ltr",
                            "3. Run a shuttle", "Watch the train wait and reverse at each sensor.");

    private final String file;
    private final String label;
    private final String hint;

    StarterScenario(String file, String label, String hint) {
        this.file = file;
        this.label = label;
        this.hint = hint;
    }

    public String label() {
        return label;
    }

    public String confirmationMessage() {
        return "Start " + label + "? Unsaved progress will be lost.";
    }

    public String hint() {
        return hint;
    }

    public String text() throws IOException {
        try (InputStream input = StarterScenario.class.getResourceAsStream("/scenarios/" + file)) {
            if (input == null) {
                throw new IOException("Missing built-in scenario " + file);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
