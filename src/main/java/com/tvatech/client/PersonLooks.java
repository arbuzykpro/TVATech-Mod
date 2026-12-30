package com.tvatech.client;

import com.tvatech.TVATech;
import com.tvatech.entity.TvaPerson;
import net.minecraft.resources.Identifier;

/** Which skin goes with whom. */
final class PersonLooks {

    private PersonLooks() {}

    /** How far a sitting body sinks, in blocks. */
    static final float SEAT = -0.58F;

    private static final Identifier[] MINUTEMEN = skins("minuteman", 3);
    private static final Identifier[] CLERKS = skins("clerk", 5);
    private static final Identifier[] JUDGE = skins("judge", 1);
    private static final Identifier[] MOBIUS = skins("mobius", 1);
    private static final Identifier[] RUNNERS = skins("runner", 3);
    private static final Identifier[] BRUISERS = skins("bruiser", 2);
    private static final Identifier[] TRICKSTER = skins("trickster", 1);

    private static final Identifier[] REMAINS = skins("remains", 1);
    private static final Identifier[] OB = skins("ob", 1);

    private static Identifier[] skins(String name, int count) {
        Identifier[] out = new Identifier[count];
        for (int i = 0; i < count; i++) {
            out[i] = Identifier.fromNamespaceAndPath(TVATech.MODID,
                    "textures/entity/person_" + name + "_" + i + ".png");
        }
        return out;
    }

    static Identifier texture(int role, int look) {
        Identifier[] set = switch (role) {
            case TvaPerson.MINUTEMAN -> MINUTEMEN;
            case TvaPerson.JUDGE -> JUDGE;
            case TvaPerson.MOBIUS -> MOBIUS;
            case TvaPerson.RUNNER, TvaPerson.DOUBLE -> RUNNERS;
            case TvaPerson.BRUISER -> BRUISERS;
            case TvaPerson.TRICKSTER -> TRICKSTER;
            case TvaPerson.REMAINS -> REMAINS;
            case TvaPerson.OB -> OB;
            default -> CLERKS;
        };
        return set[Math.floorMod(look, set.length)];
    }
}
