package com.hzmct.androidpc.smartlock.bridge;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CommandReceiptTest {
    private JSONObject capture() throws Exception {
        return new JSONObject().put("cmd","collectFinger").put("clientId","gateway")
                .put("lockId","reader").put("id","test-request");
    }

    @Test public void onlyTheAddressedFinalReplyCanCompleteCapture() throws Exception {
        SmartLockCommandQueue.Pending pending = new SmartLockCommandQueue.Pending(capture());
        String topic = "device/gateway";
        assertFalse(pending.accept("device/other", capture().put("result","ok")));
        for (String field : new String[]{"id","clientId","lockId","cmd"}) {
            assertFalse(pending.accept(topic, capture().put(field,"other").put("result","ok")));
            JSONObject missing = capture().put("result","ok"); missing.remove(field);
            assertFalse(pending.accept(topic, missing));
        }
        assertFalse(pending.accept(topic, capture().put("result","wait")));
        assertFalse(pending.finished());
        JSONObject ok = capture().put("result","ok");
        assertTrue(pending.accept(topic, ok));
        assertFalse(pending.accept(topic, capture().put("result","fail")));
        assertSame(ok, pending.response);
        assertNull(pending.error);
    }

    @Test public void failureOrIncompleteResultNeverCountsAsSuccess() throws Exception {
        for (String result : new String[]{"", "full", "timeout", "fail"}) {
            SmartLockCommandQueue.Pending p = new SmartLockCommandQueue.Pending(capture());
            assertTrue(p.accept("device/gateway", capture().put("result",result)));
            assertNotNull(p.error);
            assertNull(p.response);
        }
        SmartLockCommandQueue.Pending p = new SmartLockCommandQueue.Pending(capture());
        JSONObject err = capture().put("cmd","error").put("code",1005);
        err.remove("lockId");
        assertFalse(p.accept("device/gateway", new JSONObject(err.toString()).put("id","other")));
        assertTrue(p.accept("device/gateway", err));
        assertNotNull(p.error);
    }
}
