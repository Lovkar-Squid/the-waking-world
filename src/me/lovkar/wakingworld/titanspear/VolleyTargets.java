package me.lovkar.wakingworld.titanspear;

/**
 * Whom the Shard Volley may aim at: the owner's setting in the power wheel, kept on the spear ({@code TITAN_SPEAR_VOLLEY_TARGETS}, absent =
 * {@link #ALL}). A mode only ever <em>narrows</em> {@link SpearTargets#roleOf}: it never makes anything a target that role leaves alone.
 *
 * <ul>
 *   <li>{@link #ALL}: everything {@code roleOf} allows (today's rule, and the rule of a spear that has no setting);</li>
 *   <li>{@link #MONSTERS}: of those, only monsters: an {@code Enemy}, a boss, or a mob that is after the holder;</li>
 *   <li>{@link #PLAYERS}: of those, only players;</li>
 *   <li>{@link #NO_PLAYERS}: of those, everyone but players.</li>
 * </ul>
 *
 * <p>Pure: no Minecraft classes, so the headless check can test every mode. The classification of an entity (is it a monster) lives in
 * {@link SpearTargets#volleyRole}.</p>
 */
public enum VolleyTargets {
    ALL("all"), MONSTERS("monsters"), PLAYERS("players"), NO_PLAYERS("no_players");

    private final String key;

    VolleyTargets(String key) {
        this.key = key;
    }

    /** The mode's id on the wire and in the component: its position, 0 to 3. */
    public int id() {
        return ordinal();
    }

    /** The mode's name in lower case ({@code all}, {@code monsters}, {@code players}, {@code no_players}); the lang key ends with it. */
    public String key() {
        return key;
    }

    /** The mode with this id; anything unknown (a newer client, a damaged stack) is {@link #ALL}. */
    public static VolleyTargets byId(int id) {
        VolleyTargets[] all = values();
        return id >= 0 && id < all.length ? all[id] : ALL;
    }

    /** Whether {@code id} names a mode (the server's range check on a payload). */
    public static boolean valid(int id) {
        return id >= 0 && id < values().length;
    }

    /** The mode a click on the chip moves to: All, Monsters, Players, No players and round again. */
    public VolleyTargets next() {
        VolleyTargets[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    /**
     * Whether this mode lets an entity through that {@code roleOf} already allows. A player is never a monster here (it is not an
     * {@code Enemy} and no {@code Mob}).
     */
    public boolean allows(boolean isPlayer, boolean isMonster) {
        return switch (this) {
            case ALL -> true;
            case MONSTERS -> isMonster && !isPlayer;
            case PLAYERS -> isPlayer;
            case NO_PLAYERS -> !isPlayer;
        };
    }

    /** {@link #byId} for the stored value of a stack's component (null = absent = {@link #ALL}). */
    public static VolleyTargets ofStored(Integer stored) {
        return stored == null ? ALL : byId(stored);
    }
}
