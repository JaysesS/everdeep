package dev.jayse.everdeep.network;

import dev.jayse.everdeep.server.SiegeData;
import dev.jayse.everdeep.server.SiegePlayers;
import dev.jayse.everdeep.siege.PermanentRewards.Reward;
import dev.jayse.everdeep.siege.Siege;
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
    public record Choice(Vote lastVote, int seconds, List<String> options, boolean open, int total)
            implements CustomPacketPayload {
        public Choice(Vote lastVote, int seconds, List<String> options, boolean open) {
            this(lastVote, seconds, options, open, 1);
        }

        private static final Type<Choice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "wave_choice"));

        static final StreamCodec<ByteBuf, Choice> CODEC = StreamCodec.composite(
                Vote.CODEC, Choice::lastVote,
                ByteBufCodecs.VAR_INT, Choice::seconds,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Choice::options,
                ByteBufCodecs.BOOL, Choice::open, ByteBufCodecs.VAR_INT, Choice::total, Choice::new);

        public long ballot() { return lastVote.ballot(); }
        public int wave() { return lastVote.wave(); }
        public int round() { return lastVote.round(); }
        public int selected() { return lastVote.option(); }

        public Vote vote(int index) { return vote(index, 0); }

        public Vote vote(int index, int submitted) {
            return new Vote(ballot(), wave(), index, Math.max(submitted, lastVote.number()) + 1, round());
        }

        public static Choice closed(long ballot, int wave) {
            return new Choice(new Vote(ballot, wave, -1, 0), 0, List.of(), false);
        }

        public String description(int index) {
            if (round() > 0) {
                return switch (Reward.valueOf(options.get(index))) {
                    case POINTS -> "everdeep.permanent.points.info";
                    case DISCOUNT -> "everdeep.permanent.discount.info";
                    default -> "everdeep.permanent.recipe.info";
                };
            }
            return "everdeep.reward." + options.get(index).toLowerCase(Locale.ROOT);
        }

        public String title(int index) {
            return round() > 0 ? permanentTitle(Reward.valueOf(options.get(index))) : description(index) + ".title";
        }

        public boolean shouldShow(boolean free, boolean dismissed) {
            return free && !options.isEmpty() && !dismissed;
        }

        @Override
        public Type<Choice> type() { return TYPE; }
    }

    public static String permanentTitle(Reward reward) {
        var id = reward.name().toLowerCase(Locale.ROOT);
        return switch (reward) {
            case POINTS -> "everdeep.permanent.points";
            case DISCOUNT -> "everdeep.reward.discount.title";
            case CROSSBOW_TURRET, STONE_LAUNCHER, PISTON_PUSHER, AUTO_DRILL -> "block.everdeep." + id;
            default -> "item.everdeep." + id;
        };
    }

    public record Vote(long ballot, int wave, int option, int number, int round) implements CustomPacketPayload {
        public Vote(long ballot, int wave, int option, int number) {
            this(ballot, wave, option, number, 0);
        }

        static final StreamCodec<ByteBuf, Vote> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Vote::ballot, ByteBufCodecs.VAR_INT, Vote::wave,
                ByteBufCodecs.VAR_INT, Vote::option, ByteBufCodecs.VAR_INT, Vote::number,
                ByteBufCodecs.VAR_INT, Vote::round, Vote::new);
        private static final Type<Vote> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "wave_vote"));

        @Override
        public Type<Vote> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event, Consumer<Choice> display) {
        var registrar = event.registrar("5");
        registrar.playToClient(Choice.TYPE, Choice.CODEC, (choice, context) -> display.accept(choice));
        registrar.playToServer(Vote.TYPE, Vote.CODEC, (vote, context) -> vote((ServerPlayer) context.player(), vote));
    }

    public static void update(UUID player, long ballot, Siege.View view, boolean open, Consumer<Choice> send) {
        if (view.admission(player) == Siege.Admission.VOTER) {
            var options = view.rewards().options();
            var selected = view.rewards().votes().get(player);
            var last = new Vote(ballot, view.wave().number(), selected == null ? -1 : options.indexOf(selected.bonus()),
                    view.rewards().voteNumber(player));
            send.accept(new Choice(last, (view.ticksLeft() + 19) / 20, options.stream().map(Enum::name).toList(), open));
        } else if (view.awaitingPortal()) {
            send.accept(Choice.closed(ballot, view.wave().number()));
        } else if (open && view.stage() == Siege.Stage.PREPARATION && view.rewards().last() != null) {
            send.accept(Choice.closed(ballot, view.wave().number() - 1));
        }
    }

    public static Choice permanent(Siege siege, int wave, UUID player, boolean open) {
        var rewards = siege.permanent();
        var vote = rewards.votes().get(player);
        int selected = vote == null ? -1 : rewards.options().indexOf(vote.reward());
        var last = new Vote(siege.battleId(), wave, selected, vote == null ? 0 : vote.number(), rewards.round());
        return new Choice(last, Math.ceilDiv(rewards.ticksLeft(), 20),
                rewards.options().stream().map(Enum::name).toList(), open, rewards.total());
    }

    private static void vote(ServerPlayer player, Vote vote) {
        var data = SiegeData.get(player.server);
        if (!data.readable()) return;
        var siege = data.siege();
        if (vote.round != 0) {
            siege.votePermanent(vote.ballot, vote.wave, vote.round, player.getUUID(), vote.option, vote.number,
                    SiegePlayers.online(player.server), player.server.overworld().random::nextInt);
            return;
        }
        if (siege.vote(vote.ballot, vote.wave, player.getUUID(), vote.option, vote.number, SiegePlayers.online(player.server),
                player.server.overworld().random::nextInt)) {
            var latest = siege.view().orElseThrow();
            data.checkpointRewards(player.server);
            if (latest.stage() == Siege.Stage.REWARD && !latest.awaitingPortal()) {
                update(player.getUUID(), siege.battleId(), latest, false, p -> PacketDistributor.sendToPlayer(player, p));
            }
        }
    }
}
