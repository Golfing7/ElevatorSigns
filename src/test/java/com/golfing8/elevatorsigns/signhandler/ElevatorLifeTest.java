package com.golfing8.elevatorsigns.signhandler;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ElevatorLifeTest
{
    @Test
    void regeneratesOneLifeOnlyAfterEachFullInterval() {
        SignHandler.ElevatorLife life = new SignHandler.ElevatorLife(3);
        life.lives = 1;
        life.lastHit = 1000L;

        life.regenerate(10999L, 3, 10000L);
        assertEquals(1, life.lives);
        assertEquals(1000L, life.lastHit);

        life.regenerate(11000L, 3, 10000L);
        assertEquals(2, life.lives);
        assertEquals(11000L, life.lastHit);
    }

    @Test
    void catchesUpElapsedIntervalsWithoutExceedingMaximumLives() {
        SignHandler.ElevatorLife life = new SignHandler.ElevatorLife(3);
        life.lives = 1;
        life.lastHit = 1000L;

        life.regenerate(100000L, 3, 10000L);

        assertEquals(3, life.lives);
        assertEquals(21000L, life.lastHit);
    }

    @Test
    void restoresAllLivesOnlyWhenCooldownExpires() {
        SignHandler.ElevatorLife life = new SignHandler.ElevatorLife(3);
        life.lives = 0;
        life.blockedUntil = 10000L;

        life.regenerate(9999L, 3, 1000L);
        assertEquals(0, life.lives);
        assertEquals(10000L, life.blockedUntil);

        life.regenerate(10000L, 3, 1000L);
        assertEquals(3, life.lives);
        assertEquals(0L, life.blockedUntil);
        assertEquals(10000L, life.lastHit);
    }
}