package unit.com.ebay.cloud.reparo.osisoft;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.osisoft.OsiSoftManager;
import com.ebay.dsf.common.error.Sys;
import org.apache.commons.lang.StringUtils;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.mockito.Mockito;

import static org.junit.Assert.*;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;

public class OsiSoftManagerTest {
    @Before
    public void init() throws Exception {
        PaasContextInit.init();
        OsiSoftManager osiSoftManager = Mockito.spy(new OsiSoftManager());
        OsiSoftManager.setInstance(osiSoftManager);
    }

    @Test
    public void getOSISoftRack(){
        Map<String,String> map = OsiSoftManager.getInstance().getCachedRacks();
        assertNotNull(map);
        assertTrue(map.size()>0);
    }

    @Test
    public void getRackWebId(){
        String rackId = "PHX:PHX04:01-0190:01:01";
        String webId = OsiSoftManager.getInstance().getRackWebId(rackId);
        assertTrue(StringUtils.isNotBlank(webId));
        assertEquals(webId,"E00lyB9mfpwU2CBZpdtvHRIw0RUXiniM5xGA0ABQVrNe6gRUNCWi1TTEMtUk1TXEVCQVlcRUJBWVxOQV" +
                "xVU0FcUEhPRU5JWFxQSFhcUEhYMDRcUEhYMDQtMDEtMDE5MFxQSFgwNC0" +
                "wMS0wMTkwLTAxXFBIWDA0LTAxLTAxOTAtMDEwMQ");
    }

    @Test
    public void getRackPowerTest(){
        String rackWebId = "E00lyB9mfpwU2CBZpdtvHRIw0RUXiniM5xGA0ABQVrNe6gRUNCWi1TTEMtUk1TXEVCQVlcRUJBWVxOQV" +
                "xVU0FcUEhPRU5JWFxQSFhcUEhYMDRcUEhYMDQtMDEtMDE5MFxQSFgwNC0" +
                "wMS0wMTkwLTAxXFBIWDA0LTAxLTAxOTAtMDEwMQ";
        PaasResponse r = new PaasResponse(null,null,null,null,null);
        Entity entity = OsiSoftManager.getInstance().getRackPowerReading(r,rackWebId);
        assertNotNull(entity);
        assertFalse(r.getStatus().getStatusCode()==OsiSoftManager.NORESPONSE);
        assertNotNull(entity.get("power"));
        assertNotNull(entity.get("timestamp"));
    }

    @Test
    public void getRackPowerTimestamp() throws ParseException {
        String rackWebId = "E00lyB9mfpwU2CBZpdtvHRIw0RUXiniM5xGA0ABQVrNe6gRUNCWi1TTEMtUk1TXEVCQVlcRUJBWVxOQV" +
                "xVU0FcUEhPRU5JWFxQSFhcUEhYMDRcUEhYMDQtMDEtMDE5MFxQSFgwNC0" +
                "wMS0wMTkwLTAxXFBIWDA0LTAxLTAxOTAtMDEwMQ";
        PaasResponse r = new PaasResponse(null,null,null,null,null);
        Entity entity = OsiSoftManager.getInstance().getRackPowerReading(r,rackWebId);
        String timeStamp = entity.get("timestamp");
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
        Date date = sdf.parse(timeStamp);
        assertNotNull(date);
    }
}
