package com.ccs.aetheris;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;

/**
 * Меню паузи: мова, звук, таблиця рекордів (три стовпці найкращих часів), нова гра та повернення
 * на Острів порталів. Режим гри обирається не тут, а порталами на самому острові.
 */
final class Menu {
    interface Listener {
        void onResume();

        void onNewRun();

        /** Повернутися на Острів порталів. */
        void onMainMenu();

        void onLanguage(Text.Lang lang);

        void onSoundToggle();

        boolean soundOn();

        /** false, якщо системний шрифт недоступний і кирилицю намалювати нічим. */
        boolean canChooseLanguage();

        /** Чи поточна гра йде в режимі пісочниці. */
        boolean sandbox();

        /** Чи гравець зараз на Острові порталів (тоді ні нової гри, ні повернення в меню немає). */
        boolean hub();

        String runSummary();

        /** Заголовок меню: назва гри й поточний режим. */
        String heading();
    }

    private final Stage stage;
    private final Table root = new Table();
    private final Records records;
    private final Listener listener;
    private final Drawable panelBackground;
    private final Label.LabelStyle titleStyle, textStyle;
    private final TextButton.TextButtonStyle buttonStyle, selectedStyle;
    private boolean leaderboard;
    private boolean confirmNew;

    Menu(Stage stage, BitmapFont font, BitmapFont bigFont, Drawable dim, Drawable panel,
         Drawable button, Drawable buttonDown, Drawable buttonSelected, Records records, Listener listener) {
        this.stage = stage;
        this.records = records;
        this.listener = listener;
        this.panelBackground = panel;
        titleStyle = new Label.LabelStyle(bigFont, Color.WHITE);
        textStyle = new Label.LabelStyle(font, Color.WHITE);
        buttonStyle = new TextButton.TextButtonStyle(button, buttonDown, null, font);
        selectedStyle = new TextButton.TextButtonStyle(buttonSelected, buttonDown, null, font);
        root.setFillParent(true);
        root.setBackground(dim);
        root.setTouchable(Touchable.enabled); // перехоплює всі дотики, поки меню відкрите
        root.setVisible(false);
        stage.addActor(root);
    }

    boolean isVisible() {
        return root.isVisible();
    }

    void show() {
        leaderboard = false;
        confirmNew = false;
        root.setVisible(true);
        root.toFront();
        rebuild();
    }

    void showLeaderboard() {
        leaderboard = true;
        rebuild();
    }

    void hide() {
        root.setVisible(false);
    }

    /** Перебудовує вміст (після зміни мови, розміру екрана чи переходу між екранами меню). */
    void rebuild() {
        if (!root.isVisible()) return;
        root.clearChildren();
        float h = stage.getHeight();
        Table panel = new Table();
        panel.setBackground(panelBackground);
        panel.pad(h * 0.025f, h * 0.05f, h * 0.025f, h * 0.05f);
        if (leaderboard) buildLeaderboard(panel, h);
        else buildPause(panel, h);
        root.add(panel);
    }

    private TextButton button(String text, boolean selected, final Runnable action) {
        TextButton b = new TextButton(text, selected ? selectedStyle : buttonStyle);
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                action.run();
            }
        });
        return b;
    }

    private void buildPause(Table panel, float h) {
        float width = h * 0.98f, height = h * 0.098f, gap = h * 0.013f;
        String heading = listener.heading();
        panel.add(new Label(heading, titleStyle)).padBottom(gap * 1.5f).row();
        panel.add(button(Text.RESUME.get(), true, new Runnable() {
            @Override
            public void run() {
                listener.onResume();
            }
        })).size(width, height).padBottom(gap).row();

        if (listener.canChooseLanguage()) {
            Table languages = new Table();
            languages.add(button(Text.LANG_UK.get(), Text.lang == Text.Lang.UK, new Runnable() {
                @Override
                public void run() {
                    listener.onLanguage(Text.Lang.UK);
                }
            })).size((width - gap) * 0.5f, height).padRight(gap);
            languages.add(button(Text.LANG_EN.get(), Text.lang == Text.Lang.EN, new Runnable() {
                @Override
                public void run() {
                    listener.onLanguage(Text.Lang.EN);
                }
            })).size((width - gap) * 0.5f, height);
            panel.add(languages).padBottom(gap).row();
        }
        Table row = new Table();
        row.add(button(listener.soundOn() ? Text.SOUND_ON.get() : Text.SOUND_OFF.get(), false, new Runnable() {
            @Override
            public void run() {
                listener.onSoundToggle();
            }
        })).size((width - gap) * 0.5f, height).padRight(gap);
        row.add(button(Text.LEADERBOARD.get(), false, new Runnable() {
            @Override
            public void run() {
                leaderboard = true;
                confirmNew = false;
                rebuild();
            }
        })).size((width - gap) * 0.5f, height);
        panel.add(row).row();

        if (listener.hub()) return;
        if (!listener.sandbox()) {
            panel.add(button(confirmNew ? Text.CONFIRM_NEW.get() : Text.NEW_RUN.get(), confirmNew, new Runnable() {
                @Override
                public void run() {
                    // нова гра стирає збережену — просимо підтвердити другим дотиком
                    if (confirmNew) {
                        confirmNew = false;
                        listener.onNewRun();
                    } else {
                        confirmNew = true;
                        rebuild();
                    }
                }
            })).size(width, height).padTop(gap).row();
        }
        panel.add(button(Text.MAIN_MENU.get(), false, new Runnable() {
            @Override
            public void run() {
                listener.onMainMenu();
            }
        })).size(width, height).padTop(gap).row();
    }

    private void buildLeaderboard(Table panel, float h) {
        float gap = h * 0.012f;
        panel.add(new Label(Text.LEADERBOARD.get(), titleStyle)).row();
        Label hint = new Label(Text.LB_HINT.get(), textStyle);
        hint.setColor(0.8f, 0.86f, 1f, 0.85f);
        panel.add(hint).padBottom(gap * 2f).row();

        Table grid = new Table();
        Text[] headers = {Text.COL_CRYSTALS, Text.COL_SPARKS, Text.COL_ALL};
        for (int c = 0; c < Records.CATEGORIES; c++) {
            Label header = new Label(headers[c].get(), textStyle);
            header.setColor(1f, 0.86f, 0.5f, 1f);
            header.setAlignment(Align.center);
            grid.add(header).minWidth(h * 0.46f).padBottom(gap);
        }
        grid.row();
        for (int r = 0; r < Records.ROWS; r++) {
            for (int c = 0; c < Records.CATEGORIES; c++) {
                String text = r < records.count(c)
                    ? (r + 1) + ".  " + Records.formatTime(records.time(c, r)) + "   " + records.date(c, r)
                    : (r + 1) + ".  " + Text.EMPTY_ROW.get();
                Label cell = new Label(text, textStyle);
                cell.setAlignment(Align.center);
                if (r >= records.count(c)) cell.setColor(1f, 1f, 1f, 0.45f);
                grid.add(cell).padBottom(gap * 0.6f);
            }
            grid.row();
        }
        panel.add(grid).padBottom(gap * 2f).row();

        // на Острові порталів поточної гри немає — рядок про неї показуємо лише під час гри
        if (!listener.hub()) {
            Label run = new Label(listener.runSummary(), textStyle);
            run.setColor(0.8f, 0.95f, 1f, 1f);
            panel.add(run).padBottom(gap * 2f).row();
        }
        panel.add(button(Text.BACK.get(), false, new Runnable() {
            @Override
            public void run() {
                leaderboard = false;
                rebuild();
            }
        })).size(h * 0.5f, h * 0.1f).row();
    }
}
