package in.krikbuzz.match;

/** Runs are off the bat or physically completed. The automatic penalty is separate. */
public record Outcome(Kind kind, int runs) {
    public enum Kind { BAT, WIDE, NO_BALL, BYE, LEG_BYE, BOWLED, CAUGHT, LBW }

    public Outcome {
        boolean valid = switch (kind) {
            case BAT, NO_BALL -> runs >= 0 && (runs <= 4 || runs == 6);
            case WIDE -> runs >= 0 && runs <= 4;
            case BYE, LEG_BYE -> runs >= 1 && runs <= 4;
            case BOWLED, CAUGHT, LBW -> runs == 0;
        };
        if (!valid) throw new IllegalArgumentException("Unsupported delivery");
    }

    public boolean legal() {
        return kind != Kind.WIDE && kind != Kind.NO_BALL;
    }

    public boolean wicket() {
        return kind == Kind.BOWLED || kind == Kind.CAUGHT || kind == Kind.LBW;
    }

    public int batRuns() {
        return kind == Kind.BAT || kind == Kind.NO_BALL ? runs : 0;
    }

    public int total() {
        return runs + (legal() ? 0 : 1);
    }

    public int chargedToBowler() {
        return kind == Kind.BYE || kind == Kind.LEG_BYE ? 0 : total();
    }

    // The penalty wins first. A winning boundary counts in full, running stops at the target.
    Outcome stopAtTarget(int needed) {
        if (total() <= needed) return this;
        int remaining = needed - (legal() ? 0 : 1);
        if (remaining > 0 && runs >= 4) return this;
        return new Outcome(kind, remaining);
    }
}
