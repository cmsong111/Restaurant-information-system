package org.example.rsis.dev;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InitialDataGeneratorTest {

    @Test
    void parsesRepresentativeMenuWithThousandsSeparators() {
        List<String[]> items = InitialDataGenerator.parseRepresentative("발국수 ￦9,000, 완당 ￦8,000\n수육 ￦24,000-30,000");

        assertEquals(3, items.size());
        assertEquals("발국수", items.get(0)[0]);
        assertEquals("9000", items.get(0)[1]);
        assertEquals("완당", items.get(1)[0]);
        assertEquals("8000", items.get(1)[1]);
        assertEquals("수육", items.get(2)[0]);
        assertEquals("24000", items.get(2)[1]);
    }

    @Test
    void namesWithoutPriceGetDefaultPrice() {
        List<String[]> items = InitialDataGenerator.parseRepresentative("복국, 복매운탕");

        assertEquals(List.of("복국", "복매운탕"), items.stream().map(i -> i[0]).toList());
        assertEquals("12000", items.get(0)[1]);
    }
}
