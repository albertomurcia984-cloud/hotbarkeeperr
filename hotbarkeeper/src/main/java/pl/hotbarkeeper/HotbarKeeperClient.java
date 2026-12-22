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
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class HotbarKeeperClient implements ClientModInitializer {
    private static final int DELAY_TICKS = 40;   // 2 sekundy
    private static final int MIN_MISMATCH = 4;   // ile slotow musi byc przemieszanych
    private static final int MAX_STEPS = 12;     // limit ruchow na jedno przywracanie
    private static final Path FILE =
            FabricLoader.getInstance().getConfigDir().resolve("hotbarkeeper.txt");

    private final Item[] saved = new Item[9];
    private boolean hasLayout = false;
    private boolean restoring = false;
    private int steps = 0;
    private int timer = 0;

    private KeyBinding saveKey;

    @Override
    public void onInitializeClient() {
        saveKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.hotbarkeeper.save", InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_K, "category.hotbarkeeper"));

        loadLayout();
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
    }

    private void onTick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player == null || client.interactionManager == null) {
            timer = 0;
            restoring = false;
            return;
        }

        while (saveKey.wasPressed()) {
            saveLayout(player);
        }

        // Pierwsze uruchomienie: zapisz aktualny pasek automatycznie
        if (!hasLayout) {
            saveLayout(player);
            return;
        }

        // Nie ingerujemy, gdy otwarty jest jakikolwiek ekran (np. ekwipunek)
        if (client.currentScreen != null) {
            timer = 0;
            restoring = false;
            return;
        }

        int bad = countMismatches(player.getInventory());

        // Trwa przywracanie: kontynuuj az pasek bedzie caly na miejscu
        if (restoring) {
            if (bad == 0 || ++steps > MAX_STEPS || !restoreStep(client, player)) {
                restoring = false;
                timer = 0;
            }
            return;
        }

        // Za malo zmian, to nie jest przemieszanie - nic nie rob
        if (bad < MIN_MISMATCH) {
            timer = 0;
            return;
        }

        if (++timer >= DELAY_TICKS) {
            restoring = true;
            steps = 0;
            timer = 0;
        }
    }

    private int countMismatches(PlayerInventory inv) {
        int count = 0;
        for (int i = 0; i < 9; i++) {
            if (saved[i] != null && !inv.getStack(i).isOf(saved[i])) {
                count++;
            }
        }
        return count;
    }

    /** Jeden swap na tick, zeby nie spamowac serwera pakietami. */
    private boolean restoreStep(MinecraftClient client, ClientPlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            Item want = saved[i];
            if (want == null || inv.getStack(i).isOf(want)) continue;

            int from = findSource(inv, want, i);
            if (from < 0) continue;

            int slotId = from < 9 ? 36 + from : from;
            client.interactionManager.clickSlot(
                    player.playerScreenHandler.syncId, slotId, i,
                    SlotActionType.SWAP, player);
            return true;
        }
        return false;
    }

    private int findSource(PlayerInventory inv, Item want, int targetSlot) {
        for (int j = 9; j < 36; j++) {
            if (inv.getStack(j).isOf(want)) return j;
        }
        for (int j = 0; j < 9; j++) {
            if (j == targetSlot) continue;
            if (saved[j] != null && inv.getStack(j).isOf(saved[j])) continue;
            if (inv.getStack(j).isOf(want)) return j;
        }
        return -1;
    }

    private void saveLayout(ClientPlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < 9; i++) {
            ItemStack s = inv.getStack(i);
            saved[i] = s.isEmpty() ? null : s.getItem();
        }
        hasLayout = true;
        writeLayout();
        player.sendMessage(Text.literal("Hotbar Keeper: uklad zapisany"), true);
    }

    private void writeLayout() {
        List<String> lines = new ArrayList<>();
        for (Item it : saved) {
            lines.add(it == null ? "-" : Registries.ITEM.getId(it).toString());
        }
        try {
            Files.write(FILE, lines);
        } catch (Exception ignored) {
        }
    }

    private void loadLayout() {
        try {
            if (!Files.exists(FILE)) return;
            List<String> lines = Files.readAllLines(FILE);
            for (int i = 0; i < 9 && i < lines.size(); i++) {
                String l = lines.get(i).trim();
                Identifier id = l.equals("-") ? null : Identifier.tryParse(l);
                Item it = id == null ? null : Registries.ITEM.get(id);
                saved[i] = (it == null || it == Items.AIR) ? null : it;
            }
            hasLayout = true;
        } catch (Exception ignored) {
        }
    }
}
