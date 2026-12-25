package dev.example.metabolism.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VarietyPolicyTest {

    @Test
    void hungerGainIsScaledButNeverLost() {
        assertEquals(8, VarietyPolicy.scaledHungerGain(8, 1.0));
        assertEquals(4, VarietyPolicy.scaledHungerGain(8, 0.5));
        assertEquals(1, VarietyPolicy.scaledHungerGain(1, 0.25));
        assertEquals(0, VarietyPolicy.scaledHungerGain(0, 0.5));
    }

    @Test
    void onlyTheSaturationAMealAddedIsScaled() {
        assertEquals(8.0f, VarietyPolicy.scaledSaturation(2.0f, 14.0f, 0.5), 1e-6);
        assertEquals(3.0f, VarietyPolicy.scaledSaturation(5.0f, 3.0f, 0.5), 1e-6);
    }
}
