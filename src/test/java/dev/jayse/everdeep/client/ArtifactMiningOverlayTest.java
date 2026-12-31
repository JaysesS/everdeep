package dev.jayse.everdeep.client;

import dev.jayse.everdeep.network.MiningSignal;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtifactMiningOverlayTest {
    @Test
    void swappingPickaxesBeforeAnAttributePacketOnlyChangesThePredictedEnchantment() {
        var received = mock(AttributeInstance.class);
        var prediction = mock(AttributeInstance.class);
        var enchantment = new AttributeModifier(PickaxeEfficiency.EFFICIENCY, 26, AttributeModifier.Operation.ADD_VALUE);
        var order = inOrder(prediction);
        PickaxeEfficiency.predict(received, enchantment, prediction);
        order.verify(prediction).replaceFrom(received);
        order.verify(prediction).removeModifier(PickaxeEfficiency.EFFICIENCY);
        order.verify(prediction).addTransientModifier(enchantment);
        PickaxeEfficiency.predict(received, null, prediction);
        order.verify(prediction).replaceFrom(received);
        order.verify(prediction).removeModifier(PickaxeEfficiency.EFFICIENCY);
        verify(prediction, times(1)).addTransientModifier(any());
        verifyNoInteractions(received);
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
