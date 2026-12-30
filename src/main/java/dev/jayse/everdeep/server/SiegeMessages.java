package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.Locale;
import net.minecraft.network.chat.Component;

final class SiegeMessages {
    static Component phase(Siege.View view) {
        int seconds = (view.ticksLeft() + 19) / 20;
        var time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        return Component.translatable("everdeep.siege." + view.stage().name().toLowerCase(Locale.ROOT),
                view.wave().number(), view.wave().count(), time);
    }

    static Component banner(Siege.View view) {
        var message = Component.empty().append(phase(view)).append(" · ♥ " + view.health());
        for (var group : view.wave().groups()) message.append(" · ").append(group(group));
        return message;
    }

    static Component group(Wave.Group group) {
        var enemy = WaveAttack.type(group.enemy());
        return Component.translatable("everdeep.siege.group",
                Component.translatable("everdeep.direction." + group.direction().name().toLowerCase(Locale.ROOT)),
                enemy.getDescription(), group.count());
    }
}
