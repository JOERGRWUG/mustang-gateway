package de.example.mustanggateway;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ValidReportTest {

    @Test
    void validOnlyWhenAllValid() {
        assertTrue(ApiController.isValidReport(0, "<validation><pdf><summary status=\"valid\"/></pdf><xml><summary status=\"valid\"/></xml></validation>"));
    }

    @Test
    void invalidPartOverridesValidPart() {
        assertFalse(ApiController.isValidReport(0, "<validation><pdf><summary status=\"valid\"/></pdf><xml><summary status=\"invalid\"/></xml></validation>"));
    }

    @Test
    void nonZeroExitIsInvalid() {
        assertFalse(ApiController.isValidReport(1, "<summary status=\"valid\"/>"));
    }

    @Test
    void emptyReportIsInvalid() {
        assertFalse(ApiController.isValidReport(0, ""));
    }
}
