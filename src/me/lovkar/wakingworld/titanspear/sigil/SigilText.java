package me.lovkar.wakingworld.titanspear.sigil;

/**
 * The lang keys of the Sigil Altar's screen as literal tables (sigil plan 5.3): the screen, the narration and the tooltips pick a key by
 * index here and never build one from parts, so every key the screen can show is a string literal that can be found, and checked against
 * {@code en_us.json}, by a grep. No game classes: HeadlessCheck tries it.
 *
 * <p>The refusal table is the screen's own answer to every refusal kind the sigil handlers of the server can come back with
 * ({@code SigilAltars.say}, {@code SigilSessions} and {@code SpearSigils.assign}); the screen shows what it can tell without asking
 * (no sigil carried, already bound, not calm, a locked power, a full power) in the same words the server's action-bar line uses.</p>
 */
public final class SigilText {
    private SigilText() {
    }

    /** The refusal kinds the server's handlers know, in the order of {@code SigilAltars.say}. */
    public static final String[] REFUSALS = {"hollow", "foreign", "unbound", "busy", "no_sigil", "already_socketed", "element_full", "not_socketed",
            "locked", "restless", "rite_active", "disabled", "too_far", "altar_busy", "altar_blocked", "altar_gone"};

    /**
     * The line for a refusal kind, or null for a kind with none: {@code bad_value} (a request the server drops without a word) and anything
     * the screen does not know.
     */
    public static String refusal(String kind) {
        if (kind == null) return null;
        return switch (kind) {
            case "hollow" -> "chat.wakingworld.titan_spear.sigil.hollow";
            case "foreign" -> "chat.wakingworld.titan_spear.sigil.foreign";
            case "unbound" -> "chat.wakingworld.titan_spear.sigil.unbound";
            case "busy" -> "chat.wakingworld.titan_spear.sigil.busy";
            case "no_sigil" -> "chat.wakingworld.titan_spear.sigil.no_sigil";
            case "already_socketed" -> "chat.wakingworld.titan_spear.sigil.already_socketed";
            case "element_full" -> "chat.wakingworld.titan_spear.sigil.element_full";
            case "not_socketed" -> "chat.wakingworld.titan_spear.sigil.not_socketed";
            case "locked" -> "chat.wakingworld.titan_spear.sigil.locked";
            case "restless" -> "chat.wakingworld.titan_spear.sigil.restless";
            case "rite_active" -> "chat.wakingworld.titan_spear.sigil.rite_active";
            case "disabled" -> "chat.wakingworld.titan_spear.sigil.disabled";
            case "too_far" -> "chat.wakingworld.titan_spear.sigil.too_far";
            case "altar_busy" -> "chat.wakingworld.titan_spear.sigil.altar_busy";
            case "altar_blocked" -> "chat.wakingworld.titan_spear.sigil.altar_blocked";
            case "altar_gone" -> "chat.wakingworld.titan_spear.sigil.altar_gone";
            default -> null;
        };
    }

    /** The element's name ("Ice"), by the element index 0-5. */
    public static String name(int element) {
        return switch (element) {
            case 0 -> "gui.wakingworld.titan_spear.sigil.element.stone";
            case 1 -> "gui.wakingworld.titan_spear.sigil.element.earth";
            case 2 -> "gui.wakingworld.titan_spear.sigil.element.sand";
            case 3 -> "gui.wakingworld.titan_spear.sigil.element.ice";
            case 4 -> "gui.wakingworld.titan_spear.sigil.element.sea";
            case 5 -> "gui.wakingworld.titan_spear.sigil.element.grove";
            default -> null;
        };
    }

    /** The name of the colossus sigil item that gives the element ("Sigil of Ice"). */
    public static String sigilItem(int element) {
        return switch (element) {
            case 0 -> "item.wakingworld.sigil_stone";
            case 1 -> "item.wakingworld.sigil_earth";
            case 2 -> "item.wakingworld.sigil_sandstone";
            case 3 -> "item.wakingworld.sigil_ice";
            case 4 -> "item.wakingworld.sigil_prismarine";
            case 5 -> "item.wakingworld.sigil_moss";
            default -> null;
        };
    }

    /** The one-line rule of the element ("Break: 30% of each hit ignores armour..."). */
    public static String rule(int element) {
        return switch (element) {
            case 0 -> "gui.wakingworld.titan_spear.sigil.rule.stone";
            case 1 -> "gui.wakingworld.titan_spear.sigil.rule.earth";
            case 2 -> "gui.wakingworld.titan_spear.sigil.rule.sand";
            case 3 -> "gui.wakingworld.titan_spear.sigil.rule.ice";
            case 4 -> "gui.wakingworld.titan_spear.sigil.rule.sea";
            case 5 -> "gui.wakingworld.titan_spear.sigil.rule.grove";
            default -> null;
        };
    }

    /** What an element does on an ability: the thirty effect lines, by element index 0-5 and ability index 0-4 (a literal table). */
    private static final String[][] FX = {
            {"gui.wakingworld.titan_spear.sigil.fx.stone_rift", "gui.wakingworld.titan_spear.sigil.fx.stone_dash", "gui.wakingworld.titan_spear.sigil.fx.stone_volley",
                    "gui.wakingworld.titan_spear.sigil.fx.stone_chain", "gui.wakingworld.titan_spear.sigil.fx.stone_slam"},
            {"gui.wakingworld.titan_spear.sigil.fx.earth_rift", "gui.wakingworld.titan_spear.sigil.fx.earth_dash", "gui.wakingworld.titan_spear.sigil.fx.earth_volley",
                    "gui.wakingworld.titan_spear.sigil.fx.earth_chain", "gui.wakingworld.titan_spear.sigil.fx.earth_slam"},
            {"gui.wakingworld.titan_spear.sigil.fx.sand_rift", "gui.wakingworld.titan_spear.sigil.fx.sand_dash", "gui.wakingworld.titan_spear.sigil.fx.sand_volley",
                    "gui.wakingworld.titan_spear.sigil.fx.sand_chain", "gui.wakingworld.titan_spear.sigil.fx.sand_slam"},
            {"gui.wakingworld.titan_spear.sigil.fx.ice_rift", "gui.wakingworld.titan_spear.sigil.fx.ice_dash", "gui.wakingworld.titan_spear.sigil.fx.ice_volley",
                    "gui.wakingworld.titan_spear.sigil.fx.ice_chain", "gui.wakingworld.titan_spear.sigil.fx.ice_slam"},
            {"gui.wakingworld.titan_spear.sigil.fx.sea_rift", "gui.wakingworld.titan_spear.sigil.fx.sea_dash", "gui.wakingworld.titan_spear.sigil.fx.sea_volley",
                    "gui.wakingworld.titan_spear.sigil.fx.sea_chain", "gui.wakingworld.titan_spear.sigil.fx.sea_slam"},
            {"gui.wakingworld.titan_spear.sigil.fx.grove_rift", "gui.wakingworld.titan_spear.sigil.fx.grove_dash", "gui.wakingworld.titan_spear.sigil.fx.grove_volley",
                    "gui.wakingworld.titan_spear.sigil.fx.grove_chain", "gui.wakingworld.titan_spear.sigil.fx.grove_slam"},
    };

    /** The effect line of an element on an ability, or null for an index out of range. */
    public static String fx(int element, int ability) {
        return element < 0 || element >= FX.length || ability < 0 || ability >= FX[element].length ? null : FX[element][ability];
    }
}
