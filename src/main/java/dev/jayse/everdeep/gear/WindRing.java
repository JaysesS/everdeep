package dev.jayse.everdeep.gear;

import dev.jayse.everdeep.Everdeep;
import dev.jayse.everdeep.siege.Siege;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

public final class WindRing {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Everdeep.MOD_ID, "wind_ring");

    public static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        boolean onFoot = player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isSleeping()
                && !player.getAbilities().flying && !player.isFallFlying() && !player.isInWater() && !player.isInLava();
        var effects = Siege.artifacts(new CarriedArtifacts(player.getInventory()));
        update(player.getAttribute(Attributes.MOVEMENT_SPEED), effects.windPercent(onFoot));
    }

    static void update(AttributeInstance speed, int percent) {
        var current = speed.getModifier(ID);
        if (percent == 0) {
            if (current != null) speed.removeModifier(ID);
            return;
        }
        double amount = percent / 100.0;
        if (current != null && current.amount() == amount) return;
        speed.addOrUpdateTransientModifier(new AttributeModifier(ID, amount,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    public static int visiblePercent(AttributeInstance speed) {
        var modifier = speed.getModifier(ID);
        return modifier == null ? 0 : (int) Math.round(modifier.amount() * 100);
    }
}
