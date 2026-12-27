package id.intip;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class Intip implements ClientModInitializer {
    enum Kind {
        CHEST("Chest", 0xFFFFA500), BARREL("Barrel", 0xFFB87333), SHULKER("Shulker", 0xFFFF40FF),
        ENDER("Ender chest", 0xFF8040FF), FURNACE("Furnace", 0xFFB0B0B0),
        HOPPER("Hopper/Dropper", 0xFF40C0FF), BED("Kasur", 0xFFFF3030);

        final String label;
        final int color;
        boolean on = true;
        Kind(String label, int color) { this.label = label; this.color = color; }
    }

    private static boolean enabled = true;
    private static boolean notify = true;
    private static final Set<Long> reported = new HashSet<>();
    private static Object lastLevel;
    private static boolean players = true, names = true, tracer = false;
    private record Found(AABB box, Kind kind) {}
    private static final List<Found> found = new ArrayList<>();
    private static int ticks;
    private static boolean ding = true;
    private static int page;
    private record Alert(Kind kind, BlockPos pos, long time) {}
    private static final List<Alert> alerts = new ArrayList<>();
    private static final Set<BlockPos> seen = new HashSet<>();

    @Override
    public void onInitializeClient() {
        KeyMapping menu = key("key.intip.menu", GLFW.GLFW_KEY_RIGHT_SHIFT);
        KeyMapping toggle = key("key.intip.toggle", GLFW.GLFW_KEY_J);

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("intip", "alerts"),
                (g, delta) -> drawAlerts(g));

        ClientTickEvents.END_CLIENT_TICK.register(Cheats::tick);
        KeyMapping bot = key("key.intip.bot", GLFW.GLFW_KEY_K);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (bot.consumeClick()) BaseBot.toggle(mc);
            BaseBot.tick(mc);
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (menu.consumeClick()) mc.setScreen(new Menu());
            while (toggle.consumeClick()) enabled = !enabled;
            if (mc.level != lastLevel) {
                lastLevel = mc.level;
                reported.clear();
                found.clear();
                alerts.clear();
                seen.clear();
                ticks = 0;
            }
            if (!enabled || mc.level == null || mc.player == null) return;
            // Storage dipindai tiap 1 detik supaya render distance 32 tidak bikin lag
            if (ticks++ % 20 == 0) scan(mc);
            draw(mc);
        });
    }

    private static KeyMapping key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(
                new KeyMapping(name, InputConstants.Type.KEYSYM, code, KeyMapping.Category.MISC));
    }

    private static Kind kindOf(BlockEntity be) {
        if (be instanceof ChestBlockEntity) return Kind.CHEST;
        if (be instanceof BarrelBlockEntity) return Kind.BARREL;
        if (be instanceof ShulkerBoxBlockEntity) return Kind.SHULKER;
        if (be instanceof EnderChestBlockEntity) return Kind.ENDER;
        if (be instanceof AbstractFurnaceBlockEntity) return Kind.FURNACE;
        if (be instanceof HopperBlockEntity || be instanceof DispenserBlockEntity) return Kind.HOPPER;
        if (be instanceof BedBlockEntity) return Kind.BED;
        return null;
    }

    // Hanya chunk yang sudah dikirim server yang bisa dibaca
    private static void scan(Minecraft mc) {
        int range = mc.options.renderDistance().get();
        int px = mc.player.chunkPosition().x, pz = mc.player.chunkPosition().z;
        found.clear();
        boolean fresh = false;
            for (int x = px - range; x <= px + range; x++) {
                for (int z = pz - range; z <= pz + range; z++) {
                    LevelChunk chunk = mc.level.getChunkSource().getChunkNow(x, z);
                    if (chunk == null) continue;
                    int storage = 0;
                    BlockPos first = null;
                    for (BlockEntity be : chunk.getBlockEntities().values()) {
                        Kind k = kindOf(be);
                        if (k == null) continue;
                        BlockPos p = be.getBlockPos();
                        found.add(new Found(new AABB(p), k));
                        if (ding && k.on && k != Kind.BED && k != Kind.FURNACE && seen.add(p.immutable())) {
                            // Peti dobel cukup dikabari sekali
                            boolean pair = k == Kind.CHEST && Direction.Plane.HORIZONTAL.stream()
                                    .anyMatch(side -> seen.contains(p.relative(side)));
                            if (!pair) {
                                alerts.add(0, new Alert(k, p.immutable(), System.currentTimeMillis()));
                                fresh = true;
                            }
                        }
                        if (k != Kind.BED && k != Kind.FURNACE) {
                            storage++;
                            first = p;
                        }
                    }
                    long id = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
                    if (notify && storage >= 4 && reported.add(id)) {
                        mc.player.displayClientMessage(Component.literal("[Rey Prank Client] Mungkin base: "
                                + first.getX() + " " + first.getY() + " " + first.getZ()
                                + " (" + storage + " storage)"), false);
                    }
                }
            }
        // Satu bunyi "ting" per pemindaian supaya tidak berisik
        if (fresh) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 1.6f));
        }
        while (alerts.size() > 5) alerts.remove(alerts.size() - 1);
    }

    private static void drawAlerts(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled || !ding || mc.player == null) return;
        long now = System.currentTimeMillis();
        alerts.removeIf(a -> now - a.time() > 15000);
        int y = 8;
        for (Alert a : alerts) {
            BlockPos p = a.pos();
            int d = (int) Math.sqrt(p.distSqr(mc.player.blockPosition()));
            String text = "[+] " + a.kind().label + "  X " + p.getX() + "  Y " + p.getY()
                    + "  Z " + p.getZ() + "  (" + d + "m)";
            g.fill(6, y - 2, 12 + mc.font.width(text), y + 10, 0xC0001204);
            g.fill(6, y - 2, 8, y + 10, a.kind().color);
            g.drawString(mc.font, text, 11, y, 0xFF00FF41, false);
            y += 13;
        }
    }

    private static void draw(Minecraft mc) {
        int range = mc.options.renderDistance().get();
        int px = mc.player.chunkPosition().x, pz = mc.player.chunkPosition().z;
        try (var ignored = mc.collectPerTickGizmos()) {
            for (Found f : found) {
                if (f.kind().on) {
                    Gizmos.cuboid(f.box(), GizmoStyle.stroke(f.kind().color, 2.5f)).setAlwaysOnTop();
                }
            }
            if (!players) return;
            Vec3 start = mc.player.getEyePosition().add(mc.player.getViewVector(1.0f).scale(1.5));
            for (Player p : mc.level.players()) {
                // Batasnya sama dengan render distance yang kamu set
                if (p == mc.player || Math.abs(p.chunkPosition().x - px) > range
                        || Math.abs(p.chunkPosition().z - pz) > range) continue;
                Gizmos.cuboid(p.getBoundingBox(), GizmoStyle.stroke(0xFF30FF60, 2.5f)).setAlwaysOnTop();
                if (names) {
                    float d = mc.player.distanceTo(p);
                    Gizmos.billboardText(p.getName().getString() + " " + (int) d + "m",
                            p.position().add(0, p.getBbHeight() + 0.6, 0),
                            TextGizmo.Style.forColorAndCentered(0xFFFFFFFF)
                                    .withScale(Math.max(0.32f, d * 0.01f))).setAlwaysOnTop();
                }
                if (tracer) {
                    Gizmos.line(start, p.getBoundingBox().getCenter(), 0xFF30FF60, 1.5f).setAlwaysOnTop();
                }
            }
        }
    }

    static class Menu extends Screen {
        private record Toggle(String label, BooleanSupplier get, Runnable flip, int x, int y) {
            boolean hit(double mx, double my) { return mx >= x && mx < x + 150 && my >= y && my < y + 16; }
        }

        private final List<Toggle> toggles = new ArrayList<>();
        private final long opened = System.currentTimeMillis();

        Menu() { super(Component.literal("Rey Prank Client")); }

        @Override
        protected void init() {
            toggles.clear();
            int left = width / 2 - 153, right = width / 2 + 3, y = 48;
            add(page == 0 ? "TES ANTI CHEAT >>" : "<< ESP", () -> page == 1, () -> {
                page = 1 - page;
                rebuildWidgets();
            }, width / 2 - 75, 208);
            if (page == 1) {
                int n = 0;
                for (Cheats.Test c : Cheats.Test.values()) {
                    add(c.label, () -> c.on, () -> c.on = !c.on, n < 8 ? left : right, 48 + (n % 8) * 18);
                    n++;
                }
                add("BOT BASE [K]", BaseBot::active, () -> BaseBot.toggle(minecraft), right, 174);
                return;
            }
            add("ESP SEMUA", () -> enabled, () -> enabled = !enabled, left, y);
            add("PLAYER ESP", () -> players, () -> players = !players, left, y + 18);
            add("NAMA + JARAK", () -> names, () -> names = !names, left, y + 36);
            add("GARIS PEMAIN", () -> tracer, () -> tracer = !tracer, left, y + 54);
            add("KABARI BASE", () -> notify, () -> notify = !notify, left, y + 72);
            add("TING + KOORDINAT", () -> ding, () -> ding = !ding, left, y + 90);
            for (Kind k : Kind.values()) {
                add(k.label.toUpperCase(java.util.Locale.ROOT), () -> k.on, () -> k.on = !k.on, right, y);
                y += 18;
            }
        }

        private void add(String label, BooleanSupplier get, Runnable flip, int x, int y) {
            toggles.add(new Toggle(label, get, flip, x, y));
        }

        // Latar hitam dengan hujan angka 0 dan 1
        @Override
        public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
            long t = System.currentTimeMillis();
            g.fill(0, 0, width, height, 0xEE000802);
            for (int c = 0; c * 10 < width; c++) {
                int speed = 40 + (c * 37) % 90;
                int head = (int) ((t * speed / 1000 + c * 131L) % (height + 160));
                for (int i = 0; i < 12; i++) {
                    int y = head - i * 10;
                    if (y < 0 || y >= height) continue;
                    long bit = (c * 7919L + (y / 10) * 104729L + t / 300) % 7 % 2;
                    int color = ((190 - i * 15) << 24) | (i == 0 ? 0xD0FFD0 : 0x00FF41);
                    g.drawString(font, bit == 0 ? "0" : "1", c * 10 + 2, y, color, false);
                }
            }
            int line = (int) ((t / 12) % Math.max(1, height));
            g.fill(0, line, width, line + 2, 0x3000FF41);
            frame(g, width / 2 - 160, 20, width / 2 + 160, 228);
        }

        private void frame(GuiGraphics g, int x1, int y1, int x2, int y2) {
            g.fill(x1, y1, x2, y2, 0xD8001204);
            g.fill(x1, y1, x2, y1 + 1, 0xFF00FF41);
            g.fill(x1, y2 - 1, x2, y2, 0xFF00FF41);
            g.fill(x1, y1, x1 + 1, y2, 0xFF00FF41);
            g.fill(x2 - 1, y1, x2, y2, 0xFF00FF41);
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            long t = System.currentTimeMillis();
            String full = "> REY PRANK CLIENT // AKSES DIBERIKAN";
            String title = full.substring(0, (int) Math.min(full.length(), (t - opened) / 40));
            int tx = width / 2 - font.width(full) / 2;
            // Efek glitch sebentar tiap 2 detik
            if (t % 2000 < 120) {
                g.drawString(font, title, tx - 2, 30, 0xFFFF0050, false);
                g.drawString(font, title, tx + 2, 31, 0xFF00E5FF, false);
            }
            g.drawString(font, title + (t % 800 < 400 ? "_" : ""), tx, 30, 0xFF00FF41, false);

            for (Toggle o : toggles) {
                boolean on = o.get().getAsBoolean(), hover = o.hit(mouseX, mouseY);
                g.fill(o.x(), o.y(), o.x() + 150, o.y() + 16, hover ? 0xFF00501A : 0xC0002008);
                g.fill(o.x(), o.y(), o.x() + 2, o.y() + 16, on ? 0xFF00FF41 : 0xFF1E4D2B);
                g.drawString(font, (hover ? "> " : "") + o.label(), o.x() + 7, o.y() + 4,
                        on ? 0xFF7CFF9B : 0xFF4A7A58, false);
                g.drawString(font, on ? "[1]" : "[0]", o.x() + 130, o.y() + 4,
                        on ? 0xFF00FF41 : 0xFF4A7A58, false);
            }

            if (page == 1 && !Cheats.allowed(minecraft)) {
                g.drawCenteredString(font, "TERKUNCI: bukan server temanmu", width / 2, 196, 0xFFFF4060);
            }

            StringBuilder bits = new StringBuilder();
            for (int i = 0; i < 46; i++) bits.append(((t / 90 + i * 7L) % 5 % 2 == 0) ? '1' : '0');
            g.drawString(font, bits.toString(), width / 2 - font.width(bits.toString()) / 2, 232,
                    0xFF00AA33, false);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (event.button() == 0) {
                for (Toggle o : toggles) {
                    if (o.hit(event.x(), event.y())) {
                        o.flip().run();
                        minecraft.getSoundManager().play(
                                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.8f));
                        return true;
                    }
                }
            }
            return super.mouseClicked(event, doubleClick);
        }

        @Override
        public boolean isPauseScreen() { return false; }
    }
}
