package com.parkflow.validation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LicensePlateRulesTest {
    @ParameterizedTest 
    @ValueSource (strings = {
        "123가4567",
        "12바3456",
        "123허4567",
        "123배4567"
    })
    void acceptsSupportedPlateFormat(String plate) {
        assertTrue(plate.matches(LicensePlateRules.PLATE_REGEX));
    }

    @ParameterizedTest
    @ValueSource (strings = {
        "123갸4567",
        "123차4567",
        "ABC123",
        "123가456",
        "123 가4567"
    })
    void rejectsUnsupportedPlateFormat(String plate) {
        assertFalse(plate.matches(LicensePlateRules.PLATE_REGEX));
    } 
}
