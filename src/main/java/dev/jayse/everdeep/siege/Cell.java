package dev.jayse.everdeep.siege;

public record Cell(int x, int y, int z) {
    Cell offset(int dx, int dy, int dz) {
        return new Cell(x + dx, y + dy, z + dz);
    }

    boolean isPartOfCore(Cell center) {
        return y == center.y && Math.abs(x - center.x) <= 1 && Math.abs(z - center.z) <= 1;
    }
}
