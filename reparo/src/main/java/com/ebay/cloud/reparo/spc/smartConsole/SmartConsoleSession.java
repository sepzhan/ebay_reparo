package com.ebay.cloud.reparo.spc.smartConsole;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.LoadUtil;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;
import edu.emory.mathcs.backport.java.util.Collections;
import org.apache.commons.lang.StringUtils;

import java.io.*;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.locks.ReentrantLock;

import static com.ebay.cloud.reparo.spc.smartConsole.SmartConsoleConstants.READ_IDLE_TIMEOUT;

public class SmartConsoleSession implements Serializable {
    private String sessionId;
    private BMC.BMCFade bmcFade ;
    private List inputStream;
    private List outputStream;
    private boolean stopped;
    private long lastReadTimeStamp;



    private static Map sessionCache;
    private static ReentrantLock lock = new ReentrantLock();
    private static String CACHE_NAME="SmartConsoleSessions";
    public static Map sessionCache(){
        if(sessionCache==null){
            lock.lock();
            if(sessionCache==null){
                if(PaasContext.isDev()){
                    sessionCache = new ConcurrentHashMap();
                }else{
                    sessionCache = CacheManager.getInstance().getMap(CACHE_NAME);
                }
            }
            lock.unlock();
        }
        return sessionCache;
    }

    public SmartConsoleSession(String sessionId, BMC.BMCFade bmcFade){
        this.sessionId = sessionId;
        this.bmcFade = bmcFade;
        this.inputStream = Collections.synchronizedList(new ArrayList<String>());
        this.outputStream = Collections.synchronizedList(new ArrayList<String>());
        this.stopped = false;
        this.lastReadTimeStamp = Calendar.getInstance().getTimeInMillis();

        LOG.INFO(this,"Smart Proxy Session : "+sessionId+" has been created");
        SmartConsoleSession.sessionCache().put(sessionId,this);
        LOG.INFO(this,"Smart Proxy Session : "+sessionId+" has been cached");
    }

    public BMC.BMCFade getBmcFade() {
        return bmcFade;
    }

    public List<String> getInputStream() {
        return inputStream;
    }

    public void setInputStream(List<String> inputStream) {
        this.inputStream = inputStream;
    }

    public List<String> getOutputStream() {
        return outputStream;
    }

    public void setOutputStream(List<String> outputStream) {
        this.outputStream = outputStream;
    }

    public void refreshLastReadTimeStamp() {
        this.lastReadTimeStamp = Calendar.getInstance().getTimeInMillis();
    }

    public void startListeningCommand(){
        ExecutorService executorService = PaasContext.newSingleThreadExecutor(6000*1000);
        executorService.submit(new CommandListener(this.sessionId));
    }

    public void stopSession(){
        this.stopped=true;
    }

    public boolean isStopped() {
        if(stopped){
            return true;
        }
        return isReadIdleTimeout();
    }

    public boolean isReadIdleTimeout(){
        Long sinceLastRead = Calendar.getInstance().getTimeInMillis()-lastReadTimeStamp;
        return sinceLastRead>READ_IDLE_TIMEOUT;
    }

    class CommandListener implements Callable<Void>{

        private String sessionId;
        private long lastCommandInput;
        private Process solSession;
        private SSHManager sshManager;

        CommandListener(String sessionId){
            this.sessionId = sessionId;
            lastCommandInput = Calendar.getInstance().getTimeInMillis();
            SmartConsoleSession session = (SmartConsoleSession)SmartConsoleSession.sessionCache().get(sessionId);
            this.sshManager = session.getBmcFade().getSSHManager();
        }

        @Override
        public Void call() throws Exception {
            long sinceLastCommandInput = 0;
            while (sinceLastCommandInput<SmartConsoleConstants.SESSION_IDLE_TIMEOUT){
                SmartConsoleSession session = (SmartConsoleSession)SmartConsoleSession.sessionCache().get(sessionId);
                if(session!=null){
                    if(session.isStopped()){
                        sendMessage("Session stopped");
                        Thread.sleep(1000*5);
                        closeSession();
                        return null;
                    }
                    List<String> commands = session.getInputStream();
                    session.setInputStream(Collections.synchronizedList(new ArrayList<String>()));
                    SmartConsoleSession.sessionCache().put(sessionId,session);
                    if(commands.size()>0){
                        for(String command : commands){
                            executeCommand(command,session.getBmcFade());
                        }
                        lastCommandInput = Calendar.getInstance().getTimeInMillis();
                    }
                }
                Thread.sleep(1000);
                sinceLastCommandInput = Calendar.getInstance().getTimeInMillis()-lastCommandInput;
            }
            //waiting exit message being polled out;
            sendMessage("Session idle timeout, closing session");
            Thread.sleep(1000*5);
            closeSession();
            return null;
        }


        public void executeCommand(String cmd, BMC.BMCFade bmcFade) {
            LOG.INFO(this, this.sessionId + " : Command to execute : " + cmd);
            cmd=cmd.trim();
            if (StringUtils.equalsIgnoreCase(cmd, "sol activate")) {
                if (this.solSession != null) {
                    sendMessage("Sol is already activated");
                }else{
                    openSolActivateSession();
                    startListeningSolActivateSession();
                    interactWithSolSession("");
                }
            } else {
                if (solSession != null && !StringUtils.equalsIgnoreCase(cmd, "sol deactivate")) {
                    interactWithSolSession(cmd);
                } else {
                    try {
                        if (StringUtils.equalsIgnoreCase(cmd, "sol deactivate") && this.solSession != null) {
                            interactWithSolSession("logout");
                            //waiting for ssh session logout
                            Thread.sleep(2000);
                            closeSolSession();
                            bmcFade.getBmc().solDeactivate();
                            sendMessage("Sol deactivated");
                        } else {
                            String result = "";
                            if(sshManager!=null){
                                result =bmcFade.getBmc().execIpmiCommandBySPC(sshManager,cmd);
                            }
                            if(sshManager==null || spcOutOfService(result)){
                                result =bmcFade.getBmc().execIpmiCommand(cmd);
                            }
                            result = filterOutSensitiveInformation(result);
                            sendMessage(result);
                        }
                    } catch (Exception e) {
                        String error = e.getMessage();
                        LOG.ERROR(this, e, "Error during executing command: " + cmd);
                        sendMessage("Error occurred during the command execution : " + error);
                    }
                }
            }
        }

        private boolean spcOutOfService(String result){
            return StringUtils.equalsIgnoreCase(BMC.LOMRESPONSE.UNRESPONSIVE.toString(),result)||
                    StringUtils.equalsIgnoreCase(BMC.LOMRESPONSE.RESPONSE_WITHOUT_CONTENT.toString(),result)||
                    StringUtils.equalsIgnoreCase(BMC.LOMRESPONSE.CONNERROR.toString(),result);
        }

        private String filterOutSensitiveInformation(String result){
            if(result.startsWith("No response from Local IPMI Tool :")){
                result = "No response from ipmi tool";
            }
            return result;
        }

        private void closeSolSession() {
            try{
                if(this.solSession!=null){
                    this.solSession.destroy();
                    this.solSession=null;
                }
            }catch (Exception e){
                LOG.ERROR(this,e,"Error when closing session");
                sendMessage(e.getMessage());
            }
        }

        private void closeSession(){
            closeSolSession();
            try {
                if (this.sshManager != null) {
                    this.sshManager.disconnect();
                    this.sshManager = null;
                }
                SmartConsoleSession.sessionCache().remove(sessionId);
            } catch (Exception e) {
                LOG.ERROR(this, e, "Error when closing session");
                sendMessage(e.getMessage());
            }
        }

        private void sendMessage(String message) {
            if(StringUtils.isNotBlank(message)) {
                SmartConsoleSession session = (SmartConsoleSession) SmartConsoleSession.sessionCache().get(sessionId);
                session.getOutputStream().add(message);
                SmartConsoleSession.sessionCache().put(sessionId, session);
            }
        }

        private void interactWithSolSession(String command) {
            try {
                if(!command.endsWith("\n")){
                    command=command+"\n";
                }
                this.solSession.getOutputStream().write(command.getBytes());
                this.solSession.getOutputStream().flush();
            } catch (IOException e) {
                LOG.ERROR(this, e, "Error when sending command " + command);
            }
        }

        private void startListeningSolActivateSession() {
            if(this.solSession==null){
                return;
            }else{
                final Process process = this.solSession;
                final CommandListener self = this;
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
                            self.closeSolSession();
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

        private void openSolActivateSession() {
            SmartConsoleSession session = (SmartConsoleSession)SmartConsoleSession.sessionCache().get(sessionId);
            this.solSession = session.bmcFade.openSolActivateSession();
        }
    }
}


