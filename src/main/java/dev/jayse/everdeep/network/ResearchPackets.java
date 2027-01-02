package dev.jayse.everdeep.network;

import dev.jayse.everdeep.server.SiegeData;
import dev.jayse.everdeep.server.SiegePlayers;
import dev.jayse.everdeep.siege.Participant;
import dev.jayse.everdeep.siege.Research;
import dev.jayse.everdeep.siege.Research.Technology;
import dev.jayse.everdeep.siege.Siege;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class ResearchPackets {
    public record Request(long revision, int technology, int answer, int number) implements CustomPacketPayload {
        public static final Request OPEN = new Request(-1, -1, 0, 0);
        private static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "research_request"));
        static final StreamCodec<ByteBuf, Request> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Request::revision, ByteBufCodecs.VAR_INT, Request::technology,
                ByteBufCodecs.VAR_INT, Request::answer, ByteBufCodecs.VAR_INT, Request::number, Request::new);

        boolean open() { return equals(OPEN); }

        boolean apply(Siege siege, UUID sender, List<Participant> online) {
            if (technology >= 0 && technology < Technology.values().length && answer == 0 && number == 0) {
                return siege.propose(revision, sender, Technology.values()[technology], online);
            }
            return technology == -1 && (answer == 1 || answer == -1)
                    && siege.voteResearch(revision, sender, answer == 1, number, online);
        }

        @Override public Type<Request> type() { return TYPE; }
    }

    public record Ballot(String target, int seconds, int answer, int number) {
        static final StreamCodec<ByteBuf, Ballot> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Ballot::target, ByteBufCodecs.VAR_INT, Ballot::seconds,
                ByteBufCodecs.VAR_INT, Ballot::answer, ByteBufCodecs.VAR_INT, Ballot::number, Ballot::new);
    }

    public record Menu(long revision, long points, List<String> learned, Ballot ballot, String access, boolean show)
            implements CustomPacketPayload {
        private static final Type<Menu> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("everdeep", "research"));
        static final StreamCodec<ByteBuf, Menu> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Menu::revision, ByteBufCodecs.VAR_LONG, Menu::points,
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Menu::learned, Ballot.CODEC, Menu::ballot,
                ByteBufCodecs.STRING_UTF8, Menu::access, ByteBufCodecs.BOOL, Menu::show, Menu::new);

        public static Menu from(Siege siege, Participant player, boolean show) {
            var research = siege.research();
            var vote = research.votes().get(player.id());
            var ballot = new Ballot(research.open() ? research.technology().name() : "",
                    Math.ceilDiv(research.ticksLeft(), 20), vote == null ? 0 : vote.support() ? 1 : -1,
                    vote == null ? 0 : vote.number());
            return new Menu(research.revision(), siege.history().researchPoints(),
                    research.learned().stream().sorted().map(Enum::name).toList(), ballot,
                    siege.researchAccess(player).name(), show);
        }

        public boolean canVote() {
            return ballot.seconds > 0 && access.equals(Research.Access.ALLOWED.name());
        }

        public boolean showTree() { return !canVote(); }

        public boolean available(Technology technology) {
            return ballot.seconds == 0 && access.equals(Research.Access.ALLOWED.name())
                    && technology.available(points, tech -> learned.contains(tech.name()));
        }

        public List<Technology> missing(Technology technology) {
            return technology.requires().stream().filter(tech -> !learned.contains(tech.name())).toList();
        }

        public Request propose(Technology technology) { return new Request(revision, technology.ordinal(), 0, 0); }

        public Request vote(boolean support, int submitted) {
            return new Request(revision, -1, support ? 1 : -1, Math.max(ballot.number, submitted) + 1);
        }

        @Override public Type<Menu> type() { return TYPE; }
    }

    public static String title(Technology technology) {
        return "everdeep.research." + technology.name().toLowerCase(Locale.ROOT);
    }

    public static String accessKey(String access) {
        return "everdeep.research." + access.toLowerCase(Locale.ROOT);
    }

    public static String branchTitle(Research.Branch branch) {
        return "everdeep.research.branch." + branch.name().toLowerCase(Locale.ROOT);
    }

    public static void register(RegisterPayloadHandlersEvent event, Consumer<Menu> display) {
        var registrar = event.registrar("2");
        registrar.playToClient(Menu.TYPE, Menu.CODEC, (menu, context) -> display.accept(menu));
        registrar.playToServer(Request.TYPE, Request.CODEC, (request, context) -> {
            var player = (ServerPlayer) context.player();
            var data = SiegeData.get(player.server);
            if (!data.readable()) {
                SiegePlayers.unsupported(player);
                return;
            }
            var siege = data.siege();
            if (request.open() || !request.apply(siege, player.getUUID(), SiegePlayers.online(player.server))) {
                PacketDistributor.sendToPlayer(player, Menu.from(siege, SiegePlayers.member(player), request.open()));
            }
        });
    }

    public static Component message(Siege siege, Participant.Event event) {
        var research = siege.research();
        var technology = research.technology();
        String key = switch (event) {
            case RESEARCH_OPEN -> "proposed";
            case RESEARCH_CANCELLED -> "cancelled";
            case RESEARCH_RESULT -> research.learned().contains(technology) ? "learned" : "rejected";
            default -> throw new IllegalArgumentException("Expected a research announcement");
        };
        return Component.translatable("everdeep.research." + key, Component.translatable(title(technology)),
                siege.history().researchPoints(), Component.keybind("key.everdeep.research"));
    }
}
