package com.hzmct.androidpc.rfid.network;

import com.hzmct.androidpc.rfid.data.AbnormalRecord;

import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class GateUnclaimedUploaderTest {

    @Test
    public void buildRecordJsonExtractsMetadata() throws Exception {
        AbnormalRecord r = new AbnormalRecord();
        r.id = "3b14b4b6-4434-410a-8700-6da66a691da6";
        r.batchId = 82302;
        r.timestamp = 1797811099274L;
        r.rfid = "202611061459530050";
        r.detailJson = "{\"rfid\":\"202611061459530050\",\"name\":\"一次性冲洗吸引器\",\"code\":\"03102-0001\",\"spec\":\"121-33004\",\"manufacturer\":\"杭州迈瑞\",\"unit\":\"个\",\"batch\":\"153764\",\"silentRecordOnly\":true,\"batchInStockCount\":3,\"cooldownSuppressedCount\":1}";

        JSONObject o = GateUnclaimedUploader.buildRecordJson(r);
        assertEquals(r.id, o.getString("eventId"));
        assertEquals(82302L, o.getLong("batchId"));
        assertEquals("202611061459530050", o.getString("rfid"));
        assertEquals(1797811099274L, o.getLong("detectedTs"));
        assertEquals("一次性冲洗吸引器", o.getString("name"));
        assertEquals("03102-0001", o.getString("code"));
        assertEquals("121-33004", o.getString("spec"));
        assertEquals("杭州迈瑞", o.getString("manufacturer"));
        assertEquals("个", o.getString("unit"));
        assertEquals("153764", o.getString("batch"));
        assertTrue(o.getBoolean("silentRecordOnly"));
        assertEquals(3, o.getInt("batchInStockCount"));
        assertEquals(1, o.getInt("cooldownSuppressedCount"));
    }

    @Test
    public void buildRecordJsonHandlesLegacyEmptyDetailAndRejectsBadRfid() throws Exception {
        AbnormalRecord legacy = new AbnormalRecord();
        legacy.id = "legacy-1";
        legacy.batchId = 1001;
        legacy.timestamp = 1775621549591L;
        legacy.rfid = "ABC123";
        legacy.detailJson = "not-json";
        JSONObject o = GateUnclaimedUploader.buildRecordJson(legacy);
        assertEquals("legacy-1", o.getString("eventId"));
        assertFalse(o.has("name"));

        legacy.rfid = "BAD SPACE";
        try {
            GateUnclaimedUploader.buildRecordJson(legacy);
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("rfid"));
        }
    }

    @Test
    public void parseConfirmedIdsRequiresStatus200() throws Exception {
        Set<String> confirmed = GateUnclaimedUploader.parseConfirmedIds(
                "{\"status\":200,\"message\":\"ok\",\"data\":{\"acceptedIds\":[\"e1\"],\"duplicateIds\":[\"e2\"]}}");
        assertEquals(2, confirmed.size());
        assertTrue(confirmed.contains("e1"));
        assertTrue(confirmed.contains("e2"));

        try {
            GateUnclaimedUploader.parseConfirmedIds("{\"status\":503,\"message\":\"db down\",\"data\":null}");
            fail("expected IOException");
        } catch (IOException expected) {
            assertEquals("db down", expected.getMessage());
        }
    }
}
