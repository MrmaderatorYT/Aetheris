package com.ccs.aetheris;

import android.os.Bundle;

import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;

/** Точка входу Android: запускає libGDX (нативний бекенд) з основним класом гри. */
public class AndroidLauncher extends AndroidApplication {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AndroidApplicationConfiguration config = new AndroidApplicationConfiguration();
        config.useImmersiveMode = true;
        config.useAccelerometer = false;
        config.useCompass = false;
        config.useGyroscope = false;
        config.depth = 24;
        config.numSamples = 0; // сцена малюється у власний FBO, MSAA основного буфера нічого не дає
        // системний шрифт Android дає гліфи кирилиці для українського інтерфейсу
        AetherisGame game = new AetherisGame(new AndroidGlyphRasterizer());
        // для перевірки збірки: adb shell am start -n com.ccs.aetheris/.AndroidLauncher --es mode land
        game.setStartMode(getIntent() != null ? getIntent().getStringExtra("mode") : null);
        if (getIntent() != null) {
            game.setStartTown(getIntent().getIntExtra("town", -1));
            game.setStartHut(getIntent().getIntExtra("hut", -1));
        }
        initialize(game, config);
    }
}
