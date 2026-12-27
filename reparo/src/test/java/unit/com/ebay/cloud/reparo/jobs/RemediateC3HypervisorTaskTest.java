package unit.com.ebay.cloud.reparo.jobs;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.jobs.tasks.RemediateC3HypervisorTask;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import org.apache.commons.lang.StringUtils;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;

import static org.junit.Assert.*;

public class RemediateC3HypervisorTaskTest {
    @Before
    public void init() throws Exception {
        PaasContextInit.init();
        StateServer stateServer = Mockito.spy(new StateServer());
        StateServer.setInstance(stateServer);
    }

    @Test
    @Ignore
    public void prepareLiveBreakticketCreationTest(){
        String assetId = "ASSET00404134";
        String rackId = "PHX:CHD02:02-500:03:06";
        EntityResult result = StateServer.getInstance().asset(rackId, assetId,
                StateServer.SOURCE.DEFAULT);
        Entity asset = result.getSingle();
        String fqdn = asset.get(StateConstants.FQDN);
        String assetTag = asset.get(StateConstants.TAG);
        String cos = asset.get(StateConstants.CLASS_OF_SERVICE);
        String reservedResource = asset.get(StateConstants.RESERVED_RESOURCE);

        assertEquals(fqdn,"chx03c-1ixh.stratus.phx.ebay.com");
        assertEquals(assetTag,"00000D3DEC77");
        assertEquals(cos,"Production");
        assertEquals(reservedResource,"RR-OpenStratus");
    }
}
