package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.GearRarity;
import dev.jayse.everdeep.siege.Siege;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtifactSpeedTest {
    private final AttributeInstance speed = mock(AttributeInstance.class);
    private final HashMap<ResourceLocation, AttributeModifier> modifiers = new HashMap<>();

    @BeforeEach
    void trackChanges() {
        when(speed.getModifier(any())).thenAnswer(call -> modifiers.get(call.getArgument(0)));
        doAnswer(call -> {
            AttributeModifier change = call.getArgument(0);
            assertEquals(ADD_MULTIPLIED_TOTAL, change.operation());
            modifiers.put(change.id(), change);
            return null;
        }).when(speed).addOrUpdateTransientModifier(any());
        when(speed.removeModifier(any(ResourceLocation.class))).thenAnswer(call -> modifiers.remove(call.getArgument(0)) != null);
    }

    @Test
    void oneTickBurstsReachTheOwnerEvenBetweenRegularAttributePackets() {
        var effects = wearingRing(GearRarity.LEGENDARY);
        var client = mock(AttributeInstance.class);
        var received = new HashMap<ResourceLocation, AttributeModifier>();
        when(client.getModifier(any())).thenAnswer(call -> received.get(call.getArgument(0)));
        var changes = new ArrayList<Integer>();
        Consumer<AttributeInstance> send = attribute -> {
            assertSame(speed, attribute);
            received.clear();
            received.putAll(modifiers);
            changes.add(WindRing.visiblePercent(client));
        };
        int bonus = Artifacts.Kind.WIND_RING.bonus(GearRarity.LEGENDARY);
        WindRing.update(speed, effects, true, false, send);
        for (int tick = 0; tick < 10; tick++) {
            if (tick % 2 == 0) {
                received.clear();
                received.putAll(modifiers);
            }
            boolean lifting = tick >= 2 && tick % 2 == 0;
            int expected = lifting ? 0 : bonus;
            WindRing.update(speed, effects, true, lifting, send);
            assertEquals(expected, WindRing.visiblePercent(client));
        }
        assertEquals(List.of(bonus, 0, bonus, 0, bonus, 0, bonus, 0, bonus), changes);
    }

    private Artifacts wearingRing(GearRarity rarity) {
        @SuppressWarnings("unchecked")
        Artifacts.Inventory<GearRarity> inventory = mock(Artifacts.Inventory.class);
        when(inventory.slots()).thenReturn(1);
        when(inventory.item(0)).thenReturn(rarity);
        when(inventory.artifact(rarity)).thenReturn(Artifacts.Kind.WIND_RING);
        when(inventory.count(rarity)).thenReturn(1);
        when(inventory.rarity(rarity)).thenReturn(rarity);
        return Siege.artifacts(inventory);
    }

    @Test
    void transientSpeedIsVisibleOnceAndRemovalPreservesSprintingAndOtherModifiers() {
        var sprint = new AttributeModifier(ResourceLocation.withDefaultNamespace("sprinting"), 0.3, ADD_MULTIPLIED_TOTAL);
        var boots = new AttributeModifier(ResourceLocation.parse("test:boots"), 0.2, ADD_MULTIPLIED_TOTAL);
        modifiers.put(boots.id(), boots);
        for (boolean running : new boolean[]{false, true}) {
            if (running) modifiers.put(sprint.id(), sprint);
            var baseline = new HashMap<>(modifiers);
            double distance = distanceAfter100Ticks();
            assertEquals(0, WindRing.visiblePercent(speed));
            for (var rarity : GearRarity.values()) {
                int bonus = Artifacts.Kind.WIND_RING.bonus(rarity);
                var effects = wearingRing(rarity);
                WindRing.update(speed, effects, true, false, changed -> {});
                WindRing.update(speed, effects, true, false, changed -> fail("unchanged bonus was broadcast twice"));
                assertEquals(bonus, WindRing.visiblePercent(speed));
                assertEquals(baseline.size() + 1, modifiers.size());
                assertEquals(distance * (1 + bonus / 100.0), distanceAfter100Ticks(), 1e-8);
            }
            WindRing.update(speed, new Artifacts(), true, false, changed -> {});
            assertEquals(baseline, modifiers);
            assertEquals(distance, distanceAfter100Ticks());
            assertEquals(0, WindRing.visiblePercent(speed));
        }
        verify(speed, never()).addPermanentModifier(any());
        verify(speed, times(GearRarity.values().length * 2)).addOrUpdateTransientModifier(any());
    }

    private double distanceAfter100Ticks() {
        double speed = 0.1;
        for (var modifier : modifiers.values()) speed *= 1 + modifier.amount();
        double distance = 0;
        double velocity = 0;
        for (int tick = 0; tick < 100; tick++) {
            velocity += speed * 0.98;
            distance += velocity;
            velocity *= 0.6 * 0.91;
        }
        return distance;
    }
}
