package org.example.rsis.ui.components.base;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PaginationTest {

    @Test
    void windowKeepsCurrentPageCenteredWithinBounds() {
        assertEquals(List.of(1, 2, 3, 4, 5), Pagination.window(1, 22));
        assertEquals(List.of(1, 2, 3, 4, 5), Pagination.window(3, 22));
        assertEquals(List.of(8, 9, 10, 11, 12), Pagination.window(10, 22));
        assertEquals(List.of(18, 19, 20, 21, 22), Pagination.window(22, 22));
        assertEquals(List.of(1, 2), Pagination.window(2, 2));
        assertEquals(List.of(1), Pagination.window(1, 1));
    }
}
