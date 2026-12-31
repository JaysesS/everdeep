package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.MiningSignal;
import io.netty.buffer.Unpooled;
import java.util.HashMap;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtifactMiningOverlayTest {
    @Test
    void swappingPickaxesBeforeAnAttributePacketOnlyChangesThePredictedEnchantment() {
        var received = efficiency();
        var other = new AttributeModifier(ResourceLocation.parse("test:bonus"), 0.5,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        received.addTransientModifier(other);
        var enchantment = new AttributeModifier(PickaxeEfficiency.EFFICIENCY, 26, AttributeModifier.Operation.ADD_VALUE);
        var prediction = efficiency();
        PickaxeEfficiency.predict(received, enchantment, prediction);
        assertEquals(42, prediction.getValue());
        assertEquals(3, received.getValue());
        assertEquals(Set.of(other), received.getModifiers());
        received.addTransientModifier(enchantment);
        PickaxeEfficiency.predict(received, null, prediction);
        assertEquals(3, prediction.getValue());
        assertEquals(42, received.getValue());
        assertEquals(Set.of(other, enchantment), received.getModifiers());
    }

    // Attribute itself requires the game registry. Model the two operations used in this scenario.
    private AttributeInstance efficiency() {
        var attribute = mock(AttributeInstance.class);
        var modifiers = new HashMap<ResourceLocation, AttributeModifier>();
        when(attribute.getModifiers()).thenAnswer(call -> Set.copyOf(modifiers.values()));
        doAnswer(call -> {
            AttributeInstance source = call.getArgument(0);
            modifiers.clear();
            for (var modifier : source.getModifiers()) modifiers.put(modifier.id(), modifier);
            return null;
        }).when(attribute).replaceFrom(any());
        when(attribute.removeModifier(any(ResourceLocation.class)))
                .thenAnswer(call -> modifiers.remove(call.getArgument(0)) != null);
        doAnswer(call -> {
            AttributeModifier modifier = call.getArgument(0);
            assertNull(modifiers.putIfAbsent(modifier.id(), modifier));
            return null;
        }).when(attribute).addTransientModifier(any());
        when(attribute.getValue()).thenAnswer(call -> {
            double base = 2;
            double multiplier = 1;
            for (var modifier : modifiers.values()) {
                switch (modifier.operation()) {
                    case ADD_VALUE -> base += modifier.amount();
                    case ADD_MULTIPLIED_TOTAL -> multiplier *= 1 + modifier.amount();
                    default -> fail();
                }
            }
            return base * multiplier;
        });
        return attribute;
    }

    @Test
    void eachConfirmedPercentageUpdatesBothTheLabelAndPredictedSpeedAndLogoutClearsIt() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (int percent : new int[]{30, 39, 48, 57, 66, 75, 30, 0, 125}) {
                MiningSignal.CODEC.encode(buffer, new MiningSignal(percent));
                MiningOverlay.show(MiningSignal.CODEC.decode(buffer));
                assertEquals(0, buffer.readableBytes());
                assertEquals(percent == 0 ? null : Component.translatable("everdeep.mining.bonus", percent),
                        MiningOverlay.label());
                assertEquals((1400 + 14 * percent) / 100f, MiningOverlay.bonus().speed(14f));
            }
        } finally {
            buffer.release();
            MiningOverlay.disconnect(null);
        }
        assertNull(MiningOverlay.label());
        assertEquals(14f, MiningOverlay.bonus().speed(14f));
    }
}
