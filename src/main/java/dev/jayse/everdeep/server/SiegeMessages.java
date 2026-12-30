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
                view.wave().number(), view.remaining(), time, view.assets().coins());
    }

    static Component banner(Siege.View view) {
        if (view.stage() == Siege.Stage.DEFEAT) return phase(view);
        var message = Component.empty();
        if (view.stage() == Siege.Stage.PREPARATION && view.rewards().last() != null
                && view.ticksLeft() == view.wave().preparationTicks()) {
            message.append(result(view)).append(" · ");
        }
        message.append(phase(view)).append(" · ♥ " + view.health());
        if (view.stage() != Siege.Stage.REWARD) {
            for (var group : view.wave().groups()) message.append(" · ").append(group(group));
        }
        return message;
    }

    static Component result(Siege.View view) {
        var key = "everdeep.reward." + view.rewards().last().name().toLowerCase(Locale.ROOT);
        return Component.translatable("everdeep.reward.result", Component.translatable(key));
    }

    static Component group(Wave.Group group) {
        var enemy = WaveAttack.type(group.enemy());
        return Component.translatable("everdeep.siege.group",
                Component.translatable("everdeep.direction." + group.direction().name().toLowerCase(Locale.ROOT)),
                enemy.getDescription(), group.count());
    }
}
