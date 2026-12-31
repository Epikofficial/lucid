// All Rights Reserved © Epik 2026
package dev.epik.util.combat;

public final class PlacementConfirmation {
    public enum Result {
        IDLE,
        WAITING,
        CONFIRMED,
        REJECTED,
        TIMED_OUT
    }

    private int sequence = -1, ticks;

    public void begin(int sequence) {
        this.sequence = sequence;
        ticks = 0;
    }

    public void afterPrediction(int sequence, boolean expectedState) {
        if (expectedState) {
            clear();
        } else {
            begin(sequence);
        }
    }

    public boolean pending() {
        return sequence >= 0;
    }

    public void clear() {
        sequence = -1;
        ticks = 0;
    }

    public Result poll(int acknowledgedSequence, boolean expectedState, int timeout) {
        if (!pending()) {
            return Result.IDLE;
        }

        if (acknowledgedSequence >= sequence) {
            clear();
            return expectedState ? Result.CONFIRMED : Result.REJECTED;
        }
        if (++ticks > timeout) {
            clear();
            return Result.TIMED_OUT;
        }
        return Result.WAITING;
    }
}
