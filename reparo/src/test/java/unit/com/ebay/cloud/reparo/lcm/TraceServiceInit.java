package unit.com.ebay.cloud.reparo.lcm;

import static org.mockito.Matchers.anyString;

import org.mockito.Mockito;

import unit.com.ebay.cloud.reparo.index.IndexManagerInit;
import com.ebay.cloud.reparo.trace.TraceAndSnowService;
import com.ebay.cloud.reparo.util.LOG;

public class TraceServiceInit {
	private static volatile boolean initialized = false;
    private static TraceAndSnowService client = null;

    public static TraceAndSnowService init() throws Exception {
        if (!initialized) {
            client = Mockito.mock(TraceAndSnowService.class);
            TraceAndSnowService.setService(client);

            Mockito.when(client.findRecentTickets(anyString(),anyString(), anyString())).thenReturn(null);
            LOG.DEBUG(IndexManagerInit.class, "Mock Trace Service initialized");
            initialized = true;
        }
        return client;
    }
}
