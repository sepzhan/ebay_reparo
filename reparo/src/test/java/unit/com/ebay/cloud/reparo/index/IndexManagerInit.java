package unit.com.ebay.cloud.reparo.index;

import static org.mockito.Matchers.anyBoolean;
import static org.mockito.Matchers.anyInt;
import static org.mockito.Matchers.anyLong;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Matchers.startsWith;
import static org.powermock.api.mockito.PowerMockito.doAnswer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import net.sf.json.JSONArray;

import org.mockito.Matchers;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;

import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * @author Tod Sambar
 */
public class IndexManagerInit {

    private static volatile boolean initialized = false;
    private static IndexManager client = null;

    public static IndexManager init() throws Exception {
        if (!initialized) {
            client = Mockito.mock(IndexManager.class);
            IndexManager.setInstance(client);

            Mockito.when(client.getIndex(anyString(), anyString())).thenReturn(null);
            LOG.DEBUG(IndexManagerInit.class, "IndexManager initialized");
            initialized = true;
        }
        return client;
    }
}
