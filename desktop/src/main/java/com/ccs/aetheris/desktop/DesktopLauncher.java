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
                        // тести не повинні залежати від збереженої гри; aetheris.mode=hub|sandbox|new
                        String mode = System.getProperty("aetheris.mode", "new");
                        if (mode.equals("sandbox")) debugSandbox();
                        else if (mode.equals("hub")) debugHub();
                        else if (mode.equals("land")) debugLand();
                        else debugNewRun();
                        String lang = System.getProperty("aetheris.lang");
                        if (lang != null) debugLanguage(lang.equals("uk"));
                    }
                    if (frames == Integer.getInteger("aetheris.at", 2)) {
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
                        int spirit = Integer.getInteger("aetheris.spirit", -1);
                        if (spirit >= 0) {
                            Vector3 c = debugSpirit(spirit);
                            debugTeleport(c.x + 7f, c.y, c.z + 2f);
                        }
                        int hubPortal = Integer.getInteger("aetheris.portal", -1);
                        if (hubPortal >= 0) {
                            // стаємо просто в диск порталу — режим має перемкнутися за пів секунди
                            Vector3 c = debugHubPortal(hubPortal);
                            debugTeleport(c.x, c.y - 0.9f, c.z);
                        }
                        int beacon = Integer.getInteger("aetheris.beacon", -1);
                        if (beacon >= 0) {
                            Vector3 c = debugBeacon(beacon);
                            debugTeleport(c.x + Float.parseFloat(System.getProperty("aetheris.dx", "40")), c.y + 30f,
                                c.z + Float.parseFloat(System.getProperty("aetheris.dz", "40")));
                        }
                        int townIndex = Integer.getInteger("aetheris.town", -1);
                        if (townIndex >= 0) {
                            int house = Integer.getInteger("aetheris.house", -1);
                            Vector3 c = house >= 0 ? debugHouse(townIndex, house) : debugTown(townIndex);
                            debugTeleport(c.x + Float.parseFloat(System.getProperty("aetheris.dx", "0")),
                                c.y + Float.parseFloat(System.getProperty("aetheris.dy", "0.5")),
                                c.z + Float.parseFloat(System.getProperty("aetheris.dz", "0")));
                        }
                        int caveIndex = Integer.getInteger("aetheris.cave", -1);
                        if (caveIndex >= 0) {
                            Vector3 c = debugCave(caveIndex);
                            debugTeleport(c.x + Float.parseFloat(System.getProperty("aetheris.dx", "0")),
                                c.y + Float.parseFloat(System.getProperty("aetheris.dy", "0.5")),
                                c.z + Float.parseFloat(System.getProperty("aetheris.dz", "0")));
                        }
                        // aetheris.lake=i, aetheris.hut=i, aetheris.river=номер відрізка (+ dx, dy, dz)
                        Vector3 spot = null;
                        if (Integer.getInteger("aetheris.lake", -1) >= 0) spot = debugLake(Integer.getInteger("aetheris.lake"));
                        if (Integer.getInteger("aetheris.hut", -1) >= 0) spot = debugHut(Integer.getInteger("aetheris.hut"));
                        if (Integer.getInteger("aetheris.river", -1) >= 0) spot = debugRiver(Integer.getInteger("aetheris.river"));
                        if (spot != null) {
                            debugTeleport(spot.x + Float.parseFloat(System.getProperty("aetheris.dx", "0")),
                                spot.y + Float.parseFloat(System.getProperty("aetheris.dy", "2")),
                                spot.z + Float.parseFloat(System.getProperty("aetheris.dz", "0")));
                        }
                        if (Boolean.getBoolean("aetheris.landinfo")) System.out.println(debugLandInfo());
                        String tp = System.getProperty("aetheris.tp");
                        if (tp != null) {
                            String[] p = tp.split(",");
                            debugTeleport(Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2]));
                        }
                    }
                    if (frames == 4 && Boolean.getBoolean("aetheris.climb")) debugClimbTarget();
                    if (frames == 60 && Boolean.getBoolean("aetheris.herd")) System.out.println("HERD " + debugHerd());
                    if (frames == 20 && Integer.getInteger("aetheris.ray", -1) >= 0) debugRay(Integer.getInteger("aetheris.ray"));
                    if (frames == 6) debugCollect(Integer.getInteger("aetheris.collect", 0));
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
