package com.ebay.cloud.reparo.snow.validation;

import java.net.URL;
import java.util.List;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.kernel.initialization.InitializationException;
import com.ebay.trace.ws.client.common.WebServiceWrapper;
import com.ebay.trace.ws.client.common.vo.KeyValue;

/**
 * Copy from QDroolzOrchestration
 */
public class TraceServiceCRAgent {

    private static final TraceServiceCRAgent s_instance = new TraceServiceCRAgent();
    private static WebServiceWrapper traceServiceProxy;
    private static boolean isInitialized = false;

    private TraceServiceCRAgent() {
    }

    public static TraceServiceCRAgent getInstance() {
        if (!isInitialized) {
            throw new InitializationException("TraceCRAgent not yet initialized!");
        }

        return s_instance;
    }

    public static void initialize() throws Exception {
        if (isInitialized) {
            throw new InitializationException("TraceCRAgent already initialized!");
        }

        traceServiceProxy = new WebServiceWrapper();
        isInitialized = true;
    }

    /**
     * Creates a trace ticket.
     *
     * @param serviceName	the type of ticket to be created.
     * @param params	the request parameters in an array of KeyValue.
     * @return ticketId
     * @throws Exception
     */
    public String createTraceTicket(final String serviceName,
                                    final KeyValue[] params) throws Exception  {
        return traceServiceProxy.createTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                serviceName, params);

    }

    /**
     * Updates a trace ticket with give ticket id and parameters.
     * Note that the "task_id", and "modifiedBy" are two required fields for this API.
     *
     * For, <changeimplementation_status>, optional values are:
     * <Preparation,PendingApproval,Approved/Scheduled,ReadyToStart,InProgress,Expired,Rejected,Complete,Cancelled>
     *
     * @param serviceName	the type of ticket to be updated.
     * @param params	the request parameters in an array of KeyValue.
     * @return String	the ticketId
     * @throws Exception
     *
     */
    public String updateTraceTicket(final String serviceName, KeyValue[] params) 
        throws Exception {

        String ticketId = null;
        boolean isMBFound = false;

        for (KeyValue kv : params) {

            if ("task_id".equals(kv.getKey())) {
                ticketId = kv.getValue();
            }
            else if("modifiedBy".equals(kv.getKey())) {
                isMBFound = true;
            }

            if (isMBFound && ticketId != null) {
                break;
            }
        }

        if (ticketId == null) {
            throw new IllegalArgumentException(
                    "the ticket id must be passed in with the key string as \"task_id\"!");
        }

        if (!isMBFound) {
            throw new IllegalArgumentException(
                    "the \"modifiedBy\" parameter must be passed in updateTraceTicket!");
        }

        traceServiceProxy.updateTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                serviceName, params);

        return ticketId;
    }

    
    public String postValidateRackResults(JSONArray request) {    	    	    	
    	try {
    		HttpEntity httpEntity = null;
    		if(request != null && (request instanceof JSONArray)) {   
    			StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
    			stEntity.setContentType("application/json");
    			httpEntity = stEntity; 
    		} else if (request == null) {

    		} else {
    			throw new Exception("Wrong input request to RAS");
    		}
    		String traceBatchUrl = PaasContext.getProperty("trace.batch.uri","https://traceqa.vip.qa.ebay.com/arsys/rest/service/batchService");
    		String traceUser = PaasContext.getProperty("trace.user");
    		String tracePasswd = PaasContext.getProperty("trace.password");
    		return NetworkUtil.performTRACEBatch(traceBatchUrl, httpEntity, NetworkUtil.OpType.POST, tracePasswd, traceUser, null, null, NetworkUtil.POST_TIMEOUT, false);
    		
    	} catch (Exception e) {
    		LOG.ERROR(this, "Failed to call trace to post valiate rack results");
    	}
    	return null;    	
    }

    /**
     * Updates a trace ticket status to Complete/Cancelled.
     * Note that the "task_id", and "modifiedBy" are two required fields for this API.
     *
     * @param serviceName	the type of ticket to be updated.
     * @param params	the update parameters in an array of KeyValue.
     * @throws Exception
     */
    public void closeTraceTicket(final String serviceName, KeyValue[] params) throws Exception {
        updateTraceTicket(serviceName, params);
    }

    /**
     * Returns the global autoRTS status.
     *
     * @return if autoRTS is true or false
     */
    public boolean isAutoRTS() throws Exception {
        Boolean[] result = checkTraceStates();

        return result[1];
    }

    /**
     * Returns true if the green light is on (isStopChange = false and isAutoRTS = true) to create a trace ticket.
     *
     * @return boolean
     */
    public boolean isCreateTicketAllowed() throws Exception {
        Boolean[] result = checkTraceStates();

        return !result[0] && result[1];
    }

    /**
     * Returns the global stopChange and autoRTS status.
     *
     * @return Boolean[0]: if stop change is true; Boolean[1]: if autoTRS is true.
     */
    static Boolean[] checkTraceStates() throws Exception {

        Boolean[] result = {false, true};

        KeyValue[][] response = traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                "FIND_STOP_CHANGE_STATUS", null);

        //size is always 1
        KeyValue[] list = response[0];

        for (KeyValue kv : list) {

            if ("stop_changes".equals(kv.getKey())
                    && "STOP".equals(kv.getValue())) {

                result[0] = true;
            }
            else if ("rts_to_wip_auto_flag".equals(kv.getKey())
                    && "Enabled".equals(kv.getValue())) {

                result[1] = false;
            }
        }

        return result;
    }

    /**
     * Finds a trace ticket with give ticket id.
     *
     * @param ticketId	the ticket id.
     *
     * @return KeyValue[]
     * @throws Exception
     */
    public KeyValue[] findTraceTicket(final String ticketId) throws Exception {

        KeyValue[] params = {new KeyValue("taskId", ticketId)};

        KeyValue[][] results =  traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                "FIND_CHNGE", params);

        if (results != null && results.length > 0) {
            return results[0];
        }

        return null;
    }
    
    public KeyValue[] findTraceTicketByAllType(final String ticketId) throws Exception {

        KeyValue[] params = {new KeyValue("task_id", ticketId)};
        KeyValue[] params2 = {new KeyValue("taskId", ticketId)};
        
        KeyValue[][] results =  traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                "FIND_SASRV", params);

        if (results != null && results.length > 0) {
            return results[0];
        }

        results =  traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                "FIND_NETWK", params2);

        if (results != null && results.length > 0) {
            return results[0];
        }
        
        

        results =  traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                "FIND_RESTR", params2);

        if (results != null && results.length > 0) {
            return results[0];
        }
        
        results =  traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                "FIND_SITES", params);

        if (results != null && results.length > 0) {
            return results[0];
        }
        
        results =  traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                "FIND_CHNGE", params2);

        if (results != null && results.length > 0) {
            return results[0];
        }
        
        return null;
    }
    
    /**
     * findPendingOnTimeForBreakfixTrace ticket with give ticket id.
     *
     * @param ticketId	the ticket id.
     *
     * @return KeyValue[]
     * @throws Exception
     */
    public KeyValue[] findPendingOnTimeForBreakfixTraceTicket(final String ticketId) throws Exception {

        KeyValue[] params = {new KeyValue("task_id", ticketId)};

        KeyValue[][] results =  traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                "FIND_PENDING_ON_TIME", params);

        if (results != null && results.length > 0) {
            return results[results.length-1];
        }

        return null;
    }
    
    /**
     * findPendingOnTimeForBreakfixTrace ticket with give ticket id.
     *
     * @param ticketId	the ticket id.
     *
     * @return KeyValue[]
     * @throws Exception
     */
    public KeyValue[][] findMessageForBreakfixTraceTicket(final String ticketId) throws Exception {

        KeyValue[] params = {new KeyValue("task_id", ticketId)};

        KeyValue[][] results =  traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                "FIND_MESSAGES", params);

        return results;
    }

    /**
     * Finds all trace tickets created by a specific user.
     *
     * @param ticketType	The ticket type, i.e. FIND_SASRV
     * @param params	the search parameter(s)
     *
     * @return KeyValue[][]
     * @throws Exception
     */
    public KeyValue[][] findTraceTickets(final String ticketType, KeyValue[] params)
        throws Exception {

        return traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                ticketType, params);
    }
    
    public KeyValue[] findAssets(final String assetid) throws Exception {
        KeyValue[] params = {new KeyValue("asset_id", assetid)};

        KeyValue[][] results =  traceServiceProxy.findTicket(
                PaasContext.getProperty("trace.uri"),
                PaasContext.getProperty("trace.user"),
                PaasContext.getProperty("trace.password"),
                "FIND_ASSET_BY_TAG_SN", params);
        
        if (results != null && results.length > 0) {
            return results[0];
        }

        return null;
    }

}
