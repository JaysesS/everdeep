package dev.jayse.everdeep.network;

import dev.jayse.everdeep.server.SiegeData;
import dev.jayse.everdeep.server.SiegePlayers;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.WaveRewards.Bonus;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class RewardPackets {
    public record Choice(int wave, int seconds, List<String> options, int selected, boolean open)
            implements CustomPacketPayload {
        private static final Type<Choice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "wave_choice"));

        public boolean shouldShow(boolean free, boolean dismissed) {
            return free && !options.isEmpty() && !dismissed;
        }

        @Override
        public Type<Choice> type() { return TYPE; }
    }

    public record Vote(int wave, int option) implements CustomPacketPayload {
        private static final Type<Vote> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "wave_vote"));

        @Override
        public Type<Vote> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event, Consumer<Choice> display) {
        var registrar = event.registrar("1");
        registrar.playToClient(Choice.TYPE, StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Choice::wave,
                ByteBufCodecs.VAR_INT, Choice::seconds,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Choice::options,
                ByteBufCodecs.VAR_INT, Choice::selected,
                ByteBufCodecs.BOOL, Choice::open, Choice::new),
                (choice, context) -> display.accept(choice));
        registrar.playToServer(Vote.TYPE, StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Vote::wave, ByteBufCodecs.VAR_INT, Vote::option, Vote::new),
                (vote, context) -> vote((ServerPlayer) context.player(), vote));
    }

    public static void update(ServerPlayer player, Siege.View view, boolean open) {
        update(player.getUUID(), view, open, choice -> PacketDistributor.sendToPlayer(player, choice));
    }

    public static void update(UUID player, Siege.View view, boolean open, Consumer<Choice> send) {
        if (view.admission(player) == Siege.Admission.VOTER) {
            var options = view.rewards().options();
            Bonus selected = view.rewards().votes().get(player);
            send.accept(new Choice(view.wave().number(), (view.ticksLeft() + 19) / 20,
                    options.stream().map(Enum::name).toList(), selected == null ? -1 : options.indexOf(selected), open));
        } else if (view.awaitingPortal()) {
            send.accept(new Choice(view.wave().number(), 0, List.of(), -1, false));
        } else if (open && view.stage() == Siege.Stage.PREPARATION && view.rewards().last() != null) {
            send.accept(new Choice(view.wave().number() - 1, 0, List.of(), -1, false));
        }
    }

    private static void vote(ServerPlayer player, Vote vote) {
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        var siege = data.siege();
        var view = siege.view().orElse(null);
        if (view == null || view.stage() != Siege.Stage.REWARD) return;
        var options = view.rewards().options();
        if (vote.option < 0 || vote.option >= options.size()) return;
        if (siege.vote(vote.wave, player.getUUID(), options.get(vote.option), SiegePlayers.online(player.server),
                player.getRandom()::nextInt)) {
            var latest = siege.view().orElseThrow();
            if (latest.stage() == Siege.Stage.REWARD && !latest.awaitingPortal()) {
                data.setDirty();
                update(player, latest, false);
            } else data.checkpoint(player.server);
        }
    }
}
