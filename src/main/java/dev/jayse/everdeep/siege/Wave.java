package dev.jayse.everdeep.siege;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;

public record Wave(int number, int participants, List<Group> groups, Cell portal) {
    public enum Enemy { ZOMBIE, SKELETON, SPIDER }
    public enum From {
        NORTH(0, -1), SOUTH(0, 1), EAST(1, 0), WEST(-1, 0);

        final int x;
        final int z;

        From(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    public record Group(Enemy enemy, int count, From direction) {}
    public record Planner(IntUnaryOperator draw, Function<Cell, Cell> surface, BiPredicate<Integer, Integer> loaded) {}

    public Wave(int number, int participants, List<Group> groups) {
        this(number, participants, groups, null);
    }

    public Wave {
        groups = List.copyOf(groups);
    }

    public static Wave announce(int number, int participants, Cell center, Planner planner) {
        var portal = InvasionPortal.plan(center, planner);
        return portal == null ? null : announce(number, participants, portal, planner);
    }

    static Wave announce(int number, int participants, InvasionPortal portal, Planner planner) {
        int budget = (number + 3) * (participants + 1);
        var types = Enemy.values();
        var counts = new EnumMap<Enemy, Integer>(Enemy.class);
        for (int point = 0; point < budget; point++) {
            counts.merge(types[planner.draw.applyAsInt(types.length)], 1, Integer::sum);
        }
        var groups = new ArrayList<Group>();
        counts.forEach((type, count) -> groups.add(new Group(type, count, portal.side())));
        return new Wave(number, participants, groups, portal.feet());
    }

    public int count() {
        return groups.stream().mapToInt(Group::count).sum();
    }

    public int preparationTicks() {
        return (number % 10 == 1 ? 30 : 15) * 60 * 20;
    }
}
