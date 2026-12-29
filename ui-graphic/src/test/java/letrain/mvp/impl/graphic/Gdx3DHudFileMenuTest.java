package letrain.mvp.impl.graphic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Window;
import java.util.List;
import letrain.mvp.FileMenuText;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Issue #743/#777: the 3D HUD File menu consumes the shared {@link FileMenuText} rows, so the words
 * and the lock reasons read exactly like the 2D terminal's. Since S4 New is enabled (opens the 3D
 * New Game dialog) and since S4b (#778) Settings is enabled in-game too; only the boot menu
 * disables Save and Settings with the shared no-game reason.
 */
@DisplayName("3D File menu rows")
class Gdx3DHudFileMenuTest {

    @Test
    @DisplayName("Messages and starter help consume gameplay keys and close on Esc before File")
    void messagesConsumeEscapeBeforeFileMenu() {
        Runnable close = mock(Runnable.class);
        InputListener keys = Gdx3DHud.messageKeys(close);

        assertTrue(keys.keyDown(null, Input.Keys.UP));
        assertTrue(keys.keyTyped(null, 'r'));
        verify(close, never()).run();
        assertTrue(keys.keyDown(null, Input.Keys.ESCAPE));
        verify(close).run();
    }

    @Test
    @DisplayName("Closing a message restores focus only to a control still visible on stage")
    void should_RestoreFocusOnlyToVisibleControls() {
        Stage stage = mock(Stage.class);
        Window window = mock(Window.class);
        Actor button = mock(Actor.class);
        when(button.getParent()).thenReturn(window);
        when(button.isVisible()).thenReturn(true);
        when(window.isVisible()).thenReturn(true);

        assertNull(Gdx3DHud.messageReturnFocus(stage, button));
        when(button.getStage()).thenReturn(stage);
        assertSame(button, Gdx3DHud.messageReturnFocus(stage, button));
        when(window.isVisible()).thenReturn(false);
        assertNull(Gdx3DHud.messageReturnFocus(stage, button));
    }

    @Test
    @DisplayName("every shared row shows the same bare words as 2D (#802)")
    void should_ShowTheSharedLabels() {
        List<FileMenuText.Item> items = FileMenuText.items(FileMenuText.MenuState.graphic(false));

        assertEquals(List.of("Learn to play", "New", "Load", "Scenarios", "Settings", "Quit"),
                items.stream().map(Gdx3DHud::fileMenuButtonText).toList());
    }

    @Test
    @DisplayName("in-game every row (Settings included) reads its bare label")
    void should_ShowEnabledLabels() {
        List<FileMenuText.Item> items = FileMenuText.items(FileMenuText.MenuState.graphic(true));

        assertEquals("Scenarios", Gdx3DHud.fileMenuButtonText(items.get(3)));
        assertEquals("Settings", Gdx3DHud.fileMenuButtonText(items.get(4)));
        assertEquals("Save", Gdx3DHud.fileMenuButtonText(items.get(2)));
    }

    @Test
    @DisplayName("every boot row tints its shared mnemonic")
    void should_TintTheSharedMnemonics() {
        List<FileMenuText.Item> items = FileMenuText.items(FileMenuText.MenuState.graphic(false));
        List<String> expected = List.of("Learn to [GREEN]p[]lay", "[GREEN]N[]ew", "[GREEN]L[]oad",
                "S[GREEN]c[]enarios", "S[GREEN]e[]ttings", "[GREEN]Q[]uit");

        for (int i = 0; i < items.size(); i++) {
            FileMenuText.Item item = items.get(i);
            assertEquals(expected.get(i),
                    Gdx3DHud.settingsHotkeyLabel(Gdx3DHud.fileMenuButtonText(item),
                            FileMenuText.mnemonic(item.command())),
                    item.command() + " mnemonic");
        }
    }

    @Test
    @DisplayName("#803: confirm buttons take their first non-C letter, C stays Cancel")
    void should_ChooseConfirmMnemonics() {
        assertEquals('D', Gdx3DHud.confirmMnemonic("Discard changes?"));
        assertEquals('R', Gdx3DHud.confirmMnemonic("Rebuild world"));
        assertEquals('A', Gdx3DHud.confirmMnemonic("Cancel"),
                "C is reserved for the Cancel button");
        assertEquals('Y', Gdx3DHud.confirmMnemonic("CCC"), "no usable letter falls back to Y");
        assertEquals('Y', Gdx3DHud.confirmMnemonic(""));
        assertEquals('Y', Gdx3DHud.confirmMnemonic(null));
    }

    @Test
    @DisplayName("the old Exit-only dialog is gone, not just hidden")
    void should_NotKeepTheOldExitDialog() {
        assertThrows(NoSuchMethodException.class,
                () -> Gdx3DHud.class.getDeclaredMethod("showExitMenu"),
                "Esc now opens the File menu");
        assertThrows(NoSuchFieldException.class,
                () -> Gdx3DHud.class.getDeclaredField("exitDialogOpen"),
                "the exit-dialog flag must stay removed");
    }
}
