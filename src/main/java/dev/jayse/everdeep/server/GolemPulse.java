package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.GolemCombat;
import dev.jayse.everdeep.waves.BreachGolem;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;

final class GolemPulse {
    static void arrive(ServerLevel level, BreachGolem golem) {
        for (var player : level.players()) {
            level.sendParticles(player, ParticleTypes.ELECTRIC_SPARK, true, golem.getX(), golem.getY() + 1,
                    golem.getZ(), 80, 0.6, 1, 0.6, 0.12);
        }
    }

    static void tick(ServerLevel level, SiegeData data, GolemCombat combat) {
        if (!(level.getEntity(combat.boss()) instanceof BreachGolem golem) || !golem.isAlive()
                || !level.isPositionEntityTicking(golem.blockPosition())) return;
        var pulse = data.siege().advanceGolem(combat.boss(), level.getGameTime(), () -> level.players().stream()
                .map(player -> new GolemCombat.Target(player.getUUID(), player.getX() - golem.getX(),
                        player.getY() - golem.getY(), player.getZ() - golem.getZ(), golem.hasLineOfSight(player),
                        player.isAlive(), player.isSpectator(), player.isCreative()))
                .toList());
        data.setDirty();
        pulse.ifPresent(attack -> apply(level, golem, attack));
    }

    private static void apply(ServerLevel level, BreachGolem golem, GolemCombat.Pulse attack) {
        if (attack.impact()) golem.swing(InteractionHand.MAIN_HAND);
        for (int step = 0; step < 32; step++) {
            double angle = step * Math.PI / 16;
            level.sendParticles(attack.impact() ? ParticleTypes.SMALL_GUST : ParticleTypes.WAX_ON,
                    golem.getX() + Math.cos(angle) * GolemCombat.RADIUS, golem.getY() + 0.3,
                    golem.getZ() + Math.sin(angle) * GolemCombat.RADIUS, 1, 0, 0, 0, 0);
        }
        for (var player : level.players()) {
            boolean targeted = deliver(attack, player.getUUID(), message -> player.displayClientMessage(message, true),
                    (strength, x, z) -> {
                        player.knockback(strength, x, z);
                        player.hurtMarked = true;
                    });
            if (!targeted) continue;
            level.sendParticles(attack.impact() ? ParticleTypes.GUST : ParticleTypes.ELECTRIC_SPARK,
                    player.getX(), player.getY() + 1, player.getZ(), 8, 0.3, 0.5, 0.3, 0.06);
        }
    }

    interface Knockback {
        void apply(double strength, double x, double z);
    }

    static boolean deliver(GolemCombat.Pulse attack, UUID player, Consumer<Component> bar, Knockback knockback) {
        var push = attack.targets().get(player);
        if (push == null) return false;
        // LivingEntity.knockback subtracts the supplied direction.
        if (attack.impact()) knockback.apply(push.strength(), -push.x(), -push.z());
        bar.accept(message(attack.impact()));
        return true;
    }

    static Component message(boolean impact) {
        return Component.translatable(impact ? "everdeep.golem.pulse" : "everdeep.golem.warning");
    }
}
