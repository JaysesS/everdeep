package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.Bag;
import dev.jayse.everdeep.siege.CreativeTransfer;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.PermanentRewards;
import dev.jayse.everdeep.siege.PermanentRewards.Reward;
import dev.jayse.everdeep.siege.Siege;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.inventory.ClickType;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static dev.jayse.everdeep.siege.Artifacts.Return.*;
import static dev.jayse.everdeep.siege.TestWaves.ZOMBIES;
import static net.minecraft.world.inventory.ClickType.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ArtifactTransfersTest implements Artifacts.Inventory<ArtifactTransfersTest.Item> {
    record Item(Artifacts.Kind kind, GearRarity rarity, List<Item> bag, int count) {
        Item(Artifacts.Kind kind, GearRarity rarity, List<Item> bag) { this(kind, rarity, bag, 1); }
    }
    private final Map<Integer, Item> inventory = new HashMap<>();
    private final Item feather = new Item(Artifacts.Kind.FEATHER, GearRarity.LEGENDARY, null);
    private final Item spare = new Item(Artifacts.Kind.FEATHER, GearRarity.COMMON, null);
    private final Item ore = new Item(null, null, null);
    private final Item chest = new Item(null, null, null);
    private final Item bundle = new Item(null, null, null);

    @Override public boolean canPack(Item bag, Item stack) {
        var cargo = BagItem.cargo(stack == chest ? "minecraft:chest" : "test:item", !isBag(stack), 0,
                stack == bundle, tag -> stack.kind != null && tag.equals("everdeep:artifacts"));
        return new Bag(Bag.Kind.BACKPACK, GearRarity.LEGENDARY).accepts(cargo);
    }

    @Override public int slots() { return 42; }
    @Override public Item item(int slot) { return inventory.getOrDefault(slot, ore); }
    @Override public int count(Item stack) { return stack.count; }
    @Override public boolean sameItem(Item left, Item right) {
        return left.kind == right.kind && left.rarity == right.rarity && java.util.Objects.equals(left.bag, right.bag);
    }
    @Override public boolean isBag(Item stack) { return stack.bag != null; }
    @Override public List<Item> contents(Item stack) { return stack.bag; }
    @Override public Artifacts.Kind artifact(Item stack) { return stack.kind; }
    @Override public GearRarity rarity(Item stack) { return stack.rarity; }

    @ParameterizedTest
    @EnumSource(value = ClickType.class, names = {"PICKUP", "QUICK_MOVE", "SWAP", "CLONE"})
    void scenario34AConflictingExternalTransferIsRejectedBeforeTouchingTheSource(ClickType click) {
        inventory.put(15, new Item(null, null, List.of(feather)));
        var cargo = new ArrayList<>(Collections.nCopies(54, ore));
        cargo.set(53, spare);
        var bag = new Item(null, null, List.copyOf(cargo));
        var chest = new ArrayList<>(List.of(bag));
        for (int button : new int[]{0, 1, 40}) {
            if (ArtifactTransfers.allows(this, chest.getFirst(), false, click, button)) {
                inventory.put(button, chest.removeFirst());
            }
            assertSame(bag, chest.getFirst());
            assertEquals(cargo, bag.bag());
            assertEquals(1, inventory.size());
            assertEquals(0, Siege.artifacts(this).damage(Artifacts.Harm.FALL, 15));
        }
        inventory.clear();
        assertTrue(ArtifactTransfers.allows(this, bag, false, click, 0));
    }

    @Test
    void swapsCanRemoveTheOnlyCopyAndMouseTransfersDoNotDuplicateIt() {
        inventory.put(40, feather);
        assertTrue(ArtifactTransfers.allows(this, spare, false, SWAP, 40));
        assertFalse(ArtifactTransfers.allows(this, spare, false, SWAP, 2));
        for (var type : List.of(PICKUP, QUICK_MOVE, SWAP)) {
            assertTrue(ArtifactTransfers.allows(this, feather, true, type, 0));
        }
        assertFalse(ArtifactTransfers.allows(this, feather, true, CLONE, 2));
        inventory.put(41, inventory.remove(40));
        assertTrue(ArtifactTransfers.allows(this, spare, false, PICKUP, 0));
        assertFalse(ArtifactTransfers.allows(this, spare, false, QUICK_MOVE, 0));
    }

    @Test
    void creativeDragMayFillAChestButCannotCloneIntoTwoPersonalSlotsOrAnOpenBag() {
        inventory.put(41, feather);
        assertTrue(ArtifactTransfers.drag(this, feather, 0));
        assertTrue(ArtifactTransfers.drag(this, feather, 1));
        assertFalse(ArtifactTransfers.drag(this, feather, 2));
        assertTrue(ArtifactTransfers.drag(this, new Item(null, null, List.of(ore)), 3));
    }

    @Test
    void returningAnAllayItemOrSwappingAStandHandKeepsTheBagOnTheEntityOnConflict() {
        inventory.put(40, feather);
        var bag = new Item(null, null, List.of(ore, spare));
        var refusals = new ArrayList<Item>();
        for (int outgoing : new int[]{-1, 0}) {
            assertFalse(ArtifactTransfers.receive(this, bag, outgoing, () -> refusals.add(bag)));
            assertEquals(Map.of(40, feather), inventory);
        }
        assertEquals(List.of(bag, bag), refusals);
        assertTrue(ArtifactTransfers.receive(this, bag, 40, () -> fail()));
    }

    @Test
    void selectingATradeOrSmeltingRecipeChecksAllReturnsBeforeClearingAnyInput() {
        var bag = new Item(null, null, List.of(ore, spare));
        var inputs = new ArrayList<>(List.of(ore, bag));
        var space = new Artifacts.Space<Item>(List.of(), 2, item -> 1);
        inventory.put(40, feather);
        assertEquals(CONFLICT, Siege.returnInputs(this, inputs, space, inputs::clear));
        assertEquals(List.of(ore, bag), inputs);
        inventory.clear();
        inputs.set(0, feather);
        assertEquals(CONFLICT, Siege.returnInputs(this, inputs, space, inputs::clear));
        assertEquals(List.of(feather, bag), inputs);
        inputs.removeFirst();
        assertEquals(MOVED, Siege.returnInputs(this, inputs, space, inputs::clear));
        assertTrue(inputs.isEmpty());
    }

    @Test
    void survivalCraftingCanTakeOneOfEachUnlockedArtifactWithoutPayingForDuplicates() throws IOException {
        var siege = new Siege(ZOMBIES);
        var known = EnumSet.of(Reward.CROSSBOW_TURRET);
        for (var kind : Artifacts.Kind.values()) {
            var recipe = GearResources.json("data/everdeep/recipe/" + kind.path());
            var output = recipe.getAsJsonObject("result");
            var id = output.get("id").getAsString();
            assertFalse(siege.canCraft(id));
            known.add(Reward.valueOf(kind.name()));
            siege.restorePermanent(new PermanentRewards(known, List.of(), 0, Map.of(), List.of(), 0));
            assertTrue(siege.canCraft(id));
            var item = new Item(kind, GearRarity.COMMON, null, output.get("count").getAsInt());
            var ingredients = recipe.getAsJsonArray("ingredients");
            var materials = new ArrayList<>(ingredients.asList());
            materials.addAll(ingredients.asList());
            var craft = (java.util.function.Supplier<Item>) () -> {
                for (var ingredient : ingredients) assertTrue(materials.remove(ingredient));
                inventory.put(inventory.size(), item);
                return item;
            };
            assertSame(item, ArtifactTransfers.quickMove(this, item, false, craft, () -> ore));
            assertSame(ore, ArtifactTransfers.quickMove(this, item, false, craft, () -> ore));
            assertEquals(ingredients.asList(), materials);
        }
        assertEquals(7, inventory.size());
    }

    @Test
    void repeatedShiftCraftingStopsAtTheFirstFeatherAndDoesNotChargeForASecond() {
        var materials = new ArrayList<>(List.of(ore, ore, ore));
        var craft = (java.util.function.Supplier<Item>) () -> {
            materials.removeFirst();
            inventory.put(materials.size(), spare);
            return spare;
        };
        assertSame(spare, ArtifactTransfers.quickMove(this, spare, false, craft, () -> ore));
        assertSame(ore, ArtifactTransfers.quickMove(this, spare, false, craft, () -> ore));
        assertEquals(2, materials.size());
        assertEquals(1, inventory.size());
        assertSame(spare, inventory.values().iterator().next());
    }

    @Test
    void tradeWithTwoNonStackablePaymentsCannotClearJustTheFirst() {
        var bag = new Item(null, null, List.of(ore, spare));
        var payment = new ArrayList<>(List.of(ore, bag));
        var one = new Artifacts.Space<Item>(List.of(), 1, item -> 1);
        var two = new Artifacts.Space<Item>(List.of(), 2, item -> 1);
        assertEquals(NO_SPACE, Siege.returnInputs(this, payment, one, payment::clear));
        assertEquals(List.of(ore, bag), payment);
        assertEquals(MOVED, Siege.returnInputs(this, payment, two, payment::clear));
        assertTrue(payment.isEmpty());
    }

    @Test
    void recipeBookKeepsTheBagInTheGridIfTheLastStoneWouldUseItsSlot() {
        var partial = new Item(null, null, null, 63);
        var bag = new Item(null, null, List.of(spare));
        var pair = new Item(null, null, null, 2);
        var one = new Artifacts.Space<Item>(List.of(partial), 1, item -> isBag(item) ? 1 : 64);
        var two = new Artifacts.Space<>(one.held(), 2, one.capacity());
        for (var inputs : List.of(List.of(pair, bag), List.of(ore, ore, bag), List.of(ore, bag, ore))) {
            var grid = new ArrayList<>(inputs);
            assertEquals(NO_SPACE, Siege.returnInputs(this, grid, one, grid::clear));
            assertEquals(inputs, grid);
            assertEquals(MOVED, Siege.returnInputs(this, grid, two, grid::clear));
            assertTrue(grid.isEmpty());
        }
        var grid = new ArrayList<>(List.of(ore, bag));
        assertEquals(MOVED, Siege.returnInputs(this, grid, one, grid::clear));
        assertTrue(grid.isEmpty());
    }

    @Test
    void partialDropCannotReplaceTheRemainingStackWithAnArtifact() {
        var pair = new Item(null, null, null, 2);
        inventory.put(0, pair);
        var session = Siege.creativeTransfers();
        var released = new ArrayList<Integer>();
        var replace = List.of(new CreativeTransfer.Change<>(0, pair, spare));
        assertEquals(CreativeTransfer.Result.STALE, session.apply(this, 1, CreativeTransfer.Action.DROP, replace,
                false, Item::equals, inventory::put, change -> fail()));
        assertEquals(pair, inventory.get(0));
        var partial = List.of(new CreativeTransfer.Change<>(0, pair, ore));
        assertEquals(CreativeTransfer.Result.APPLIED, session.apply(this, 2, CreativeTransfer.Action.DROP, partial,
                false, Item::equals, inventory::put, c -> released.add(count(c.before()) - count(c.after()))));
        assertEquals(ore, inventory.get(0));
        assertEquals(List.of(1), released);
    }

    @Test
    void anEmptyChestInABackpackCannotHideAFeatherOrPreventTransferInEitherOrder() {
        for (var slots : List.of(List.of(chest, feather), List.of(feather, chest))) {
            var bag = new Item(null, null, slots);
            assertTrue(Siege.canCarry(this, bag, -1));
            inventory.put(0, bag);
            assertEquals(0, Siege.artifacts(this).damage(Artifacts.Harm.FALL, 100));
            assertFalse(Siege.canCarry(this, spare, -1));
            inventory.clear();
        }
        assertTrue(Siege.canCarry(this, new Item(null, null, List.of(chest)), -1));
        assertFalse(Siege.canCarry(this, new Item(null, null, List.of(bundle, feather)), -1));
    }

    @Test
    void prefilledBagsCannotBypassTheLimitWithASecondBagInside() {
        var hidden = new Item(null, null, List.of(ore, spare));
        var outer = new Item(null, null, List.of(hidden));
        inventory.put(40, feather);
        assertFalse(Siege.canCarry(this, outer, -1));
        assertEquals(Map.of(40, feather), inventory);
        assertEquals(List.of(ore, spare), hidden.bag());
        inventory.clear();
        assertFalse(Siege.canCarry(this, outer, -1));
        assertTrue(Siege.canCarry(this, hidden, -1));
        inventory.put(0, outer);
        assertFalse(Siege.canCarry(this, feather, -1));
        assertEquals(10, Siege.artifacts(this).damage(Artifacts.Harm.FALL, 10));
    }

    @Test
    void scenario33TheServerReducesTheRemainingHitAccordingToItsSpecificDamageSource() {
        inventory.put(40, new Item(Artifacts.Kind.ARCHER_WARD, GearRarity.RARE, null));
        inventory.put(2, new Item(null, null, List.of(feather,
                new Item(Artifacts.Kind.FIRE_WARD, GearRarity.EPIC, null))));
        var worn = Siege.artifacts(this);
        var arrow = mock(DamageSource.class);
        when(arrow.is(DamageTypes.ARROW)).thenReturn(true);
        assertEquals(worn.damage(Artifacts.Harm.ARROW, 10), hit(arrow));
        var trident = mock(DamageSource.class);
        when(trident.is(DamageTypes.TRIDENT)).thenReturn(true);
        when(trident.is(DamageTypeTags.IS_PROJECTILE)).thenReturn(true);
        assertEquals(10, hit(trident));
        var lava = mock(DamageSource.class);
        when(lava.is(DamageTypes.LAVA)).thenReturn(true);
        assertEquals(worn.damage(Artifacts.Harm.LAVA, 10), hit(lava));
        when(lava.is(DamageTypeTags.IS_FIRE)).thenReturn(true);
        assertEquals(worn.damage(Artifacts.Harm.LAVA, 10), hit(lava));
        var fire = mock(DamageSource.class);
        when(fire.is(DamageTypeTags.IS_FIRE)).thenReturn(true);
        assertEquals(worn.damage(Artifacts.Harm.FIRE, 10), hit(fire));
        var fall = mock(DamageSource.class);
        when(fall.is(DamageTypeTags.IS_FALL)).thenReturn(true);
        assertEquals(0, hit(fall));
    }

    private float hit(DamageSource source) {
        var damage = new DamageContainer(source, 15);
        damage.setNewDamage(10);
        CarriedArtifacts.protect(this, new LivingDamageEvent.Pre(null, damage));
        assertEquals(15, damage.getOriginalDamage());
        return damage.getNewDamage();
    }
}
