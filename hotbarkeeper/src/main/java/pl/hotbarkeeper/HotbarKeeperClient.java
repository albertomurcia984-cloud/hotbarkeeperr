package pl.hotbarkeeper;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class HotbarKeeperClient implements ClientModInitializer {
    private static final int WINDOW_TICKS = 10; // 0.5 sekundy
    private static final int MIN_CHANGED = 3;   // tyle slotow musi sie zmienic
    private static final Path FILE =
            FabricLoader.getInstance().getConfigDir().resolve("hotbarkeeper.txt");

    /** Zapisany uklad paska (AIR = pusty slot). */
    public static final Item[] saved = new Item[9];
    public static boolean hasLayout = false;

    static {
        Arrays.fill(saved, Items.AIR);
    }

    private final Item[] prev = new Item[9];
    private final int[] lastChange = new int[9];
    private int tick = 0;
    private boolean needSync = true;
    private KeyBinding openKey;

    @Override
    public void onInitializeClient() {
        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.hotbarkeeper.open", InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_H, "category.hotbarkeeper"));

        loadConfig();
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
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
                prev[i] = itemAt(inv, i);
                lastChange[i] = -1000;
            }
            needSync = false;
            return;
        }

        // Ile slotow zmienilo zawartosc w ostatnich 0.5 s
        int changed = 0;
        for (int i = 0; i < 9; i++) {
            Item now = itemAt(inv, i);
            if (now != prev[i]) {
                prev[i] = now;
                lastChange[i] = tick;
            }
            if (tick - lastChange[i] < WINDOW_TICKS) {
                changed++;
            }
        }

        if (changed >= MIN_CHANGED && !matchesSaved()) {
            restore(client, player);
            for (int i = 0; i < 9; i++) {
                prev[i] = itemAt(inv, i);
                lastChange[i] = -1000;
            }
        }
    }

    private boolean matchesSaved() {
        for (int i = 0; i < 9; i++) {
            if (saved[i] != Items.AIR && prev[i] != saved[i]) {
                return false;
            }
        }
        return true;
    }

    private static Item itemAt(PlayerInventory inv, int slot) {
        ItemStack s = inv.getStack(slot);
        return s.isEmpty() ? Items.AIR : s.getItem();
    }

    /** Przywraca zapisany uklad, ruszajac tylko sloty 1-9. */
    private void restore(MinecraftClient client, ClientPlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            Item want = saved[i];
            if (want == Items.AIR || itemAt(inv, i) == want) continue;

            int from = -1;
            for (int j = 0; j < 9; j++) {
                if (j == i) continue;
                Item here = itemAt(inv, j);
                if (here == want && saved[j] != here) {
                    from = j;
                    break;
                }
            }
            if (from < 0) continue;

            client.interactionManager.clickSlot(
                    player.playerScreenHandler.syncId, 36 + from, i,
                    SlotActionType.SWAP, player);
        }
    }

    public static void saveFromHotbar(PlayerInventory inv) {
        for (int i = 0; i < 9; i++) {
            saved[i] = itemAt(inv, i);
        }
        hasLayout = true;
        writeConfig();
    }

    private static void writeConfig() {
        List<String> lines = new ArrayList<>();
        for (Item it : saved) {
            lines.add(it == Items.AIR ? "-" : Registries.ITEM.getId(it).toString());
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
                // bierzemy pierwszy item z linii (zgodne ze starszym formatem)
                Identifier id = Identifier.tryParse(line.split(",")[0].trim());
                if (id == null) continue;
                Item it = Registries.ITEM.get(id);
                if (it != Items.AIR) {
                    saved[i] = it;
                    hasLayout = true;
                }
            }
        } catch (Exception ignored) {
        }
    }
}
