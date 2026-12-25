package letrain.mvp;

import java.util.List;
import letrain.utils.ValidationUtils;

/**
 * Presentation-neutral definition of the File menu (opened with {@code Esc} in both clients). The
 * 2D terminal and the 3D HUD build their menu from {@link #items(MenuState)} so the structure, the
 * words and the states cannot drift apart.
 *
 * Scenarios are always available. Learn to play is a boot shortcut and Save requires a game.
 */
public final class FileMenuText {

    /** What a row does when the player picks it. */
    public enum Command {
        LEARN, NEW, LOAD, SCENARIOS, SAVE, SETTINGS, QUIT
    }

    /**
     * One row of the menu: its command, the wording, whether it is enabled and the reason shown
     * while it is locked.
     */
    public record Item(Command command, String label, boolean enabled, String disabledReason) {
        public Item {
            ValidationUtils.requireNonNull(command, "command must not be null");
            ValidationUtils.requireNonNull(label, "label must not be null");
        }
    }

    /**
     * Reason shown on {@code Settings} at the boot menu: there is no running game to configure yet
     * (D8, S3b).
     */
    public static final String SAVE_NO_GAME_REASON = "no game in progress";

    /**
     * What the client opening the menu can offer and in which state: whether a game is running
     * (boot menu vs in-game), whether the New Game flow is available, whether the in-game Settings
     * dialog is available (S3b) and the lock reasons the client wants to show.
     */
    public record MenuState(boolean hasGame, boolean newGameEnabled, String newGameLockReason,
            boolean settingsEnabled, String settingsLockReason) {
        public MenuState {
            ValidationUtils.requireNonNull(newGameLockReason, "newGameLockReason must not be null");
            ValidationUtils.requireNonNull(settingsLockReason,
                    "settingsLockReason must not be null");
        }

        /**
         * 2D terminal state. {@code hasGame} is false at the boot menu (cover dismissed, no game
         * started yet): {@code Settings} is then disabled with {@link #SAVE_NO_GAME_REASON}.
         */
        public static MenuState terminal(boolean hasGame) {
            return new MenuState(hasGame, true, "", hasGame, SAVE_NO_GAME_REASON);
        }

        /**
         * 3D client state since S4 (#777)/S4b (#778): {@code New} is enabled and opens the 3D New
         * Game dialog, {@code Settings} is enabled with a running game and opens the 3D Settings
         * dialog. {@code hasGame} is false at the boot menu (cover dismissed, no game started yet),
         * so {@code Settings} is disabled with {@link #SAVE_NO_GAME_REASON}, exactly like 2D.
         */
        public static MenuState graphic(boolean hasGame) {
            return new MenuState(hasGame, true, "", hasGame, SAVE_NO_GAME_REASON);
        }
    }

    private static final String NEW_LABEL = "New";
    private static final String LOAD_LABEL = "Load";
    private static final String SAVE_LABEL = "Save";
    private static final String SETTINGS_LABEL = "Settings";
    private static final String QUIT_LABEL = "Quit";

    /**
     * The rows in display order for the given state; both clients iterate this list to build their
     * menu.
     */
    public static List<Item> items(MenuState state) {
        ValidationUtils.requireNonNull(state, "state must not be null");
        Item newGame =
                new Item(Command.NEW, NEW_LABEL, state.newGameEnabled(), state.newGameLockReason());
        Item load = new Item(Command.LOAD, LOAD_LABEL, true, "");
        Item settings = new Item(Command.SETTINGS, SETTINGS_LABEL, state.settingsEnabled(),
                state.settingsLockReason());
        Item quit = new Item(Command.QUIT, QUIT_LABEL, true, "");
        Item scenarios = new Item(Command.SCENARIOS, "Scenarios", true, "");
        if (!state.hasGame()) {
            return List.of(new Item(Command.LEARN, "Learn to play", true, ""), newGame, load,
                    scenarios, settings, quit);
        }
        return List.of(newGame, load, new Item(Command.SAVE, SAVE_LABEL, true, ""), scenarios,
                settings, quit);
    }

    /** Alt access keys are unique across both menus. */
    public static char mnemonic(Command command) {
        ValidationUtils.requireNonNull(command, "command must not be null");
        switch (command) {
            case LEARN:
                return 'P';
            case SCENARIOS:
                return 'C';
            case NEW:
                return 'N';
            case LOAD:
                return 'L';
            case SAVE:
                return 'S';
            case SETTINGS:
                return 'E';
            case QUIT:
                return 'Q';
            default:
                return '?';
        }
    }

    /** Command whose Alt access key is {@code key} (case-insensitive), empty for any other. */
    public static java.util.Optional<Command> byHotkey(char key) {
        char letter = Character.toUpperCase(key);
        for (Command command : Command.values()) {
            if (mnemonic(command) == letter) {
                return java.util.Optional.of(command);
            }
        }
        return java.util.Optional.empty();
    }

    /**
     * What the player reads: always the bare label. The disabled state is enough; the lock reason
     * stays in {@link Item#disabledReason()} for the clients that can show it on hover (the 3D
     * tooltip, #802) and the terminal simply greys the row out.
     */
    public static String displayLabel(Item item) {
        ValidationUtils.requireNonNull(item, "item must not be null");
        return item.label();
    }

    private FileMenuText() {}
}
