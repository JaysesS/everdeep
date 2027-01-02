package dev.jayse.everdeep.server;

import dev.jayse.everdeep.network.GolemSignal;
import dev.jayse.everdeep.network.ResearchPackets;
import dev.jayse.everdeep.network.RewardPackets;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Research.Technology;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.Wave;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;

record SiegeDisplay(Consumer<Component> actionBar, Consumer<Component> chat, Consumer<RewardPackets.Choice> reward,
                    Consumer<GolemSignal> alert, Consumer<ResearchPackets.Menu> research) {
    SiegeDisplay(Consumer<Component> actionBar, Consumer<Component> chat, Consumer<RewardPackets.Choice> reward,
                 Consumer<GolemSignal> alert) {
        this(actionBar, chat, reward, alert, ignored -> {});
    }

    static boolean recount(SiegeData data, Participant.Notice notice, UUID player,
                           Consumer<Component> chat, Consumer<Component> actionBar) {
        if (!data.awaitingEnemies()) return false;
        var status = SiegePause.recovering(notice.view(), player);
        if (notice.announcement()) chat.accept(status);
        actionBar.accept(status);
        return true;
    }

    void deliver(SiegeData data, Participant.Notice notice, Supplier<Participant> current,
                 Runnable syncMode, Runnable hearts, Runnable settleLoss) {
        if (notice.research()) {
            if (notice.event() != Participant.Event.RESEARCH) {
                chat.accept(ResearchPackets.message(data.siege(), notice.event()));
            }
            var siege = data.siege();
            var member = current.get();
            research.accept(ResearchPackets.Menu.from(siege, member, false));
            var studied = siege.research().technology();
            if (notice.event() == Participant.Event.RESEARCH_RESULT
                    && (studied == Technology.RETURN || studied == Technology.QUICK_RETURN)
                    && siege.research().learned().contains(studied)) {
                siege.recall(member).ifPresent(trip -> chat.accept(CoreRecall.control(trip)));
            }
            return;
        }
        var view = notice.view();
        if (notice.permanent()) {
            permanent(data.siege(), current.get(), view.wave().number(), notice);
            return;
        }
        if (notice.boss() != null) {
            var report = notice.boss();
            String key = report.cleared() ? "everdeep.boss.cleared" : "everdeep.boss.defeated";
            chat.accept(Component.translatable(key, view.wave().number(), report.defeated(), report.award(), report.balance()));
            return;
        }
        if (notice.paused()) {
            if (golemWave(view)) alert.accept(GolemSignal.CLEAR);
            if (view.stage() != Siege.Stage.BATTLE) syncMode.run();
            hearts.run();
            var member = current.get();
            var stage = SiegePause.phase(data, view, member);
            chat.accept(Component.translatable("everdeep.pause.status", stage, view.health(), view.maxHealth(), view.assets().coins()));
            chat.accept(SiegePause.control(data.siege(), member));
            actionBar.accept(SiegePause.overlay(stage, data.siege(), member));
            return;
        }
        if (!view.defeatPending() && data.awaitingEnemies() && recount(data, notice, current.get().id(), chat, actionBar)) return;
        // Login and respawn already restored the player before the server counted the online voters.
        if (notice.announcement() && notice.event() != Participant.Event.DEFEAT_RECAP) {
            SiegePlayers.beforeAnnouncement(view, current.get().id(), syncMode, hearts, settleLoss);
        } else if (view.defeatPending() || notice.rewardResult() || notice.event() == Participant.Event.ACCESS) {
            hearts.run();
        }
        send(data.siege(), current.get(), notice);
    }

    void send(Siege siege, Participant member, Participant.Notice notice) {
        var view = notice.view();
        var phase = SiegeMessages.phase(siege, view, member);
        boolean result = notice.rewardResult();
        if (result) chat.accept(SiegeMessages.result(view));
        if (notice.announcement() || view.stage() == Siege.Stage.DEFEAT) announce(view, phase);
        if (view.stage() == Siege.Stage.DEFEAT) {
            progress(siege, chat);
            permanent(siege, member, view.wave().number(), notice);
        }
        if (notice.event() == Participant.Event.ACCESS) chat.accept(phase);
        if (notice.event() != Participant.Event.UPDATE && siege.canReady(member)) {
            chat.accept(ReadyCommands.controls(siege.battleId()));
        }
        if (notice.announcement() || notice.event() == Participant.Event.ACCESS) {
            siege.recall(member).ifPresent(trip -> chat.accept(CoreRecall.control(trip)));
        }
        actionBar.accept(SiegeMessages.banner(view, phase, result));
        if (golemWave(view)) {
            if (siege.golem().isEmpty() || !view.livingDefender(member.id()) || view.defeatPending()) {
                alert.accept(GolemSignal.CLEAR);
            } else if (siege.warnedByGolem(member.id())) alert.accept(GolemSignal.warning(view));
        }
        if (result || view.stage() == Siege.Stage.REWARD && notice.event() != Participant.Event.ACCESS
                && !siege.awaitingSafeReturn(member.id())) {
            RewardPackets.update(member.id(), siege.battleId(), view, notice.announcement(), reward);
        }
    }

    private void permanent(Siege siege, Participant member, int wave, Participant.Notice notice) {
        var rewards = siege.permanent();
        if (rewards.total() == 0) return;
        if (notice.announcement()) chat.accept(Component.translatable("everdeep.permanent.guaranteed"));
        boolean opening = notice.announcement() || notice.event() == Participant.Event.PERMANENT_RESULT;
        if ((opening || notice.event() == Participant.Event.UPDATE) && !rewards.granted().isEmpty()) {
            var list = Component.translatable(RewardPackets.permanentTitle(rewards.granted().getFirst()));
            for (int i = 1; i < rewards.granted().size(); i++) {
                list.append(", ").append(Component.translatable(RewardPackets.permanentTitle(rewards.granted().get(i))));
            }
            chat.accept(Component.translatable("everdeep.permanent.result", list, siege.history().researchPoints()));
        }
        if (siege.canChoosePermanent(member)) {
            reward.accept(RewardPackets.permanent(siege, wave, member.id(), opening));
        } else reward.accept(RewardPackets.Choice.closed(siege.battleId(), wave));
    }

    static void progress(Siege siege, Consumer<Component> chat) {
        var history = siege.history();
        int defeated = siege.view().isPresent() ? siege.defeatedBosses().size() : history.lastBosses();
        chat.accept(Component.translatable("everdeep.boss.progress", defeated, history.researchPoints()));
    }

    private static boolean golemWave(Siege.View view) {
        return view.wave().groups().stream().anyMatch(group -> group.enemy() == Wave.Enemy.BREACH_GOLEM);
    }

    private void announce(Siege.View view, Component phase) {
        if (view.stage() == Siege.Stage.DEFEAT) {
            chat.accept(phase);
            return;
        }
        var center = view.center();
        chat.accept(Component.translatable("everdeep.core.status",
                center.x(), center.y(), center.z(), view.health(), view.maxHealth()));
        chat.accept(phase);
        SiegeMessages.attack(view, chat);
    }
}
