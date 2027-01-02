package dev.jayse.everdeep.siege;

import dev.jayse.everdeep.siege.Projectile.Point;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public record Weapon(Kind kind, GearRarity rarity, int ammo, long battle, long readyAt, boolean bossFirst) {
    public static final int CAPACITY = 64;
    static final double BLAST_RADIUS = 2;

    public Weapon(Kind kind, GearRarity rarity, int ammo, long battle, long readyAt) {
        this(kind, rarity, ammo, battle, readyAt, false);
    }

    Weapon prioritizeBoss(boolean priority) {
        return new Weapon(kind, rarity, ammo, battle, readyAt, priority);
    }

    public enum Kind {
        TURRET(6, 2), LAUNCHER(5, 1), PUSHER(0, 0);

        final double damage;
        final int speed;

        Kind(double damage, int speed) {
            this.damage = damage;
            this.speed = speed;
        }

        int range(GearRarity rarity, boolean longShot) {
            return switch (this) {
                case TURRET -> 12 + 2 * rarity.ordinal() + (longShot ? 4 : 0);
                case LAUNCHER -> 10 + rarity.ordinal();
                case PUSHER -> 0;
            };
        }
    }

    public interface Field {
        Target target(UUID id);
        Projectile.Contact obstruction(Cell origin, Projectile.Path path);
        void fly(Kind kind, Projectile.Path path);
        void hit(Shot shot);
    }

    public record Target(UUID id, Point center, Point min, Point max) {
        public Target(UUID id, double x, double y, double z, double halfX, double halfY, double halfZ) {
            this(id, new Point(x, y, z), new Point(x - halfX, y - halfY, z - halfZ),
                    new Point(x + halfX, y + halfY, z + halfZ));
        }

        public Target(UUID id, double x, double y, double z) {
            this(id, x, y, z, .3, .9, .3);
        }

        Projectile.Contact entry(Projectile.Path path) {
            return path.entry(min.x(), min.y(), min.z(), max.x(), max.y(), max.z());
        }
    }

    public record Shot(Kind kind, Cell origin, Point point, boolean blocked, List<Target> hits,
                       double damage, int remaining, int range) {
        public boolean visibleTo(double x, double y, double z) {
            return Point.center(origin).within(new Point(x, y, z), 32);
        }
    }

    public record Salvage(Kind kind, Optional<GearRarity> item, int ammo) {}

    Salvage salvage(boolean reclaim) {
        return new Salvage(kind, reclaim ? Optional.of(rarity) : Optional.empty(), ammo);
    }

    public int range() {
        return range(false);
    }

    public int range(boolean longShot) {
        return kind.range(rarity, longShot);
    }

    public double pushDistance() {
        return kind == Kind.PUSHER ? 3 + .5 * rarity.ordinal() : 0;
    }

    public int interval() {
        if (kind == Kind.PUSHER) return 50 - 4 * rarity.ordinal();
        int ticks = switch (rarity) {
            case COMMON -> 30;
            case UNCOMMON -> 25;
            case RARE -> 20;
            case EPIC -> 17;
            case LEGENDARY -> 15;
        };
        return kind == Kind.TURRET ? ticks : 2 * ticks;
    }

    Weapon fired(long battleId, long now) {
        return new Weapon(kind, rarity, ammo - 1, battleId, now + interval(), bossFirst);
    }

    Weapon reload(int count) {
        return new Weapon(kind, rarity, ammo + count, battle, readyAt, bossFirst);
    }

    Weapon waitUntilReady(long battleId, long now) {
        return new Weapon(kind, rarity, ammo, battleId, now + interval(), bossFirst);
    }

    Weapon restoreReload(long saved, long worldTime) {
        if (readyAt <= worldTime) return this;
        if (readyAt <= saved) return new Weapon(kind, rarity, ammo, battle, worldTime, bossFirst);
        return readyAt - worldTime > interval() ? waitUntilReady(battle, worldTime) : this;
    }

    Weapon resumeReload(long lastTick, long now) {
        // An installation during the wait cannot carry more than one full interval.
        long remaining = Math.min(interval(), readyAt - lastTick);
        long due = now - 1 + remaining;
        return due > readyAt ? new Weapon(kind, rarity, ammo, battle, due, bossFirst) : this;
    }

    Target aim(Cell pos, Set<UUID> enemies, Map<UUID, Wave.Rank> ranks, Field field, int range) {
        var start = Point.center(pos);
        Target chosen = null;
        boolean aimingAtBoss = false;
        for (var id : enemies) {
            boolean priority = bossFirst && ranks.get(id) == Wave.Rank.BOSS;
            if (aimingAtBoss && !priority) continue;
            var target = field.target(id);
            if (target == null || !id.equals(target.id())) continue;
            if (!start.within(target.center(), range)) continue;
            if (chosen != null && priority == aimingAtBoss) {
                int order = start.compareDistance(target.center(), chosen.center(), range);
                if (order > 0 || order == 0 && id.compareTo(chosen.id()) >= 0) continue;
            }
            if (field.obstruction(pos, Projectile.Path.aim(start, target.center())) != null) continue;
            chosen = target;
            aimingAtBoss = priority;
        }
        return chosen;
    }
}
