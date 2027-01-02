package dev.jayse.everdeep.network;

import com.google.gson.JsonParser;
import dev.jayse.everdeep.network.RepairPackets.Buy;
import dev.jayse.everdeep.network.RepairPackets.Menu;
import dev.jayse.everdeep.network.RepairPackets.Mode;
import dev.jayse.everdeep.network.RepairPackets.Receipt;
import dev.jayse.everdeep.siege.BaseAssets;
import dev.jayse.everdeep.siege.Cell;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Shop;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import dev.jayse.everdeep.siege.WaveRewards;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static org.junit.jupiter.api.Assertions.*;

class ShopPacketsTest {
    private final UUID token = new UUID(2, 1);

    private <T> T roundTrip(StreamCodec<ByteBuf, T> codec, T packet) {
        var buffer = Unpooled.buffer();
        try {
            codec.encode(buffer, packet);
            var received = codec.decode(buffer);
            assertEquals(0, buffer.readableBytes());
            assertEquals(packet, received);
            return received;
        } finally {
            buffer.release();
        }
    }

    @Test
    void menuPublishesTheServerLotsOnlyWhilePreparingAndBuyRequestsCarryOnlyTheId() {
        var core = new Cell(0, 70, 0);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var offer = siege.offerRepair(player, core, token, false).orElseThrow();
        var view = siege.view().orElseThrow();
        var menu = roundTrip(Menu.CODEC, Menu.from(offer, view, Mode.OPEN));
        assertEquals(Shop.catalog(view), menu.terms().goods());
        assertFalse(menu.terms().goods().isEmpty());
        for (var goods : menu.terms().goods()) {
            roundTrip(Buy.CODEC, new Buy(token, 9876543210L, goods.item()));
        }
        assertTrue(siege.advance(wave.preparationTicks(), List.of(player)));
        var battle = siege.view().orElseThrow();
        assertEquals(Mode.CLOSE, roundTrip(Menu.CODEC, Menu.refresh(offer, battle)).mode());
        var repair = siege.offerRepair(player, core, new UUID(2, 2), false).orElseThrow();
        var fighting = roundTrip(Menu.CODEC, Menu.from(repair, battle, Mode.OPEN));
        assertTrue(fighting.terms().goods().isEmpty());
        assertEquals(repair.efficiency(), fighting.terms().efficiency());
    }

    @Test
    void allPurchaseResultsHaveMessagesInBothLanguagesAndReturnTheBalance() throws IOException {
        for (var language : List.of("ru_ru", "en_us")) {
            try (var input = getClass().getResourceAsStream("/assets/everdeep/lang/" + language + ".json")) {
                assertNotNull(input);
                var texts = JsonParser.parseString(new String(input.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
                for (var key : List.of("everdeep.shop.balance", "everdeep.shop.recovered")) {
                    assertTrue(texts.get(key).getAsString().contains("%s"));
                }
                for (var result : Shop.Result.values()) {
                    var receipt = roundTrip(Receipt.CODEC, new Receipt(token, 1, result, 6));
                    assertFalse(texts.get(receipt.key()).getAsString().isBlank());
                }
            }
        }
    }

    @Test
    void completedProductsArriveInAnExistingWindowWithTheirQuantitiesAndPrices() {
        var core = new Cell(0, 70, 0);
        var wave = Wave.announce(1, 1, core, ZOMBIES);
        var siege = new Siege(ZOMBIES, Siege.View.preparation(core, 1000, wave));
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var offer = siege.offerRepair(player, core, token, false).orElseThrow();
        var team = List.of(player);
        for (var id : List.of("minecraft:crossbow", "minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:redstone")) {
            assertTrue(siege.producedBy(player.id(), id, team));
            var view = siege.view().orElseThrow();
            var update = roundTrip(Menu.CODEC, Menu.refresh(offer, view));
            assertEquals(Mode.UPDATE, update.mode());
            assertEquals(token, update.token());
            assertEquals(Shop.catalog(view), update.terms().goods());
            assertTrue(update.terms().goods().stream().anyMatch(lot -> lot.item().equals(id)));
        }
    }

    @Test
    void aDiscountedMenuDeliversTheActualPriceAndExactSharedBalanceInBothPhases() {
        var core = new Cell(0, 70, 0);
        var player = new Participant(new UUID(1, 1), Siege.Dimension.OVERWORLD, true, false, n -> {});
        var discount = WaveRewards.Bonus.DISCOUNT;
        var rewards = new WaveRewards(Map.of(discount, 2), discount, Map.of());
        var balance = 9_000_000_001L;
        var assets = new BaseAssets(balance, Set.of(), Map.of());
        var start = new Siege.View(core, 400, Wave.announce(3, 1, core, ZOMBIES), 10,
                Siege.Stage.PREPARATION, Set.of(), Set.of(), 0, Map.of(), rewards, assets);
        var siege = new Siege(ZOMBIES, start);
        siege.unlockRepairDiscount();
        var offer = siege.offerRepair(player, core, token, false).orElseThrow();
        var shown = roundTrip(Menu.CODEC, Menu.from(offer, start, Mode.OPEN));
        assertEquals(start.repairPrice(), shown.terms().coinPrice());
        assertEquals(balance, shown.coins());
        assertTrue(siege.advance(start.ticksLeft(), List.of(player)));
        var battle = siege.view().orElseThrow();
        assertEquals(Mode.CLOSE, roundTrip(Menu.CODEC, Menu.refresh(offer, battle)).mode());
        var next = siege.offerRepair(player, core, new UUID(2, 2), false).orElseThrow();
        var update = roundTrip(Menu.CODEC, Menu.refresh(next, battle));
        assertEquals(Mode.UPDATE, update.mode());
        assertEquals(shown.terms().coinPrice(), update.terms().coinPrice());
        assertEquals(balance, update.coins());
    }
}
