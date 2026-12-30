package com.tvatech.client;

import com.tvatech.TVATech;
import com.tvatech.entity.TvaPerson;
import net.minecraft.resources.ResourceLocation;

/** Which skin goes with whom. */
final class PersonLooks {

    private PersonLooks() {}

    /** How far a sitting body sinks, in blocks. */
    static final float SEAT = -0.58F;

    private static final ResourceLocation[] MINUTEMEN = skins("minuteman", 3);
    private static final ResourceLocation[] CLERKS = skins("clerk", 5);
    private static final ResourceLocation[] JUDGE = skins("judge", 1);
    private static final ResourceLocation[] MOBIUS = skins("mobius", 1);
    private static final ResourceLocation[] RUNNERS = skins("runner", 3);
    private static final ResourceLocation[] BRUISERS = skins("bruiser", 2);
    private static final ResourceLocation[] TRICKSTER = skins("trickster", 1);

    private static final ResourceLocation[] REMAINS = skins("remains", 1);
    private static final ResourceLocation[] OB = skins("ob", 1);

    private static ResourceLocation[] skins(String name, int count) {
        ResourceLocation[] out = new ResourceLocation[count];
        for (int i = 0; i < count; i++) {
            out[i] = ResourceLocation.fromNamespaceAndPath(TVATech.MODID,
                    "textures/entity/person_" + name + "_" + i + ".png");
        }
        return out;
    }

    static ResourceLocation texture(int role, int look) {
        ResourceLocation[] set = switch (role) {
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
