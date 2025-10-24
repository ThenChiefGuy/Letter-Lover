
package de.lmu.game;

/** Kartenränge inkl. Zusatzkarten. */
public enum Rank {
    Guard(1), Priest(2), Baron(3), Handmaid(4), Prince(5), King(6), Countess(7), Princess(8),
    Phantom(0), Occultist(3), Mirror(4), BlackMark(5), Doppelganger(9);

    public final int value;
    Rank(int v) { this.value = v; }

    public static Rank from(String s) {
        if (s == null) return null;
        String u = s.trim().replace("-", "").replace("_","");
        for (Rank r : values()) if (r.name().equalsIgnoreCase(u)) return r;
        // Aliase
        return switch (u.toUpperCase()) {
            case "BLACKMARK" -> BlackMark;
            default -> null;
        };
    }
}
