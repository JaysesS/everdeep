package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.GearRarity;
import java.util.HashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.Test;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtifactSpeedTest {
    private final AttributeInstance speed = mock(AttributeInstance.class);
    private final HashMap<ResourceLocation, AttributeModifier> modifiers = new HashMap<>();

    @Test
    void transientSpeedIsVisibleOnceAndRemovalPreservesSprintingAndOtherModifiers() {
        when(speed.getModifier(any())).thenAnswer(call -> modifiers.get(call.getArgument(0)));
        doAnswer(call -> {
            AttributeModifier change = call.getArgument(0);
            assertEquals(ADD_MULTIPLIED_TOTAL, change.operation());
            modifiers.put(change.id(), change);
            return null;
        }).when(speed).addOrUpdateTransientModifier(any());
        when(speed.removeModifier(any(ResourceLocation.class))).thenAnswer(call -> modifiers.remove(call.getArgument(0)) != null);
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
                WindRing.update(speed, bonus);
                WindRing.update(speed, bonus);
                assertEquals(bonus, WindRing.visiblePercent(speed));
                assertEquals(baseline.size() + 1, modifiers.size());
                assertEquals(distance * (1 + bonus / 100.0), distanceAfter100Ticks(), 1e-8);
            }
            WindRing.update(speed, 0);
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
