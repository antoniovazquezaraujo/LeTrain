package letrain.mvp.impl.graphic;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.HorizontalGroup;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import letrain.map.Point;
import letrain.mvp.input.KeyType;
import letrain.planner.RoutePlan;
import letrain.planner.RoutePreviewSession;

/** Modal map controls shared by the mouse and keyboard while choosing a 3D route. */
final class Gdx3DRoutePreviewBar extends Table {
    private final Label title;
    private final Label details;
    private final Label cursor;
    private final HorizontalGroup controls;
    private final TextButton cancel;
    private final TextButton previous;
    private final TextButton next;
    private final TextButton jump;
    private final TextButton accept;
    private int cursorX;
    private int cursorY;

    Gdx3DRoutePreviewBar(Skin skin, GraphicPresenter view) {
        setFillParent(true);
        bottom();
        Table bar = new Table();
        bar.setTouchable(Touchable.enabled);
        bar.addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                return true; // Gaps between controls must not pick a cell on the map.
            }
        });
        bar.setBackground(skin.newDrawable("white", new Color(0.03f, 0.05f, 0.08f, 0.94f)));
        bar.pad(12f);
        bar.defaults().space(6f);
        title = new Label("", skin, "monospace");
        title.setColor(Color.CYAN);
        title.setWrap(true);
        cursor = new Label("", skin, "monospace");
        bar.add(title).growX().minWidth(0);
        bar.add(cursor).right().row();
        details = new Label("", skin, "monospace");
        details.setWrap(true);
        bar.add(details).colspan(2).growX().row();

        controls = new HorizontalGroup().wrap().left().rowLeft().space(8f).wrapSpace(4f);
        previous = button(skin, view, "Prev (PgUp)", KeyType.PageUp);
        next = button(skin, view, "Next (PgDn)", KeyType.PageDown);
        jump = button(skin, view, "A/B (Space)", KeyType.Character);
        accept = button(skin, view, "Pick A (Enter)", KeyType.Enter);
        cancel = button(skin, view, "Cancel (Esc)", KeyType.Escape);
        bar.add(controls).colspan(2).growX();
        add(bar).growX();
    }

    private static TextButton button(Skin skin, GraphicPresenter view, String text, KeyType key) {
        TextButton button = new TextButton(text, skin);
        button.pad(5f, 9f, 5f, 9f);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (!button.isDisabled()) {
                    view.handleRoutePreviewKey(key == KeyType.Character
                            ? new letrain.mvp.input.InputEvent(' ', false, false)
                            : new letrain.mvp.input.InputEvent(key));
                }
            }
        });
        return button;
    }

    void updateCursor(Point point) {
        if (cursorX != point.getX() || cursorY != point.getY() || cursor.getText().isEmpty()) {
            cursorX = point.getX();
            cursorY = point.getY();
            cursor.setText("Cursor " + point);
        }
    }

    void showSession(RoutePreviewSession session, int workId, String warning) {
        String name = workId < 0 ? "New route" : "Edit #" + workId;
        String a = session.start().map(Point::toString).orElse("?");
        String b = session.end().map(Point::toString).orElse("?");
        String route = name + "    A " + a + "    B " + b;
        boolean preview = session.state() == RoutePreviewSession.State.PREVIEW;
        boolean picking = session.state() == RoutePreviewSession.State.PICK_START
                || session.state() == RoutePreviewSession.State.PICK_END;
        RoutePlan plan = session.lastPlan().orElse(null);
        boolean feasible = plan != null && plan.feasible();
        controls.clearChildren();
        if (picking || feasible) {
            controls.addActor(accept);
        }
        if (preview) {
            controls.addActor(previous);
            controls.addActor(next);
            controls.addActor(jump);
        }
        controls.addActor(cancel);
        details.setColor(Color.WHITE);
        if (picking) {
            String target = session.start().isEmpty() ? "A" : "B";
            title.setText(route);
            details.setColor(warning.isEmpty() ? Color.WHITE : Color.ORANGE);
            details.setText(warning.isEmpty()
                    ? "Click the map or move with arrows / hjkl and press Enter to set " + target
                    : warning);
            accept.setText("Pick " + target + " (Enter)");
            return;
        }
        title.setText(route + "    " + session.policy());
        if (!preview) {
            details.setText("Calculating route...");
        } else if (!feasible) {
            details.setColor(Color.ORANGE);
            details.setText(session.lastMessage().orElse("No route") + "  -  Try another policy");
        } else {
            accept.setText("Save (Enter)");
            String estimate = plan.steps().size() + " cells    "
                    + PlanningTableModel.formatCost(plan.totalCost()) + "    "
                    + PlanningTableModel.formatTicks(session.effectiveConstructionTicks());
            if (!warning.isEmpty()) {
                details.setColor(Color.ORANGE);
                estimate += "    Cannot build: " + warning;
            }
            details.setText(estimate);
        }
    }
}
