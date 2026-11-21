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
        initialize(new AetherisGame(new AndroidGlyphRasterizer()), config);
    }
}
