package pl.obsidianfarm;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.lwjgl.glfw.GLFW;

/**
 * Client-side helper for a server setup that explicitly permits this automation.
 * Start in the Overworld, facing the portal; /home must return to that location.
 * O toggles the loop.
 */
public final class ObsidianFarm implements ClientModInitializer {
    private enum State { OFF, ENTER, MINE, SEND_HOME, GUI, WAIT_HOME }

    private State state = State.OFF;
    private int timer;
    private int delay;
    private float startYaw;
    private BlockPos target;
    private BlockPos breakingTarget;
    private boolean breakingStarted;
    private KeyBinding toggle;

    @Override
    public void onInitializeClient() {
        toggle = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.obsidianfarm.toggle",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_O,
                "category.obsidianfarm"
        ));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(MinecraftClient mc) {
        while (toggle.wasPressed()) {
            if (state != State.OFF) {
                stop(mc, "wylaczony przez uzytkownika");
            } else if (mc.player != null && mc.world != null
                    && mc.world.getRegistryKey().equals(World.OVERWORLD)) {
                startYaw = mc.player.getYaw();
                target = null;
                breakingTarget = null;
                breakingStarted = false;
                go(State.ENTER, 5);
                say(mc, "wlaczony; stój przed portalem i upewnij sie, ze /home wraca w to miejsce");
            } else {
                say(mc, "uruchom w Overworldzie, stojac przed portalem");
            }
        }

        if (state == State.OFF) return;

        if (mc.player == null || mc.world == null || mc.interactionManager == null) {
            releaseMovement(mc);
            if (mc.getNetworkHandler() == null) {
                state = State.OFF;
                target = null;
                breakingTarget = null;
                breakingStarted = false;
            }
            return;
        }

        if (mc.player.getHealth() < 10.0f) {
            stop(mc, "zdrowie spadlo ponizej 10 HP");
            return;
        }

        timer++;
        if (delay > 0) {
            delay--;
            return;
        }

        switch (state) {
            case ENTER -> enterPortal(mc);
            case MINE -> mine(mc);
            case SEND_HOME -> {
                cancelBreaking(mc);
                mc.player.networkHandler.sendChatCommand("home");
                go(State.GUI, 8);
            }
            case GUI -> handleHomeMenu(mc);
            case WAIT_HOME -> {
                // Do not move while the server is processing the teleport.
                releaseMovement(mc);
                if (mc.world.getRegistryKey().equals(World.OVERWORLD)) {
                    mc.player.closeHandledScreen();
                    go(State.ENTER, 60);
                } else if (timer > 300) {
                    stop(mc, "serwer nie przeniosl postaci do Overworldu");
                }
            }
            case OFF -> { }
        }
    }

    private void enterPortal(MinecraftClient mc) {
        if (mc.world.getRegistryKey().equals(World.NETHER)) {
            releaseMovement(mc);
            go(State.MINE, 60); // let the Nether chunks load
            return;
        }
        if (!mc.world.getRegistryKey().equals(World.OVERWORLD)) {
            stop(mc, "nieoczekiwany wymiar");
            return;
        }
        if (timer > 600) {
            stop(mc, "nie udalo sie wejsc do portalu");
            return;
        }

        mc.player.setYaw(startYaw);
        mc.player.setPitch(0.0f);
        // Stop walking as soon as any part of the player's bounding box touches portal blocks.
        mc.options.forwardKey.setPressed(!touchesPortal(mc));
    }

    private boolean touchesPortal(MinecraftClient mc) {
        Box box = mc.player.getBoundingBox().expand(0.03);
        BlockPos min = BlockPos.ofFloored(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.ofFloored(box.maxX, box.maxY, box.maxZ);
        for (BlockPos pos : BlockPos.iterate(min, max)) {
            if (mc.world.getBlockState(pos).isOf(Blocks.NETHER_PORTAL)) return true;
        }
        return false;
    }

    private void handleHomeMenu(MinecraftClient mc) {
        if (mc.currentScreen instanceof HandledScreen<?> screen) {
            if (timer < 12) return; // give the server time to populate the menu
            for (Slot slot : screen.getScreenHandler().slots) {
                if (slot.inventory == mc.player.getInventory()) continue;
                if (isGreenBed(slot.getStack())) {
                    mc.interactionManager.clickSlot(
                            screen.getScreenHandler().syncId,
                            slot.id,
                            0,
                            SlotActionType.PICKUP,
                            mc.player
                    );
                    go(State.WAIT_HOME, 5);
                    return;
                }
            }
        }
        if (timer > 120) stop(mc, "nie otwarto menu /home albo nie znaleziono zielonego lozka");
    }

    private static boolean isGreenBed(ItemStack stack) {
        return stack.isOf(Items.LIME_BED) || stack.isOf(Items.GREEN_BED);
    }

    private void mine(MinecraftClient mc) {
        if (!mc.world.getRegistryKey().equals(World.NETHER)) {
            stop(mc, "kopanie zostalo przerwane poza Netherem");
            return;
        }
        if (mc.currentScreen != null) {
            cancelBreaking(mc);
            return;
        }
        if (mc.player.getInventory().getEmptySlot() == -1) {
            stop(mc, "ekwipunek jest pelny");
            return;
        }
        if (!selectPickaxe(mc)) {
            stop(mc, "brak diamentowego lub netherytowego kilofa z zapasem trwalosci");
            return;
        }

        if (target == null || !mc.world.getBlockState(target).isOf(Blocks.OBSIDIAN)) {
            cancelBreaking(mc);
            target = findObsidian(mc);
            timer = 0;
            if (target == null) {
                go(State.SEND_HOME, 20);
                return;
            }
        }

        if (timer > 500) {
            stop(mc, "nie udalo sie wykopac bloku w wyznaczonym czasie");
            return;
        }

        BlockHitResult hit = raycast(mc, target);
        if (hit == null) {
            cancelBreaking(mc);
            target = null;
            return;
        }

        lookAt(mc, hit.getPos());

        // Minecraft 1.21.4 requires attackBlock() to start breaking. Calling only
        // updateBlockBreakingProgress() does not initiate a new block-breaking action.
        if (!breakingStarted || !target.equals(breakingTarget)) {
            cancelBreaking(mc);
            boolean accepted = mc.interactionManager.attackBlock(target, hit.getSide());
            if (!accepted) {
                target = null;
                return;
            }
            breakingTarget = target.toImmutable();
            breakingStarted = true;
            mc.player.swingHand(Hand.MAIN_HAND);
        }

        if (mc.interactionManager.updateBlockBreakingProgress(target, hit.getSide())) {
            mc.player.swingHand(Hand.MAIN_HAND);
        }
    }

    /** Finds the nearest visible obsidian in the local search area. */
    private BlockPos findObsidian(MinecraftClient mc) {
        BlockPos feet = mc.player.getBlockPos();
        Vec3d eyes = mc.player.getEyePos();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;

        for (BlockPos pos : BlockPos.iterate(
                feet.add(-5, -2, -5),
                feet.add(5, 6, 5)
        )) {
            if (!mc.world.getBlockState(pos).isOf(Blocks.OBSIDIAN)) continue;
            if (pos.equals(feet.down())) continue;
            if (isPortalFrame(mc, pos)) continue;

            double distance = eyes.squaredDistanceTo(Vec3d.ofCenter(pos));
            if (distance < bestDistance && raycast(mc, pos) != null) {
                best = pos.toImmutable();
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Do not mine obsidian touching a portal block (including diagonal frame corners). */
    private boolean isPortalFrame(MinecraftClient mc, BlockPos pos) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    if (mc.world.getBlockState(pos.add(dx, dy, dz)).isOf(Blocks.NETHER_PORTAL)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private BlockHitResult raycast(MinecraftClient mc, BlockPos pos) {
        Vec3d eyes = mc.player.getEyePos();
        Vec3d center = Vec3d.ofCenter(pos);
        if (eyes.distanceTo(center) > mc.player.getBlockInteractionRange()) return null;

        BlockHitResult hit = mc.world.raycast(new RaycastContext(
                eyes,
                center,
                RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE,
                mc.player
        ));
        return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos) ? hit : null;
    }

    private void lookAt(MinecraftClient mc, Vec3d point) {
        Vec3d delta = point.subtract(mc.player.getEyePos());
        mc.player.setYaw((float) Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0f);
        mc.player.setPitch((float) -Math.toDegrees(Math.atan2(delta.y, Math.hypot(delta.x, delta.z))));
    }

    private boolean selectPickaxe(MinecraftClient mc) {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = mc.player.getInventory().getStack(slot);
            String itemId = Registries.ITEM.getId(stack.getItem()).getPath();
            boolean correctType = itemId.equals("diamond_pickaxe") || itemId.equals("netherite_pickaxe");
            if (correctType && stack.getMaxDamage() - stack.getDamage() > 30) {
                mc.player.getInventory().selectedSlot = slot;
                return true;
            }
        }
        return false;
    }

    private void cancelBreaking(MinecraftClient mc) {
        if (mc.interactionManager != null && breakingStarted) {
            mc.interactionManager.cancelBlockBreaking();
        }
        breakingStarted = false;
        breakingTarget = null;
    }

    private void go(State next, int waitTicks) {
        state = next;
        timer = 0;
        delay = waitTicks;
        target = null;
    }

    private void releaseMovement(MinecraftClient mc) {
        if (mc.options != null) mc.options.forwardKey.setPressed(false);
    }

    private void stop(MinecraftClient mc, String reason) {
        state = State.OFF;
        releaseMovement(mc);
        cancelBreaking(mc);
        target = null;
        say(mc, "STOP: " + reason);
    }

    private void say(MinecraftClient mc, String message) {
        if (mc.player != null) {
            mc.player.sendMessage(Text.literal("[obsidianfarm] " + message), false);
        }
    }
}
