package me.micahcode.hqtiers.client.model;

import me.micahcode.hqtiers.client.config.HqTiersClientConfig;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public enum HqTiersLadder {
    // all ladders with an 'id' associated to them for the imgs
    SWORD('\uE001', "Sword"),
    AXE('\uE002', "Axe"),
    UHC('\uE004', "UHC"),
    VANILLA('\uE003', "Vanilla", "CRYSTAL"),
    MACE('\uE005', "Mace"),
    SPEAR_MACE('\uE00B', "Spear Mace", "SPEAR", "SPEARMACE"),
    CART('\uE00C', "Cart", "HT_CART", "CARTS", "MINECART", "MINECARTS"),
    DIAMOND_POT('\uE007', "Pot", "POT"),
    NETHERITE_POT('\uE006', "NethPot", "NETHERITE_OP"),
    SMP('\uE008', "SMP", "NETHERITE_SMP"),
    DIAMOND_SMP('\uE009', "DiamondSMP"),
    /** PvPHQ's limited-time mode, which changes every month or two. */
    LIMITED('\uE00F', "Limited"),
    GLOBAL('\uE00A', "Global");

    private final char glyph;
    private final String displayName;
    private final Set<String> aliases;

    HqTiersLadder(char glyph, String displayName, String... aliases) {
        this.glyph = glyph;
        this.displayName = displayName;
        this.aliases = Set.of(aliases);
    }

    public char glyph() {
        return this == LIMITED && HqTiersClientConfig.limitedMode().equals("CREEPER") ? '\uE00E' : glyph;
    }

    public String displayName() {
        if (this != LIMITED) return displayName;
        return Arrays.stream(HqTiersClientConfig.limitedMode().toLowerCase(Locale.ROOT).split("_"))
                .map(StringUtils::capitalize).collect(Collectors.joining(" "));
    }

    public static List<HqTiersLadder> ranked() {
        List<HqTiersLadder> result = new ArrayList<>();
        for (HqTiersLadder ladder : values()) {
            if (ladder != GLOBAL) result.add(ladder);
        }
        return result;
    }

    public static HqTiersLadder fromString(String raw) {
        if (raw == null) {
            return null;
        }

        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');

        try {
            return HqTiersLadder.valueOf(normalized);
        } catch (IllegalArgumentException ignored) {
            for (HqTiersLadder ladder : values()) {
                if (ladder.aliases.contains(normalized)) {
                    return ladder;
                }
            }
            return null;
        }
    }
}