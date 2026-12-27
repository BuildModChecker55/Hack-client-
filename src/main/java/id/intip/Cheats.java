package id.intip;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

// Fitur tes anti-cheat. Hanya aktif di server yang diizinkan.
final class Cheats {
    // GANTI dengan alamat server temanmu, tanpa port
    static final String SERVER = "ganti-nama-server.aternos.me";

    enum Test {
        FLY("FLY"), SPEED("SPEED"), HIGHJUMP("HIGH JUMP"), STEP("STEP"), NOFALL("NO FALL"),
        JESUS("JALAN DI AIR"), SPIDER("SPIDER"), SLOWFALL("SLOW FALL"), BHOP("BUNNY HOP"),
        SPIN("SPIN BOT"), REACH("REACH BLOK"), MOBAURA("MOB AURA"), TRIGGER("TRIGGER MOB"),
        SPRINT("AUTO SPRINT"), NIGHT("NIGHT VISION");

        final String label;
        boolean on, was;
        Test(String label) { this.label = label; }
    }

    static boolean allowed(Minecraft mc) {
        if (mc.hasSingleplayerServer()) return true;
        ServerData server = mc.getCurrentServer();
        return server != null && server.ip.split(":")[0].equalsIgnoreCase(SERVER);
    }

    static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) return;
        boolean ok = allowed(mc);
        for (Test t : Test.values()) {
            boolean active = ok && t.on;
            if (active) run(mc, p, t);
            else if (t.was) stop(p, t);
            t.was = active;
        }
    }

    private static void run(Minecraft mc, LocalPlayer p, Test t) {
        Vec3 v = p.getDeltaMovement();
        boolean forward = mc.options.keyUp.isDown();
        switch (t) {
            case FLY -> {
                if (!p.getAbilities().mayfly) {
                    p.getAbilities().mayfly = true;
                    p.onUpdateAbilities();
                }
            }
            case SPEED -> {
                if (forward && p.onGround()) p.setDeltaMovement(v.x * 1.35, v.y, v.z * 1.35);
            }
            case HIGHJUMP -> {
                if (mc.options.keyJump.isDown() && p.onGround()) p.setDeltaMovement(v.x, 0.75, v.z);
            }
            case STEP -> attribute(p, Attributes.STEP_HEIGHT, 1.25);
            case NOFALL -> {
                if (p.fallDistance > 2) {
                    p.connection.send(new ServerboundMovePlayerPacket.StatusOnly(true, p.horizontalCollision));
                }
            }
            case JESUS -> {
                if (p.isInWater()) p.setDeltaMovement(v.x, 0.12, v.z);
            }
            case SPIDER -> {
                if (p.horizontalCollision) p.setDeltaMovement(v.x, 0.22, v.z);
            }
            case SLOWFALL -> {
                if (v.y < -0.12) p.setDeltaMovement(v.x, -0.12, v.z);
            }
            case BHOP -> {
                if (forward && p.onGround()) p.jumpFromGround();
            }
            case SPIN -> p.setYRot(p.getYRot() + 25);
            case REACH -> attribute(p, Attributes.BLOCK_INTERACTION_RANGE, 6.0);
            // Aura dan trigger hanya menyerang mob, bukan pemain
            case MOBAURA -> {
                for (Entity e : mc.level.entitiesForRendering()) {
                    if (e instanceof Mob m && m.isAlive() && p.distanceTo(m) <= 3.5f) {
                        hit(mc, p, m);
                        break;
                    }
                }
            }
            case TRIGGER -> {
                if (mc.crosshairPickEntity instanceof Mob m) hit(mc, p, m);
            }
            case SPRINT -> {
                if (forward) p.setSprinting(true);
            }
            case NIGHT -> p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, false, false));
        }
    }

    private static void stop(LocalPlayer p, Test t) {
        switch (t) {
            case FLY -> {
                if (!p.isCreative() && !p.isSpectator()) {
                    p.getAbilities().mayfly = false;
                    p.getAbilities().flying = false;
                    p.onUpdateAbilities();
                }
            }
            case STEP -> attribute(p, Attributes.STEP_HEIGHT, 0.6);
            case REACH -> attribute(p, Attributes.BLOCK_INTERACTION_RANGE, 4.5);
            case NIGHT -> p.removeEffect(MobEffects.NIGHT_VISION);
            default -> { }
        }
    }

    private static void attribute(LocalPlayer p, Holder<Attribute> type, double value) {
        AttributeInstance a = p.getAttribute(type);
        if (a != null) a.setBaseValue(value);
    }

    private static void hit(Minecraft mc, LocalPlayer p, Mob target) {
        if (p.getAttackStrengthScale(0) < 1) return;
        mc.gameMode.attack(p, target);
        p.swing(InteractionHand.MAIN_HAND);
    }
}
