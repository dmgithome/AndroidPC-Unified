package com.hzmct.androidpc.rfid.network;

import org.junit.Test;

import static org.junit.Assert.*;

public class GateTagValidationTest {

    @Test
    public void matchesServerVisibleAsciiRule() {
        assertTrue(StockApiClient.isValidGateTag("202612160000000001"));
        assertTrue(StockApiClient.isValidGateTag("ABC-123_xyz~!"));
        assertFalse(StockApiClient.isValidGateTag(null));
        assertFalse(StockApiClient.isValidGateTag(""));
        assertFalse(StockApiClient.isValidGateTag("TAG WITH SPACE"));
        assertFalse(StockApiClient.isValidGateTag("TAG\u0000CTRL"));
        assertFalse(StockApiClient.isValidGateTag("中文标签"));
        StringBuilder overLimit = new StringBuilder();
        for (int i = 0; i < 256; i++) overLimit.append('A');
        assertFalse(StockApiClient.isValidGateTag(overLimit.toString()));
    }
}
