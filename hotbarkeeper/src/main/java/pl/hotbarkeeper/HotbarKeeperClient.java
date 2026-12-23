package pl.hotbarkeeper;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public class HotbarKeeperClient implements ClientModInitializer {
    private static final int WINDOW_TICKS = 10; // 0.5 sekundy
    private static final int MIN_CHANGED = 3;   // tyle slotow musi sie zmienic
    private static final Path FILE =
            FabricLoader.getInstance().getConfigDir().resolve("hotbarkeeper.txt");

    /** Zapisane itemy paska (do wyswietlania w GUI). AIR = pusty slot. */
    public static final Item[] saved = new Item[9];
    /** Zapisane "odciski" itemow (typ + nazwa + model + dane). 0 = pusty slot. */
    private static final int[] savedSig = new int[9];
    public static boolean hasLayout = false;

    static {
        Arrays.fill(saved, Items.AIR);
    }

    private final int[] prevSig = new int[9];
    private final int[] lastChange = new int[9];
    private int tick = 0;
    private boolean needSync = true;
    private KeyBinding openKey;
    private KeyBinding testKey;

    @Override
    public void onInitializeClient() {
        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.hotbarkeeper.open", InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_H, "category.hotbarkeeper"));
        testKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.hotbarkeeper.test", InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_J, "category.hotbarkeeper"));

        loadConfig();
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
    }

    /** Odcisk itemu: typ + nazwa + model + dane niestandardowe (bez ilosci i wytrzymalosci). */
    private static int sigOf(ItemStack s) {
        if (s.isEmpty()) return 0;
        int h = Registries.ITEM.getId(s.getItem()).hashCode();
        h = h * 31 + Objects.hashCode(s.get(DataComponentTypes.CUSTOM_NAME));
        h = h * 31 + Objects.hashCode(s.get(DataComponentTypes.CUSTOM_MODEL_DATA));
        h = h * 31 + Objects.hashCode(s.get(DataComponentTypes.ITEM_MODEL));
        h = h * 31 + Objects.hashCode(s.get(DataComponentTypes.CUSTOM_DATA));
        return h == 0 ? 1 : h;
    }

    private void onTick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.interactionManager == null) {
            needSync = true;
            return;
        }

        while (openKey.wasPressed()) {
            if (client.currentScreen == null) {
                client.setScreen(new HotbarConfigScreen());
            }
        }
        while (testKey.wasPressed()) {
            if (client.currentScreen == null) {
                simulateShuffle(client, player);
            }
        }

        if (!hasLayout) return;

        // Przy otwartym ekranie (np. ekwipunku) nic nie robimy
        if (client.currentScreen != null) {
            needSync = true;
            return;
        }

        PlayerInventory inv = player.getInventory();
        tick++;

        if (needSync) {
            for (int i = 0; i < 9; i++) {
                prevSig[i] = sigOf(inv.getStack(i));
                lastChange[i] = -1000;
            }
            needSync = false;
            return;
        }

        // Ile slotow zmienilo zawartosc w ostatnich 0.5 s
        int changed = 0;
        for (int i = 0; i < 9; i++) {
            int now = sigOf(inv.getStack(i));
            if (now != prevSig[i]) {
                prevSig[i] = now;
                lastChange[i] = tick;
            }
            if (tick - lastChange[i] < WINDOW_TICKS) {
                changed++;
            }
        }

        if (changed >= MIN_CHANGED && !matchesSaved()) {
            int swaps = restore(client, player);
            if (swaps > 0) {
                player.sendMessage(Text.literal("Hotbar Keeper: przywrocono pasek"), true);
            } else {
                player.sendMessage(Text.literal("Hotbar Keeper: wykryto mieszanie, ale nie mozna przywrocic"), true);
            }
            for (int i = 0; i < 9; i++) {
                prevSig[i] = sigOf(inv.getStack(i));
                lastChange[i] = -1000;
            }
        }
    }

    private boolean matchesSaved() {
        for (int i = 0; i < 9; i++) {
            if (savedSig[i] != 0 && prevSig[i] != savedSig[i]) {
                return false;
            }
        }
        return true;
    }

    /** Przywraca zapisany uklad, ruszajac tylko sloty 1-9. Zwraca liczbe zamian. */
    private int restore(MinecraftClient client, ClientPlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        int swaps = 0;
        for (int i = 0; i < 9; i++) {
            int want = savedSig[i];
            if (want == 0 || sigOf(inv.getStack(i)) == want) continue;

            int from = -1;
            for (int j = 0; j < 9; j++) {
                if (j == i) continue;
                int here = sigOf(inv.getStack(j));
                if (here == want && savedSig[j] != here) {
                    from = j;
                    break;
                }
            }
            if (from < 0) continue;

            client.interactionManager.clickSlot(
                    player.playerScreenHandler.syncId, 36 + from, i,
                    SlotActionType.SWAP, player);
            swaps++;
        }
        return swaps;
    }

    /** Test: trzy szybkie zamiany na pasku, tak jak kostka. */
    private void simulateShuffle(MinecraftClient client, ClientPlayerEntity player) {
        int id = player.playerScreenHandler.syncId;
        client.interactionManager.clickSlot(id, 36, 1, SlotActionType.SWAP, player);
        client.interactionManager.clickSlot(id, 38, 3, SlotActionType.SWAP, player);
        client.interactionManager.clickSlot(id, 40, 5, SlotActionType.SWAP, player);
    }

    public static void saveFromHotbar(PlayerInventory inv) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getStack(i);
            saved[i] = s.isEmpty() ? Items.AIR : s.getItem();
            savedSig[i] = sigOf(s);
        }
        hasLayout = true;
        writeConfig();
    }

    private static void writeConfig() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            if (saved[i] == Items.AIR) {
                lines.add("-");
            } else {
                lines.add(Registries.ITEM.getId(saved[i]).toString() + "|" + savedSig[i]);
            }
        }
        try {
            Files.write(FILE, lines);
        } catch (Exception ignored) {
        }
    }

    private void loadConfig() {
        try {
            if (!Files.exists(FILE)) return;
            List<String> lines = Files.readAllLines(FILE);
            for (int i = 0; i < 9 && i < lines.size(); i++) {
                String line = lines.get(i).trim();
                if (line.isEmpty() || line.equals("-")) continue;
                String[] parts = line.split(",")[0].split("\\|");
                Identifier id = Identifier.tryParse(parts[0].trim());
                if (id == null) continue;
                Item it = Registries.ITEM.get(id);
                if (it == Items.AIR) continue;
                int sig = sigOf(new ItemStack(it));
                if (parts.length > 1) {
                    try {
                        sig = Integer.parseInt(parts[1].trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
                saved[i] = it;
                savedSig[i] = sig == 0 ? 1 : sig;
                hasLayout = true;
            }
        } catch (Exception ignored) {
        }
    }
}
