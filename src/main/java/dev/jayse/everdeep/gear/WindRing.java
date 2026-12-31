package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Artifacts;
import dev.jayse.everdeep.siege.Siege;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

public final class WindRing {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "wind_ring");

    public static void onTick(ServerPlayer player, boolean jetpackThrust) {
        boolean onFoot = player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isSleeping()
                && !player.getAbilities().flying && !player.isFallFlying() && !player.isInWater() && !player.isInLava();
        var effects = Siege.artifacts(new CarriedArtifacts(player.getInventory()));
        update(player.getAttribute(Attributes.MOVEMENT_SPEED), effects, onFoot, jetpackThrust,
                changed -> player.connection.send(new ClientboundUpdateAttributesPacket(player.getId(), List.of(changed))));
    }

    static void update(AttributeInstance speed, Artifacts effects, boolean onFoot, boolean jetpackThrust,
                       Consumer<AttributeInstance> send) {
        int percent = effects.windPercent(onFoot, jetpackThrust);
        var current = speed.getModifier(ID);
        if (percent == 0) {
            if (current == null) return;
            speed.removeModifier(ID);
        } else {
            double amount = percent / 100.0;
            if (current != null && current.amount() == amount) return;
            speed.addOrUpdateTransientModifier(new AttributeModifier(ID, amount,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        // A single tick of thrust can start and end between tracker updates.
        send.accept(speed);
    }

    public static int visiblePercent(AttributeInstance speed) {
        var modifier = speed.getModifier(ID);
        return modifier == null ? 0 : (int) Math.round(modifier.amount() * 100);
    }
}
