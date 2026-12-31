package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.network.chat.Component;

final class SiegeMessages {
    static String admissionKey(Siege.View view, UUID player) {
        return "everdeep.admission." + view.admission(player).name().toLowerCase(Locale.ROOT);
    }

    static Component personal(Siege.View view, UUID player, Component phase) {
        return Component.translatable("everdeep.siege.personal",
                Component.translatable(admissionKey(view, player)), phase);
    }

    static Component phase(Siege.View view, UUID player) {
        return personal(view, player, stage(view));
    }

    static Component loading(Siege.View view) {
        return status(view, "everdeep.gate.loading");
    }

    private static Component status(Siege.View view, String key) {
        return Component.translatable("everdeep.siege.personal", Component.translatable(key), stage(view));
    }

    static Component phase(Siege siege, Siege.View view, Participant member) {
        if (view.stage() != Siege.Stage.DEFEAT && siege.awaitingSafeReturn(member.id())) return loading(view);
        if (view.admission(member.id()) == Siege.Admission.PREPARING) {
            if (member.awaitingMineReturn() || siege.mustLeaveMine(member.dimension(), member.alive())) return loading(view);
            if (member.spectator()) return status(view, "everdeep.admission.spectator");
            if (!member.alive()) return status(view, "everdeep.admission.respawn");
            if (view.ticksLeft() == 0) return status(view, "everdeep.admission.closed");
        }
        return phase(view, member.id());
    }

    private static Component stage(Siege.View view) {
        int seconds = (view.ticksLeft() + 19) / 20;
        var time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        return Component.translatable("everdeep.siege." + view.stage().name().toLowerCase(Locale.ROOT),
                view.wave().number(), view.remaining(), time, view.assets().coins());
    }

    static Component banner(Siege.View view, UUID player) {
        return banner(view, phase(view, player));
    }

    static Component banner(Siege.View view, Component phase) {
        if (view.stage() == Siege.Stage.DEFEAT) return phase;
        var message = Component.empty();
        if (view.stage() == Siege.Stage.PREPARATION && view.rewards().last() != null
                && view.ticksLeft() == view.wave().preparationTicks()) {
            message.append(result(view)).append(" · ");
        }
        message.append(phase).append(" · ♥ " + view.health());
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
        var enemy = Component.translatable("entity.minecraft." + group.enemy().name().toLowerCase(Locale.ROOT));
        return Component.translatable("everdeep.siege.group",
                Component.translatable("everdeep.direction." + group.direction().name().toLowerCase(Locale.ROOT)),
                enemy, group.count());
    }
}
