package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public final class Siege {
    public static final int BASE_RADIUS = 32;
    public static final int DEFENCE_RADIUS = 64;
    private static final int CORE_HEALTH = 1000;

    public record DefenceArea(int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ) {}

    public enum Stage { PREPARATION, BATTLE }

    public record View(Cell center, double health, Wave wave, int ticksLeft, Stage stage, Set<UUID> defenders, int deployed) {
        public View {
            defenders = Set.copyOf(defenders);
        }

        public DefenceArea defenceArea() {
            return new DefenceArea((center.x() - DEFENCE_RADIUS) >> 4, (center.x() + DEFENCE_RADIUS) >> 4,
                    (center.z() - DEFENCE_RADIUS) >> 4, (center.z() + DEFENCE_RADIUS) >> 4);
        }

        public static View preparation(Cell center, double health, Wave wave) {
            return new View(center, health, wave, wave.preparationTicks(), Stage.PREPARATION, Set.of(), 0);
        }
    }

    public enum Dimension { OVERWORLD, NETHER, END, MINING, OTHER }

    public record Target(Cell center, Cell clicked) {}

    public enum Placement { PREVIEW, NEED_PREVIEW, PLACED, ALREADY_PLACED, WRONG_WORLD, UNSUITABLE }

    public interface Site {
        boolean freeAndSupported(Cell pos);
        boolean install(List<Cell> parts);
    }

    private View current;

    public Siege() {}

    public Siege(View saved) {
        current = saved;
    }

    public boolean canRemoveOrMove(Cell pos) {
        if (current == null) return true;
        Cell center = current.center;
        return pos.y() != center.y() || Math.abs(pos.x() - center.x()) > 1 || Math.abs(pos.z() - center.z()) > 1;
    }

    public void onBlockReplaced(Cell pos, Consumer<Cell> restoreCore) {
        if (!canRemoveOrMove(pos)) restoreCore.accept(pos);
    }

    public Optional<View> view() {
        return Optional.ofNullable(current);
    }

    public Placement placeCore(Target target, Dimension dimension, boolean confirming, Target preview,
                               Site site, List<Participant> online) {
        if (current != null) return Placement.ALREADY_PLACED;
        if (dimension != Dimension.OVERWORLD) return Placement.WRONG_WORLD;
        if (confirming && !target.equals(preview)) return Placement.NEED_PREVIEW;
        var center = target.center();

        var parts = new ArrayList<Cell>(9);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                var part = new Cell(center.x() + x, center.y(), center.z() + z);
                if (!site.freeAndSupported(part)) return Placement.UNSUITABLE;
                parts.add(part);
            }
        }
        if (!confirming) return Placement.PREVIEW;
        if (!site.install(parts)) return Placement.UNSUITABLE;
        int participants = (int) online.stream().filter(member -> !member.spectator()).count();
        current = View.preparation(center, CORE_HEALTH, Wave.announce(1, participants, center));
        online.forEach(member -> member.send(current, true));
        return Placement.PLACED;
    }

    public void onJoin(Participant member) {
        if (current != null) member.send(current, true);
    }

    public Optional<DefenceArea> activeArea(List<Participant> online) {
        return online.isEmpty() ? Optional.empty() : view().map(View::defenceArea);
    }

    public boolean advance(int ticks, List<Participant> online) {
        if (ticks < 0) throw new IllegalArgumentException("Negative time");
        if (current == null || current.stage != Stage.PREPARATION) return false;
        if (online.isEmpty()) return false;
        int remaining = Math.max(0, current.ticksLeft - ticks);
        Set<UUID> living = remaining == 0 ? online.stream()
                .filter(player -> player.alive() && !player.spectator())
                .map(Participant::id).collect(Collectors.toSet()) : Set.of();
        boolean start = remaining == 0 && !living.isEmpty();
        current = new View(current.center, current.health, current.wave, remaining,
                start ? Stage.BATTLE : Stage.PREPARATION, start ? living : Set.of(), 0);
        if (start || remaining % 20 == 0) online.forEach(member -> member.send(current, start));
        return start;
    }

    public boolean deploy(Predicate<Wave.Group> spawnOne) {
        if (current == null || current.stage != Stage.BATTLE) return false;
        int alreadyDeployed = current.deployed;
        int deployed = 0;
        outer: for (var group : current.wave.groups()) {
            for (int i = 0; i < group.count(); i++) {
                if (deployed >= alreadyDeployed && !spawnOne.test(group)) break outer;
                deployed++;
            }
        }
        if (deployed == alreadyDeployed) return false;
        current = new View(current.center, current.health, current.wave, 0, current.stage, current.defenders, deployed);
        return true;
    }
}
