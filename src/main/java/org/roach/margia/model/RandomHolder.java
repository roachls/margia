package org.roach.margia.model;

import java.util.Random;

class RandomHolder {
    Random random = new Random();
    private long seed;

    void setRandomSeed(long seed) {
        this.seed = seed;
        random.setSeed(seed);
    }

    void reset() {
        this.random = new Random();
        random.setSeed(seed);
    }
}