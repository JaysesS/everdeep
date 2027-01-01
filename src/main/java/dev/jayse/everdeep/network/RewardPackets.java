package dev.jayse.everdeep.network;

import dev.jayse.everdeep.server.SiegeData;
import dev.jayse.everdeep.server.SiegePlayers;
import dev.jayse.everdeep.siege.Siege;
import dev.jayse.everdeep.siege.WaveRewards.Bonus;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Locale;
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
    public record Choice(long ballot, int wave, int seconds, List<String> options, int selected, boolean open)
            implements CustomPacketPayload {
        private static final Type<Choice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "wave_choice"));

        static final StreamCodec<ByteBuf, Choice> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Choice::ballot,
                ByteBufCodecs.VAR_INT, Choice::wave,
                ByteBufCodecs.VAR_INT, Choice::seconds,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Choice::options,
                ByteBufCodecs.VAR_INT, Choice::selected,
                ByteBufCodecs.BOOL, Choice::open, Choice::new);

        public Vote vote(int index) { return new Vote(ballot, wave, index); }

        public String description(int index) {
            return "everdeep.reward." + options.get(index).toLowerCase(Locale.ROOT);
        }

        public boolean shouldShow(boolean free, boolean dismissed) {
            return free && !options.isEmpty() && !dismissed;
        }

        @Override
        public Type<Choice> type() { return TYPE; }
    }

    public record Vote(long ballot, int wave, int option) implements CustomPacketPayload {
        static final StreamCodec<ByteBuf, Vote> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Vote::ballot, ByteBufCodecs.VAR_INT, Vote::wave,
                ByteBufCodecs.VAR_INT, Vote::option, Vote::new);
        private static final Type<Vote> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "wave_vote"));

        @Override
        public Type<Vote> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event, Consumer<Choice> display) {
        var registrar = event.registrar("2");
        registrar.playToClient(Choice.TYPE, Choice.CODEC, (choice, context) -> display.accept(choice));
        registrar.playToServer(Vote.TYPE, Vote.CODEC, (vote, context) -> vote((ServerPlayer) context.player(), vote));
    }

    public static void update(UUID player, long ballot, Siege.View view, boolean open, Consumer<Choice> send) {
        if (view.admission(player) == Siege.Admission.VOTER) {
            var options = view.rewards().options();
            Bonus selected = view.rewards().votes().get(player);
            send.accept(new Choice(ballot, view.wave().number(), (view.ticksLeft() + 19) / 20,
                    options.stream().map(Enum::name).toList(), selected == null ? -1 : options.indexOf(selected), open));
        } else if (view.awaitingPortal()) {
            send.accept(new Choice(ballot, view.wave().number(), 0, List.of(), -1, false));
        } else if (open && view.stage() == Siege.Stage.PREPARATION && view.rewards().last() != null) {
            send.accept(new Choice(ballot, view.wave().number() - 1, 0, List.of(), -1, false));
        }
    }

    private static void vote(ServerPlayer player, Vote vote) {
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        var siege = data.siege();
        if (siege.vote(vote.ballot, vote.wave, player.getUUID(), vote.option, SiegePlayers.online(player.server),
                player.server.overworld().random::nextInt)) {
            var latest = siege.view().orElseThrow();
            data.checkpointRewards(player.server);
            if (latest.stage() == Siege.Stage.REWARD && !latest.awaitingPortal()) {
                update(player.getUUID(), siege.battleId(), latest, false, p -> PacketDistributor.sendToPlayer(player, p));
            }
        }
    }
}
