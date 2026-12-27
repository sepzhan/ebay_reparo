package unit.com.ebay.cloud.reparo.lcm;

import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.TicketComparable;
import com.ebay.cloud.reparo.lcm.ExpiringTicketCache;
import com.ebay.cloud.reparo.trace.TraceAndSnowService;
import com.ebay.cloud.reparo.util.EntityUtil;

import junit.framework.Assert;

/***
 * The test is env dependent thus no critical assertion is used.
 * 
 * @author xiwhuang
 *
 */
public class ExpiringTicketCacheTest {
	
    @Before
    public void init() throws Exception {
        PaasContextInit.init();
        TraceServiceInit.init();//mock TraceService
        
        InputStream json = ExpiringTicketCacheTest.class.getResourceAsStream("/test_tickets.json");
        mockTicketResult = (EntityResult) EntityUtil.jsonLoad(json);
        
    }
    EntityResult mockTicketResult = null;
    
	public void log(String fmt, Object...args){
		System.out.printf(fmt, args);
	}
    @Test
    public void testGetTickets() throws Exception {
    	TraceAndSnowService service = TraceAndSnowService.getService();
    	Mockito.when(service.findRecentTickets(anyString(), eq("BreakFix"), anyString())).thenReturn(mockTicketResult);
    	Mockito.when(service.findRecentTickets(anyString(), eq("Hypervisor Repair"), anyString())).thenReturn(
    			new EntityResult(
    					new ArrayList<Entity>())
    			);
    	
    	ExpiringTicketCache cache = new ExpiringTicketCache();
    	
    	long start = System.currentTimeMillis();
    	List<Entity> tickets = cache.getTickets("ASSET00226528");
    	
    	Assert.assertNotNull(tickets);
    	
    	log("%.3f seconds: Found %d tickets\n", ((float)(System.currentTimeMillis() - start))/1000, tickets.size());
    	
    	
    	Entity ticket = tickets.get(0);
    	
    	EntityResult er = new EntityResult(tickets);
    	String s = EntityUtil.jsonDump(er);
    	
    	System.out.println(s);
    	Assert.assertNotNull(ticket.get("resolved"));
    	Assert.assertNotNull(ticket.get("status"));
    	Assert.assertNotNull(ticket.get("date"));
    	//Assert.assertNotNull(ticket.get("completed")); //completed may not be found if not resolved
    	Assert.assertEquals(BuildTickets.TYPE_BREAKFIX, ticket.get("tickettype"));
    	verifyTicketsOrder(tickets);
    }

	private void verifyTicketsOrder(List<Entity> tickets) {
		Entity lastTicket = new Entity("CMS", "Ticket", "empty");
		TicketComparable tc = new TicketComparable();
    	for(Entity t: tickets){
    		Assert.assertNotNull(t);
    		log("last:now = %s **** %s\n", lastTicket.get("date"), t.get("date"));
    		Assert.assertTrue(tc.compare(lastTicket, t) < 0);
    		lastTicket = t;
    	}
	}

    
	@Test
    public void testLoadJson() throws Exception {
	 	InputStream json = ExpiringTicketCacheTest.class.getResourceAsStream("/test_tickets.json");
	 	EntityResult er = (EntityResult) EntityUtil.jsonLoad(json);
	 	
	 	Assert.assertEquals(2, er.getResult().size());
	 	for(Entity en: er.getResult()){
	 		Assert.assertEquals("ASSET00226528",en.getName());
	 	}
	 	json.close();
	 }

}

