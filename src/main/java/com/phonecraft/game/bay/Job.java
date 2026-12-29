package com.phonecraft.game.bay;

import java.util.List;

/** Work that pays: places to reach one after the other, before the time is over. */
public final class Job {
    public enum Kind {
        /** Bring parcels to several doors. */
        COURIER,
        /** Fast through the gates. */
        RACE,
        /** Get a package past the patrol. It only counts once they have lost sight. */
        HOT
    }

    public final Kind kind;
    public final List<BayCity.Spot> stops;
    public final int reward;
    public int done;
    public float seconds;
    /** The race against others that this is, or 0. It starts for all of them after a moment. */
    int race;
    public float waiting;

    Job(Kind kind, List<BayCity.Spot> stops, int reward, float seconds) {
        this.kind = kind;
        this.stops = stops;
        this.reward = reward;
        this.seconds = seconds;
    }

    public boolean isShared() {
        return race != 0;
    }

    public BayCity.Spot next() {
        return stops.get(done);
    }
}
