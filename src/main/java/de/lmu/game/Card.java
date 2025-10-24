
package de.lmu.game;

/** Einfache Karte mit Rang. */
public record Card(Rank rank) {
    @Override public String toString() { return rank.name() + "(" + rank.value + ")"; }
}
