package unit.com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.config.PaasContext;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.messaging.WsmClient;
import com.ebay.cloud.reparo.util.LOG;
import static org.mockito.Matchers.anyObject;
import static org.mockito.Matchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.spy;
import org.mockito.Matchers;
import mockit.NonStrict;
import mockit.NonStrictExpectations;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import com.ebay.eskernel.jms.ConnectionProperties;
import com.ebay.eskernel.jms.MessageManager;
import com.ebay.eskernel.jms.OutboundMessage;
import com.ebay.eskernel.jms.OutboundMessageImpl;
import com.ebay.eskernel.jms.SessionProperties;

public class WsmClientTest {

    WsmClient wsmClient;
    MessageManager messageManager;
    @NonStrict
    SessionProperties sessionProp;
    @NonStrict
    OutboundMessageImpl outMessage;
    
    @Before
    public void init() throws Exception {
        PaasContextInit.init();
        messageManager = spy(MessageManager.getInstance());
        doNothing().when(messageManager).setupTopic(Matchers.<ConnectionProperties>anyObject(), (SessionProperties)anyObject());
        doReturn((OutboundMessage)null).when(messageManager).produce(anyString(), Matchers.<OutboundMessage>anyObject());

        wsmClient = WsmClient.getInstance(messageManager);
    }
    
    @Test
    public void testCreateAlarmMessage() {
        String alarmMessage1 = wsmClient.createAlarmMessage("test-host1", null, "Test WSM", true);
        Assert.assertTrue(alarmMessage1.contains("disablealert"));
        String alarmMessage2 = wsmClient.createAlarmMessage("test-host1", null, "Test WSM", false);
        Assert.assertTrue(alarmMessage2.contains("enablealert"));
    }
    
    public void testSendAlarmMessage() throws Exception {
        sessionProp = mock(SessionProperties.class);
        outMessage = mock(OutboundMessageImpl.class);
    }
    
    @Test
    public void testEnableAlert() throws Exception {
        testSendAlarmMessage();
        wsmClient.enableAlert("test-host1", null, "Test WSM");
    }
    
    @Test
    public void testDisableAlert() throws Exception {
        testSendAlarmMessage();
        wsmClient.disableAlert("test-host1", null, "Test WSM");
    }
}
