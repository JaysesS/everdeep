package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;

public record Wave(int number, int participants, List<Group> groups, Cell portal, int rushPercent) {
    private static final int RUSH_PERCENT = 20;
    public enum Enemy { ZOMBIE, SKELETON, SPIDER, FIRE_ZOMBIE, BREACH_GOLEM }

    public boolean hasBoss() {
        return groups.stream().anyMatch(group -> group.rank() == Rank.BOSS);
    }

    private static final List<Enemy> REGULARS = List.of(Enemy.ZOMBIE, Enemy.SKELETON, Enemy.SPIDER, Enemy.FIRE_ZOMBIE);

    public enum Rank {
        REGULAR(1), MINI_BOSS(4), BOSS(8);

        private final int cost;

        Rank(int cost) {
            this.cost = cost;
        }

        public int cost() {
            return cost;
        }
    }

    public enum From {
        NORTH(0, -1), SOUTH(0, 1), EAST(1, 0), WEST(-1, 0);

        final int x;
        final int z;

        From(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    public record Group(Enemy enemy, int count, From direction, Rank rank, boolean builder) {
        public Group(Enemy enemy, int count, From direction, Rank rank) {
            this(enemy, count, direction, rank, false);
        }

        public Group(Enemy enemy, int count, From direction) {
            this(enemy, count, direction, Rank.REGULAR);
        }

        public int healthMultiplier() {
            return rank == Rank.MINI_BOSS ? 2 : 1;
        }

        public boolean fireResistant() {
            return enemy == Enemy.FIRE_ZOMBIE;
        }
    }

    public record Lava(int y, boolean source) {}

    public record Planner(IntUnaryOperator draw, Function<Cell, Cell> surface, BiPredicate<Integer, Integer> loaded,
                          Function<Cell, Lava> lavaSurface, IntUnaryOperator eventDraw, IntUnaryOperator rewardDraw) {
        public Planner(IntUnaryOperator draw, Function<Cell, Cell> surface, BiPredicate<Integer, Integer> loaded,
                       Function<Cell, Lava> lavaSurface, IntUnaryOperator eventDraw) {
            this(draw, surface, loaded, lavaSurface, eventDraw, draw);
        }

        private Enemy regular(boolean moat) {
            int choice = draw.applyAsInt(REGULARS.size() + (moat ? 1 : 0));
            return choice == REGULARS.size() ? Enemy.FIRE_ZOMBIE : REGULARS.get(choice);
        }
    }

    public Wave(int number, int participants, List<Group> groups) {
        this(number, participants, groups, null, 0);
    }

    public Wave {
        groups = List.copyOf(groups);
    }

    public static Wave announce(int number, int participants, Cell center, Planner planner) {
        var portal = InvasionPortal.plan(center, planner);
        return portal == null ? null : announce(number, participants, portal, planner);
    }

    static Wave announce(int number, int participants, InvasionPortal.Plan portal, Planner planner) {
        int budget = (number + 3) * (participants + 1);
        var groups = new ArrayList<Group>();
        if (number % 10 == 0) {
            budget -= Rank.BOSS.cost();
            groups.add(new Group(Enemy.BREACH_GOLEM, 1, portal.side(), Rank.BOSS));
        } else if (number % 10 == 5) {
            budget -= Rank.MINI_BOSS.cost();
            groups.add(new Group(planner.regular(portal.moat()), 1, portal.side(), Rank.MINI_BOSS));
        }
        int rush = groups.isEmpty() && planner.eventDraw.applyAsInt(4) == 0 ? RUSH_PERCENT : 0;
        var counts = new EnumMap<Enemy, Integer>(Enemy.class);
        while (budget >= Rank.REGULAR.cost()) {
            counts.merge(planner.regular(portal.moat()), 1, Integer::sum);
            budget -= Rank.REGULAR.cost();
        }
        if (number >= 6) {
            var candidate = counts.containsKey(Enemy.ZOMBIE) ? Enemy.ZOMBIE : Enemy.FIRE_ZOMBIE;
            if (counts.containsKey(candidate)) {
                groups.add(new Group(candidate, 1, portal.side(), Rank.REGULAR, true));
                counts.computeIfPresent(candidate, (type, count) -> count == 1 ? null : count - 1);
            }
        }
        counts.forEach((type, count) -> groups.add(new Group(type, count, portal.side())));
        return new Wave(number, participants, groups, portal.feet(), rush);
    }

    public int count() {
        return groups.stream().mapToInt(Group::count).sum();
    }

    public int preparationTicks() {
        return (number % 10 == 1 ? 30 : 15) * 60 * 20;
    }
}
