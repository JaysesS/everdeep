package dev.jayse.everdeep.server;

import dev.jayse.everdeep.siege.Assault;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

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
        boolean returning = member.awaitingMineReturn() || siege.mustLeaveMine(member.dimension(), member.alive());
        if (view.admission(member.id()) == Siege.Admission.PREPARING) {
            if (returning) return loading(view);
            if (member.spectator()) return status(view, "everdeep.admission.spectator");
            if (!member.alive()) return status(view, "everdeep.admission.respawn");
            if (view.ticksLeft() == 0) return status(view, "everdeep.admission.closed");
        }
        if (returning && view.stage() != Siege.Stage.DEFEAT) {
            return phase(view, member.id()).copy().append(" · ").append(Component.translatable("everdeep.gate.loading"));
        }
        return phase(view, member.id());
    }

    private static Component stage(Siege.View view) {
        if (view.awaitingPortal()) return Component.translatable("everdeep.siege.loading", view.assets().coins());
        int seconds = (view.ticksLeft() + 19) / 20;
        var time = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
        return Component.translatable("everdeep.siege." + view.stage().name().toLowerCase(Locale.ROOT),
                view.wave().number(), view.remaining(), time, view.assets().coins());
    }

    static Component banner(Siege.View view, UUID player) {
        return banner(view, phase(view, player), false);
    }

    static Component banner(Siege.View view, Component phase, boolean showResult) {
        if (view.stage() == Siege.Stage.DEFEAT) return phase;
        var message = Component.empty();
        if (showResult) message.append(result(view)).append(" · ");
        message.append(phase).append(" · ♥ " + view.health() + "/" + view.maxHealth());
        attack(view, line -> message.append(" · ").append(line));
        return message;
    }

    static void attack(Siege.View view, Consumer<Component> show) {
        if (view.stage() == Siege.Stage.REWARD) return;
        var wave = view.wave();
        if (wave.rushPercent() > 0 && (view.stage() == Siege.Stage.PREPARATION || view.stage() == Siege.Stage.BATTLE)) {
            show.accept(Component.translatable("everdeep.siege.rush", wave.rushPercent()));
        }
        for (var group : wave.groups()) show.accept(group(group));
    }

    static Component result(Siege.View view) {
        var key = "everdeep.reward." + view.rewards().last().name().toLowerCase(Locale.ROOT);
        return Component.translatable("everdeep.reward.result", Component.translatable(key));
    }

    private static Component name(Wave.Group group) {
        if (group.enemy() == Wave.Enemy.BREACH_GOLEM) return Component.translatable("entity.everdeep.breach_golem");
        var species = group.enemy() == Wave.Enemy.FIRE_ZOMBIE ? Component.translatable("everdeep.siege.fire_zombie")
                : Component.translatable("entity.minecraft." + group.enemy().name().toLowerCase(Locale.ROOT));
        if (group.builder()) return Component.translatable("everdeep.siege.builder", species);
        return group.rank() == Wave.Rank.MINI_BOSS ? Component.translatable("everdeep.siege.mini_boss", species) : species;
    }

    static Component enemy(Wave.Group group, int wave) {
        return Component.translatable("everdeep.siege.enemy", name(group), wave);
    }

    static Component target(Component enemy, Assault.Order order, Function<UUID, Component> name) {
        return target(enemy, order.defender() == null ? null : name.apply(order.defender()));
    }

    static Component target(Component enemy, Component player) {
        var key = "everdeep.siege.target";
        if (enemy.getContents() instanceof TranslatableContents label && key.equals(label.getKey())
                && label.getArgs().length == 2 && label.getArgs()[0] instanceof Component original) {
            enemy = original;
        }
        return Component.translatable(key, enemy, player == null ? Component.translatable("block.everdeep.base_core") : player);
    }

    static Component group(Wave.Group group) {
        var key = group.enemy() == Wave.Enemy.BREACH_GOLEM ? "everdeep.golem.entry" : "everdeep.siege.group";
        return Component.translatable(key,
                Component.translatable("everdeep.direction." + group.direction().name().toLowerCase(Locale.ROOT)),
                name(group), group.count());
    }
}
