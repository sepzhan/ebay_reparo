package com.ebay.cloud.reparo.websocket;


import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.index.LoadUtil;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.DHCPSPCIntegrationService;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.FileUtil;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

import javax.websocket.*;
import javax.websocket.server.PathParam;
import javax.websocket.server.ServerEndpoint;
import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;

@ServerEndpoint(value = "/smartproxy/{fqdn}")
public class SmartProxy {
    private static int onlineCount = 0;

    private static CopyOnWriteArraySet<SmartProxy> webSocketSet = new CopyOnWriteArraySet<>();

    private Session session;
    private String SSHSessions;
    private BMC.BMCFade bmcFade;
    private Process solSession;

    @OnOpen
    public void onOpen(Session session, @PathParam("fqdn")String fqdn){
        this.session=session;
        webSocketSet.add(this);
        this.SSHSessions = "session_"+this.session.getId();
        addOnlineCount();

        //open ipmi session
        String assetid = StateServer.getInstance().findAsset(fqdn);
        String rackId = StateServer.getInstance().rackOnAsset(assetid);
        bmcFade = HeatMapUtil.loadAssetBMC(assetid);
        LOG.INFO(this,"Session established");
        if(StringUtils.isBlank(bmcFade.getBmc().getLOMIP())){
            LOG.INFO(this,"Lom is not present in CMS, try DHCP CGI");
            try {
                sendMessage("Lom is not present in CMS, try DHCP CGI");
                JSONObject lom = DHCPSPCIntegrationService.getInstance().findIpByDhcpCgi(bmcFade.getBmc(),rackId, bmcFade.getMac());
                if(lom!=null&&lom.containsKey("ip")){
                    bmcFade.getBmc().setLomIp(lom.getString("ip"));
                    bmcFade.getBmc().setLomfqdn(lom.getString("hostname"));
                    sendMessage("Lom ip has been found from DHCP CGI :"+lom.getString("ip"));
                }else{
                    sendMessage("Failed to read lom from DHCP CGI, close session.");
                }
            } catch (Exception e) {
                LOG.ERROR(this,e,"Failed to read lom from DHCP CGI");
                try{
                    sendMessage("Failed to read lom from DHCP CGI, close session.");
                }catch (IOException ex) {
                    LOG.ERROR(this, ex, "Sending message error");
                }
            }finally {
                try{
                    session.close();
                }catch (IOException closingEx){
                    LOG.ERROR(this,closingEx,"Close session error");
                }
            }
        }
    }

    @OnMessage
    public void onSendingCommand(String cmd, Session session) {
        LOG.INFO(this, this.SSHSessions + " : Command to execute : " + cmd);

        if (StringUtils.equalsIgnoreCase(cmd, "sol activate")) {
            /*final String logFile = session.getId()+"_"+bmcFade.getBmc().getLOMIP()+".log";
            String logPath = PaasContext.getHome()+PaasContext.getProperty("ipmitool.scripts")+logFile;
            if(!FileUtil.exists(logPath)||
                    (FileUtil.exists(logPath)&&FileUtil.age(new File(logPath))>24*3600*1000)){
                bmcFade.getBmc().loadSolActiveToFile(logFile);
            }
            pollSolLog(logFile);*/
            if (this.solSession != null) {
                try {
                    sendMessage("Sol is already activated");
                } catch (IOException e) {
                    LOG.ERROR(this, e, "Error during sending result back to client.");
                }
            }else{
                openSolActivateSession();
                startListeningSolActivateSession();
                interactWithSolSession("\n");
            }
        } else {
            if (solSession != null && !StringUtils.equalsIgnoreCase(cmd, "sol deactivate")) {
                interactWithSolSession(cmd);
            } else {
                try {
                    if (StringUtils.equalsIgnoreCase(cmd, "sol deactivate") && this.solSession != null) {
                        closeSolSession();
                        this.bmcFade.getBmc().solDeactivate();
                        sendMessage("Sol deactivated");
                    } else {
                        String result = this.bmcFade.getBmc().execIpmiCommand(cmd);
                        sendMessage(result);
                    }
                } catch (IOException e) {
                    LOG.ERROR(this, e, "Error during sending result back to client.");
                } catch (Exception e) {
                    String error = e.getMessage();
                    LOG.ERROR(this, e, "Error during executing command: " + cmd);
                    try {
                        sendMessage("Error occurred during the command execution : " + error);
                    } catch (IOException ex) {
                        LOG.ERROR(this, "Error during sending result back to client.");
                    }
                }
            }
        }
    }

    private void closeSolSession() {
        try{
            this.solSession.destroy();
            this.solSession=null;
        }catch (Exception e){
            LOG.ERROR(this,e,"Error when closing session");
            try {
                sendMessage(e.getMessage());
            } catch (IOException e1) {
                //ignore error
            }
        }
    }


    private void openSolActivateSession(){
        this.solSession = this.bmcFade.openSolActivateSession();
    }

    private void startListeningSolActivateSession(){
        if(this.solSession==null){
            return;
        }else{
            final Process process = this.solSession;
            final SmartProxy self = this;
            ExecutorService executorService = PaasContext.newSingleThreadExecutor(6000*1000);
            executorService.submit(new Callable<Void>() {
                @Override
                public Void call() throws Exception {
                    InputStream is = process.getInputStream();
                    InputStreamReader isr = new InputStreamReader(is);
                    BufferedReader br = new BufferedReader(isr);
                    String temp;
                    self.sendMessage("Sol activate session opened");
                    while ((temp = br.readLine()) != null) {
                        self.sendMessage(temp);
                    }
                    BufferedReader errorReader = null;
                    try {
                        int exitValue = process.waitFor();
                        LOG.INFO(self.getClass(), "Exit Value for command sol activate is " + exitValue);
                        if(exitValue>0){
                            process.getErrorStream();
                            errorReader = new BufferedReader(new InputStreamReader(process.getErrorStream()));
                            String errorMsg;
                            StringBuilder sb = new StringBuilder();
                            while ((errorMsg = errorReader.readLine()) != null) {
                                sb.append(errorMsg+"\n");
                            }
                            if(sb.length()>0){
                                LOG.INFO(self.getClass(), "Error message is " + sb.toString());
                                self.sendMessage(sb.toString());
                            }
                        }
                        self.sendMessage("Exit Value for command sol activate is " + exitValue);
                        self.sendMessage("sol end");
                    } catch (InterruptedException e) {
                        //ignore
                    } finally
                    {
                        if (errorReader != null) {
                            try {
                            	errorReader.close();
                            } catch (Exception oe) {
                                LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                            }
                        }
                    }
                    return null;
                }
            });
        }
    }

    private void interactWithSolSession(String command){
        try {
            command=command+"\n";
            this.solSession.getOutputStream().write(command.getBytes());
            this.solSession.getOutputStream().flush();
        } catch (IOException e) {
            LOG.ERROR(this, e, "Error when sending command " + command);
        }
    }

    @OnClose
    public void onClose() throws IOException {
        webSocketSet.remove(this);
        subOnlineCount();
        //close eventually opened sol session
        if(this.solSession!=null){
            closeSolSession();
        }
        this.bmcFade.getBmc().solDeactivate();
        this.session.close();
        LOG.INFO(this,"Closing the session" + this.SSHSessions);
    }

    @OnError
    public void onError(Session session, Throwable error){
        LOG.ERROR(this,"Error happened on communication channel."+ error.toString());
    }

    public void sendMessage(String result) throws IOException {
        this.session.getBasicRemote().sendText(result);
    }


    public static synchronized int getOnlineCount() {
        return onlineCount;
    }

    public static synchronized void addOnlineCount() {
        SmartProxy.onlineCount++;
    }

    public static synchronized void subOnlineCount() {
        SmartProxy.onlineCount--;
    }
}
