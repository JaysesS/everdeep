package dev.jayse.everdeep.siege;

import java.util.List;

public record Wave(int number, int participants, List<Group> groups) {
    public enum Enemy { ZOMBIE }
    public enum From { NORTH, SOUTH }
    public record Group(Enemy enemy, int count, From direction) {}

    public Wave {
        groups = List.copyOf(groups);
    }

    public static Wave announce(int number, int participants, Cell center) {
        int count = (number + 3) * (participants + 1);
        return new Wave(number, participants, List.of(new Group(Enemy.ZOMBIE, count, center.z() < 0 ? From.SOUTH : From.NORTH)));
    }

    public int count() {
        return groups.stream().mapToInt(Group::count).sum();
    }

    public int preparationTicks() {
        return (number % 10 == 1 ? 30 : 15) * 60 * 20;
    }
}
