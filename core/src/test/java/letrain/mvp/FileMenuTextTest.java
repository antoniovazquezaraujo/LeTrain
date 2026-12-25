package letrain.mvp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import letrain.mvp.FileMenuText.Command;
import letrain.mvp.FileMenuText.Item;
import letrain.mvp.FileMenuText.MenuState;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("File menu wording and states (#743/#746, settings #764)")
class FileMenuTextTest {

    private static List<Item> terminalItems(boolean hasGame) {
        return FileMenuText.items(MenuState.terminal(hasGame));
    }

    @Test
    @DisplayName("the menu has New/Load/Save/Scenarios/Settings/Quit in this order, with no window title")
    void should_DefineTheMenuStructure() {
        assertEquals(
                List.of(Command.NEW, Command.LOAD, Command.SAVE, Command.SCENARIOS,
                        Command.SETTINGS, Command.QUIT),
                terminalItems(true).stream().map(Item::command).toList());
    }

    @Test
    @DisplayName("2D in-game: every row is actionable, Settings included since S3b")
    void should_DefineTheInGameStates() {
        List<Item> items = terminalItems(true);

        assertTrue(items.get(0).enabled(), "New opens the New Game dialog since S2");
        assertTrue(items.get(1).enabled(), "Load works from the File menu");
        assertTrue(items.get(2).enabled(), "Save works while a game is running");
        assertTrue(items.get(3).enabled(), "Scenarios opens the picker");
        assertTrue(items.get(4).enabled(), "Settings opens the in-game dialog (#764)");
        assertTrue(items.get(5).enabled(), "Quit replaces the old direct Esc exit");
    }

    @Test
    @DisplayName("Both boot menus offer exercises and keep Settings locked until a game starts")
    void should_DefineTheBootMenuStates() {
        List<Item> items = terminalItems(false);
        assertEquals(items, FileMenuText.items(MenuState.graphic(false)));
        assertEquals(
                List.of(Command.LEARN, Command.NEW, Command.LOAD, Command.SCENARIOS,
                        Command.SETTINGS, Command.QUIT),
                items.stream().map(Item::command).toList());
        assertEquals(List.of("Learn to play", "New", "Load", "Scenarios", "Settings", "Quit"),
                items.stream().map(FileMenuText::displayLabel).toList());
        for (Item item : items) {
            if (item.command() == Command.SETTINGS) {
                assertFalse(item.enabled());
                assertEquals("no game in progress", item.disabledReason());
            } else {
                assertTrue(item.enabled(), item.label());
                assertEquals("", item.disabledReason());
            }
        }
    }

    @Test
    @DisplayName("3D in-game: every row is actionable, Settings included since S4b")
    void should_Define3DInGameStates() {
        List<Item> items = FileMenuText.items(MenuState.graphic(true));

        assertTrue(items.get(0).enabled(), "New opens the 3D New Game dialog since S4 (#777)");
        assertTrue(items.get(1).enabled(), "Load works from the File menu");
        assertTrue(items.get(2).enabled(), "Save works while a game is running");
        assertTrue(items.get(3).enabled(), "Scenarios opens the picker");
        assertTrue(items.get(4).enabled(), "Settings opens the 3D dialog (#778)");
        assertTrue(items.get(5).enabled(), "Quit replaces the old direct Esc exit");
    }

    @Test
    @DisplayName("Both in-game menus share labels and commands")
    void should_RenderTheDisplayLabels() {
        List<Item> items = terminalItems(true);
        assertEquals(items, FileMenuText.items(MenuState.graphic(true)));
        assertEquals(List.of("New", "Load", "Save", "Scenarios", "Settings", "Quit"),
                items.stream().map(FileMenuText::displayLabel).toList());
    }

    @Test
    @DisplayName("#803: every File row maps to its Alt mnemonic P/N/L/C/S/E/Q")
    void should_MapMnemonicLetters() {
        assertEquals('N', FileMenuText.mnemonic(Command.NEW));
        assertEquals('L', FileMenuText.mnemonic(Command.LOAD));
        assertEquals('S', FileMenuText.mnemonic(Command.SAVE));
        assertEquals('E', FileMenuText.mnemonic(Command.SETTINGS),
                "Settings takes E so it never collides with Save's S");
        assertEquals('Q', FileMenuText.mnemonic(Command.QUIT));
    }

    @Test
    @DisplayName("#803: the mnemonics are unique")
    void should_KeepMnemonicLettersUnique() {
        Set<Character> letters = new HashSet<>();
        for (Command command : Command.values()) {
            assertTrue(letters.add(FileMenuText.mnemonic(command)),
                    "duplicate mnemonic for " + command);
        }

        assertEquals(Command.values().length, letters.size());
        assertNotEquals(FileMenuText.mnemonic(Command.SAVE),
                FileMenuText.mnemonic(Command.SETTINGS));
    }

    @Test
    @DisplayName("#803: byHotkey resolves every letter case-insensitively and ignores others")
    void should_ResolveHotkeys() {
        for (Command command : Command.values()) {
            char letter = FileMenuText.mnemonic(command);
            assertEquals(command, FileMenuText.byHotkey(letter).orElseThrow());
            assertEquals(command,
                    FileMenuText.byHotkey(Character.toLowerCase(letter)).orElseThrow(),
                    "Alt+letter is case-insensitive");
        }

        assertTrue(FileMenuText.byHotkey('X').isEmpty());
        assertEquals(Command.SCENARIOS, FileMenuText.byHotkey('C').orElseThrow());
        assertEquals(Command.LEARN, FileMenuText.byHotkey('P').orElseThrow());
        assertTrue(FileMenuText.byHotkey('1').isEmpty());
        assertTrue(FileMenuText.byHotkey(' ').isEmpty());
    }
}
