package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;

public final class Siege {
    public static final int BASE_RADIUS = 32;
    public static final int DEFENCE_RADIUS = 64;
    private static final int CORE_HEALTH = 1000;

    public record DefenceArea(int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ) {}

    public enum Stage { PREPARATION, BATTLE, REWARD }

    public record View(Cell center, double health, Wave wave, int ticksLeft, Stage stage,
                       Set<UUID> defenders, int deployed, Set<UUID> enemies, WaveRewards rewards) {
        public View {
            defenders = Set.copyOf(defenders);
            enemies = Set.copyOf(enemies);
        }

        public Optional<WaveRewards.Health> applyHearts(UUID id, double health, double previousExtra,
                                                        double equippedExtra, boolean entityAlive) {
            if (stage != Stage.PREPARATION && !defenders.contains(id)) return Optional.empty();
            return rewards.applyHearts(health, previousExtra, equippedExtra, entityAlive);
        }

        public double maxHealth() {
            return CORE_HEALTH + rewards.count(WaveRewards.Bonus.CORE) * (CORE_HEALTH / 10.0);
        }

        public int remaining() {
            return wave.count() - deployed + enemies.size();
        }

        public DefenceArea defenceArea() {
            return new DefenceArea((center.x() - DEFENCE_RADIUS) >> 4, (center.x() + DEFENCE_RADIUS) >> 4,
                    (center.z() - DEFENCE_RADIUS) >> 4, (center.z() + DEFENCE_RADIUS) >> 4);
        }

        public static View preparation(Cell center, double health, Wave wave) {
            return new View(center, health, wave, wave.preparationTicks(), Stage.PREPARATION, Set.of(), 0, Set.of(), WaveRewards.NONE);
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
                start ? Stage.BATTLE : Stage.PREPARATION, start ? living : Set.of(), 0, Set.of(), current.rewards);
        if (start || remaining % 20 == 0) online.forEach(member -> member.send(current, start));
        return start;
    }

    public boolean deploy(Function<Wave.Group, UUID> spawnOne) {
        if (current == null || current.stage != Stage.BATTLE) return false;
        var enemies = new HashSet<>(current.enemies);
        int alreadyDeployed = current.deployed;
        int deployed = 0;
        outer: for (var group : current.wave.groups()) {
            for (int i = 0; i < group.count(); i++) {
                if (deployed >= alreadyDeployed) {
                    if (enemies.size() >= 100) break outer;
                    UUID enemy = spawnOne.apply(group);
                    if (enemy == null || !enemies.add(enemy)) break outer;
                }
                deployed++;
            }
        }
        if (deployed == alreadyDeployed) return false;
        current = new View(current.center, current.health, current.wave, 0, current.stage, current.defenders, deployed, enemies, current.rewards);
        return true;
    }

    public double damageToEnemy(UUID enemy, double damage) {
        if (current == null || !current.enemies.contains(enemy)) return damage;
        return damage * current.rewards.attackMultiplier();
    }

    public boolean enemyDied(UUID id, List<Participant> online) {
        if (current == null || current.stage != Stage.BATTLE || !current.enemies.contains(id)) return false;
        var enemies = new HashSet<>(current.enemies);
        enemies.remove(id);
        current = new View(current.center, current.health, current.wave, 0, current.stage, current.defenders,
                current.deployed, enemies, current.rewards);
        if (current.remaining() > 0) online.forEach(member -> member.send(current, false));
        return true;
    }

    public boolean finishBattle(List<Participant> online) {
        if (current == null || current.stage != Stage.BATTLE || current.remaining() != 0 || current.health <= 0) return false;
        if (online.stream().noneMatch(member -> member.alive() && !member.spectator()
                && current.defenders.contains(member.id()))) return false;
        current = new View(current.center, current.health, current.wave, 60 * 20, Stage.REWARD, current.defenders,
                current.deployed, Set.of(), current.rewards);
        online.forEach(member -> member.send(current, true));
        return true;
    }

    public boolean vote(int wave, UUID player, WaveRewards.Bonus bonus, List<Participant> online,
                        IntUnaryOperator draw) {
        if (current == null || current.stage != Stage.REWARD || current.wave.number() != wave) return false;
        if (!current.defenders.contains(player) || online.stream().noneMatch(p -> p.id().equals(player))) return false;
        if (!current.rewards.options().contains(bonus)) return false;
        settle(current.ticksLeft, current.rewards.vote(player, bonus), online, draw);
        return true;
    }

    public void advanceVote(int ticks, List<Participant> online, IntUnaryOperator draw) {
        if (current == null || current.stage != Stage.REWARD || online.isEmpty()) return;
        if (ticks < 0) throw new IllegalArgumentException("Negative time");
        settle(Math.max(0, current.ticksLeft - ticks), current.rewards, online, draw);
    }

    private void settle(int remaining, WaveRewards rewards, List<Participant> online, IntUnaryOperator draw) {
        var eligible = online.stream().map(Participant::id).filter(current.defenders::contains).collect(Collectors.toSet());
        if (remaining > 0 && (eligible.isEmpty() || !rewards.votes().keySet().containsAll(eligible))) {
            current = new View(current.center, current.health, current.wave, remaining, Stage.REWARD,
                    current.defenders, current.deployed, Set.of(), rewards);
            if (remaining % 20 == 0) online.forEach(member -> member.send(current, false));
            return;
        }
        var result = rewards.resolve(eligible, draw);
        double health = current.health + (result.last() == WaveRewards.Bonus.CORE ? CORE_HEALTH / 10.0 : 0);
        int participants = (int) online.stream().filter(member -> !member.spectator()).count();
        var next = Wave.announce(current.wave.number() + 1, participants, current.center);
        current = new View(current.center, health, next, next.preparationTicks(), Stage.PREPARATION,
                Set.of(), 0, Set.of(), result);
        online.forEach(member -> member.send(current, true));
    }
}
