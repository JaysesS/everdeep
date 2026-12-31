package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.GolemCombat;
import dev.jayse.everdeep.waves.BreachGolem;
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
                .filter(player -> player.isAlive() && !player.isSpectator() && !player.isCreative())
                .map(player -> new GolemCombat.Target(player.getUUID(), player.getX() - golem.getX(),
                        player.getY() - golem.getY(), player.getZ() - golem.getZ(), golem.hasLineOfSight(player)))
                .toList());
        data.setDirty();
        pulse.ifPresent(attack -> show(level, golem, attack));
    }

    private static void show(ServerLevel level, BreachGolem golem, GolemCombat.Pulse attack) {
        if (attack.impact()) golem.swing(InteractionHand.MAIN_HAND);
        for (int step = 0; step < 32; step++) {
            double angle = step * Math.PI / 16;
            level.sendParticles(attack.impact() ? ParticleTypes.SMALL_GUST : ParticleTypes.WAX_ON,
                    golem.getX() + Math.cos(angle) * GolemCombat.RADIUS, golem.getY() + 0.3,
                    golem.getZ() + Math.sin(angle) * GolemCombat.RADIUS, 1, 0, 0, 0, 0);
        }
        for (var player : level.players()) {
            var push = attack.targets().get(player.getUUID());
            if (push == null) continue;
            if (attack.impact()) {
                // LivingEntity.knockback subtracts the supplied direction.
                player.knockback(push.strength(), -push.x(), -push.z());
                player.hurtMarked = true;
            }
            player.displayClientMessage(message(attack.impact()), true);
            level.sendParticles(attack.impact() ? ParticleTypes.GUST : ParticleTypes.ELECTRIC_SPARK,
                    player.getX(), player.getY() + 1, player.getZ(), 8, 0.3, 0.5, 0.3, 0.06);
        }
    }

    static Component message(boolean impact) {
        return Component.translatable(impact ? "everdeep.golem.pulse" : "everdeep.golem.warning");
    }
}
