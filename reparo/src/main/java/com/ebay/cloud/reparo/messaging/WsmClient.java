package com.ebay.cloud.reparo.messaging;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.jms.JMSException;
import javax.jms.Message;
import javax.jms.MessageListener;
import javax.jms.TextMessage;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.eskernel.jms.ConnectionProperties;
import com.ebay.eskernel.jms.MessageManager;
import com.ebay.eskernel.jms.OutboundMessage;
import com.ebay.eskernel.jms.OutboundMessageImpl;
import com.ebay.eskernel.jms.SessionProperties;
import com.hazelcast.map.IMap;

public class WsmClient {

    private String server;
    private String des;
    private String userName;
    private String password;
    private long expireAfter;
    private HashMap<String,String> comLoad;
    private ConnectionProperties connProps = null;

    private static final WsmClient s_client = new WsmClient();
    private static MessageManager s_messageManager = null;

    public static final boolean WSM_ENABLE = PaasContext.getBooleanProperty("wsm.enable", false);
    public static final boolean WSM_LISTENER_ENABLE = PaasContext.getBooleanProperty("wsm.listener.enable", false);
    private static final int WSM_TIMEOUT = PaasContext.getIntProperty("wsm.connect.timeout", 15000);
    // Use for unit testing (override the MessageManager)
    public static WsmClient getInstance(MessageManager manager) {
        s_messageManager = manager;
        return getInstance();
    }

    public static WsmClient getInstance() {
        return s_client;
    }

    public WsmClient() {
        server=PaasContext.getProperty("wsm.uri");
        des=PaasContext.getProperty("wsm.topic");
        expireAfter=PaasContext.getLongProperty("wsm.expireAfter", 1200);
        userName=PaasContext.getProperty("wsm.username");
        password=PaasContext.getProperty("wsm.password");
        comLoad = new HashMap<String,String>();
        comLoad.put("\"Status\"", "\"Success\"");
        comLoad.put("\"User\"", "\"coderoller\"");
        comLoad.put("\"MOClass\"", "\"ODB::Node::Server\"");
        comLoad.put("\"BusType\"", "\"WORKFLOW\"");
        comLoad.put("\"RequestResponse\"", "\"RES\"");
        comLoad.put("\"StepEvent\"", "\"Complete Step\"");
        comLoad.put("\"Message\"", "\"\"");
        comLoad.put("\"EventType\"", "\"nuke\"");
        comLoad.put("\"Client\"", "\"cloud\"");
        comLoad.put("\"Description\"", "\"\"");
        connProps = ConnectionProperties.newInstance(server, userName, password);
    }

    public static void shutdown() {
        try {
            com.ebay.eskernel.jms.MessageManager.getInstance().shutdown();
        } catch (Exception e) {
            LOG.DEBUG(WsmClient.class, e, "Failure shutting down WSM message manager.");
        }
    }

    public void sendAlarmMessage(String host, String user, String msg, boolean disable)
        throws Exception {
        if (!WSM_ENABLE) {
            return;
        }

        String message = createAlarmMessage(host,user,msg,disable);
        OutboundMessage outMessage = OutboundMessageImpl.newInstance(s_client.expireAfter,
            "", message);

        if (s_messageManager == null) {
            SessionProperties sessionProps = SessionProperties.newProducer(s_client.des, 1,
                    s_client.expireAfter);
            s_messageManager = MessageManager.getInstance();
            s_messageManager.setupTopic(connProps, sessionProps);
        }
        s_messageManager.produce(s_client.des, outMessage);
    }
    
    public void listenAlarmMessage() throws Exception {
        if (!WSM_ENABLE || !WSM_LISTENER_ENABLE) {
            return;
        }
        
        if (s_messageManager == null) {
            s_messageManager = MessageManager.getInstance();
        }
        try {
            final CacheManager cache = CacheManager.getInstance();
            final IndexManager sindex = IndexManager.getInstance();
            LOG.INFO(this, "Starting WSM Listener");
            final SessionProperties sessProps = SessionProperties.newInstance("VirtualTopic.Tools.WorkFlowTopicResponse", false, true, 
                    new MessageListener() {
                        public void onMessage(Message message) {
                            if (!cache.isLeader()) {
                                return;
                            }

                            if (message instanceof TextMessage) {
                              TextMessage textMessage = (TextMessage) message;
                              try {
                                  LOG.DEBUG(this, "Received message"
                                          + textMessage.getText() + "'");
                                  JSONObject textMsg = JSONObject.fromObject(textMessage.getText());
                                  JSONObject workFlowMsg = textMsg.containsKey("WorkFlowMessage") ? 
                                          textMsg.getJSONObject("WorkFlowMessage") : (textMsg.containsKey("WorkflowMessage") ? textMsg.getJSONObject("WorkflowMessage"): null);
                                  if (workFlowMsg != null) {
                                      String eventType = workFlowMsg.containsKey("eventType") ? 
                                              workFlowMsg.getString("eventType") : 
                                                  (workFlowMsg.containsKey("EventType") ? workFlowMsg.getString("EventType"): null) ;
                                      if (eventType != null && doesReparoCare(eventType)) {
                                          updateCache(workFlowMsg, cache, sindex);
                                      }
                                  }     
                            } catch (JMSException e) {
                                LOG.DEBUG(this, "Exception occured while receiving message: " + 
                                    e.getMessage());
                            }
                          }
                        }}, 0, null, false, false);
            final ExecutorService executor = PaasContext.newFixedThreadPool(1, 20000);
            Future<String> future = null;
            future = executor.submit(new Callable<String>() {
                public String call() throws Exception {
                    s_messageManager.setupTopic(connProps, sessProps);
                    s_messageManager.startAll();
                    return null;
                }
            });    
            future.get(WSM_TIMEOUT, TimeUnit.MILLISECONDS);
        } catch(Exception ex) {
            LOG.ERROR(this, ex, "Exception occured while listening to wsm");
        }
    }
    
    private synchronized void updateCache(JSONObject workFlowMsg, CacheManager cache, 
        IndexManager sindex) {
        String moName = workFlowMsg.getString("MOName");
        String desc = workFlowMsg.containsKey("description") ? workFlowMsg.getString("description") : 
            (workFlowMsg.containsKey("Description") ? workFlowMsg.getString("Description"): "");
        String[] ipSplit = moName.split(":");
        String entry = ipSplit[0];

        String app = null;
        String fqdn = null;
        EntityResult result = sindex.find(sindex.getMaster(), "inst:"+entry, 1, true);
        if (result != null && result.getTotalNum() == 1) {
            Entity vm = result.getSingle();
            entry = vm.get(StateConstants.IP);
            app = vm.get(StateConstants.APPSERVICE);
            fqdn = vm.get(StateConstants.HOSTNAME);
        }

        if (!StringUtils.isBlank(app) && 
            !StringUtils.isBlank(fqdn) && 
            !StringUtils.isBlank(entry)) {
            IMap wsmentries = CacheManager.getInstance().getMap(CacheManager.CACHE_WSM_ALERTS);
            Entity details = new Entity(Entity.WSM_MSG, "wsm", entry);
            details.set(StateConstants.EVENT_TYPE, "CodeRoll");
            details.set(StateConstants.DESCRIPTION, desc);
            details.set(StateConstants.CREATED, DateUtil.now());
            details.set(StateConstants.APPSERVICE, app);
            details.set(StateConstants.FQDN, fqdn);
            details.set("entry", entry);
            wsmentries.set(entry, details);
        }
    }
    
    public void stopWSMListener() {
        s_messageManager.shutdown();
    }   

    public String createAlarmMessage(String host, String user, String msg,
        boolean disable) {

        HashMap<String,String> payload = new HashMap<String,String>();
        HashMap<String, String> workflowMsg = new HashMap<String,String>();
        Date date = new Date();
        SimpleDateFormat dateFormat = new SimpleDateFormat("MM-dd-yyyy HH:mm:ss z");
        String formattedDate = dateFormat.format(date);

        payload.putAll(s_client.comLoad);
        payload.put("\"MOName\"", "\""+host+"\"");
        payload.put("\"Comments\"", "\"zone:core,expiresafter:"+Long.toString(s_client.expireAfter)+"\"");
        payload.put("\"CurrentTimestamp\"", "\""+formattedDate+"\"");
        if(disable)
            payload.put("\"StepName\"", "\"disablealert\"");
        else
            payload.put("\"StepName\"", "\"enablealert\"");
        if (user != null) {
        	payload.put("\"User\"", "\"" + user + "\"");
        }
        if (msg != null) {
        	payload.put("\"Description\"", "\"" + msg + "\"");
        }

        workflowMsg.put("\"WorkflowMessage\"", payload.toString());
        return workflowMsg.toString();
    }

    public void enableAlert(String host, String user, String msg) {
        try {
            sendAlarmMessage(host,user,msg,false);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure enabling alerts via WSM");
        }
    }

    public void disableAlert(String host, String user, String msg) {
        try {
            sendAlarmMessage(host,user,msg,true);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure disabling alerts via WSM");
        }
    }
    
    public static boolean doesReparoCare(final String wsmmsg) {
        if (StringUtils.isBlank(wsmmsg)) {
            return false;
        }

        List<String> eventList = PaasContext.getListProperty("wsm.msg.event");
        if (eventList == null) {
            return false;
        }

        for (String event : eventList) {
            String wsmEvent = PaasContext.getProperty("wsm.event." + event);
            if (StringUtils.isBlank(wsmEvent)) {
                continue;
            }
            if (wsmmsg.indexOf(wsmEvent) >= 0) {
                return true;
            }
        }
        return false;
    }
}
