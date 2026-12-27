package id.intip;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;

// Karaktermu membangun rumah 5x5 berisi 4 chest, satu blok demi satu blok
final class BaseBot {
    private record Step(BlockPos pos, Item item) {}
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static BlockPos origin;
    private static int wait;

    static boolean active() { return !steps.isEmpty(); }

    static void toggle(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null) return;
        if (active()) stop(mc, "Bot berhenti");
        else if (!Cheats.allowed(mc)) say(mc, "Terkunci: bukan server temanmu");
        else if (!p.isCreative()) say(mc, "Bot butuh mode creative");
        else if (!p.onGround()) say(mc, "Berdiri di tanah dulu");
        else {
            origin = p.blockPosition();
            plan();
            say(mc, "Bot mulai bangun. Jangan bergerak.");
        }
    }

    private static void plan() {
        // Dinding, dengan lubang pintu 2 blok
        for (int y = 0; y < 3; y++)
            for (int x = -2; x <= 2; x++)
                for (int z = -2; z <= 2; z++) {
                    boolean wall = Math.max(Math.abs(x), Math.abs(z)) == 2;
                    boolean door = x == 0 && z == -2 && y < 2;
                    if (wall && !door) add(x, y, z, Items.OAK_PLANKS);
                }
        // Atap dari pinggir ke tengah supaya selalu ada tempat menempel
        for (int r = 2; r >= 0; r--)
            for (int x = -r; x <= r; x++)
                for (int z = -r; z <= r; z++)
                    if (Math.max(Math.abs(x), Math.abs(z)) == r) add(x, 3, z, Items.OAK_PLANKS);
        for (int x = -1; x <= 1; x += 2)
            for (int z = -1; z <= 1; z += 2) add(x, 0, z, Items.CHEST);
    }

    private static void add(int x, int y, int z, Item item) {
        steps.add(new Step(origin.offset(x, y, z), item));
    }

    static void tick(Minecraft mc) {
        if (!active()) return;
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) {
            steps.clear();
            return;
        }
        if (!p.blockPosition().equals(origin) || !p.isCreative() || !Cheats.allowed(mc)) {
            stop(mc, "Bot berhenti (kamu bergerak atau ganti mode)");
            return;
        }
        if (wait-- > 0) return;

        Step s = steps.poll();
        if (mc.level.getBlockState(s.pos()).canBeReplaced()) {
            place(mc, p, s);
            wait = 3;
        }
        if (!active()) say(mc, "Base selesai");
    }

    private static void place(Minecraft mc, LocalPlayer p, Step s) {
        for (Direction d : Direction.values()) {
            BlockPos support = s.pos().relative(d);
            if (mc.level.getBlockState(support).canBeReplaced()) continue;
            Direction face = d.getOpposite();
            Vec3 hit = Vec3.atCenterOf(support).add(
                    face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);

            Vec3 look = hit.subtract(p.getEyePosition());
            p.setYRot((float) Math.toDegrees(Math.atan2(look.z, look.x)) - 90);
            p.setXRot((float) -Math.toDegrees(Math.atan2(look.y, Math.hypot(look.x, look.z))));

            // Pakai slot hotbar ke-9
            ItemStack stack = new ItemStack(s.item(), 64);
            p.getInventory().setItem(8, stack);
            mc.gameMode.handleCreativeModeItemAdd(stack, 44);
            p.getInventory().setSelectedSlot(8);
            mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, support, false));
            p.swing(InteractionHand.MAIN_HAND);
            return;
        }
    }

    private static void stop(Minecraft mc, String why) {
        steps.clear();
        say(mc, why);
    }

    private static void say(Minecraft mc, String text) {
        mc.player.displayClientMessage(Component.literal("[Rey Bot] " + text), false);
    }
}
