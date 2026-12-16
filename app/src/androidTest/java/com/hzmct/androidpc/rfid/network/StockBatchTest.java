package com.hzmct.androidpc.rfid.network;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.hzmct.androidpc.rfid.network.model.StockResult.Action;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class StockBatchTest {
    private String data(String second) throws Exception {
        JSONObject groups = new JSONObject();
        for (String name : new String[]{"takenList","inStockList","notInStockList","consumedList","usedReturnList"})
            groups.put(name,new JSONArray());
        groups.getJSONArray("takenList").put(new JSONObject().put("rfid","A"));
        groups.getJSONArray(second).put(new JSONObject().put("rfid","B"));
        return new JSONObject().put("status",200).put("data",groups).toString();
    }

    @Test public void everyTagMustBeTakenForReturn() throws Exception {
        HashSet<String> expected = new HashSet<>(Arrays.asList("A","B"));
        assertEquals(Action.RETURN, StockApiClient.parseBatch(data("takenList"),expected).action());
        assertEquals(Action.UNKNOWN, StockApiClient.parseBatch(data("consumedList"),expected).action());
        assertEquals(Action.UNKNOWN, StockApiClient.parseBatch(data("usedReturnList"),expected).action());
        assertEquals(Action.TAKE, StockApiClient.parseBatch(data("inStockList"),expected).action());
    }

    @Test public void failedOrIncompleteResponseIsRejected() throws Exception {
        HashSet<String> expected = new HashSet<>(Arrays.asList("A","B"));
        try { StockApiClient.parseBatch("{\"status\":500,\"data\":null}",expected); fail(); }
        catch (IOException expectedFailure) {}
        JSONObject missing = new JSONObject(data("takenList"));
        missing.getJSONObject("data").getJSONArray("takenList").remove(1);
        try { StockApiClient.parseBatch(missing.toString(),expected); fail(); } catch (JSONException expectedFailure) {}
        JSONObject duplicate = new JSONObject(data("takenList"));
        duplicate.getJSONObject("data").getJSONArray("consumedList").put(new JSONObject().put("rfid","B"));
        try { StockApiClient.parseBatch(duplicate.toString(),expected); fail(); } catch (JSONException expectedFailure) {}
    }

    @Test public void unknownAndRepeatedLabelsCannotProduceAReturn() throws Exception {
        HashSet<String> expected = new HashSet<>(Arrays.asList("A","B"));
        JSONObject missing = new JSONObject(data("notInStockList"));
        missing.getJSONObject("data").put("notInStockList",new JSONArray().put("B"));
        assertEquals(Action.UNKNOWN, StockApiClient.parseBatch(missing.toString(),expected).action());

        JSONObject repeated = new JSONObject(data("takenList"));
        repeated.getJSONObject("data").getJSONArray("takenList").put(new JSONObject().put("rfid","B"));
        try { StockApiClient.parseBatch(repeated.toString(),expected); fail(); } catch (JSONException expectedFailure) {}

        JSONObject extra = new JSONObject(data("takenList"));
        extra.getJSONObject("data").getJSONArray("notInStockList").put("C");
        try { StockApiClient.parseBatch(extra.toString(),expected); fail(); } catch (JSONException expectedFailure) {}

        JSONObject absent = new JSONObject(data("takenList"));
        absent.getJSONObject("data").remove("consumedList");
        try { StockApiClient.parseBatch(absent.toString(),expected); fail(); } catch (JSONException expectedFailure) {}
    }
}
