package letrain.mvp.impl.terminal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import letrain.mvp.FileMenuText;
import letrain.mvp.FileMenuText.Command;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("2D File menu state (#746, settings #764)")
class TerminalViewFileMenuStateTest {

    private static FileMenuText.Item item(List<FileMenuText.Item> items, Command command) {
        return items.stream().filter(i -> i.command() == command).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("Boot menu offers practice and scenarios before a game exists")
    void bootMenu_offersStarters() {
        List<FileMenuText.Item> items = TerminalView.fileMenuItems(false);

        assertEquals(
                List.of(Command.LEARN, Command.NEW, Command.LOAD, Command.SCENARIOS,
                        Command.SETTINGS, Command.QUIT),
                items.stream().map(FileMenuText.Item::command).toList());
        assertTrue(item(items, Command.LEARN).enabled());
        assertTrue(item(items, Command.SCENARIOS).enabled());
        assertFalse(item(items, Command.SETTINGS).enabled());
    }

    @Test
    @DisplayName("with a game running every row is actionable, Settings included (#764)")
    void inGame_enablesSaveAndSettings() {
        List<FileMenuText.Item> items = TerminalView.fileMenuItems(true);

        assertFalse(items.stream().anyMatch(i -> i.command() == Command.LEARN));
        assertTrue(item(items, Command.SCENARIOS).enabled());
        assertTrue(item(items, Command.NEW).enabled());
        assertTrue(item(items, Command.SAVE).enabled());
        assertTrue(item(items, Command.SETTINGS).enabled(),
                "Settings opens the in-game dialog since S3b");
    }
}
