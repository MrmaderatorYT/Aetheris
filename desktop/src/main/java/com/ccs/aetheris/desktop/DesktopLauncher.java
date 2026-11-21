package com.ccs.aetheris.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector3;
import com.ccs.aetheris.AetherisGame;

/**
 * Десктопний запуск для налагодження (WASD — рух, SPACE — політ, E — "Крик", ESC — меню, миша — камера).
 * З -Daetheris.screenshot=/шлях/файл.png вмикається автопілот: гра виконує задані властивостями дії,
 * зберігає кадр і завершується (див. властивості aetheris.* нижче).
 */
public class DesktopLauncher {
    public static void main(String[] args) {
        // AWT (растеризація шрифту) і GLFW на macOS уживаються лише в headless-режимі
        System.setProperty("java.awt.headless", "true");
        final String screenshot = System.getProperty("aetheris.screenshot");
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Aetheris");
        config.setWindowedMode(1280, 640);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 0, 0);
        config.useVsync(true);
        new Lwjgl3Application(new AetherisGame(new AwtGlyphRasterizer()) {
            private int frames;

            @Override
            public void render() {
                if (screenshot != null) {
                    if (frames == 0) {
                        debugNewRun(); // тести не повинні залежати від збереженої гри
                        String lang = System.getProperty("aetheris.lang");
                        if (lang != null) debugLanguage(lang.equals("uk"));
                    }
                    if (frames == 2) {
                        // aetheris.realm=N — у центр краю N; aetheris.crystal=N — до кристала N; aetheris.tp=x,y,z
                        int realm = Integer.getInteger("aetheris.realm", -1);
                        if (realm >= 0) {
                            Vector3 c = debugRealmCenter(realm);
                            debugTeleport(c.x + Float.parseFloat(System.getProperty("aetheris.dx", "40")), -9999f,
                                c.z + Float.parseFloat(System.getProperty("aetheris.dz", "40")));
                        }
                        int crystal = Integer.getInteger("aetheris.crystal", -1);
                        if (crystal >= 0) {
                            Vector3 c = debugCrystal(crystal);
                            debugTeleport(c.x + 9f, c.y + 6f, c.z + 9f);
                        }
                        String tp = System.getProperty("aetheris.tp");
                        if (tp != null) {
                            String[] p = tp.split(",");
                            debugTeleport(Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2]));
                        }
                    }
                    if (frames == 4 && Boolean.getBoolean("aetheris.climb")) debugClimbTarget();
                    String cam = System.getProperty("aetheris.cam");
                    if (cam != null) {
                        String[] parts = cam.split(",");
                        debugCamera(Float.parseFloat(parts[0]), Float.parseFloat(parts[1]));
                    }
                    String stick = System.getProperty("aetheris.stick");
                    if (stick != null) {
                        String[] parts = stick.split(",");
                        debugStick(Float.parseFloat(parts[0]), Float.parseFloat(parts[1]));
                    }
                    String zoom = System.getProperty("aetheris.zoom");
                    if (zoom != null) debugZoom(Float.parseFloat(zoom));
                    int flyAt = Integer.getInteger("aetheris.fly", -1);
                    if (flyAt >= 0 && frames >= flyAt) debugFly(frames < flyAt + 4 || frames > flyAt + 30);
                    int menuAt = Integer.getInteger("aetheris.menu", -1);
                    if (menuAt >= 0 && frames == menuAt) debugMenu(true, Boolean.getBoolean("aetheris.leaderboard"));
                }
                super.render();
                if (screenshot != null) {
                    int statusEvery = Integer.getInteger("aetheris.status", 0);
                    if (statusEvery > 0 && frames % statusEvery == 0) System.out.println("STATUS@" + frames + " " + debugStatus());
                    if (++frames == Integer.getInteger("aetheris.frames", 180)) {
                        Pixmap pixmap = Pixmap.createFromFrameBuffer(0, 0,
                            Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
                        PixmapIO.writePNG(new FileHandle(screenshot), pixmap, 6, true);
                        pixmap.dispose();
                        System.out.println("STATUS " + debugStatus() + " fps " + Gdx.graphics.getFramesPerSecond());
                        Gdx.app.exit();
                    }
                }
            }
        }, config);
    }
}
