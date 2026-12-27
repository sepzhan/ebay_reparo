package com.ebay.cloud.reparo.ipmi;


import java.io.BufferedReader;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Serializable;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ctc.wstx.util.StringUtil;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.data.MongoReparoLogfileDao;
import com.ebay.cloud.reparo.heatmap.power.PWRCommand;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;
import com.ebay.cloud.reparo.util.StringEncrypter;

import net.sf.json.JSONObject;

public class BMC implements Serializable {

    private static final Pattern SEL_ELIST_LAST_PATTERN = Pattern.compile("(?i)^sel\\s+elist\\s+last\\s+(\\d+)$");
    private static final Pattern SDR_TYPE_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9 _/-]{0,63}$");

    public static final int SEL_ELIST_DEFAULT_COUNT = 20;
    public static final int SEL_ELIST_MAX_COUNT = 1000;

    private final String m_rackid;
    private final String m_assetid;
    private final String m_mfg;
    private final String m_mac;
    private final String m_ethmac;
    private final String m_tla;
    private String m_ospip;
    private String m_lomip;
    private String m_bmcip;

    private String m_sku;
    private String m_lomfqdn;
    private String m_ethmacip;
    private String m_auth;
    private boolean m_noethmacip = false;
    private String m_real_ospip;

    private String spcEndPoint;
    private Future<String> spcEndpointFuture;
    private String health_status;


    public static final int SSH_TIMEOUT = PaasContext.getIntProperty("bmc.ssh.timeout", 20);
    public static final int MACCHECK_TIMEOUT = PaasContext.getIntProperty("bmc.maccheck.timeout", 60);
    public static final int SENSORCHECK_TIMEOUT = PaasContext.getIntProperty("bmc.sensorcheck.timeout", 30);
    public static final int PXE_TIMEOUT = PaasContext.getIntProperty("bmc.pxe.timeout", 300);
    public static final int CONNECT_TIMEOUT = PaasContext.getIntProperty("bmc.connect.timeout", 25);
    public static final int STATUS_TIMEOUT = PaasContext.getIntProperty("bmc.status.timeout", 15);
    public static final int RESET_TIMEOUT = PaasContext.getIntProperty("bmc.reset.timeout", 20);
    public static final int DHCP_TIMEOUT = PaasContext.getIntProperty("bmc.dhcp.timeout", 180);
    public static final int OSP_TIMEOUT = PaasContext.getIntProperty("bmc.osp.timeout", 120) * 1000;
    public static final int BMC_WAKEUP_TIMEOUT = PaasContext.getIntProperty("bmc.wakeup.timeout", 300);
    public static final String BMC_RESET = PaasContext.getProperty("bmc.reset");
    private static final int RETRIES = PaasContext.getIntProperty("registerasset.retries", 3);
    public static final String SCRUB_COMMAND = "local=scrub.sh";
    public static final String SCRUB_PARAMS = "&args=" + "-o boot-format -s ";
    public static final String GITLAB_PWD = PaasContext.getProperty("gitlab.pwd", "xxxxx");
    public enum DHCPUSERS {
		CONSOLE, CLOUDMGR
	};

	
	public enum LOMRESPONSE{
	    UNRESPONSIVE,CONNERROR,RESPONSE_WITHOUT_CONTENT;
	}
	
	public enum CONSOLEOPEATION{
		CLOSE,REFRESH;
	}

	public String getM_bmcip() {
	    return m_bmcip;
	}

	public String getM_mcfg() {
	    return m_mfg;
	}
    
    public BMC(final String rackid, final String assetid,
        final String mfg, final String mac, final String ethmac,
        final String lomip, final String bmcip, final String lomfqdn) {
        m_assetid = assetid;
        m_rackid = rackid;
        m_mfg = mfg == null ? null : mfg.toLowerCase();
        m_mac = mac;
        m_ethmac = ethmac;
        m_lomip = lomip;
        m_lomfqdn = lomfqdn;
        m_bmcip = bmcip;
        m_tla = StateServerUtil.getRackTLA(m_rackid);
        try {
	        if (StringUtils.isBlank(m_lomip) || StringUtils.isBlank(m_lomfqdn)) {
	            odbLookupBMCIP();
	        }
	
	        // Use the BMC IP from the bmc attribute if the LOM IP is missing
	        if (StringUtils.isBlank(m_lomip)) {
	            m_lomip = m_bmcip;
	        }
	        //LOG.INFO(this, "Start to query dhcp lomIP for asset:" + assetid +" with mac "+m_mac);
	        LOG.INFO(this, "Start to query dhcp lomIP for asset:" + assetid);
	        // Finally check OSP DB
	        m_ospip = ospLookupIP(m_mac);
	        m_real_ospip = m_ospip;
	       if (StringUtils.isBlank(m_ospip)) {
	        	// use lomip to proceed ipmi command if ip  still not found from dhcp
	            m_ospip = m_lomip;
	        }
	        spcEndpointFuture = spcEndpoint();
	//        if (PaasContext.isDev()){
	//        	m_ospip = "127.0.0.1";
	//        }
        }catch(Throwable ignore) {}
        
    }
    
    public BMC(final String assetid, String rackid, final String mac, final String lomip) {
    	m_assetid = assetid;
        m_mac = mac;
        m_lomip = lomip;
        m_bmcip = lomip;
        m_rackid = rackid;
        m_tla = null;
        m_mfg = null;
        m_ethmac = null;
        m_lomfqdn = null;
        try {
	        m_ospip = ospLookupIP(m_mac);
	        m_real_ospip = m_ospip;
	        if (StringUtils.isBlank(m_ospip)) {
	            m_ospip = m_lomip;
	        }
        }catch(Throwable ignore) {}
    }
    
    /**
     * only allow for bmc health check
     * @author lege
     *
     */
    public static class BMCFade implements Serializable {
    	
    	private BMC bmc;
    	
    	private String sku;
    	
    	private Entity metricEntity;
    	
    	public BMCFade(final String rackid, final String assetid, 
                final String mfg, final String mac, final String ethmac,final String healthstatus,final String sku){
    		bmc = new BMC(rackid,assetid,mfg,mac,ethmac,healthstatus);
    		this.sku = sku;
    		metricEntity = new Entity(null, null, assetid);
    		metricEntity.set(StateConstants.RACKID, rackid);
    		metricEntity.set(StateConstants.MANUFACTURER, mfg);
    		metricEntity.set(StateConstants.SKU, sku);
    		metricEntity.set(StateConstants.HEALTHSTATUS, healthstatus);
    		metricEntity.set(StateConstants.HW_MODEL, sku==null?null:sku.split("-")[0]);
    		metricEntity.set("ilomac", mac);
    		metricEntity.set("ethmac", ethmac);
    		metricEntity.set(StateConstants.DATACENTER, bmc.getM_tla()==null?null:bmc.getM_tla().toUpperCase());
    		metricEntity.set("checkTime", DateUtil.format(new Date()));
    	}
    	public void setSpcEndPoint(String spc){
    		bmc.setSpcEndPoint(spc);
    	}

		public BMC getBmc() {
			return bmc;
		}

		public void setLomip(String lomip){
    		bmc.setLomIp(lomip);
    		metricEntity.set(StateConstants.LOMIP, lomip);
    		
    	}
    	public void setLomFqdn(String fqdn){
    		bmc.setLomfqdn(fqdn);
    	}
    	
    	public String getRackid(){
    		return bmc.getM_rackid();
    	}
    	public String getLomIp(){
    		return bmc.getLOMIP();
    	}
    	public String getAssetId(){
    		return bmc.getAssetId();
    	}
    	public String getLomFqdn(){
    		return bmc.getLOMFQDN();
    	}
    	
    	public String getSpcEndpoint(){
    		return bmc.getSpcEndPoint();
    	}
    	
    	public String getTla(){
    		return bmc.getM_tla();
    	}
    	
    	public String getMac(){
    		return bmc.getMAC();
    	}
    	public String getManufactor(){
    		return bmc.getM_mfg();
    	}
    	
    	public String getHealthStatus(){
    		return bmc.getHealth_status();
    	}
    	
    	public String getDHCPServer(){
    		if(StringUtils.isNotBlank(this.getSpcEndpoint())){
    			return this.getSpcEndpoint();
    		}else if(StringUtils.isNotBlank(getTla())){
    			return "spc.vip."+getTla().toLowerCase()+".ebay.com";
    		}
    		return "spc.vip.slc.ebay.com";
    	}
    	
    	public String bmcMacAddressCheck(SSHManager sshManager){
    		return bmc.bmcMacAddressCheck(sshManager,true);
    	}
    	
    	@Deprecated
    	public String bmcSensorCheck(SSHManager sshManager,boolean batch){
    		return bmc.bmcSensorCheck(sshManager, batch);
    	}
    	
    	public String bmcSensorCheck(SSHManager sshManager,boolean batch,String type){
    		return bmc.bmcSensorCheck(sshManager,batch,type);
    	}

    	public String bmcPowerCheck(SSHManager sshManager, boolean batch, PWRCommand sdrCommand){
			return this.bmcPowerCheck(sshManager, batch, sdrCommand,false);
		}

		public String bmcPowerCheck(SSHManager sshManager, boolean batch, PWRCommand sdrCommand,boolean byPassSPC){
    		if(byPassSPC){
				return bmc.bmcPowerCheckByPassSPC(sdrCommand);
			}else{
				return bmc.bmcPowerCheck(sshManager, batch, sdrCommand);
			}
		}
    	
    	public SSHManager getSSHManager(){
    		return bmc.getSSHManager();
    	}
    	
    	public String getSku(){
    		return this.sku;
    	}
    	public Entity getMetricEntity(){
    		return this.metricEntity;
    	}

		public Process openSolActivateSession() {
			return this.getBmc().openSolActivateSession();
		}
	}
    
    /**
     * construct for lom health check,no need to perform dhcp query
     * @param rackid
     * @param assetid
     * @param mfg
     * @param mac
     * @param ethmac
     */
    public BMC(final String rackid, final String assetid, 
            final String mfg, final String mac, final String ethmac,final String healthstatus){
    	m_assetid = assetid;
        m_rackid = rackid;
        m_mfg = mfg == null ? null : mfg.toLowerCase();
        m_mac = mac;
        m_ethmac = ethmac;
        m_tla = StateServerUtil.getRackTLA(m_rackid);
        health_status = healthstatus;
    	
    }
    
   

    public String getAuth() {
        return m_auth;
    }
    public String getETHMAC() {
        return m_ethmac;
    }
    public String getETHMACIP() {
        if (m_noethmacip) {
            return null;
        }
        if (StringUtils.isBlank(m_ethmacip)) {
            m_ethmacip = ospLookupIP(m_ethmac);
            m_noethmacip = StringUtils.isBlank(m_ethmacip);
        }
        return m_ethmacip;
    }
    public String getMAC() {
        return m_mac;
    }
    public String getLOMIP() {
        return m_ospip;
    }
    
    public void setLomIp(String lomIp) {
    		this.m_ospip = lomIp;
    }
    
    public String getAssetId() {
        return m_assetid;
    }
    
    public String getOSPIP() {
    	return m_real_ospip;
    }
    
    public String getAltLOMIP() {
        return m_lomip;
    }
    public String getLOMFQDN() {
        return m_lomfqdn;
    }

    

    public String getSpcEndPoint() {
    	if(null != spcEndpointFuture) {
    		try {
				return spcEndpointFuture.get();
			} catch (InterruptedException | ExecutionException e) {
				LOG.ERROR(this, e, "get spc endpoint error");
			}
    	}
		return spcEndPoint;
	}
    
	public String getM_mfg() {
		return m_mfg;
	}

	
	public String getM_rackid() {
		return m_rackid;
	}


	public void setLomfqdn(String m_lomfqdn) {
		this.m_lomfqdn = m_lomfqdn;
	}

	

	public String getM_tla() {
		return m_tla;
	}
	
	public String getHealth_status() {
		return health_status;
	}

	public void setSpcEndPoint(String spcEndPoint) {
		this.spcEndPoint = spcEndPoint;
	}


	public static final class Counters {
		public static final RollingCounter
		IPMIRequests = RollingCounter.getCounter("IPMI.Requests", "Total IPMI Tool calls", false);
		//IPMIDhcpLocal = RollingCounter.getCounter("IPMI.Dhcp.local", "Local ipmi tool calls - with a valid response(pass/fail)", false),
		//IPMIDhcpSSH = RollingCounter.getCounter("IPMI.Dhcp.SSH", "Remote dhcp ipmitool calls", false);
	}
    
    public String odbLookupBMCIP() {
        try {
            EntityResult aresult = StateServer.getInstance().lomOnAsset(m_assetid, StateServer.SOURCE.DEFAULT);
            if (aresult != null && aresult.getResult() != null) {
                Entity lom = aresult.getSingle();
                if (lom != null) {
                    m_lomip = lom.getName();
                    m_lomfqdn = lom.get(StateConstants.FQDN);
                }
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure looking up LOM on asset: " + m_assetid);
        }

        return null;
    }
    
    // Use the OSP DHCP query to lookup the BMC/LOM IP if not in ODB
    public String ospLookupIP(final String mac) {
        if (StringUtils.isBlank(m_rackid) || StringUtils.isBlank(mac)) {
        	LOG.ERROR(this, "DHCP rackid or the mac is emptry or null");
            return null;
        }
        String ospip = null;
        try {        	
        	int count = 0;
        	while(count<2){
				String jsonstr = DHCPSPCIntegrationService.getInstance().search(this, mac);
				LOG.DEBUG(this, "JSON from DHCP SPC service: " + jsonstr);
				if (!StringUtils.isBlank(jsonstr) && !jsonstr.contains("Cannot find DHCP record for")) {
					JSONObject json = JSONObject.fromObject(jsonstr);
					if (json!=null && json.containsKey("ip")) {
						ospip = json.getString("ip");
						break;
					}else if(json!=null){
						ospip = "";
					}
				}
				count++;
				Thread.sleep(1000);
        	}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to search osp ip(lom ip) for " + m_assetid + ".");
		}
        LOG.DEBUG(this, "[osp ip got from dhcp spc service]: " + ospip);
        if (!StringUtils.isBlank(ospip)) {
        		return ospip;
        }
        
        // Query: http://dhcp.vip.phx.ebay.com/cgi-bin/dhcp.cgi/get_ilom_ip?00:26:6c:ff:83:e3=
        /*
        String dhcpurl = "http://" + BMC.getDHCPServer(m_tla) + "/cgi-bin/dhcp.cgi/get_ilom_ip?" + 
            mac + '=';
        LOG.DEBUG(this, "BMC IP lookup: " + dhcpurl);
        try {
            String dhcpresp = NetworkUtil.perform(dhcpurl, null, NetworkUtil.OpType.GET, 
                null, null, null, null, null, OSP_TIMEOUT, true);
            if (StringUtils.isNotBlank(dhcpresp)) {
                
	            String[] lomlist = StringUtils.split(dhcpresp, '=');
	            // Check for no response or "not_found"
	            if(lomlist.length == 2 && Validator.isIPAddress(lomlist[1].trim())){
	            	ospip = lomlist[1].trim();
	            	return ospip;
	            }
            }
            
        } catch (Exception ex) {
            LOG.ERROR(this, "Failure retrieving LOM IP: " + dhcpurl + 
                " Error: " + 
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()));
        }*/
        // eaz are only enabled in phx and lvs and qa is only enabled in phx, so need more check if no spc found for above regions
//        String tmpospip = searchIPForEAZAndQA(mac);
//        if(StringUtils.isNotBlank(tmpospip)){
//        	ospip = tmpospip;
//        }
        return ospip;
    }
    
    public void ospLookupIPByAssets(List<Entity> assets){
    	List<String> macs = new ArrayList<String>();
    	List<String> ethMacs = new ArrayList<String>();
    	String rackLocation = null;
    	for(Entity asset: assets){
    		rackLocation = asset.get(StateConstants.LOCATIONCODE);
    			macs.add(asset.get(StateConstants.MAC));
    			ethMacs.add(asset.get(StateConstants.ETHMAC));
    		}
    	 Map<String,String> macIPMap = ospLookupIP(macs, Validator.getRack(rackLocation));
    	 Map<String, String> ethIPMap = ospLookupIP(ethMacs, Validator.getRack(rackLocation));
    	 for(Entity asset: assets){
    		 String mac = asset.get(StateConstants.MAC);
    		 if(mac!= null && macIPMap.containsKey(mac)){
    			 asset.set("dhcp_lom_ip", macIPMap.get(mac));
    		 }
    		 String ethMac = asset.get(StateConstants.ETHMAC);
    		 if(ethMac!=null && ethIPMap.containsKey(ethMac)){
    			 asset.set("dhcp_eth_ip", ethIPMap.get(ethMac));
    		 }
    	 }
    
    }
    
    public Map<String,String> ospLookupIP( List<String> macs, String rackId) {
        if (StringUtils.isBlank(rackId) || macs == null || macs.size() == 0) {
        	LOG.ERROR(this, "RackId or the macs list is emptry or null");
            return null;
        }
        Map<String,String> lomIPMap = new HashMap<String,String>();
        Iterator<String> it = macs.iterator();
		while (it.hasNext()) {
			String mac = it.next();
			String jsonstr = null;
			try {
				jsonstr = DHCPSPCIntegrationService.getInstance().search(this, mac);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to search DHCP record for " + mac + ".");
			}
			if (!StringUtils.isBlank(jsonstr)) {
				JSONObject json = null;
				try {
					json = JSONObject.fromObject(jsonstr);
				} catch (Exception e) {
					LOG.ERROR(this, e, "Failed to transform " + jsonstr + " to Json Object.");
				}
				if (json!=null && json.containsKey("ip") && json.containsKey("mac")) {
					String ip = json.getString("ip");
					if (!StringUtils.isBlank(ip)) {
						String formatted = json.getString("mac").toUpperCase();
						LOG.DEBUG(this, "[osp ip from dhcp spc service] " + formatted + " - " + ip);
						lomIPMap.put(formatted, ip);
					}
					it.remove();
				}
			}
		}
        if (macs==null || macs.isEmpty()) {
        		return lomIPMap;
        } else {
        // Query: http://dhcp.vip.phx.ebay.com/cgi-bin/dhcp.cgi/get_ilom_ip?00:26:6c:ff:83:e3=
        //Build the query
        StringBuilder dhcpurl = new StringBuilder();
        
        dhcpurl.append("http://" + BMC.getDHCPServer(StateServerUtil.getRackTLA(m_rackid)) + "/cgi-bin/dhcp.cgi/get_ilom_ip?");
        for(String mac: macs){
        	dhcpurl.append(mac+"&");
        }
        LOG.INFO(this, "BMC IP lookup: " + dhcpurl);
        try {
            String dhcpresp = NetworkUtil.perform(dhcpurl.toString(), null, NetworkUtil.OpType.GET, 
                null, null, null, null, null, OSP_TIMEOUT, true);
            if (StringUtils.isBlank(dhcpresp)) {
                return null;
            }
            
            String[] lomippairs = StringUtils.split(dhcpresp," \n");
             for(String lomip: lomippairs){
            	 String[] arr = StringUtils.split(lomip,"=");
            	 lomIPMap.put(arr[0].toUpperCase(), arr[1]);
             }
            return lomIPMap;
          
        } catch (Exception ex) {
            LOG.ERROR(this, "Failure retrieving LOM IP: " + dhcpurl + 
                " Error: " + 
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()));
        }
        return null;
        }
    }
    
    // Use the OSP DHCP query to get the status for the server
    public String getBMCStatus() {
        if (StringUtils.isBlank(m_rackid) || 
            StringUtils.isBlank(m_mfg) || 
            StringUtils.isBlank(m_ospip)) {
            String fault = "Missing: ";
            if (StringUtils.isBlank(m_rackid)) {
                fault += "rackid ";
            }
            if (StringUtils.isBlank(m_mfg)) {
                fault += "manufacturer ";
            }
            if (StringUtils.isBlank(m_ospip)) {
                fault += "LOM IP ";
            }
            return fault;
        }

        return exec("status", m_ospip, STATUS_TIMEOUT, false);
    }

    private boolean isDHCPOverride() {
        return (!PaasContext.isPaypal() && !StringUtils.isBlank(PaasContext.getProperty("dhcp.override.uri")));
    }

    public static String getDHCPServer(final String tla) {
        if (!StringUtils.isBlank(PaasContext.getProperty("dhcp.override.uri"))) {
            // Override DHCP for QA (Qate) or PayPal
            return PaasContext.getProperty("dhcp.override.uri");
        }
            
        if (StringUtils.isBlank(tla)) {
            return "spc.vip.slc.ebay.com";
        }
        return "spc.vip." + tla + ".ebay.com";
    }
    
    public String bmcLOMUsers() {
		String spcep = null;
		try {
			spcep = this.spcEndpoint().get();
		} catch (InterruptedException | ExecutionException e1) {
			//ignore
		}
		if (StringUtils.isBlank(spcep)) {
			LOG.DEBUG(this, "SPC endpoint not found.");
			LOG.DEBUG(this, "Try to execute command locally.");
			String res = this.bmcLOMUsersInOriginal();
			LOG.DEBUG(this, "[BMC LOM users] result is " + res);
			return res;
		} else {
			LOG.DEBUG(this, "SPC endpoint found.");
			String userresp = null;
			try {
				userresp = this.sshExecUserCmd("list", spcep, m_ospip, STATUS_TIMEOUT, false);
			} catch (Exception e) {
				LOG.ERROR(this, e,"Failed to ssh SPC server.");
				LOG.DEBUG(this, "Try to execute command locally.");
				String res = this.bmcLOMUsersInOriginal();
				LOG.DEBUG(this, "[SPC:BMC LOM users] result is " + res);
				return res;
			}
			if (StringUtils.isBlank(userresp) || (userresp.indexOf('=') < 0)) {
				LOG.DEBUG(this, "[SPC:BMC LOM users] result is " + userresp);
				return userresp;
			}
			int pos = userresp.indexOf('=');
			HashSet<String> uhash = new HashSet<String>();
			for (String user : StringUtils.split(userresp.substring(pos + 1), ',')) {
				uhash.add(user.trim());
			}
			String res = StringUtils.join(uhash, ",");
			LOG.DEBUG(this, "[SPC:BMC LOM users] result is " + res);
			return res;
		}
	}
    /**
     * get overall chassis status
     * @return
     */
    public String bmcChassisStatus(){
    	if(validateBMCModel()){
    		String duser = PaasContext.getProperty("ipmi.username");
			String dpwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
    		String chassisStatusCommand = String.format("ipmitool -I lanplus -N 5  -U %s  -P '%s'  -H %s  chassis status", duser, dpwd ,m_ospip);
    		SSHManager sshManager = getSSHManager();
    		String chassisStatusResponse = sshExec(sshManager,chassisStatusCommand,STATUS_TIMEOUT);
    		LOG.DEBUG(this, "chassis status check command "+chassisStatusCommand);
    		return chassisStatusResponse;
    	}
    	return null;
    }
	
    
    /**
     * check sel log
     * @return
     */
    public String bmcSelCheck(){
    	if(validateBMCModel()){
    		return bmcSelCheck(null, false);
    	}
    	return null;
    }
    
    
    public String bmcSelCheck(SSHManager sshManager,boolean batch){
    	if(null == sshManager){
    		if(!batch){
    			sshManager = getSSHManager();
    		}
    	}
    	String sellogCommand = "";
    	try {
    		String duser = PaasContext.getProperty("ipmi.username");
			String dpwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
    		if(PaasContext.isProduction()){
				sellogCommand = String.format("ipmitool -I lanplus -N 5  -U %s  -P '%s'  -H %s  sel elist", duser,dpwd,m_ospip);
			}else{
				sellogCommand = String.format("ipmitool -I lanplus -N 5  -U %s  -P '%s'  -H %s  sel elist last 100 ", duser,dpwd,m_ospip);
			}
    		String sellogResponse = null;
    		if(!batch){
    			sellogResponse = sshExec(sshManager, sellogCommand, MACCHECK_TIMEOUT);
    		}else{
    			sellogResponse = sshExecWithoutLogout(sshManager, sellogCommand, MACCHECK_TIMEOUT);
    		}
			return sellogResponse;
		} catch (Exception e) {
			//ignore
		}
    	return null;
			
    }
    
    public String bmcSelTimeCheck(SSHManager sshManager,boolean batch){
    	if(null == sshManager){
    		if(!batch){
    			sshManager = getSSHManager();
    		}
    	}
    	String sellogCommand = "";
    	try {
    		String duser = PaasContext.getProperty("ipmi.username");
			String dpwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
			sellogCommand = String.format("ipmitool -I lanplus -N 5  -U %s  -P '%s'  -H %s  sel time get", duser,dpwd,m_ospip);
    		
    		String sellogResponse = null;
    		if(!batch){
    			sellogResponse = sshExec(sshManager, sellogCommand, MACCHECK_TIMEOUT);
    		}else{
    			sellogResponse = sshExecWithoutLogout(sshManager, sellogCommand, MACCHECK_TIMEOUT);
    		}
			return sellogResponse;
		} catch (Exception e) {
			//ignore
		}
    	return null;
    }
    
    
    
    public void bmcSelCleanup(){
    	String command = "sel clear";
    	String res = bmcCommand(command);
    	LOG.INFO(this, "clean sel log result: "+res);
    }
    	
   private String bmcCommand(String command){
		if (validateBMCModel()) {
			String duser = PaasContext.getProperty("ipmi.username");
			String dpwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
			SSHManager sshManager = getSSHManager();
			String bmcCommand = "";
			try {
				bmcCommand = String.format("ipmitool -I lanplus -N 5  -U %s  -P '%s'  -H %s  %s", duser, dpwd, m_ospip,
						command);
				String sellogResponse = sshExec(sshManager, bmcCommand, MACCHECK_TIMEOUT);
				return sellogResponse;

			} catch (Exception e) {
				// ignore
			} finally {
				try {
					sshManager.disconnect();
				} catch (Exception e2) {
					// ignore
				}
			}

		}
	   return null;
   }
	public boolean verifyLomUser() {
		return isIlomStatusPass(cloudmgrStatus()) && isIlomStatusPass(consoleStatus());
	}
	
	/**
	 * 
	 * @param duser
	 * @param dpwd
	 * @param newUser
	 * @param newPwd
	 * @param console
	 * @return
	 */
	/*private boolean createLomUserSendCommand(TaskStatusData task,final String duser, final String dpwd,
            final String newUser, final String newPwd, final boolean console) {
		if(StringUtils.equalsIgnoreCase(m_ospip,"0.0.0.0")) {
			return false;
		}
		SSHManager sshManager = getSSHManager();
		if(null != sshManager){
			String command = "/dhcp/bin/" + PaasContext.getProperty("ilom.user", "ilom_user") + "  -h " + m_ospip
					+ " -hw " + m_mfg + " -u " + duser + " -p '" + dpwd + "' -a create -new_user " + newUser
					+ " -new_password '" + newPwd+"'";
	    	
	    	String dhcpresp = sshExec(sshManager, command, DHCP_TIMEOUT);
	    	if(null != task){
	    		task.updateStatus(JobStatusEnum.EXECUTING, String.format("ssh response of ilom_user creating user %s: %s ", newUser,dhcpresp));
	    	}
			if (isPass(dhcpresp) || isDup(dhcpresp)) {
				// verify new user can now connect
				try {
					Thread.sleep(10000);
				} catch (InterruptedException e) {
				}
				String statusResult = null;
				if(!console){
					statusResult = cloudmgrStatus();
				}else{
					statusResult = consoleStatus();
				}
				if(isIlomStatusPass(statusResult)){
					return true;
				}
			}
		}else{
			LOG.INFO(this, "CONNECT ERROR when creating lom user.");
		}
		if (PaasContext.getBooleanProperty("ipmi.local.enable", true)) {
			LOG.INFO(this, "SSH failed - fall back to local IPMI...");
			String localCommand = "ilom_user_local "+ "  -h " + m_ospip
					+ " -hw " + m_mfg + " -u " + duser + " -p " + dpwd + " -a create -new_user " + newUser
					+ " -new_password " + newPwd;
			String operatinDesc = "ilom_user_local create user "+newUser;
    		if (localIPMIExec(task,localCommand, operatinDesc,DHCP_TIMEOUT, console)){
        		return true;
        	}
    	}
		
		if (PaasContext.getBooleanProperty("bmc.minios.ssh.enable", false)) {
    		if (m_ethmacip == null) {
    			m_ethmacip = ospLookupIP(m_ethmac);
    		}
    		MiniOSIPMITool miniostool = new MiniOSIPMITool(m_ospip, m_ethmacip);
    		if (miniostool.createLomUserfromMinios(duser, dpwd, newUser, newPwd)) {
    			if (newUser.equalsIgnoreCase("cloudmgr")) {
    				String cloudmgrUser =  cloudmgrStatus();
    				if(isIlomStatusPass(cloudmgrUser)){
        				return true;
        			}
    			} else if (newUser.equalsIgnoreCase("console")) {
    				String consoleUser = consoleStatus();
    				if(isIlomStatusPass(consoleUser)){
        				return true;
        			}
    			}
    		}
    	}
		
		return false;
    }*/

    public String bmcLOMUsersInOriginal() {
        if (StringUtils.isBlank(m_rackid) || 
            StringUtils.isBlank(m_mfg) || 
            StringUtils.isBlank(m_ospip)) {
            return null;
        }
        try {
            String userresp = exec("list", m_ospip, STATUS_TIMEOUT, false);
            if (StringUtils.isBlank(userresp) ||
                (userresp.indexOf('=') < 0)) {
                return userresp;
            }
            int pos = userresp.indexOf('=');
            HashSet<String> uhash = new HashSet<String>();
            for (String user : StringUtils.split(userresp.substring(pos+1), ',')) {
                uhash.add(user.trim());
            }
            return StringUtils.join(uhash, ",");
        } catch (Exception e) {
            //ignore: information only call
        }
        return null;
    }

    public boolean bmcLOMReset() {
        if(!validateBMCModel()){
        	return false;
        }
        // Cold reset of BMC
        if (isPass(exec("bmc_reset", m_ospip, SSH_TIMEOUT, false))) {
            return true;
        }
        return false;
    }
    public boolean bmcPXEBoot() {
    	if(!validateBMCModel()){
        	return false;
        }
        String status = exec("pxe", m_ospip, PXE_TIMEOUT, false);
        LOG.INFO(this, "pxe result for asset "+getAssetId()+" : "+status);
        if (isPass(status)) {
            return true;
        }

        try {
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            //ignore
        }
        // Cold reset of BMC to possibly fix PXE issues 
        if (isFailed(status)) {
            exec("bmc_reset", m_ospip, SSH_TIMEOUT, false);
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                //ignore
            }

            status = exec("pxe", m_ospip, PXE_TIMEOUT, false);
            if (isPass(status)) {
                return true;
            }
        }

        LOG.WARN(this, "PXE boot of: " + m_ospip + " on " + 
            m_assetid + " failed: " + status);
        return false;
    }
    public boolean bmcReboot() {
    	if(!validateBMCModel()){
        	return false;
        }
        if (isPass(exec("reboot", m_ospip, SSH_TIMEOUT, false))) {
            return true;
        }
        return false;
    }
    public boolean bmcInfo() {
    	if(!validateBMCModel()){
        	return false;
        }
        if (isPass(exec("info", m_ospip, SSH_TIMEOUT, false))) {
            return true;
        }
        return false;
    }
    public boolean bmcBiosBoot() {
    	if(!validateBMCModel()){
        	return false;
        }
        if (isPass(exec("bios", m_ospip, PXE_TIMEOUT, false))) {
            return true;
        }
        return false;
    }
    public boolean bmcPowerCycle() {
    	if(!validateBMCModel()){
        	return false;
        }
        if (isPass(exec("cycle", m_ospip, SSH_TIMEOUT, false))) {
            return true;
        }
        return false;
    }
    public boolean bmcPowerOn() {
    	if(!validateBMCModel()){
        	return false;
        }
        if (isPass(exec("on", m_ospip, SSH_TIMEOUT, false))) {
            return true;
        }
        return false;
    }
    public boolean bmcPowerOff() {
    	if(!validateBMCModel()){
        	return false;
        }
        if (isPass(exec("off", m_ospip, SSH_TIMEOUT, false))) {
            return true;
        }
        return false;
    }
    public boolean bmcPowerReset() {
        // Hard reset of power
    	if(!validateBMCModel()){
        	return false;
        }
        if (isPass(exec("reset", m_ospip, RESET_TIMEOUT, false))) {
            return true;
        }
        return false;
    }
    /**
     * send raw command before proceed ipmi operation, especially for DCS7200I of dell assets when pxe
     */
    public boolean bmcRawCommand(){
    	if(!validateBMCModel()){
    		return false;
    	}
    	SSHManager sshManager = getSSHManager();
    	if(null == sshManager || !sshManager.isConnected()){
    		LOG.ERROR(this, "CONNECT ERROR when send raw command");
    		return false;
    	}
    	String duser = PaasContext.getProperty("ipmi.username");
		String dpwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
    	String command = "ipmitool  -I lanplus -H "+m_ospip+ " -U "+ duser +" -P '"+dpwd+ "' raw 0x00 0x08 0x03 0x08";
    	SSHResponse sResponse = sshManager.sendCommand(command, RESET_TIMEOUT);
    	if(null == sResponse){
    		LOG.ERROR(this, "send raw command error for asset "+getAssetId());
    		return false;
    	}else{
    		if(sResponse.getExitStatus() == 0){
    			LOG.DEBUG(this, "raw command sent successfully");
    			return true;
    		}else{
    			LOG.DEBUG(this, "fail to send raw command");
    			return false;
    		}
    	}
    }
    
    /**
     * directly use ipmi command to  check the real mac address tied up with lomip 
     * @return default to be original mac to keep compatible.
     */

	public String bmcMacAddressCheck(SSHManager ssh, boolean batch) {

		String[] channels = { "1", "2" };

		String duser = "";
		String dpwd = "";
		String matchedMac = "";
		SSHManager sshManager = ssh;
		try {
			if (!batch) {
				sshManager = getSSHManager();
			}
			if (null == sshManager || !sshManager.isConnected()) {
				LOG.INFO(this, "not sshable,directly return");
				return "CONNECT ERROR";
			}

			for (int i = 0; i < channels.length; i++) {
				String command = "ipmitool -I lanplus -N 5 -H " + m_ospip + " lan print ";
				try {
					command += channels[i] + " ";

					// default use cloudmgr
					duser = PaasContext.getProperty("ipmi.username");
					dpwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
					String result = sshExecWithoutLogout(sshManager,
							command + "-U " + duser + " -P '" + dpwd + "' | grep -i 'Mac Address'", MACCHECK_TIMEOUT);
					LOG.DEBUG(this, "bmc mac address match use cloudmgr on channel " + channels[i] + " for lomip:"
							+ m_ospip + ",reponse:" + result);
					if (StringUtils.containsIgnoreCase(result, "MAC Address")) {
						matchedMac = result.substring(result.indexOf(":") + 1).trim();
						return matchedMac;
					}
				} catch (Exception e) {
					LOG.ERROR(this, "matched mac address(" + m_mac + "), error:" + e.getMessage());

				}

			}

		} catch (Exception e) {
			LOG.ERROR(this, "Connection error when try to match mac address(" + m_mac + ")," + e.getMessage());
			return e.getMessage();
		}

		return matchedMac;

	}
	
	/**
	 * perform bmc sensor data collection,such as psu,temperature,voltage,etc
	 * @param ssh
	 * @param batch
	 * @return
	 */
	@Deprecated
	public String bmcSensorCheck(SSHManager ssh, boolean batch){
		
		try {
			SSHManager sshManager = ssh;
			if(!batch){
				if(null == sshManager){
					sshManager = getSSHManager();
				}
			}
			if (null == sshManager || !sshManager.isConnected()) {
				LOG.DEBUG(this, "not sshable,directly return");
				return LOMRESPONSE.CONNERROR.toString();
			}
			String command = "ipmitool -I lanplus -N 5 -H "+m_ospip +" sdr list ";
			String duser = PaasContext.getProperty("ipmi.username");
			String dpwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
			String sensorResponse = null;
			if(!batch){
				sensorResponse = sshExec(sshManager, command+"-U "+duser+" -P '"+dpwd+"'", SENSORCHECK_TIMEOUT);
			}else{
				sensorResponse = sshExecWithoutLogout(sshManager, command+"-U "+duser+" -P '"+dpwd+"'", SENSORCHECK_TIMEOUT);
			}
			
			LOG.DEBUG(this, "sensor check response is :\n "+sensorResponse);
			if(StringUtils.equalsIgnoreCase(sensorResponse, LOMRESPONSE.RESPONSE_WITHOUT_CONTENT.toString())){
				LOG.DEBUG(this, "use provision user to do sensor check");
				duser = PaasContext.getProperty("ipmi.post.provision.username");
				dpwd = PaasContext.getProperty("ipmi.post.provision.password");
				if(!batch){
					sensorResponse = sshExec(sshManager, command+"-U "+duser+" -P "+dpwd, SENSORCHECK_TIMEOUT);
				}else{
					sensorResponse = sshExecWithoutLogout(sshManager, command+"-U "+duser+" -P "+dpwd, SENSORCHECK_TIMEOUT);
				}
			}
			return sensorResponse;
		} catch (Exception e) {
			LOG.ERROR(this, "sensor check failure,"+e.getMessage());
			return null;
		}
	}
	/**
	 * 
	 * @param ssh
	 * @param batch
	 * @return
	 */
	public String bmcSensorCheck(SSHManager ssh, boolean batch,String type){
		try {
			SSHManager sshManager = ssh;
			if(!batch){
				if(null == sshManager){
					sshManager = getSSHManager();
				}
			}
			if (null == sshManager || !sshManager.isConnected()) {
				LOG.DEBUG(this, "not sshable,directly return");
				return LOMRESPONSE.CONNERROR.toString();
			}
			String command = "ipmitool -I lanplus -N 5 -H "+m_ospip +" sdr type "+type;
			LOG.DEBUG(this, "sensor check command "+command);
			String duser = PaasContext.getProperty("ipmi.username");
			String dpwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
			String sensorResponse = null;
			sensorResponse = sshExecWithoutLogout(sshManager, command+" -U "+duser+"  -P '"+dpwd+"'", SENSORCHECK_TIMEOUT);
			LOG.DEBUG(this, "sensor check response is :\n "+sensorResponse);
			return sensorResponse;
		} catch (Exception e) {
			LOG.ERROR(this, "sensor check failure,"+e.getMessage());
			return null;
		}
	}

	/**
	 * @param ssh
	 * @param batch true if is a batch operation
	 * @param sdrCommand possible values are : ""
	 * */
	public String bmcPowerCheck(SSHManager ssh, boolean batch, PWRCommand sdrCommand){
		try {
			SSHManager sshManager = ssh;
			if(!batch){
				if(null == sshManager){
					sshManager = getSSHManager();
				}
			}
			if (null == sshManager || !sshManager.isConnected()) {
				LOG.DEBUG(this, "not sshable,directly return");
				return LOMRESPONSE.CONNERROR.toString();
			}
			String command = "ipmitool -I lanplus -N 5 -H "+m_ospip +" "+sdrCommand.getCommand();
			LOG.DEBUG(this, "power check command "+command);
			String duser = PaasContext.getProperty("ipmi.username");
			String dpwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
			String sensorResponse = null;
			sensorResponse = sshExecWithoutLogout(sshManager, command+" -U "+duser+"  -P '"+dpwd+"'", SENSORCHECK_TIMEOUT);
			LOG.DEBUG(this, "power check response is :\n "+sensorResponse);
			return sensorResponse;
		} catch (Exception e) {
			LOG.ERROR(this, "power check failure,"+e.getMessage());
			return null;
		}
	}

	/*
	* use local installed ipmi tool to check power consumption of an given asset*/
	public String bmcPowerCheckByPassSPC(PWRCommand sdrCommand){
		String command = "ipmitool -I lanplus -N 5 "+
				" -U " + PaasContext.getProperty("ipmi.username") +
				" -P '" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip)+"'"+
				" -H "+m_ospip +" "+sdrCommand.getCommand();
		String response = IPMITool.solExec(command,SSH_TIMEOUT);
		return response;
	}

	public Process openSolActivateSession() {
		return IPMITool.openSolActivateSession(this.m_ospip);

	}

	public String execIpmiCommand(String command){
		command = "ipmitool -I lanplus -N 5 "+
				" -U " + PaasContext.getProperty("ipmi.username") +
				" -P '" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip)+"'"+
				" -H "+m_ospip +" "+command;
		String response = IPMITool.solExec(command,SSH_TIMEOUT);
		return response;
	}

	public String execIpmiCommandBySPC(SSHManager sshManager, String command){
		command = "ipmitool -I lanplus -N 5 "+
				" -U " + PaasContext.getProperty("ipmi.username") +
				" -P '" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip)+"'"+
				" -H "+m_ospip +" "+command;
		String response = sshExecWithoutLogout(sshManager, command,SSH_TIMEOUT);
		return response;
	}


    /**
     * You can pass empty task. This is just to get more logs visible at task level. 
     */
    /*public boolean createLomUser(TaskStatusData task) {
    	boolean cloudmgr = false;
    	boolean console = false;
    	boolean cloudmgrStatusReponse = true;
    	boolean consoleStatusResponse = true;
       
    	if(!validateBMCModel()){
    		if(task != null){
            	task.updateStatus(JobStatusEnum.ERROR, "Malformed BMC Tools request, missing mac/lomip");
            }
    		return false;
    	}
        
        String cloudmgrresponse = cloudmgrStatus();
        if(task != null){
        	task.updateStatus(JobStatusEnum.EXECUTING, "ssh response of ilom_control script check whether user cloudmgr enabled : "+cloudmgrresponse);
        }
        if(isLomIssue(cloudmgrresponse)){
        	cloudmgrStatusReponse = false;
        	if(task != null){
            	task.updateStatus(JobStatusEnum.EXECUTING, "response indicate to be bmc issue, not able to create user cloudmgr.");
            }
        }else if (isPasswordFail(cloudmgrresponse)) {
        	if(task != null){
            	task.updateStatus(JobStatusEnum.EXECUTING, "Cloudmgr user already exists updating password");
            }
        	updateLomUserCommand(task,DHCPUSERS.CLOUDMGR);
        	delayExecutingCommand();
        	if (isIlomStatusPass(cloudmgrStatus())) {
        		if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Cloudmgr user succesfully enabled.");
                }
                cloudmgr = true;
            } else {
            	if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Cloudmgr user check failed after updating password.");
                }
            }
        } else if (isIlomStatusPass(cloudmgrresponse)) {
        	if(task != null){
            	task.updateStatus(JobStatusEnum.EXECUTING, "Cloudmgr user already enabled.");
            }
        	cloudmgr = true;
        }
        
        try {
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            //ignore
        }
        
        String consoleresponse = consoleStatus();
        if(task != null){
        	task.updateStatus(JobStatusEnum.EXECUTING, "ssh response of ilom_control script check whether user console enabled : "+consoleresponse);
        }
        if(isLomIssue(consoleresponse)){
        	consoleStatusResponse = false;
        	if(task != null){
            	task.updateStatus(JobStatusEnum.EXECUTING, "response indicate to be bmc issue, not able to create user console.");
            }
        }else if (isPasswordFail(consoleresponse)) {
        	if(task != null){
            	task.updateStatus(JobStatusEnum.EXECUTING, "Console user already exists updating password.");
            }
        	updateLomUserCommand(task,DHCPUSERS.CONSOLE); 
        	delayExecutingCommand();
        	if (isIlomStatusPass(consoleStatus())) {
        		if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Console user succesfully enabled.");
                }
                console = true;
            } else {
            	if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Console user check failed after updating password.");
                }
            }
        } else if (isIlomStatusPass(consoleresponse)) {
        	if(task != null){
            	task.updateStatus(JobStatusEnum.EXECUTING, "Console user already enabled.");
            }
            console = true;
        } 
        
        if (cloudmgr&&console) {
        	if(task != null){
            	task.updateStatus(JobStatusEnum.EXECUTING, "Cloudmgr and Console users enabled.");
            }
        	disableDefaultBMCCredentials(task);
        	return true;
        }
        if(!consoleStatusResponse && !cloudmgrStatusReponse){
        	String response = this.exeCommonIPMICommand("power status", 15, 2);
            if(StringUtils.containsIgnoreCase(response,"power is o")){
            	String newUser = PaasContext.getProperty("ipmi.console.username");
                String newPwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username"), m_ospip);                 
            	response = this.exeCommonIPMICommand("power status", 15, 2, newUser, newPwd);
                if(StringUtils.containsIgnoreCase(response,"power is o")){
                	if(task != null){
                    	task.updateStatus(JobStatusEnum.EXECUTING, "ipmi check passed.");
                    }
                	try{
                		disableDefaultBMCCredentials(task);
                	}catch(Exception ignore){}
                	return true;
                }                
            }
        	
            
        	if(task != null){
        		task.updateStatus(JobStatusEnum.EXECUTING, "no response of lom user check indicates lom issue, just fixed NodeLom CMS Model");
        	}
        	return false;
        }
        int tries = 0;
        do {
        	if (tries == 1) {
        		boolean reset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(this, BMCOperation.BMCRESET));
        		if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "BMC reset status on " + m_mac + " : " + reset);
                }
        		LOG.DEBUG(this, "BMC reset status on " + m_mac + " : " + reset);
        		long currentTime = System.currentTimeMillis()/1000;
        		String status = null;
        		while(System.currentTimeMillis()/1000 - currentTime < BMC_WAKEUP_TIMEOUT ){
        			status = BMCSPCIntegrationService.getInstance().bmcApi(this, BMCOperation.BMCSTATUS);
        			if(isPass(status) || isIlomStatusPass(status)){
        				break;
        			}
        			try {
						Thread.sleep(10000);
					} catch (InterruptedException e) {}
        		}
        		if(task != null){
        			task.updateStatus(JobStatusEnum.EXECUTING, "bmc status check result :"+status);
        		}
        	}
            tries++;
            
            // if not, add new user
            String newUser = PaasContext.getProperty("ipmi.username");
            String newPwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
            String duser = "";
            String dpwd = "";
            if (PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username") != null) {
                duser = PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username");
                dpwd = PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".password");
            } else {
                duser = PaasContext.getProperty("ipmi.factory.hp.username");
                dpwd = PaasContext.getProperty("ipmi.factory.hp.password");
            }
            
            
            if (!cloudmgr) {
            	if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Creating cloudmgr user.");
                }
                cloudmgr = createLomUserSendCommand(task,duser, dpwd, newUser, newPwd, false);
                if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Cloudmgr user creation with factory credentials "+(cloudmgr?"succeeded.":"failed."));
                }
            }
            
            if (!console) {
                newUser = PaasContext.getProperty("ipmi.console.username");
                newPwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username"), m_ospip); 
                if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Creating console user.");
                }
                console = createLomUserSendCommand(task,duser, dpwd, newUser, newPwd, true);
                if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Console user creation with factory credentials "+(console?"succeeded.":"failed."));
                }
            }
            
            //retry with post provision credentials
            if (!console || !cloudmgr) {
                duser = PaasContext.getProperty("ipmi.post.provision.username");
                dpwd = PaasContext.getProperty("ipmi.post.provision.password"); 
            }
            
            try {
            	if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Sleeping 10 seconds before using post provision credentials.");
                }
                Thread.sleep(1000*10);
            } catch (InterruptedException e) {
                //ignore
            }
            
            if (!cloudmgr) {
            	newUser = PaasContext.getProperty("ipmi.username");
                newPwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
                if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Creating cloudmgr user with post provision credentials.");
                }
                cloudmgr = createLomUserSendCommand(task,duser, dpwd, newUser, newPwd, false);
                
                if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Cloudmgr user creation with post provision credentials "+(cloudmgr?"succeeded.":"failed."));
                }
            }
            if (!console) {
                newUser = PaasContext.getProperty("ipmi.console.username");
                newPwd = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username"), m_ospip); 
                if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Creating console user with post provision credentials.");
                }
                console = createLomUserSendCommand(task,duser, dpwd, newUser, newPwd, true);
                if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Console user creation with post provision credentials "+(console?"succeeded.":"failed."));
                }
            }
            
            //if both the users are created successfully stop and return the result
            if ((console&&cloudmgr)) {
            	if(task != null){
                	task.updateStatus(JobStatusEnum.EXECUTING, "Cloud and Console users enabled with post provision credentials.");
                }
                return console&&cloudmgr;
            }
        } while (tries <= RETRIES );
        
        if(console && cloudmgr){
        	disableDefaultBMCCredentials(task);
        }
        
       return console&&cloudmgr;
    }*/
    
    
//    public Map<String,String> getDhcpScope(List<String> subnets){
//    	if (StringUtils.isBlank(m_tla) || subnets == null || subnets.size() == 0) {
//        	LOG.ERROR(this, "subnet list is emptry or null");
//            return null;
//        }
//
//        try {
//
//	    	Map<String, String> subnetScopeMap = new HashMap<String, String>();
//
//			for (String subnet : subnets) {
//				String scope = DHCPSPCIntegrationService.getInstance().searchDHCPScope(this, subnet);
//				if (subnetScopeMap.containsKey(subnet)) {
//					String scopes = subnetScopeMap.get(subnet);
//					scopes += "," + scope;
//					subnetScopeMap.put(subnet, scopes);
//				} else {
//					subnetScopeMap.put(subnet, scope);
//				}
//
//			}
//			return subnetScopeMap;
//		} catch (Exception e) {
//			LOG.ERROR(this, "switch response is null");
//		}
//		return null;
//    }
    public Map<String, String> getDhcpScope(List<String> subnets) {
    	if (StringUtils.isBlank(m_tla) || subnets == null || subnets.size() == 0) {
            LOG.ERROR(this, "subnet list is empty or null");
            return null;
    	}

    	try {
            Map<String, String> subnetScopeMap = new ConcurrentHashMap<>();
            int numThreads = PaasContext.getIntProperty("dhcp.scope.numThreads", 50);
            ExecutorService executor = PaasContext.newFixedThreadPool(numThreads, 300000);

            try {
                for (String subnet : subnets) {
                    Runnable worker = new BuildDhcpScope(subnet, subnetScopeMap);
                    executor.execute(worker);
                }
                executor.shutdown();

                try {
                    long startTime = System.currentTimeMillis();
                    executor.awaitTermination(15, TimeUnit.SECONDS);
                    long endTime = System.currentTimeMillis();
                    LOG.INFO(this, "Completed getDhcpScope execution in " + (endTime - startTime) + " ms");
                } catch (Exception ie) {
                    LOG.DEBUG(this, "Error occurred while getting DHCP scopes");
                }
            } finally {
                executor.shutdownNow();
            }

            return subnetScopeMap;
    	} catch (Exception e) {
            LOG.ERROR(this, "switch response is null");
    	}
    	return null;
    }

    class BuildDhcpScope implements Runnable {
    	private final String m_subnet;
    	private final Map<String, String> m_scopeMap;

    	public BuildDhcpScope(final String subnet, final Map<String, String> scopeMap) {
            m_subnet = subnet;
            m_scopeMap = scopeMap;
    	}

    	@Override
    	public void run() {
            buildScope(m_subnet, m_scopeMap);
    	}
    }

    private void buildScope(String subnet, Map<String, String> scopeMap) {
    	try {
            String scope = DHCPSPCIntegrationService.getInstance().searchDHCPScope(this, subnet);

            if (scope != null) {
                if (scopeMap.containsKey(subnet)) {
                    String scopes = scopeMap.get(subnet);
                    scopes += "," + scope;
                    scopeMap.put(subnet, scopes);
                } else {
                    scopeMap.put(subnet, scope);
                }
            }
    	} catch (Exception e) {
            LOG.ERROR(this, "Failed to get DHCP scope for subnet: " + subnet + " - " + e.getMessage());
    	}
    }
    
    private String performhttp(String uri) {
		try {
			String response = NetworkUtil.perform(uri, null, NetworkUtil.OpType.GET, null, null, null, null, null,
					CONNECT_TIMEOUT, true);
			LOG.DEBUG(this, "Result of " + uri + " is " + response + ".");
			return response;
		} catch (Exception e) {
			LOG.ERROR(this, "http api " + uri + " is failed.");
		}
		return null;
	}

    public boolean createDHCP(final String hostname) {
        // Create a DHCP record for the LOM IP
    	if(!validateBMCModel()){
        	return false;
        }
        String command = "sudo /dhcp/bin/add_dhcp_rec -m " + m_mac +
            " -h " + hostname + " -ip " + m_ospip + " -os ilom";
        SSHManager sshManager = getSSHManager();
        if(null == sshManager){
        	LOG.INFO(this, "CONNECT ERROR when creating dhcp");
        	return false;
        }
        String dhcpresp = sshExec(sshManager, command, DHCP_TIMEOUT);
        
        if (isPass(dhcpresp) || isDup(dhcpresp)) {
            return true;
        }
        LOG.WARN(this, "Failure creating DHCP: " + dhcpresp);
        return false;
    }
    
    public boolean detectIpHelperIssue(String mac) {
    	try {
	    	String vlan = null;
			Entity vlanEntity = StateServer.getInstance().getvLanFromInterface(mac, 
	                SOURCE.DEFAULT);
	    	if(vlanEntity!=null && StringUtils.isNotBlank(vlanEntity.getName())){
	    		vlan = vlanEntity.getName();
	    		if(vlan!=null && vlan.contains(":")){
					vlan = vlan.substring(0, vlan.indexOf(":"));
				}
	    	}
    	
	    	String url = PaasContext.getProperty("iphelper.rest.uri", "https://api.nla.vip.ebay.com/v1/nos/iphelper");
	    	url+=("?device="+URLEncoder.encode(vlan, "UTF-8"));
	    	String resp = performhttp(url);
	    	JSONObject json = JSONObject.fromObject(resp);
	    	if (json.containsKey("success") && json.getBoolean("success")) {
	        	JSONObject result = json.getJSONObject("result");
	        	String iphelpers = result.getString("ip_helpers");    
	        	String dhcpEndPoint = SPCCommonService.spcEndPointByMacAddressOfAsset(m_assetid, mac, "dhcp_fqdn");
	        	String dhcpIP = dhcpEndPoint;
	        	if(StringUtils.contains(dhcpIP, "://")) {
	        		dhcpIP = dhcpIP.substring(dhcpIP.indexOf("://")+3);
	        		if(StringUtils.contains(dhcpIP, ":")) {
	        			dhcpIP = dhcpIP.substring(0,dhcpIP.indexOf(":"));
	        		}
	        		if(Validator.isFQDN(dhcpIP)) {
	        			dhcpIP = StateServer.getInstance().getDnsIPFromFQDN(dhcpIP);
	        		}
	        	}
	        	if(!StringUtils.containsIgnoreCase(dhcpEndPoint, "eaz") && Validator.isIPAddress(dhcpIP) && !StringUtils.containsIgnoreCase(iphelpers, dhcpIP)) {
	        		return true;
	        	}
	        	
	        }
	        
    	}catch(Exception e) {
    		LOG.ERROR(this, "failed to get iphelper info from api :"+e.getMessage());

    	}
    	return false;
    }
    
    public String detectDHCPIssue() {
    	
    	if(detectIpHelperIssue(m_mac)) {
    		return "DHCP IP helper config issue detected for server "+m_assetid+" with mac "+m_mac;
    	};
    	
    	SSHManager sshManager = null;
    	try{    		
    		String command = "grep \""+m_mac.toLowerCase()+"\" /var/log/dhcp.log";
    		String dhcpresp = null;
	        sshManager = getSSHManager();	        
	        if(null == sshManager){
	        	LOG.INFO(this, "SSH CONNECT ERROR when querying dhcp log for mac "+m_mac);
	        	dhcpresp = checkDHCPLog(m_assetid, m_mac);
	        	if(dhcpresp==null) {
		        	return null;
		        }
	        }else {
	        	dhcpresp = sshExec(sshManager, command, DHCP_TIMEOUT);
	        }	        
	        
	        if (StringUtils.contains(dhcpresp, "DHCPDISCOVER")) {
	        	if(StringUtils.containsIgnoreCase(dhcpresp, "10.0.0.0/8: no free leases")) {
	        		return "DHCP in wrong subnet for server "+m_assetid+" with mac "+m_mac;
	        	}else if (!StringUtils.contains(dhcpresp, "DHCPOFFER")) {
	                return "DHCP IP exhausted for server "+m_assetid+" with mac "+m_mac;
	            }else if(!StringUtils.contains(dhcpresp, "DHCPREQUEST")){
	            	return "DHCP offer not reachable to server "+m_assetid+" with mac "+m_mac;
	            }
	        }else{
	        	return "DHCP discover not received from server "+m_assetid+" with mac "+m_mac;
	        }
        
    	}catch(Exception e){
    		LOG.WARN(this, "Failure querying DHCP log: " + e.getMessage());
    	}finally{
    		if(sshManager!=null){
    			sshManager.disconnect();
    		}
    	}
        return null;
    }
    
    
    public static String checkDHCPLog(String assetId, String mac) {
    	String result = "";
    	try {
    		String spcEndPoint = SPCCommonService.spcEndPointByMacAddressOfAsset(assetId, mac, "spc_fqdn");
			String log = BMCSmartProxy.getInstance().getDhcpLog(spcEndPoint);
			
			if(StringUtils.isNotBlank(log)) {
				Scanner scanner = null;
				try {
				     scanner = new Scanner(log);				    
				    while (scanner.hasNextLine()) {
				        String line = scanner.nextLine();						        
				        if(StringUtils.containsIgnoreCase(line, mac)) { 
				            result+=(line+"\n");				            
				        }
				    }
				} catch(Exception ignore) {}
				finally {
					if(scanner!=null) {
						scanner.close();
					}
				}
			}else {
				return null;
			}
			
		} catch (Exception e) {
			LOG.ERROR(BMC.class, "failed to get dhcp log from http");
		}    	
    	return result;
    }
    
    
    public String detectDHCPIssueByEth0Mac() {
    	
    	if(detectIpHelperIssue(m_ethmac)) {
    		return "DHCP IP helper config issue detected for server "+m_assetid+" with mac "+m_ethmac;
    	};
    	
    	SSHManager sshManager = null;
    	try{
    		String dhcpresp = null;
	        String command = "grep \""+m_ethmac.toLowerCase()+"\" /var/log/dhcp.log";
	        sshManager = getSSHManagerByAssetMac(m_assetid, m_ethmac);
	        if(null == sshManager){
	        	LOG.INFO(this, "SSH CONNECT ERROR when querying dhcp log for mac "+m_ethmac);
	        	dhcpresp = checkDHCPLog(m_assetid, m_ethmac);
	        	if(dhcpresp==null) {
		        	return null;
		        }
	        }else {
	        	dhcpresp = sshExec(sshManager, command, DHCP_TIMEOUT);
	        }
	        
	        if (StringUtils.contains(dhcpresp, "DHCPDISCOVER")) {
	        	if (!StringUtils.contains(dhcpresp, "DHCPOFFER")) {
	                return "DHCP IP exhausted for server "+m_assetid+" with mac "+m_ethmac;
	            }else if(!StringUtils.contains(dhcpresp, "DHCPREQUEST")){
	            	return "DHCP offer not reachable to server "+m_assetid+" with mac "+m_ethmac;
	            }
	        }else{
	        	return "DHCP discover not received from server "+m_assetid+" with mac "+m_ethmac;
	        }
        
    	}catch(Exception e){
    		LOG.WARN(this, "Failure querying DHCP log: " + e.getMessage());
    	}finally{
    		if(sshManager!=null){
    			sshManager.disconnect();
    		}
    	}
        return null;
    }

    public boolean removeDHCP(final String hostname) {
        // Remove a DHCP record for the LOM IP
    	if(!validateBMCModel()){
        	return false;
        }
        String command = "sudo /dhcp/bin/remove_dhcp_rec -m " + m_mac +
                " -h " + hostname + " -os ilom";
        SSHManager ssh = getSSHManager();
        if(null == ssh){
        	LOG.INFO(this, "CONNECT ERROR when removing dhcp");
        	return false;
        }
        String dhcpresp = sshExec(ssh, command, DHCP_TIMEOUT);
        if (isPass(dhcpresp) || isNotFound(dhcpresp) || isWrongType(dhcpresp)) {
            LOG.DEBUG(this, "removeDHCP for hostname " + hostname + " and response " + dhcpresp);
        }
        
        String commandbyhostname = "sudo /dhcp/bin/remove_dhcp_rec -h " + hostname + " -os ilom";
        
        String dhcprespbyhostname = sshExec(ssh,commandbyhostname, DHCP_TIMEOUT);
        if (isPass(dhcprespbyhostname) || isNotFound(dhcprespbyhostname)) {
            return true;
        }
        LOG.WARN(this, "Failure removing DHCP: " + dhcpresp);
        return false;
    }
    
    
    public static synchronized String getLatestMiniOSPassword(int retry){      	
    	if(PaasContext.isDev()) {    		
    		return PaasContext.getProperty("minios.password");   		
    	}
    	String lastPassword = (String)CacheManager.getInstance().get("minios.password");    	
    	if(lastPassword!=null) {
    		LOG.DEBUG(BMC.class, "getLatestMiniOSPassword>>> latest password returned in cache is "+lastPassword);
    		return lastPassword;    		
    	}
    	
    	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

    	
    	String resp = null;
    	String result = null;
		if(retry<=0){
			retry = 1;
		}    		
		while(retry>0){
			retry --;
			String cmd = "rm -rf "+appWorkPath+"/minios_access";
			String cloneResp = IPMITool.execIgnoreDir(cmd, 10);
			cmd = "git clone --progress https://_reparo_readonly:"+GITLAB_PWD+"@git.vip.ebay.com/os-provisioning/minios_access "+appWorkPath+"/minios_access";
			cloneResp = IPMITool.execIgnoreDir(cmd, 15);
			LOG.DEBUG(BMC.class, "getLatestMiniOSPassword>>> cloneResp for is "+cloneResp);
			if (StringUtils.containsIgnoreCase(cloneResp, "done.")) {
				resp = IPMITool.execIgnoreDir("cat "+appWorkPath+"/minios_access/root", 10);
				LOG.DEBUG(BMC.class, "getLatestMiniOSPassword>>> resp is "+resp);
				resp = StringUtils.substringBefore(resp, "\n");
				if(StringUtils.isNotBlank(resp) && !StringUtils.containsIgnoreCase(resp, "No such file") && !StringUtils.containsIgnoreCase(resp, "ERROR:")) {
					resp = resp.trim().replace("\n", "").replace("\r", "");
					resp = StringUtils.substringBefore(resp, " | ").trim();
					if(StringUtils.isNotBlank(resp)) {
						result = resp;
						try {
	    					CacheManager.getInstance().set("minios.password", result, 1800);    											
	    					LOG.INFO(BMC.class, "getLatestMiniOSPassword>>> put in cache latest password is "+result);
	    				}catch(Exception ignore) {}
						break;
					}
				}								
			}
		}
		return result;
	}
    
    
    public static synchronized String getLatestIPMIPassword(String username, int retry){
    	if(PaasContext.isDev()) {
        	if(StringUtils.equalsIgnoreCase(username, PaasContext.getProperty("ipmi.username")) || StringUtils.equalsIgnoreCase(username, "sddz")){
	    		return PaasContext.getProperty("ipmi.password.dev");
			}else {
				return PaasContext.getProperty("ipmi.password");
			}
    	}
    	String lastPassword = (String)CacheManager.getInstance().get("ipmi.username."+username);    	
    	if(StringUtils.isNotBlank(lastPassword)) {
    		LOG.DEBUG(BMC.class, "getLatestIPMIPassword>>> latest password returned for "+username+" is "+lastPassword);
    		return lastPassword;    		
    	}
    	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

    	String resp = null;
		if(retry<=0){
			retry = 1;
		}    		
		while(retry>0){
			retry --;
			String cmd = "rm -rf "+appWorkPath+"/bmc";
			String cloneResp = IPMITool.execIgnoreDir(cmd, 10);
			cmd = "git clone --progress https://_reparo_readonly:"+GITLAB_PWD+"@git.vip.ebay.com/os-provisioning/bmc "+appWorkPath+"/bmc";
			if (PaasContext.isStaging()){
				cmd = "git clone https://_reparo_readonly:"+GITLAB_PWD+"@git.vip.ebay.com/os-provisioning/bmc "+appWorkPath+"/bmc";
			}
			cloneResp = IPMITool.execIgnoreDir(cmd, 15);
			LOG.DEBUG(BMC.class, "getLatestIPMIPassword>>> cloneResp for is "+cloneResp);
			boolean success = StringUtils.containsIgnoreCase(cloneResp, "done.");
			if (!success && PaasContext.isStaging()){
				String cmd2 = "ls "+appWorkPath+"/bmc/cloudmgr";
				String resp2 = IPMITool.execIgnoreDir(cmd2, 10);
				if(StringUtils.isNotBlank(resp2) && !StringUtils.containsIgnoreCase(resp2, "No such file") && !StringUtils.containsIgnoreCase(resp2.trim(), " ")) {
					success = true;
				}				
			}
			if (success) {
				String value = null;
				String[] nameList = new String[] {"cloudmgr","console","admin","root","sddz"};
				for(String name: nameList) {
					resp = IPMITool.execIgnoreDir("cat "+appWorkPath+"/bmc/"+name, 10);
					LOG.DEBUG(BMC.class, "getLatestIPMIPassword>>> "+name+" resp is "+resp);
					resp = StringUtils.substringBefore(resp, "\n");
					if(StringUtils.isNotBlank(resp) && !StringUtils.containsIgnoreCase(resp, "No such file") && !StringUtils.containsIgnoreCase(resp.trim(), " ")) {
						resp = resp.trim().replace("\n", "").replace("\r", "");
						try {
							CacheManager.getInstance().set("ipmi.username."+name, resp, 1800);    					
							IPMIPasswordHistoryAccess.insertNamePassword(new IPMIPasswordDetail(name, StringEncrypter.strEncrypt(resp)));
							LOG.DEBUG(BMC.class, "getLatestIPMIPassword>>> latest password for "+name+" is "+resp);
						}catch(Exception ignore) {}						
					}
					if(StringUtils.equals(name, username)) {
						value = resp;
					}
				}
				return value;				
			}
		}
		CacheManager.getInstance().set("ipmi.username."+username, "", 600);    					
		LOG.DEBUG(BMC.class, "getLatestIPMIPassword>>> latest password for "+username+" is null");	
		return null;
	}
    
    
    /**
     * get SSHManager either by dhcp or by spc
     * @return
     */         
    public SSHManager getSSHManager(){
    	SSHManager sshManager = null;
    	try {
    		if(StringUtils.isBlank(spcEndPoint) && null != spcEndpointFuture) {
    			spcEndPoint = spcEndpointFuture.get();
    		}
    		if(StringUtils.isNotBlank(spcEndPoint)){
        		sshManager = connectToSPC(spcEndPoint);
        	}
    		if(null == sshManager){
    			sshManager = connect(m_tla, isDHCPOverride());
    		}
		} catch (Exception e) {
			LOG.ERROR(this, "failed to get ssh manager,exception :"+e.getMessage());
		}
    	return sshManager;
    	
    }
    
    public SSHManager getSSHManagerByAssetMac(String assetid, String mac){
    	SSHManager sshManager = null;
    	try {
    		String spcEndPoint = SPCCommonService.spcEndPointByMacAddressOfAsset(assetid, mac, "spc_fqdn");
    		if(StringUtils.isNotBlank(spcEndPoint)){
        		sshManager = connectToSPC(spcEndPoint);
        	}    		
		} catch (Exception e) {
			LOG.ERROR(this, "failed to get ssh manager,exception :"+e.getMessage());
		}
    	return sshManager;
    	
    }
    
    public String searchDHCP(String mac) {
    	try {
    		// Check for the existance of a DHCP record for the LOM IP
            if (StringUtils.isBlank(mac)) {
                LOG.DEBUG(this, "Malformed BMC Tools request, missing mac/lomip");
                return "Invalid Param";
            }
            SSHManager ssh = getSSHManager();
            String command = "/dhcp/bin/find_dhcp_rec -m " + mac.toLowerCase();
            String recresp = sshExec(ssh, command, DHCP_TIMEOUT);
            return recresp;
		} catch (Exception e) {
			LOG.ERROR(this, "exception happens when search dhcp record for mac :"+mac+","+e.getMessage());
			return null;
		}
        
    }
    
    /**
     * search ip for eaz/qa especially no spc provided
     * @param mac
     * @return
     */
    public String searchIPForEAZAndQA(String mac){
    	String ospip = "";
    	if(StringUtils.equalsIgnoreCase(m_tla, "phx") || StringUtils.equalsIgnoreCase(m_tla, "lvs")){
        	String[] tars = { "spc.vip.eaz."+m_tla+".ebay.com","spc.vip."+m_tla+".qa.ebay.com"};
        	for(String tar : tars){
        		try {
        			if(StringUtils.equalsIgnoreCase(m_tla, "lvs") && StringUtils.containsIgnoreCase(tar, "qa")){
        				continue;
        			}
        			SSHManager sshManager = connectToSPC(tar);
            		if(null != sshManager){
            			String command = "/dhcp/bin/get_ilom_ip " + mac.toLowerCase();
            			String response = sshExec(sshManager, command, DHCP_TIMEOUT);
            			String[] lomlist = StringUtils.split(response, '=');
            			if(lomlist.length == 2 && Validator.isIPAddress(lomlist[1].trim())){
                        	ospip = lomlist[1].trim();
                        	return ospip;
                        }
            		}
				} catch (Exception e) {
					LOG.ERROR(this, "Failure retrieving LOM IP from :"+tar+","+e.getMessage());
				}
    			
    		}
        }
    	return ospip;
    }
    

    /**
     * if response is null, it means it cannot find the DHCP host record.
     * @return
     */
    public boolean existsDHCP() {
        // Check for the existance of a DHCP record for the LOM IP
        if(!validateBMCModel()){
        	return false;
        }
        String command = "/dhcp/bin/find_dhcp_rec -m " + m_mac.toLowerCase();
        SSHManager sshManager = getSSHManager();
        if(null == sshManager){
        	LOG.INFO(this, "CONNECT ERROR when search dhcp entry");
        	return false;
        }
        String recresp = sshExec(sshManager, command, DHCP_TIMEOUT);
        if (StringUtils.isBlank(recresp)) {
            return false;
        }
        return (recresp.indexOf(m_ospip) >= 0);
    }

    public boolean existsDHCP(final String hostname) {
        // Check for the existance of a DHCP record for the LOM IP
        if (StringUtils.isBlank(m_ospip)) {
            LOG.DEBUG(this, "Malformed BMC Tools request, missing mac/lomip");
            return false;
        }
        SSHManager sshManager = getSSHManager();
        if(null == sshManager){
        	LOG.INFO(this, "CONNECT ERROR when search dhcp entry");
        	return false;
        }
        String command = "/dhcp/bin/find_dhcp_rec -h " + hostname;
        String recresp = sshExec(sshManager, command, DHCP_TIMEOUT);
        if (StringUtils.isBlank(recresp)) {
            return false;
        }
        return (recresp.indexOf(m_ospip) >= 0);
    }

    
//    @Deprecated
//    private String localIPMIExec(String action, String lomip, int timeout, boolean useCloudMgr){
//    	try {
//
//    		String command = ("list".equals(action) ?
//    				PaasContext.getProperty("ilom.user", "ilom_user"): PaasContext.getProperty("ilom.control", "ilom_control"));
//            command += " -hw " + m_mfg.toLowerCase() +
//                    " -h " + lomip + " -a " + action;
//            LOG.DEBUG(this, "IPMITool ILOM command ( " + lomip+ "): " + command);
//            String dhcpres = null;
//            String duser = null;
//            if (!useCloudMgr) {
//                if (PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username") != null) {
//                    duser = PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username");
//                } else {
//                    duser = PaasContext.getProperty("ipmi.factory.hp.username");
//                } 
//                
//                // Use the factory default login
//                if ((m_auth == null) || m_auth.equals(duser)) {
//                    String result = IPMITool.exec(command, timeout);
//                    if (isPass(result) || isPoweroff(result) || hasUsers(result)) {
//                        m_auth = duser;
//                        return result;
//                    }
//                    if (dhcpres == null) {
//                    	m_auth = null;
//                        dhcpres = result;
//                    }
//                }
//                
//                if ((m_auth == null) || 
//                    m_auth.equals(PaasContext.getProperty("ipmi.console.username"))) {
//                    String result = IPMITool.exec(command +
//                        " -u " + PaasContext.getProperty("ipmi.console.username") +
//                        " -p '" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username"), lomip)+"'", 
//                        timeout);
//                    if (isPass(result) || isPoweroff(dhcpres) || hasUsers(result)) {
//                        m_auth = PaasContext.getProperty("ipmi.console.username");
//                        return result;
//                    }
//                    if (dhcpres == null) {
//                    	m_auth = null;
//                        dhcpres = result;
//                    }
//                }
//            }
//
//            if ((m_auth == null) || 
//                m_auth.equals(PaasContext.getProperty("ipmi.username"))) {
//                String result = IPMITool.exec(command +
//                    " -u " + PaasContext.getProperty("ipmi.username") +
//                    " -p '" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), lomip)+"'", 
//                    timeout);
//                if (isPass(result) || isPoweroff(dhcpres) || hasUsers(result)) {
//                    m_auth = PaasContext.getProperty("ipmi.username");
//                    return result;
//                }
//                if (dhcpres == null) {
//                	m_auth = null;
//                    dhcpres = result;
//                }
//            }
//
//            return dhcpres;
//    	} catch (Exception ex) {
//    		LOG.DEBUG(this, "CONNERROR  [" + action + "]: " + BMC.getDHCPServer(m_tla) +
//    				" Error: " + ex.toString());
//    		return "CONNERROR checking status: " + BMC.getDHCPServer(m_tla) +
//    		" Error: " + ex.toString();
//    	}
// 
//    }
    
    
    private String cloudmgrStatus(){
    	String action = "status";
		return exec(action, m_ospip, SSH_TIMEOUT,true);
    }
    
    private String consoleStatus(){
    	String action = "status";
		return exec(action, m_ospip, SSH_TIMEOUT,false);
    }
    
    
    private String exec(String action, String lomip, int timeout, boolean useCloudMgr) {
    	return sshExec(action, lomip, timeout, useCloudMgr);
    }

    
    private String sshExec(String action, String lomip, int timeout, boolean useCloudMgr) {

        SSHManager ssh = getSSHManager();
        try {
            if (ssh == null) {
                LOG.DEBUG(this, "CONNERROR: SSH connect failed " + BMC.getDHCPServer(m_tla));
                return "CONNERROR: SSH connect to DHCP server failed " + BMC.getDHCPServer(m_tla);
            }

            String command = ("list".equals(action) ?
                "/dhcp/bin/"+PaasContext.getProperty("ilom.user", "ilom_user") : "/dhcp/bin/"+PaasContext.getProperty("ilom.control", "ilom_control"));
            command += " -hw " + m_mfg.toLowerCase() +
                " -h " + lomip + " -a " + action;
            LOG.DEBUG(this, "BMC ILOM command (ssh " + ssh.getIP() + "): " + command);

            String dhcpres = null;
            String duser = null;
            String dpwd = null;
            if(StringUtils.equalsIgnoreCase(action, "status")){
				if (useCloudMgr) {
					dhcpres = sshExec(ssh, command + " -u " + PaasContext.getProperty("ipmi.username") + " -p '"
							+ PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), lomip)+"'", timeout);
            	}else{
            		dhcpres = sshExec(ssh, command +
                            " -u " + PaasContext.getProperty("ipmi.console.username") +
                            " -p '" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username")+"'", lomip), 
                            timeout);
            	}
				return dhcpres;
            }else{
            	if (!useCloudMgr) {
                    if (PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username") != null) {
                        duser = PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username");
                        dpwd = PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".password");
                    } else {
                        duser = PaasContext.getProperty("ipmi.factory.hp.username");
                        dpwd = PaasContext.getProperty("ipmi.factory.hp.password");
                    } 
                    
                    // Use the factory default login
                    if ((m_auth == null) || m_auth.equals(duser)) {
                        String result = sshExec(ssh, command +" -u "+duser +" -p "+dpwd, timeout);
                        if (isPass(result) || isPoweroff(result) || isConnError(result)) {
                            m_auth = duser;
                            return result;
                        }
                        if (dhcpres == null) {
                        	m_auth = null;
                            dhcpres = result;
                        }
                    }
                    
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException e) {
                        //ignore
                    }
                    
                    if ((m_auth == null) || 
                        m_auth.equals(PaasContext.getProperty("ipmi.console.username"))) {
                        String result = sshExec(ssh, command +
                            " -u " + PaasContext.getProperty("ipmi.console.username") +
                            " -p \"" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username")+"\"", lomip), 
                            timeout);
                        if (isPass(result) || isPoweroff(dhcpres) || isConnError(result)) {
                            m_auth = PaasContext.getProperty("ipmi.console.username");
                            return result;
                        }
                        if (dhcpres == null) {
                        	m_auth = null;
                            dhcpres = result;
                        }
                    }
                }
                
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    //ignore
                }

                if ((m_auth == null) || 
                    m_auth.equals(PaasContext.getProperty("ipmi.username"))) {
                    String result = sshExec(ssh, command +
                        " -u " + PaasContext.getProperty("ipmi.username") +
                        " -p \"" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username")+"\"", lomip), 
                        timeout);
                    if (isPass(result) || isPoweroff(dhcpres) || isConnError(result)) {
                        m_auth = PaasContext.getProperty("ipmi.username");
                        return result;
                    }
                    if (dhcpres == null) {
                    	m_auth = null;
                        dhcpres = result;
                    }
                }

                return dhcpres;
            }
            
        } catch (Exception ex) {
            LOG.DEBUG(this, "CONNERROR ssh [" + action + "]: " + BMC.getDHCPServer(m_tla) +
                " Error: " + ex.toString());
            return "CONNERROR checking status: " + BMC.getDHCPServer(m_tla) +
                " Error: " + ex.toString();
        } finally {
            if (ssh != null) {
                disconnect(ssh);
            }
        }
    
    }

    private String sshExec(final SSHManager ssh, final String sshCommand, int timeout) {
    	//Counters.IPMIDhcpSSH.increment();
        try {
        	if(null == ssh){
        		return "Error: SSH CONNERROR";
        	}
            SSHResponse resp = ssh.sendCommand(sshCommand, timeout);
            if (resp == null || StringUtils.isBlank(resp.getResponse())) {
                return "Error: no lom response";
            }

            LOG.DEBUG(this, "SSH response [" + sshCommand + "]: " + resp.toString());
            return resp.getResponse();
        } catch (Exception ex) {
            String error = "Error: " + ex.toString();
            if (error.indexOf("TimeoutException") > 0) {
                error = "Error: IPMI timed out after " + timeout + " sec (ILOM lan issue!)";
            } else if (ex.getCause() != null) {
                error = "Error: "+ex.getCause().getMessage();
            }
            LOG.DEBUG(this, "SSH exec failure: " + 
                " Error: " + 
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
            return "Error: CONNERROR checking status " + sshCommand + error;
        }finally {
        	if (ssh != null) {
                disconnect(ssh);
            }
		} 
    }

    
    public String sshExecWithoutLogout(final SSHManager ssh, final String sshCommand, int timeout) {
    	//Counters.IPMIDhcpSSH.increment();
        try {
            SSHResponse resp = ssh.sendCommandWithoutLogout(sshCommand, timeout, false);
           
            if(null != resp){
            	if(StringUtils.isNotBlank(resp.getResponse())){
            		return resp.getResponse();
            	}else{
            		LOG.DEBUG(this, "response code is "+resp.getExitStatus());
            		return LOMRESPONSE.RESPONSE_WITHOUT_CONTENT.toString();
            	}
            }else{
            	return  LOMRESPONSE.UNRESPONSIVE.toString();
            }
            
        } catch (Exception ex) {
            String error = " Error: " + ex.toString();
            if (error.indexOf("TimeoutException") > 0) {
                error = " Error: IPMI timed out after " + timeout + " sec (ILOM lan issue!)";
            } else if (ex.getCause() != null) {
                error = ex.getCause().getMessage();
            }
            LOG.DEBUG(this, "SSH exec failure: " + 
                " Error: " + 
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
            return LOMRESPONSE.CONNERROR.toString();
        } 
    }
    
    private SSHManager connect(final String tla, boolean userauth) throws Exception {
        final SSHManager ssh =
            (userauth ?
                new SSHManager(PaasContext.getProperty("dhcp.username"), 
                    PaasContext.getProperty("dhcp.password"), BMC.getDHCPServer(tla))
                : new SSHManager("cloudmgr", BMC.getDHCPServer(tla)));
        if (!userauth) {
            ssh.setKey(PaasContext.getHome() + "WEB-INF/classes/config/osp/cloudmgr_phx.pkey", null);
        }
        try {
            return (ssh.login(CONNECT_TIMEOUT) ? ssh : null);
        } catch (Exception e) {
            LOG.ERROR(this, "Failure SSHing to server using clcmutils SSH key: " +
                " Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        }
        return null;
    }

    private void disconnect(SSHManager ssh) {
        ssh.logout();
    }

    public boolean isConnError(String status) {
        return !StringUtils.isBlank(status) &&
            (status.indexOf("CONNERROR") >= 0);
    }

    public boolean isExitError(String status) {
        return !StringUtils.isBlank(status) &&
            (status.indexOf("EXITERROR") >= 0);
    }

    public boolean isBadPassword(String status) {
        return !StringUtils.isBlank(status) &&
            (status.toLowerCase().indexOf("password_fail") >= 0);
    }

    public boolean isFailed(String status) {
        return !StringUtils.isBlank(status) &&
            ((status.toLowerCase().indexOf("fail") >= 0) ||
            		(status.toLowerCase().indexOf("error") >= 0));
    }

    public boolean isPass(String status) {
        return !StringUtils.isBlank(status) && !StringUtils.containsIgnoreCase(status, "fail") &&
            ((status.toLowerCase().equals("on")) ||
             (status.toLowerCase().equals("pass")) ||
             (status.toLowerCase().indexOf("=pass") >= 0 && !(status.toLowerCase().indexOf("password_fail") >=0)) ||
             (status.toLowerCase().indexOf("=on") >= 0));
    }
    
    public boolean isIlomStatusPass(String status) {
        return !StringUtils.isBlank(status) && (StringUtils.containsIgnoreCase(status, "=on")|| StringUtils.containsIgnoreCase(status, "=pass")|| StringUtils.containsIgnoreCase(status, "=off"));
    }

    public boolean isLomIssue(String status){
    	return StringUtils.isNotBlank(status) && (StringUtils.containsIgnoreCase(status, "unknown_fail") || StringUtils.containsIgnoreCase(status, "bmc_fail"));
    }
    
	public boolean isPasswordFail(String status) {
		return StringUtils.isNotBlank(status) && status.toLowerCase().indexOf("password_fail") >= 0;
	}
    
    public boolean hasUsers(String status) {
    	return !StringUtils.isBlank(status) && !status.toLowerCase().contains("error") &&
    	!status.toLowerCase().contains("fail") &&
        	((status.toLowerCase().indexOf("=root") >= 0) ||
               (status.toLowerCase().indexOf("=console") >= 0) ||
               (status.toLowerCase().indexOf("=cloudmgr") >= 0));
    }
    
    public boolean isValidResponse(String status) {
    	return !StringUtils.isBlank(status) && !isConnError(status) && 
    			!(status.toLowerCase().indexOf("binary not found") >= 0) && 
    			!(status.toLowerCase().indexOf("binary is not executable") >= 0) &&
    			!(status.toLowerCase().indexOf("cannot execute binary file") >= 0) &&
    			 (isPass(status) || isPoweroff(status) || isDup(status) || isFailed(status) || hasUsers(status) ||
    			 (status.toLowerCase().indexOf("missing_hw") >= 0)	||
    			 (status.toLowerCase().indexOf("unsupported_hw") >= 0)	||
    			 (status.toLowerCase().indexOf("missing_action") >= 0) ||
    			 (status.toLowerCase().indexOf("missing_hostname") >= 0) || 
    			 (status.toLowerCase().indexOf("unsupported_action") >= 0) || 
    	 		 (status.toLowerCase().indexOf("ERROR! Missing argument(s)") >= 0) ||
    	 		 (status.toLowerCase().indexOf("missing_data") >= 0) ||
    	 		 (status.toLowerCase().indexOf("unknown_user") >= 0));
    }
    
    public boolean isDup(String status) {
        return !StringUtils.isBlank(status) &&
            (status.toLowerCase().indexOf("=dup") >= 0);
    }

    public boolean isNotFound(String status) {
        return !StringUtils.isBlank(status) &&
            (status.toLowerCase().indexOf("=not_found") >= 0);
    }
    
    public boolean isWrongType(String status) {
    	return !StringUtils.isBlank(status) &&
    		(status.toLowerCase().indexOf("=wrong_type") >= 0);
    }

    public boolean isPoweroff(String status) {
        return !StringUtils.isBlank(status) &&
            (status.toLowerCase().equals("off") ||
             (status.toLowerCase().indexOf("=off") >= 0));
    }

    public String flaskCommand(String command) {
        // Try using Flask first (if MiniOS Running)
        if (StringUtils.isBlank(m_ethmac)) {
            LOG.DEBUG(this, "MiniOS Flask not available, no ethmac");
            return null;
        }
        String ethmacip = getETHMACIP();
        if (!StringUtils.isBlank(ethmacip)) {
            return miniosFlask(ethmacip, "local", command, null);
        } else {
            LOG.DEBUG(this, "MiniOS Flask reset not available for ethmac: " + m_ethmac);
        }
        return null;
    }

    public String miniosCommand(final String ip, final String type, final String command, final String args){
		Boolean skipSalt = false;

		if(StringUtils.equalsIgnoreCase("local_async_get",type)&& isFlaskJob(command)){
			//checking result of a flask job, skip Salt
			//Flask jobId : 38fef721-6f71-4ce1-a96c-e23d8ec05442
			//Salt jobId : 33736
			skipSalt = true;
		}

		try{
			if(!skipSalt && SaltManager.getInstance().miniosIsOnline(m_assetid)){
				String saltArgs = args;
				if(StringUtils.equalsIgnoreCase("local_async",type)){
					saltArgs = args.replace("fullPath","");
				}
				return SaltManager.getInstance().miniosSalt(m_assetid,type,command,saltArgs);
			}
		}catch (Exception e){
			//fallback to flask
			LOG.ERROR(this,e,"Error occured when executing "+type+" on salt of "+m_assetid + "command: "+command+", args: "+args+", fallback to Flask");
		}

		return miniosFlask(ip, type,command,args);


	}

	public static boolean isFlaskJob(String jobId){
    	jobId = jobId.replace("\"","");
    	return jobId.matches("^([a-zA-Z0-9])+-([a-zA-Z0-9])+-([a-zA-Z0-9])+-([a-zA-Z0-9])+-([a-zA-Z0-9])+");
	}

    // Execute Flask command and return the response
    public String miniosFlask(final String ip, final String type,
        final String command, final String args) {
        if (StringUtils.isBlank(ip) || StringUtils.isBlank(command)) {
            return null;
        }

        if (!("local".equals(type) || "remote".equals(type) || "local_async".equals(type) || "local_async_get".equals(type) || "remote_download".equals(type) || "url".equals(type) || "url_download".equals(type))) {
            LOG.ERROR(this, "MINIOS Flask command must be local or remote or local_async or local_async_get or remote_download or url or url_download.");
            return null;
        }

        // Query: http://10.109.87.224:5000/minios/execute -d 'local=ipmitool' -d 'args=bmc reset cold' "Sent cold reset command to MC\n"

        String flaskurl = "http://" + ip + ":5000/minios/execute";
        String params = type + "=" + command;
        if (!StringUtils.isBlank(args)) {
            params += "&args=" + args;
        }
        LOG.INFO(this, "MiniOS Flask: " + flaskurl + "?" + params);
        try {
            StringEntity httpEntity = new StringEntity(params, "UTF-8");
            httpEntity.setContentType("application/x-www-form-urlencoded");

            String resp = NetworkUtil.perform(flaskurl, httpEntity, 
                NetworkUtil.OpType.POST, null, null, null, null, 
                null, 300000, false);
            if ("url_download".equals(type) && resp != null) {
                return resp;
            }
            if (StringUtils.isBlank(resp)) {
                return null;
            }
            return resp;
        } catch (Exception ex) {
            LOG.ERROR(this, "Flask failure: " + flaskurl + "?" + args + 
                " Error: " + 
                (ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()));
        }
        return null;
    }
    
	public String getFlaskCommands(final String ip) {
		if (StringUtils.isBlank(ip)) {
			return null;
		}

		String flaskurl = "http://" + ip + ":5000/minios/execute";
		LOG.DEBUG(this, "Check flask " + flaskurl);

		try {

			String resp = NetworkUtil.perform(flaskurl, 100);
			if (StringUtils.isBlank(resp)) {
				return null;
			}
			LOG.DEBUG(this, "response from flask " + resp);
			return resp;
		} catch (Exception ex) {
			LOG.ERROR(this, "Flask failure: " + flaskurl + 
					" Error: " + 
					(ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()));
		}
		return null;
	}
	
	private boolean isFound(String msg) {
        if (StringUtils.isBlank(msg)) {
            return false;
        }
        try {
            JSONObject json = JSONObject.fromObject(msg);
            if (json.containsKey("mac") && json.containsKey("ip")) {
                return true;
            }
        } catch (Exception e) {
            LOG.ERROR(this, "Failed to transform " + msg + " to Json Object.");
        }
        return false;
    }
	
	public boolean inMinios(Boolean useSalt, String ip) {
		try {
			if (useSalt) {
				Map<String, Boolean> result = SaltManager.getInstance().checkMinosStatusbyAssetId(m_assetid);
				if (result != null && result.containsKey(m_assetid)) {
					return result.get(m_assetid);
				}
			}
		} catch (Exception e) {}
			
		try {
			MiniOSIPMITool miniostool = new MiniOSIPMITool(m_ospip, ip);
	        String response = miniostool.sshMiniosExec("ifconfig", "", 10, false);
	        if(StringUtils.containsIgnoreCase(response, ip)) {            	
	            return true;
	        }
		} catch (Exception e) {}
        
        return false;
		
//		String res = getFlaskCommands(ip);
//		if (StringUtils.isBlank(res) || res.length() == 0) {
//			LOG.INFO(this, m_assetid + " flask Get call failed: Commands list returned empty or null");
//			return false;
//		} else {
//			LOG.DEBUG(this, "flask response is " + res);
//			return true;
//		}
	}
	
	
	
	public boolean inMinios(String ip) {
		if(StringUtils.isNotBlank(ip)){
 			boolean pingable = NetworkUtil.ping(ip, 1);
 			if(pingable){
 				return true;
 			}
 			try {
				MiniOSIPMITool miniostool = new MiniOSIPMITool(m_ospip, ip);
		        String response = miniostool.sshMiniosExec("ifconfig", "", 10, false);
		        if(StringUtils.containsIgnoreCase(response, ip)) {            	
		            return true;
		        }
			} catch (Exception e) {}
 		} 
		try {
			Map<String, Boolean> result = SaltManager.getInstance().checkMinosStatusbyAssetId(m_assetid);
			if (result != null && result.containsKey(m_assetid)) {
				return result.get(m_assetid);
			}
		} catch (Exception e) {}
		
        return false;
	}
	
	
	public boolean inFlaskAvailable(String ip) {
		String res = getFlaskCommands(ip);
		if (StringUtils.isBlank(res) || res.length() == 0) {
			LOG.INFO(this, m_assetid + " flask Get call failed: Commands list returned empty or null");
			return false;
		} else {
			LOG.DEBUG(this, "flask response is " + res);
			return true;
		}
	}
	
	public String miniOSIP() {
	    String msg = null;
        String ip = null;
        try {
            msg = DHCPSPCIntegrationService.getInstance().search(this, m_ethmac.toLowerCase());
        } catch (Exception e) {
            msg = e.getMessage();
            LOG.ERROR(this, "Failed to serach dhcp record for " + m_ethmac.toLowerCase() + " via DHCPSPCIntegrationService");
        }
        try {
            /** perform search */
            if (!isFound(msg)) {
                ip = ospLookupIP(m_ethmac);
                LOG.DEBUG(this, "ip found by ospLookupIP " + ip);
            } else {
                JSONObject json = JSONObject.fromObject(msg);
                ip = json.getString("ip");
                LOG.DEBUG(this, "ip found by DHCPSPCIntegrationService " + ip);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "DHCP API invoke failed for " + m_ethmac + " via ospLookupIP");
        }

        String res = "";
        if (StringUtils.isBlank(ip)) {
            LOG.INFO(this, "eth ip not found by " + ip);
           
        } else {
            m_ethmacip = ip;
            m_noethmacip = false;
            res = getFlaskCommands(ip);
            if (StringUtils.isBlank(res) || res.length() == 0) {
                LOG.INFO(this, m_assetid + " flask Get call failed: Commands list returned empty or null");
            } else {
                LOG.DEBUG(this, "flask response is " + res);
                return ip;
            }
        }
        
        LOG.INFO(this, "Try to get ip from payload");
        StorageManager storageManager = StorageFactory.createStorageManager();
        PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
        PayloadRecord latestRecord = persistService.loadAssetLatestPayload(m_assetid);
        if(latestRecord != null) {
            LOG.DEBUG(this, "Payload is " + latestRecord.getPayload());
            m_ethmacip = latestRecord.getEthIp();
            res = getFlaskCommands(m_ethmacip);
            LOG.INFO(this, "From payload, ip is " + m_ethmacip);
            if (StringUtils.isBlank(res) || res.length() == 0) {
                LOG.INFO(this, m_assetid + " flask Get call failed: Commands list returned empty or null");
            } else {
                LOG.DEBUG(this, "flask response is " + res);
                return m_ethmacip;
            }
        }
        return null;
    }
	
	public boolean inMinios() {

		String msg = null;
		String ip = null;
		try {
			msg = DHCPSPCIntegrationService.getInstance().search(this, m_ethmac.toLowerCase());
		} catch (Exception e) {
			msg = e.getMessage();
			LOG.ERROR(this, "Failed to search dhcp record for " + m_ethmac.toLowerCase() + " via DHCPSPCIntegrationService");
		}
		try {
			/** perform search */
			if (!isFound(msg)) {
				ip = ospLookupIP(m_ethmac);
				LOG.INFO(this, "IP found by ospLookupIP " + ip);
			} else {
				JSONObject json = JSONObject.fromObject(msg);
				ip = json.getString("ip");
				LOG.INFO(this, "IP found by DHCPSPCIntegrationService " + ip);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "DHCP API invoke failed for " + m_ethmac + " via ospLookupIP");
		}

		if (StringUtils.isBlank(ip)) {
			LOG.INFO(this, "Try to get ip from payload");
			StorageManager storageManager = StorageFactory.createStorageManager();
			PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
			PayloadRecord latestRecord = persistService.loadAssetLatestPayload(m_assetid);
			if (latestRecord != null) {
				//LOG.INFO(this, "Payload is " + latestRecord.getPayload());
				ip = latestRecord.getEthIp();
				LOG.INFO(this, "IP from payload: " + ip);
			} else {
				LOG.INFO(this, "Latest payload record is null");
				return false;
			}
		}
		if (StringUtils.isBlank(ip)) {
			LOG.INFO(this, "IP is null");
			return false;
		}
		if (NetworkUtil.ping(ip, 1)) {
			LOG.INFO(this, "Minios IP is pingable");
			/*try {
				Thread.sleep(120000);
			} catch (InterruptedException e) {
				e.printStackTrace();
			}*/
			Map<String, Boolean> result = SaltManager.getInstance().checkMinosStatusbyAssetId(m_assetid);
			if (result != null && result.containsKey(m_assetid)) {
				return result.get(m_assetid);
			}
		} else {
			LOG.INFO(this, "Minios IP is not pingable");
		}

		return false;
	}
	
	public Entity inMiniosNew() {

		String msg = null;
		String ip = null;
		String pingStatus = "down";
		String noSaltIssue = "false";
		Entity res = new Entity(Entity.MINIOS_SERVICE, "minios-health", "minios-health");

		try {
			msg = DHCPSPCIntegrationService.getInstance().search(this, m_ethmac.toLowerCase());
		} catch (Exception e) {
			msg = e.getMessage();
			LOG.ERROR(this, "Failed to search dhcp record for " + m_ethmac.toLowerCase() + " via DHCPSPCIntegrationService");
		}
		try {
			/** perform search */
			if (!isFound(msg)) {
				ip = ospLookupIP(m_ethmac);
				LOG.INFO(this, "IP found by ospLookupIP " + ip);
			} else {
				JSONObject json = JSONObject.fromObject(msg);
				ip = json.getString("ip");
				LOG.INFO(this, "IP found by DHCPSPCIntegrationService " + ip);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "DHCP API invoke failed for " + m_ethmac + " via ospLookupIP");
		}

		if (StringUtils.isBlank(ip)) {
			LOG.INFO(this, "Try to get ip from payload");
			StorageManager storageManager = StorageFactory.createStorageManager();
			PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
			PayloadRecord latestRecord = persistService.loadAssetLatestPayload(m_assetid);
			if (latestRecord != null) {
				//LOG.INFO(this, "Payload is " + latestRecord.getPayload());
				ip = latestRecord.getEthIp();
				LOG.INFO(this, "IP from payload: " + ip);
			}
		}
		if (NetworkUtil.ping(ip, 1)) {
			pingStatus = "up";
			LOG.INFO(this, "Minios IP is pingable");
			/*try {
				Thread.sleep(120000);
			} catch (InterruptedException e) {
				e.printStackTrace();
			}*/
			Map<String, Boolean> result = SaltManager.getInstance().checkMinosStatusbyAssetId(m_assetid);
			if (result != null && result.containsKey(m_assetid)) {
				if (result.get(m_assetid)) {
					noSaltIssue = "true";
				}
			}
		} else {
			LOG.INFO(this, "Minios IP is not pingable");
		}

		res.set("pingStatus", pingStatus);
		res.set("noSaltIssue", noSaltIssue);
		return res;
	}
	
    public boolean inMinios(boolean needFallback, boolean useSalt) {
    	//use salt then fallback to flask
		if(useSalt){

			Map<String,Boolean> result = SaltManager.getInstance().checkMinosStatusbyAssetId(m_assetid);
			if(result!=null&&result.containsKey(m_assetid)){
				String ip = ospLookupIP(m_ethmac);
				boolean pingable = false;
				if(ip!=null){
	    			pingable = NetworkUtil.ping(ip, 3);
	    		}
				if(pingable){
					return result.get(m_assetid);
				}
			}
		}
        // use flask, fall back to use console log
        boolean flag = false;

        String msg = null;
        String ip = null;
        try {
            msg = DHCPSPCIntegrationService.getInstance().search(this, m_ethmac.toLowerCase());
        } catch (Exception e) {
            msg = e.getMessage();
            LOG.ERROR(this, "Failed to serach dhcp record for " + m_ethmac.toLowerCase() + " via DHCPSPCIntegrationService");
        }
        try {
            /** perform search */
            if (!isFound(msg)) {
                ip = ospLookupIP(m_ethmac);
                LOG.DEBUG(this, "ip found by ospLookupIP " + ip);
            } else {
                JSONObject json = JSONObject.fromObject(msg);
                ip = json.getString("ip");
                LOG.DEBUG(this, "ip found by DHCPSPCIntegrationService " + ip);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "DHCP API invoke failed for " + m_ethmac + " via ospLookupIP");
        }

        String res = "";
        if (StringUtils.isBlank(ip)) {
            LOG.INFO(this, "eth ip not found by " + ip);
           
        } else {
            m_ethmacip = ip;
            m_noethmacip = false;
            
            MiniOSIPMITool miniostool = new MiniOSIPMITool(m_ospip, ip);
            String response = miniostool.sshMiniosExec("ifconfig", "", 10, false);
            if(StringUtils.containsIgnoreCase(response, m_ethmac)) {            	
                return true;
            }
            
            res = getFlaskCommands(ip);
            if (StringUtils.isBlank(res) || res.length() == 0) {
                LOG.INFO(this, m_assetid + " flask Get call failed: Commands list returned empty or null");                
            } else {
                LOG.DEBUG(this, "flask response is " + res);
                return true;
            }
        }
        
//        LOG.INFO(this, "Try to get ip from payload");
//        StorageManager storageManager = StorageFactory.createStorageManager();
//        PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
//        PayloadRecord latestRecord = persistService.loadAssetLatestPayload(m_assetid);
//        if(latestRecord != null) {
//            LOG.DEBUG(this, "Payload is " + latestRecord.getPayload());
//            m_ethmacip = latestRecord.getEthIp();
//            res = getFlaskCommands(m_ethmacip);
//            LOG.INFO(this, "From payload, ip is " + m_ethmacip);
//            if (StringUtils.isBlank(res) || res.length() == 0) {
//                LOG.INFO(this, m_assetid + " flask Get call failed: Commands list returned empty or null");
//            } else {
//                LOG.DEBUG(this, "flask response is " + res);
//                return true;
//            }
//        }

        if (needFallback) {
            flag = checkSolActivate();
            if (flag) {
                return true;
            }
        }

        // in case more check later

        return flag;
    }

    public boolean scrub(String serial,String ethip){
		if (StringUtils.isBlank(serial)) {
			LOG.ERROR(this,"Serial blank or null");
			return false;
		}
		if (StringUtils.isBlank(ethip)) {
			LOG.ERROR(this, "ip blank or null");
		}
		try {
			String scrubResult = SaltManager.getInstance().scrub(m_assetid,serial);
			return parseScrubResult(scrubResult);
		} catch (Exception e) {
			LOG.DEBUG(this,"Failed to run scrub with salt for "+m_assetid);
			return scrubWithFlask(serial,ethip);
		}
	}

	public boolean scrubWithFlask(String serial, String ethIP){

		if (StringUtils.isBlank(serial)) {
			LOG.ERROR(this,"Serial blank or null");
			return false;
		}
		if (StringUtils.isBlank(ethIP)) {
			LOG.ERROR(this, "ip blank or null");
		}

		String params = SCRUB_COMMAND + SCRUB_PARAMS + serial;

		String flaskurl = "http://" + ethIP + ":5000/minios/execute";

		try {
			StringEntity httpEntity = new StringEntity(params, "UTF-8");
			httpEntity.setContentType("application/x-www-form-urlencoded");

			String resp = NetworkUtil.perform(flaskurl, httpEntity, 
					NetworkUtil.OpType.POST, null, null, null, null, 
					null, NetworkUtil.DATA_TIMEOUT, false);
			return parseScrubResult(resp);
		} catch (Exception ex) { 
			LOG.ERROR(this, "Flask failure: " + flaskurl + " Params:" + params + 
					" Error: " + 
					(ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage()));
		}
		return false;
	}

	private boolean parseScrubResult(String scrubResult) {
		if (StringUtils.isBlank(scrubResult)) {
			LOG.INFO(this, "Scrub failed- Empty or null response returned");
			return false;
		}
		if (scrubResult.contains("Operation boot-format is done")) {
			LOG.INFO(this, "Scrub succesful: "+scrubResult);
			return true;
		} else {
			LOG.INFO(this, "Scrub failed with response: "+scrubResult);
			return false;
		}
	}
	
	public static boolean isValidIP(String ip){
		if (StringUtils.isBlank(ip)) {
			return false;
		} 
		if(ip.equalsIgnoreCase("0.0.0.0")){
			return false;
		}
		return true;
	}
	
    public boolean checkSolActivate() {

        String ip = ospLookupIP(m_mac);
        if(StringUtils.isBlank(ip)) {
            return false;
        }
    	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

        String logfile = ip + ".log";
        String deactivate = "ipmitool -I lanplus -N 5 -H " + ip + " -U cloudmgr " + "-P '"
                + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), ip) + "' sol deactivate";
        String activate = "ipmitool -I lanplus -N 5 -H " + ip + " -U cloudmgr " + "-P '"
                + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), ip) + "' sol activate >> "+appWorkPath+"/logs/" + logfile;
        String cleanupresp = IPMITool.solExec(this, deactivate, 120);
        LOG.INFO(this, ip + " SOL deactivation for first time " + cleanupresp);
        String localresp = IPMITool.solExec(this, activate, 1200);
        LOG.INFO(this, ip + " SOL activation" + localresp);
        try {
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        cleanupresp = IPMITool.solExec(this, deactivate, 120);
        LOG.INFO(this, ip + " SOL deactivation for second time " + cleanupresp);

        //String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
        File log = new File(appWorkPath+"/logs/" + logfile);
        LOG.INFO(this,
                "start to read and store check console log for asset " + m_assetid + ". Log path is " + log.getPath());

        String logString;
        try {
            logString = FileUtils.readFileToString(log, "utf-8");
        } catch (IOException e) {
            LOG.ERROR(this, "Error happens when read log " + e.getMessage());
            return false;
        }
        LOG.DEBUG(this, "console log for asset " + m_assetid + " is >>>" + logString);
        Pattern pattern = Pattern.compile("(.*)minios-[a-zA-Z0-9]+ login(.*)", Pattern.DOTALL);
        Matcher match = pattern.matcher(logString);
        return match.matches();
	}

	public boolean solDeactivate(){
		String ip = ospLookupIP(m_mac);
		if(StringUtils.isBlank(ip)) {
			return false;
		}
		String deactivate = "ipmitool -I lanplus -N 5 -H " + ip + " -U cloudmgr " + "-P '"
				+ PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), ip) + "' sol deactivate";
		IPMITool.solExec(this, deactivate, 120);
		LOG.INFO(this, ip + " SOL deactivated ");
		return true;
	}

	
	
	public String exeCommonIPMICommand(String command, int timeout, int retry){
		return exeCommonIPMICommand(m_ospip, command, timeout, retry);
//		if(StringUtils.equalsIgnoreCase(m_ospip,"0.0.0.0")) {
//			return "Error: Invalid lom IP 0.0.0.0";
//		}
//		if(retry<=0){
//			retry = 1;
//		}
//		String resp = null;
//		while(retry>0){
//			String cmd = "ipmitool -I lanplus -N 5 -H "+m_ospip+" -U cloudmgr "+
//					"-P '" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip) + "' "+command;
//			resp = IPMITool.exec(cmd, timeout);
//			if(resp!=null && !resp.startsWith("Error")){
//				break;
//			}
//			retry--;
//		}
//		return resp;
	}
	public String exeCommonIPMICommand(String command, String para, int timeout, int retry, String username, String password){	
		return exeCommonIPMICommand(m_ospip, command, para, timeout, retry, username, password, 0);
	}
	
	/**
	 * Raw output of "ipmitool ... sel elist last {count}" against this asset's BMC.
	 * Uses local ipmitool first and fails over to the BMC API (Redfish/SPC) via exeCommonIPMICommand.
	 */
	public String selElistLast(int count, int timeout, int retry){
		return exeCommonIPMICommand("sel elist last " + normalizeSelElistCount(count), timeout, retry);
	}
	
	public static int normalizeSelElistCount(int count){
		if(count <= 0){
			return SEL_ELIST_DEFAULT_COUNT;
		}
		return Math.min(count, SEL_ELIST_MAX_COUNT);
	}
	
	/**
	 * Raw output of "ipmitool ... sdr type {type}" against this asset's BMC.
	 * Uses local ipmitool first and fails over to the SPC BMC API.
	 */
	public String sdrType(String type, int timeout, int retry){
		String normalizedType = normalizeSdrType(type);
		String command = "sdr type " + normalizedType;
		String response = exeCommonIPMICommand(command, timeout, retry);
		if (!isFailedIPMIResponse(response)) {
			return response;
		}

		String apiResponse = executeBmcApiCommand(command);
		return StringUtils.isNotBlank(apiResponse) ? apiResponse : response;
	}

	public static String normalizeSdrType(String type){
		String normalizedType = StringUtils.trimToNull(type);
		if (normalizedType == null || !SDR_TYPE_PATTERN.matcher(normalizedType).matches()) {
			throw new IllegalArgumentException(
					"sdr type must contain only letters, numbers, spaces, underscores, slashes, or hyphens");
		}
		return normalizedType;
	}

	private String executeBmcApiCommand(String command){
		try {
			String endpoint = getSpcEndPoint();
			if (StringUtils.isBlank(endpoint)) {
				endpoint = SPCCommonService.spcEndpointByAssetId(m_assetid, m_mac, "bmc_fqdn");
			}
			if (StringUtils.isBlank(endpoint)) {
				return null;
			}
			if (!StringUtils.startsWithIgnoreCase(endpoint, "http")) {
				endpoint = "https://" + endpoint;
			}
			endpoint = StringUtils.removeEnd(endpoint, "/");
			if (StringUtils.endsWithIgnoreCase(endpoint, "/bmc")) {
				endpoint = StringUtils.substringBeforeLast(endpoint, "/bmc");
			}
			if (!StringUtils.contains(endpoint, ":8443")) {
				endpoint += ":8443";
			}
			endpoint += "/bmc";
			LOG.INFO(this, "Local IPMI failed; failing over to BMC API for " + m_assetid);
			return BMCSmartProxy.getInstance().run(endpoint, m_ospip, command);
		} catch (Exception e) {
			LOG.ERROR(this, e, "BMC API failover failed for " + m_assetid);
			return null;
		}
	}

	private static boolean isFailedIPMIResponse(String response){
		return StringUtils.isBlank(response)
				|| StringUtils.startsWithIgnoreCase(response.trim(), "Error");
	}

	public String exeCommonIPMICommand(String command, int timeout, int retry, String username, String password){	
		return exeCommonIPMICommand(m_ospip, command, null, timeout, retry, username, password, 0);
	}
	
	public static String exeLocalIPMICommand(String command, String para, int timeout, int retry, String lomIp, String username, String password){
		return exeCommonIPMICommand(lomIp, command, para, timeout, retry, username, password, 10);
	}
	
	public static String exeLocalIPMICommand(String command, int timeout, int retry, String lomIp, String username, String password){
		return exeCommonIPMICommand(lomIp, command, null, timeout, retry, username, password, 10);
//    	if(StringUtils.equalsIgnoreCase(lomIp,"0.0.0.0")) {
//			return "Error: Invalid lom IP 0.0.0.0";
//		}
//		if(retry<=0){
//			retry = 1;
//		}
//		String resp = null;
//		String cmd = "ipmitool -I lanplus -N 5 -H "+lomIp+" -U " +username+
//				" -P '" + password + "' "+command;
//		String key = new String(Base64.encodeBase64(cmd.getBytes()));
//		if(StringUtils.equalsIgnoreCase(command, "power status")) {
//			try {
//				resp = (String)CacheManager.getInstance().get(key);
//				if(resp!=null && resp.length()>0) {
//					if(StringUtils.equals(lomIp, "10.76.6.115")) {				
//						LOG.INFO(BMC.class, "useing cached response for command " + cmd);				
//					}
//					return resp;
//				}
//			}catch(Throwable ignore) {}
//		}
//		
//		while(retry>0){									
//			if(StringUtils.equals(lomIp, "10.76.6.115")) {
//				LOG.INFO(BMC.class, "run command '"+cmd+"' on lom "+lomIp);
//			}
//			resp = IPMITool.exec(cmd, timeout);
//			if(StringUtils.equals(lomIp, "10.76.6.115")) {
//				LOG.INFO(BMC.class, "got response '"+resp+"' on lom "+lomIp);
//			}
//			if(resp!=null && !resp.startsWith("Error")){
//				break;
//			}
//			retry--;
//			try {
//				Thread.sleep(10000);
//			}catch(Exception ignore) {}
//		}
//		if(StringUtils.equalsIgnoreCase(command, "power status")) {
//			try {
//				CacheManager.getInstance().set(key, resp, 30);    	
//				if(StringUtils.equals(lomIp, "10.76.6.115")) {	
//					LOG.INFO(BMC.class, "setting cached response for command " + cmd);
//				}
//			}catch(Throwable ignore) {}
//		}
//		return resp;
	}
	public static String exeCommonRedfishCommand(String lomIp, String command, int timeout, int retry){
		String newPassword = BMC.getLatestIPMIPassword(PaasContext.getProperty("ipmi.username"), 1);
		return exeCommonRedfishCommand(lomIp, command, timeout, retry, "cloudmgr", newPassword, 0);
	}
	
	public static String exeCommonRedfishCommand(String lomIp, String command, int timeout, int retry, String username, String password, int sleepSec){
		if(StringUtils.equalsIgnoreCase(lomIp,"0.0.0.0")) {
			return "Error: Invalid lom IP 0.0.0.0";
		}
		if(retry<=0){
			retry = 1;
		}
		String resp = null;
		while(retry>0){
			if(StringUtils.isBlank(resp) || (resp.startsWith("redfishtool:"))){
				try {
					LOG.INFO(BMC.class, "force start redfish for " + lomIp);
					String redFishCommand = command;
					if(StringUtils.isNotBlank(redFishCommand)) {
						String redfishCommand = "redfishtool -r "+lomIp+" -u " + username + " "+
								"-p '" + password + "' "+redFishCommand;
				    	String redResp = IPMITool.exec(redfishCommand, timeout);
				    	LOG.INFO(BMC.class, "redfish resp for " + lomIp +">>>"+ redResp);
				    	if(StringUtils.isNotBlank(redResp)) {
				    		resp = redResp;
				    	}
					}else {
						return "redfishtool: command not supported";
					}
				}catch(Throwable ignore) {}
			}
			if(resp!=null){
				break;
			}
			retry--;
			try {
				Thread.sleep(sleepSec*1000);
			}catch(Exception ignore) {}
		}
		return resp;
	}
	
	public static String exeCommonIPMICommand(String lomIp, String command, String para, int timeout, int retry, String username, String password, int sleepSec){
		if(StringUtils.equalsIgnoreCase(lomIp,"0.0.0.0")) {
			return "Error: Invalid lom IP 0.0.0.0";
		}
		if(retry<=0){
			retry = 1;
		}
		String resp = null;
		
		if(PaasContext.isProduction()) {
			try {
				LOG.INFO(NetworkUtil.class, "checking ip range for "+lomIp);
				if((StringUtils.startsWith(lomIp, "10.49.") || StringUtils.startsWith(lomIp, "10.50.")) && Validator.isIPAddress(lomIp)) {
					String spcendpoint = "https://spc.vip.sddz.ebay.com:8443/bmc";			
					String res = BMCSmartProxy.getInstance().run(spcendpoint, lomIp, command);
					LOG.INFO(BMC.class, "resp for sddz spc run >>> "+lomIp+" >>> " +res+" >>> "+ command);
					return res;
				}				
			}catch(Exception e) {
				LOG.ERROR(BMC.class, "Error execute IPMI command for sddz "+lomIp+">>>"+e.getMessage()+">>>"+ command);
				return "Error: "+e.getMessage();
			}
		}
				
//		String rr = StateServer.getInstance().getReservedResourceByLomIp(lomIp);
//		if(StringUtils.endsWithIgnoreCase(rr, "-ISO")) {
//			if(StringUtils.isBlank(command)) return "Error: Command is null";
//			if(StringUtils.equalsIgnoreCase(command.trim(), "power status")) {
//				return "Systems -1 |grep PowerState|cut -d: -f2|sed -r 's/\"|,|\\s//g'| tr '[:upper:]' '[:lower:]'| sed 's/^/Chassis Power is /'";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "fru print 0 |grep -m 1 \"Product Serial\"")) {
//				return "Systems -1 |grep SerialNumber|cut -d: -f2|sed -r 's/\"|,|\\s//g'| sed 's/^/ Product Serial        : /'";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "fru print |grep -m 1 \"Product Serial\"")) {
//				return "Systems -1 |grep SerialNumber|cut -d: -f2|sed -r 's/\"|,|\\s//g'| sed 's/^/ Product Serial        : /'";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "lan print |grep -i 'Mac Address'")) {
//				return "Managers -1 EthernetInterfaces -i1 |grep -i \"MacAddress\"|sed 's/\":/#/g'|cut -d# -f2|sed -r 's/\"|,|\\s//g'| tr '[:upper:]' '[:lower:]'| sed 's/^/MAC Address             : /'";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "sel time get")) {
//				return "Systems -1 Logs -i Log1 |grep DateTime|grep -v Local|sed 's/\":/#/g'|cut -d# -f2|sed -r 's/\"|,|\\s//g'|sed -r 's/Z//g' | awk -v FS=[T-]  -v OFS=/ '{print $2,$3,$1,$4}'|sed 's/\\(.*\\)\\//\\1 /'";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "sel elist")) {
//				return "Systems -1 Logs -E -i Log1 |grep 'Message\\\"\\|SensorType\\|Created' |grep -v 'SensorType\": \"0'| sed -e 's/^[ \\t]*//'|sed 'N;N;s/\\n/ /g' | sed -E 's,([0-9]{4})-([0-9]{2})-([0-9]{2})T([0-9]{2}):([0-9]{2}):([0-9]{2})Z,\\2/\\3/\\1 | \\4:\\5:\\6,g' | sed -E 's,\\\"Created\\\": \\\", | ,g' | sed -E 's,\\\"\\, \\\"SensorType\\\": \\\", | ,g' | sed -E 's,\\\"\\, \\\"Message\\\": \\\", | ,g' | sed -E 's/..$/ | Asserted/g' |awk '{printf \"%x%s\\n\",NR,$s}'";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "sel elist |tail -3")) {
//				return "Systems -1 Logs -E -i Log1 |grep 'Message\\\"\\|SensorType\\|Created' |grep -v 'SensorType\": \"0'| sed -e 's/^[ \\t]*//'|sed 'N;N;s/\\n/ /g' | sed -E 's,([0-9]{4})-([0-9]{2})-([0-9]{2})T([0-9]{2}):([0-9]{2}):([0-9]{2})Z,\\2/\\3/\\1 | \\4:\\5:\\6,g' | sed -E 's,\\\"Created\\\": \\\", | ,g' | sed -E 's,\\\"\\, \\\"SensorType\\\": \\\", | ,g' | sed -E 's,\\\"\\, \\\"Message\\\": \\\", | ,g' | sed -E 's/..$/ | Asserted/g' |awk '{printf \"%x%s\\n\",NR,$s}'|tail -3";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "sel info |grep -E -i 'overflow|percent'")) {
//				return "Systems -1 Logs -i Log1 |grep OverWritePolicy|cut -d: -f2|sed -r 's/\"|,|\\s//g'";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "sel clear")) {
//				return "Systems -1 Logs -i Log1 |grep OverWritePolicy|cut -d: -f2|sed -r 's/\"|,|\\s//g'";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "chassis bootdev disk")) {
//				return "Systems -1 setBootOverride Once Hdd";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "chassis power reset")) {
//				return "Systems -1 reset ForceRestart";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "bmc reset cold")) {
//				return "Managers -1 reset ForceRestart";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "power on")) {
//				return "Systems -1 reset ForceOn";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "power off")) {
//				return "Systems -1 reset ForceOff";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "chassis bootdev pxe")) {
//				return "Systems -1 setBootOverride Once Pxe";
//			}else if(StringUtils.equalsIgnoreCase(command.trim(), "chassis bootdev pxe options=efiboot")) {
//				return "raw PATCH -d '{\"Boot\": {\"BootSourceOverrideEnabled\":\"Once\",\"BootSourceOverrideMode\":\"UEFI\",\"BootSourceOverrideTarget\":\"Pxe\"}}' \"/redfish/v1/Systems/1\"";
//			}else if(StringUtils.containsIgnoreCase(command.trim(), "user list |grep")) {
//				String suffix = StringUtils.substringAfter(command, "grep");
//				return "AccountService Accounts list|grep '\\\"Id\\\"\\|UserName'|sed -e 's/^[ \\t]*//'|sed 'N;s/\\n/ /g'| sed -E 's,\\\"Id\\\": \\\",,g'| sed -E 's,\"\\, \\\"UserName\\\": \\\",   ,g'|sed -E 's,\",\\ttrue\\ttrue\\ttrue\\tADMINISTRATOR,g' |grep "+suffix;
//			}else if(StringUtils.containsIgnoreCase(command.trim(), "user set password")) {
//				String suffix = StringUtils.substringAfter(command, "set password").trim();
//				Pattern p = Pattern.compile("^(\\d+)(\\s+.*)");
//				Matcher m = p.matcher(suffix);
//				if(m.matches()) {
//					suffix = para+m.group(2);
//				}
//				return "AccountService setpassword "+suffix;
//			}else if(StringUtils.containsIgnoreCase(command.trim(), "user enable")) {
//				return "AccountService useradmin "+para+ " enable";
//			}else if(StringUtils.containsIgnoreCase(command.trim(), "user priv")) {
//				return "AccountService useradmin "+para+ " setRoleId Administrator";
//			}else if(StringUtils.containsIgnoreCase(command.trim(), "user set name")) {
//				String suffix = StringUtils.substringAfter(command, "user set name").trim();
//				Pattern p = Pattern.compile("^(\\d+)\\s+(.*)");
//				Matcher m = p.matcher(suffix);
//				if(m.matches()) {
//					suffix = m.group(2)+" "+para;
//				}
//				return "AccountService adduser "+suffix;
//			}
//		}
		
		
		
		
		String cmd = "ipmitool -I lanplus -N 5 -H "+lomIp+" -U " + username + " "+
				"-P '" + password + "' "+command;
		String key = new String(Base64.encodeBase64(cmd.getBytes()));
		while(retry>0){
			if(StringUtils.equalsIgnoreCase(command, "power status")) {
				try {
					
					resp = (String)CacheManager.getInstance().get(key);
					if(resp!=null && resp.length()>0) {
						if(StringUtils.equals(lomIp, "10.76.6.115")) {				
							LOG.INFO(BMC.class, "useing cached response for lomIp 10.76.6.115 " + resp);				
						}
						return resp;
					}
				}catch(Throwable ignore) {}
			}
			resp = IPMITool.exec(cmd, timeout);
			if(StringUtils.isBlank(resp) || (resp.startsWith("Error"))){
				if(PaasContext.getBooleanProperty("redfish.enable", false)) {
					try {
						Map<String,String> lomipSkuMap = (HashMap<String, String>)CacheManager.getInstance().get("lomip.sku.map");
						String sku = lomipSkuMap==null?null:lomipSkuMap.get(lomIp);
						if(StringUtils.isBlank(sku) || StringUtils.containsIgnoreCase(sku, "G9")) {
							LOG.INFO(BMC.class, "start fail over to redfish for " + lomIp + " on "+sku);
							String redFishCommand = convert(command, para);
							if(StringUtils.isNotBlank(redFishCommand)) {
								String redfishCommand = "redfishtool -r "+lomIp+" -u " + username + " "+
										"-p '" + password + "' "+redFishCommand;
						    	String redResp = IPMITool.exec(redfishCommand, timeout);
						    	LOG.INFO(BMC.class, "redfish resp for " + lomIp +">>>"+ redResp);
						    	if(StringUtils.isNotBlank(redResp) && !StringUtils.startsWithIgnoreCase(redResp.trim(), "redfishtool:") && !StringUtils.containsIgnoreCase(redResp, "Error getting service root")) {
						    		resp = redResp;
						    	}
							}else {
								return "";
							}
						}
					}catch(Throwable ignore) {}
				}
			}
			if(resp!=null && !resp.startsWith("Error")){
				break;
			}
			retry--;
			try {
				Thread.sleep(sleepSec*1000);
			}catch(Exception ignore) {}
		}
		if(StringUtils.equalsIgnoreCase(command, "power status")) {
			try {
				CacheManager.getInstance().set(key, resp, 30);    	
				if(StringUtils.equals(lomIp, "10.76.6.115")) {	
					LOG.INFO(BMC.class, "setting cached response for lomIp 10.76.6.115 " + resp);
				}
			}catch(Throwable ignore) {}
		}
		return resp;
	}
	
	public static String exeCommonIPMICommandWithRedfish(String lomIp, String command, int timeout, int retry){
		return exeCommonRedfishCommand(lomIp, convert(command, null), timeout, retry);
	}
	
	public static String exeCommonIPMICommand(String lomIp, String command, int timeout, int retry){
		return exeCommonIPMICommand(lomIp, command, null, timeout, retry, "cloudmgr", PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), lomIp), 0);
	}
	
	public static String convert(String command, String para) {
		if(StringUtils.isBlank(command)) return null;
		if(StringUtils.equalsIgnoreCase(command.trim(), "power status")) {
			return "Systems -1 |grep PowerState|cut -d: -f2|sed -r 's/\"|,|\\s//g'| tr '[:upper:]' '[:lower:]'| sed 's/^/Chassis Power is /'";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "fru print 0 |grep -m 1 \"Product Serial\"")) {
			return "Systems -1 |grep SerialNumber|cut -d: -f2|sed -r 's/\"|,|\\s//g'| sed 's/^/ Product Serial        : /'";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "fru print |grep -m 1 \"Product Serial\"")) {
			return "Systems -1 |grep SerialNumber|cut -d: -f2|sed -r 's/\"|,|\\s//g'| sed 's/^/ Product Serial        : /'";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "lan print |grep -i 'Mac Address'")) {
			return "Managers -1 EthernetInterfaces -i1 |grep -i \"MacAddress\"|sed 's/\":/#/g'|cut -d# -f2|sed -r 's/\"|,|\\s//g'| tr '[:upper:]' '[:lower:]'| sed 's/^/MAC Address             : /'";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "sel time get")) {
			return "Systems -1 Logs -i Log1 |grep DateTime|grep -v Local|sed 's/\":/#/g'|cut -d# -f2|sed -r 's/\"|,|\\s//g'|sed -r 's/Z//g' | awk -v FS=[T-]  -v OFS=/ '{print $2,$3,$1,$4}'|sed 's/\\(.*\\)\\//\\1 /'";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "sel elist")) {
			return "Systems -1 Logs -E -i Log1 |grep 'Message\\\"\\|SensorType\\|Created' |grep -v 'SensorType\": \"0'| sed -e 's/^[ \\t]*//'|sed 'N;N;s/\\n/ /g' | sed -E 's,([0-9]{4})-([0-9]{2})-([0-9]{2})T([0-9]{2}):([0-9]{2}):([0-9]{2})Z,\\2/\\3/\\1 | \\4:\\5:\\6,g' | sed -E 's,\\\"Created\\\": \\\", | ,g' | sed -E 's,\\\"\\, \\\"SensorType\\\": \\\", | ,g' | sed -E 's,\\\"\\, \\\"Message\\\": \\\", | ,g' | sed -E 's/..$/ | Asserted/g' |awk '{printf \"%x%s\\n\",NR,$s}'";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "sel elist |tail -3")) {
			return "Systems -1 Logs -E -i Log1 |grep 'Message\\\"\\|SensorType\\|Created' |grep -v 'SensorType\": \"0'| sed -e 's/^[ \\t]*//'|sed 'N;N;s/\\n/ /g' | sed -E 's,([0-9]{4})-([0-9]{2})-([0-9]{2})T([0-9]{2}):([0-9]{2}):([0-9]{2})Z,\\2/\\3/\\1 | \\4:\\5:\\6,g' | sed -E 's,\\\"Created\\\": \\\", | ,g' | sed -E 's,\\\"\\, \\\"SensorType\\\": \\\", | ,g' | sed -E 's,\\\"\\, \\\"Message\\\": \\\", | ,g' | sed -E 's/..$/ | Asserted/g' |awk '{printf \"%x%s\\n\",NR,$s}'|tail -3";
		}else if(SEL_ELIST_LAST_PATTERN.matcher(command.trim()).matches()) {
			Matcher selMatcher = SEL_ELIST_LAST_PATTERN.matcher(command.trim());
			selMatcher.matches();
			// Redfish has no "last N" notion, so take the tail of the full event log
			return convert("sel elist", para) + "|tail -" + selMatcher.group(1);
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "sel info |grep -E -i 'overflow|percent'")) {
			return "Systems -1 Logs -i Log1 |grep OverWritePolicy|cut -d: -f2|sed -r 's/\"|,|\\s//g'";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "sel clear")) {
			return "Systems -1 Logs -i Log1 |grep OverWritePolicy|cut -d: -f2|sed -r 's/\"|,|\\s//g'";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "chassis bootdev disk")) {
			return "Systems -1 setBootOverride Once Hdd";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "chassis power reset")) {
			return "Systems -1 reset ForceRestart";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "bmc reset cold")) {
			return "Managers -1 reset ForceRestart";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "power on")) {
			return "Systems -1 reset ForceOn";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "power off")) {
			return "Systems -1 reset ForceOff";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "chassis bootdev pxe")) {
			return "Systems -1 setBootOverride Once Pxe";
		}else if(StringUtils.equalsIgnoreCase(command.trim(), "chassis bootdev pxe options=efiboot")) {
			return "raw PATCH -d '{\"Boot\": {\"BootSourceOverrideEnabled\":\"Once\",\"BootSourceOverrideMode\":\"UEFI\",\"BootSourceOverrideTarget\":\"Pxe\"}}' \"/redfish/v1/Systems/1\"";
		}else if(StringUtils.containsIgnoreCase(command.trim(), "user list |grep")) {
			String suffix = StringUtils.substringAfter(command, "grep");
			return "AccountService Accounts list|grep '\\\"Id\\\"\\|UserName'|sed -e 's/^[ \\t]*//'|sed 'N;s/\\n/ /g'| sed -E 's,\\\"Id\\\": \\\",,g'| sed -E 's,\"\\, \\\"UserName\\\": \\\",   ,g'|sed -E 's,\",\\ttrue\\ttrue\\ttrue\\tADMINISTRATOR,g' |grep "+suffix;
		}else if(StringUtils.containsIgnoreCase(command.trim(), "user set password")) {
			String suffix = StringUtils.substringAfter(command, "set password").trim();
			Pattern p = Pattern.compile("^(\\d+)(\\s+.*)");
			Matcher m = p.matcher(suffix);
			if(m.matches()) {
				suffix = para+m.group(2);
			}
			return "AccountService setpassword "+suffix;
		}else if(StringUtils.containsIgnoreCase(command.trim(), "user enable")) {
			return "AccountService useradmin "+para+ " enable";
		}else if(StringUtils.containsIgnoreCase(command.trim(), "user priv")) {
			return "AccountService useradmin "+para+ " setRoleId Administrator";
		}else if(StringUtils.containsIgnoreCase(command.trim(), "user set name")) {
			String suffix = StringUtils.substringAfter(command, "user set name").trim();
			Pattern p = Pattern.compile("^(\\d+)\\s+(.*)");
			Matcher m = p.matcher(suffix);
			if(m.matches()) {
				suffix = m.group(2)+" "+para;
			}
			return "AccountService adduser "+suffix;
		}
		
		
		return null;
	}
	
	
	
	public String exeSMCIPMICommand(String command, int timeout, int retry){
		if(StringUtils.equalsIgnoreCase(m_ospip,"0.0.0.0")) {
			return "Error: Invalid lom IP 0.0.0.0";
		}
		if(retry<=0){
			retry = 1;
		}
		String resp = null;
		while(retry>0){
			String cmd = "/opt/smcipmitool/SMCIPMITool "+m_ospip+" root '"+PaasContext.getIPMIPassword("root", m_ospip) + "' "+command;
			if (PaasContext.isStaging()) {
				cmd = "../smcipmitool/SMCIPMITool "+m_ospip+" root '"+PaasContext.getIPMIPassword("root", m_ospip) + "' "+command;
				resp = IPMITool.exec(cmd, timeout);	
			}else {
				resp = IPMITool.execIgnoreDir2(cmd, timeout);
			}			
			if(resp!=null && !resp.startsWith("Error")){
				break;
			}
			retry--;
		}
		return resp;
	}
	
	
	
	public String exeCommonIPMICommandWithDefaultPassword(String lomIp, String command, int timeout, int retry){
		String password = (String) CacheManager.getInstance().get("ipmi.username."+PaasContext.getProperty("ipmi.username")+"_"+lomIp);
		if(StringUtils.isBlank(password)) {
			password = (String) CacheManager.getInstance().get("ipmi.username."+PaasContext.getProperty("ipmi.username"));
		}
		if(StringUtils.isBlank(password)) {
			password = BMC.getLatestIPMIPassword(PaasContext.getProperty("ipmi.username"), 1);
		}		
		String resp = exeCommonIPMICommand(m_ospip, command, null, timeout, retry, PaasContext.getProperty("ipmi.username"), password, 0);
		if(resp!=null && !resp.startsWith("Error")){
			return resp;
		}else {
			try {
				String pwd = StringEncrypter.strDecrypt(IPMIPasswordHistoryAccess.getLastPasswordByName("cloudmgr"));
				if(StringUtils.isNotBlank(pwd) && !StringUtils.equalsIgnoreCase(password, pwd)) {
					return exeCommonIPMICommand(m_ospip, command, null, timeout, retry, "cloudmgr", pwd, 0);
				}
			}catch(Exception ignore) {}
		}
		return null;
//		if(StringUtils.equalsIgnoreCase(m_ospip,"0.0.0.0")) {
//			return "Error: Invalid lom IP 0.0.0.0";
//		}
//		if(retry<=0){
//			retry = 1;
//		}
//		String resp = null;
//		while(retry>0){
//			LOG.INFO(this, "assetSerialNumber get command start "+m_assetid);
//			
//			String cmd = "ipmitool -I lanplus -N 5 -H "+m_ospip+" -U cloudmgr "+
//					"-P '" + newPassword + "' "+command;
//			LOG.INFO(this, "assetSerialNumber get command end "+m_assetid);
//			resp = IPMITool.exec(cmd, timeout);
//			LOG.INFO(this, "assetSerialNumber execute ipmi command end "+m_assetid);			
//			if(resp!=null && !resp.startsWith("Error")){
//				break;
//			}
//			retry--;
//		}
//		return resp;
	}
	
	
	public String exeCommonIPMICommandWithlatestPassword(String command, int timeout, int retry){
		String newPassword = PaasContext.getLatestIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
		String result = exeCommonIPMICommand(m_ospip, command, null, timeout, retry, "cloudmgr", newPassword, 0);
		LOG.INFO(this, m_ospip+">> ipmi response: " +result +">>>"+command);
		return result;
//		if(StringUtils.equalsIgnoreCase(m_ospip,"0.0.0.0")) {
//			return "Error: Invalid lom IP 0.0.0.0";
//		}
//		if(retry<=0){
//			retry = 1;
//		}
//		String resp = null;
//		while(retry>0){
//			String cmd = "ipmitool -I lanplus -N 5 -H "+m_ospip+" -U cloudmgr "+
//					"-P '" + PaasContext.getLatestIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip) + "' "+command;
//			resp = IPMITool.exec(cmd, timeout);
//			if(resp==null || (resp.startsWith("Error") && !StringUtils.containsIgnoreCase(resp, "session"))){
//				SSHManager sshManager = getSSHManager();
//	    		resp = sshExec(sshManager,cmd,timeout);
//			}
//			if(resp!=null && !resp.startsWith("Error")){
//				break;
//			}
//			retry--;
//		}
//		return resp;
	}

	public String exeSumCommand(String command, int timeout, int retry, String password) {
		if (retry <= 0) {
			retry = 1;
		}
		String resp = null;
		String defaultPW = PaasContext.getIPMIPassword("root", m_ospip);
		if (StringUtils.isBlank(password)) {
			password = defaultPW;
		}
		String cmd = "sum -i " + m_ospip + " -u root " + "-p '" + password + "' " + command;
		LOG.INFO(BMC.class, "getBootMode command is>>>sum -i " + m_ospip + " -u root " + command);
		while (retry > 0) {
			resp = IPMITool.execIgnoreDir(cmd, timeout);
			if (resp != null && !StringUtils.startsWithIgnoreCase(resp.trim(), "Error")) {
				return resp;
			}
			retry--;
		}
		if (StringUtils.containsIgnoreCase(resp, "Login failed")) {
			if (!StringUtils.equals(password, defaultPW)) {
				password = defaultPW;
			}
			cmd = "sum -i " + m_ospip + " -u root " + "-p '" + password + "' " + command;
			resp = IPMITool.execIgnoreDir(cmd, timeout);
		}
		return resp;
	}

	public String exeRacadmBiosCommand(String command, int timeout, int retry, String password){
		if(retry<=0){
			retry = 1;
		}
		String resp = null;
		String defaultPW = PaasContext.getIPMIPassword("root", m_ospip);
		if(StringUtils.isBlank(password)) {
			password = defaultPW;
		}
		String cmd = "racadm -r "+m_ospip+" -u root "+
				"-p '" + password + "' "+command;
		while(retry>0){
			resp = IPMITool.execIgnoreDir(cmd, timeout);
			if(resp!=null && !StringUtils.startsWithIgnoreCase(resp.trim(), "Error")){
				return resp;
			}
			retry--;
		}
		if(StringUtils.containsIgnoreCase(resp, "Login failed")) {
			if(!StringUtils.equals(password, defaultPW)) {
				password = defaultPW;
			}
			cmd = "racadm -r "+m_ospip+" -u root "+
					"-p '" + password + "' "+command;
			resp = IPMITool.execIgnoreDir(cmd, timeout);
			
		}
		if(StringUtils.startsWithIgnoreCase(resp, "Error")) {
			//resp = cmd + ": " + resp;
		}
		return resp;
	}
	
	
	public static String tryOtherIPMIUsers(String lomIp){
		
		
		List<IPMIPasswordDetail> list = IPMIPasswordHistoryAccess.getAllNamePasswords();
		LOG.DEBUG(BMC.class, "ipmi password histroy list size is>>>"+(list==null?"null":list.size()));		
		for (IPMIPasswordDetail p:list) {
			String user = p.getName();
			String password = p.getPassword();
			try {
				password = StringEncrypter.strDecrypt(password);
			}catch(Exception ignore) {}
			
			String response = exeLocalIPMICommand("power status", 15, 1, lomIp, user, password);
			LOG.DEBUG(BMC.class, "resp of ipmi password histroy pair "+user+","+password+" is>>>"+response);
	        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
	        	return user+"___"+password;
	        }
		}
		
		
		String user = PaasContext.getProperty("ipmi.username","cloudmgr");
		String password = PaasContext.getProperty("ipmi.password");
		String response = exeLocalIPMICommand("power status", 15, 1, lomIp, user, password);
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return user+"___"+password;
        }
		
		user = PaasContext.getProperty("ipmi.console.username","console");
		password = PaasContext.getProperty("ipmi.console.password");
		response = exeLocalIPMICommand("power status", 15, 1, lomIp, user, password);
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return user+"___"+password;
        }
        
        user = PaasContext.getProperty("ipmi.post.provision.username","root");
        password = PaasContext.getProperty("ipmi.post.provision.password");
        response = exeLocalIPMICommand("power status", 15, 1, lomIp, user, password);
        //LOG.INFO(this, user+" "+password+">> ipmi response: " +response);
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return user+"___"+password;
        }
        
		String[] userList = new String[]{"admin","Admin","root","ROOT","Root","ADMIN","relmgmt"};
		for(String u: userList){
			password = u;
			response = exeLocalIPMICommand("power status", 15, 1, lomIp, u, password);
	        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
	        	return u;
	        }
		}
		
		response = exeLocalIPMICommand("power status", 15, 1, lomIp, "root", "changeme");
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return "root___changeme";
        }
        
        response = exeLocalIPMICommand("power status", 15, 1, lomIp, "admin", "changeme");
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return "admin___changeme";
        }
        
        response = exeLocalIPMICommand("power status", 15, 1, lomIp, "root", "reparo_admin1");
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return "root___reparo_admin1";
        }
        
        response = exeLocalIPMICommand("power status", 15, 1, lomIp, "console", "reparo_admin1");
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return "console___reparo_admin1";
        }
        
        response = exeLocalIPMICommand("power status", 15, 1, lomIp, "cloudmgr", "reparo_admin1");
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return "cloudmgr___reparo_admin1";
        }
        
        response = exeLocalIPMICommand("power status", 15, 1, lomIp, "root", "reparoadmin");
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return "root___reparoadmin";
        }
        
        response = exeLocalIPMICommand("power status", 15, 1, lomIp, "console", "reparoadmin");
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return "console___reparoadmin";
        }
        
        response = exeLocalIPMICommand("power status", 15, 1, lomIp, "cloudmgr", "reparoadmin");
        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
        	return "cloudmgr___reparoadmin";
        }
        
		return null;
		
	}
	
	public static boolean enableIPMIUsers(String credential, String lomIp, String user, String newPassword){
		LOG.DEBUG(BMC.class, "enableIPMIUsers>>> credential is "+credential + ", lomIp is "+lomIp+", user is "+user+", newPassword is "+newPassword);
		String name = credential;
		String password = credential;		
		if(credential.contains("___")){
			String[] p = credential.split("___");
			name = p[0];
			password = p[1];
		}else if(name.equals(PaasContext.getProperty("ipmi.console.username","console"))){
			password = PaasContext.getProperty("ipmi.console.password");
		};
		
		try{
			int j = -1;
			//for(int i=10;i>=1;i--){
				String response = exeLocalIPMICommand("user list |grep "+user, 15, 2, lomIp, name, password);
				if(StringUtils.containsIgnoreCase(response, user)){
					String id = response.split("\\s")[0];
					try {
						j = Integer.parseInt(id);
					}catch(Exception ignore) {}
					//j=i;
					//break;
		        }
			//}
			LOG.DEBUG(BMC.class, "enableIPMIUsers>>> j value is "+j);
			if(j>0) {
				String resp = exeLocalIPMICommand("user set password "+j+" '"+newPassword+"' 20", user, 5, 2, lomIp, name, password);				
				LOG.INFO(BMC.class, "enableIPMIUsers>>>"+lomIp+">>>"+user+">>>"+j+">>>"+resp);
				int status = 1;
				if(StringUtils.startsWithIgnoreCase(resp, "Error")) {
					status = -1;
				}
				try {
					DBAccess.updateNewDB("insert into reparo_ipmi_operation_audit (lom_ip,account,operation_log,status,operation_date) values ('"+lomIp+"','"+user+"','"+("latest password("+newPassword+") update response: "+resp)+"',"+status+",now())");	        		
	        	}catch(Throwable ignore) {}
				exeLocalIPMICommand("user priv "+j+" 4", user, 5, 1, lomIp, name, password);
				exeLocalIPMICommand("user enable "+j, user, 5, 1, lomIp, name, password);
				exeLocalIPMICommand("channel setaccess 1 "+j+" callin=on ipmi=on link=on privilege=4", 5, 1, lomIp, name, password);
				exeLocalIPMICommand("channel setaccess 2 "+j+" callin=on ipmi=on link=on privilege=4", 5, 1, lomIp, name, password);
			}else {
				for(int i=10;i>=1;i--){
					response = exeLocalIPMICommand("user list |grep "+i, 15, 2, lomIp, name, password);
					if(!StringUtils.containsIgnoreCase(response, name)){
						exeLocalIPMICommand("user set name "+i+" "+user, newPassword, 5, 2, lomIp, name, password);
						String resp = exeLocalIPMICommand("user set password "+i+" '"+newPassword+"' 20", user, 5, 2, lomIp, name, password);
						int status = 1;
						if(StringUtils.startsWithIgnoreCase(resp, "Error")) {
							status = -1;
						}
						try {
							DBAccess.updateNewDB("insert into reparo_ipmi_operation_audit (lom_ip,account,operation_log,status,operation_date) values ('"+lomIp+"','"+user+"','"+("latest password("+newPassword+") update response: "+resp)+"',"+status+",now())");
			        	}catch(Throwable ignore) {}
						LOG.INFO(BMC.class, "enableIPMIUsers>>>"+lomIp+">>>"+user+">>>"+i+">>>"+resp);
						exeLocalIPMICommand("user priv "+i+" 4", user, 5, 2, lomIp, name, password);
						exeLocalIPMICommand("user enable "+i, user, 5, 2, lomIp, name, password);
						exeLocalIPMICommand("channel setaccess 1 "+i+" callin=on ipmi=on link=on privilege=4", 5, 2, lomIp, name, password);
						exeLocalIPMICommand("channel setaccess 2 "+i+" callin=on ipmi=on link=on privilege=4", 5, 2, lomIp, name, password);
						break;
			        }
				}
			}	
			
			response = exeLocalIPMICommand("power status", 15, 2, lomIp, user, newPassword);			
			if(StringUtils.containsIgnoreCase(response, "power is o")){				
				LOG.INFO(BMC.class, "enableIPMIUsers>>>result value for>>>"+lomIp+">>>"+user+">>>true");
				return true;
			}else {
				LOG.INFO(BMC.class, "enableIPMIUsers>>>result value for>>>"+lomIp+">>>"+user+">>>false");
			}
		}catch(Exception ignore){}
		LOG.DEBUG(BMC.class, "enableIPMIUsers>>> return value is false");
		return false;
	}
	
	
	public void changeAllPasswords(){
		String user = PaasContext.getProperty("ipmi.console.username","console");
		String password = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username"), m_ospip);
		try{
			int j=-1;
			
			for(int i=10;i>=1;i--){
				String response = exeCommonIPMICommand("user list |grep "+i, 15, 2, user, password);
		        if(StringUtils.containsIgnoreCase(response, "cloudmgr")){
					exeCommonIPMICommand("user set password "+i+" reparo_admin1", "cloudmgr", 5, 2, user, password);
		        }else if(StringUtils.containsIgnoreCase(response, "root")){
					exeCommonIPMICommand("user set password "+i+" reparo_admin1", "root", 5, 2, user, password);
		        }else if(StringUtils.containsIgnoreCase(response, "console")){
					j=i;
		        }
			}
			
			if(j>0) {
				exeCommonIPMICommand("user set password "+j+" reparo_admin1", "console", 5, 2, user, password);
			}
			
		}catch(Exception ignore){}
		
	}
	
	
	
	
	public boolean solActivateWithLogin(String command) {
    	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

		String logfile = m_ospip+"_minios.log";
		String password = PaasContext.getIPMIPassword("cloudmgr", m_ospip);
		if(StringUtils.isNotBlank(password)) {
			password = password.replaceAll("\\$", "\\\\\\$");
		}
		String deactivate = "ipmitool -I lanplus -N 5 -H "+m_ospip+" -U cloudmgr -P '"+password+"' sol deactivate" ;
		
		String activate = "../ipmitool -I lanplus -N 5 -H "+m_ospip+" -U cloudmgr -P '"+password+"' sol activate > "+appWorkPath+"/logs/" + logfile ;
				
		try{
			int c = 3;
			while(c>0){
				c--;
				IPMITool.solExec(this, deactivate, 20);								
				Thread.sleep(3000);
			}
		}catch(Exception ignore){}
					
		
		boolean r = IPMITool.solExecASyncLogin(activate, logfile, command);
		
		
		if(r){
			LOG.INFO(this, "Adding entry to memcache: " +logfile+" = "+ PaasContext.getFQDN());
			CacheManager.getInstance().set(logfile, PaasContext.getFQDN(), 3600*24*7);
		}
		
		return r;
	}
	
	public String solActivate(int timeout, boolean async, String keyword, String password) {
    	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

		String logfile = m_ospip+".log";
		if(!async){
			logfile = m_ospip+"_"+new Date().getTime()+".log";
		}
		if(StringUtils.isBlank(password)) {
			password = PaasContext.getIPMIPassword("cloudmgr", m_ospip);
			if(StringUtils.isNotBlank(password)) {
				password = password.replaceAll("\\$", "\\\\\\$");
			}
		}
		//Added for cleanup
		String deactivate = "ipmitool -I lanplus -N 5 -H "+m_ospip+" -U cloudmgr -P '"+password+"' sol deactivate" ;
		String activate = "../ipmitool -I lanplus -N 5 -H "+m_ospip+" -U cloudmgr -P '"+password+"' sol activate > "+appWorkPath+"/logs/" + logfile ;
		
		try{
			int c = 3;
			while(c>0){
				c--;
				IPMITool.solExec(this, deactivate, 20);								
				Thread.sleep(3000);
			}
		}catch(Exception ignore){}
					
		String localresp = "";
		if(async){
			localresp = IPMITool.solExec(this, activate.substring(3), timeout);
			//IPMITool.solExecAsync(activate, timeout);
		}else{
			localresp = IPMITool.solExecSync(activate, timeout, logfile, keyword);
		}
		LOG.DEBUG(this, "SOL activation response: "+localresp);
		if(async){
			LOG.INFO(this, "Adding entry to memcache: " +m_ospip+".log = "+ PaasContext.getFQDN());
			CacheManager.getInstance().set(m_ospip+".log", PaasContext.getFQDN(), 3600);
		}
		return localresp;
	}
	
	public String getSolActivateLog(String assetid, String logFile, boolean close) {
		
		if(StringUtils.isBlank(logFile)) {
			LOG.ERROR(this, "No logFile passed");
			return null;
		}
		
        final String sessionName = logFile.replaceAll("\\.", "");

    	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

		File log = null;
		String logString = null;
		Process process = null;
		try{ 
    		String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
    		log =  new File(appWorkPath+"/logs/"+logFile);	
    		if(!log.exists()) {
    			LOG.ERROR(this, "No logFile exist: "+log.getPath());
    			return null;
    		}
    		LOG.DEBUG(this, "Start to read and store sol log for "+logFile+". Log path is "+ log.getPath());
    		try{  
    			try{
	    			if(!close){
	    	        	File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
	    	        	if (!ipmiScripts.exists()) {
	    	        		ipmiScripts =  new File(PaasContext.getHome()+"/../"+scriptsHome);
	    	        	}
	    	        	//String[] cmd = { "bash","-c" ,"screen -S test_"+logFile+" -p 0 -X stuff '^M'" };  
	    				String[] cmd = { "bash","-c" ,"tmux send-keys -t test_"+sessionName+" Enter" };
	    	            ProcessBuilder pb = new ProcessBuilder(cmd);
	    	            pb.directory(ipmiScripts);
	    	            process = pb.start();	    	            
	    			}
    			}catch(Exception ignore){}
        		
    			logString = FileUtils.readFileToString(log, "utf-8");
        		LOG.DEBUG(this, "sol log for "+logFile+" is >>>"+ logString);
        		
        		Process process2 = null;
        		try{
        			String[] cmd2 = { "bash","-c" ,"timeout 60 cat "+appWorkPath+"/logs/"+logFile+" | ansi2txt | col -bp |tee "+appWorkPath+"/logs/"+logFile+".txt" };
                	LOG.INFO(IPMITool.class, "start to execute: " + cmd2[2]);
                	
                	ProcessBuilder pb2 = new ProcessBuilder(cmd2);
                	pb2.redirectErrorStream(true);                	            	
            		pb2.directory(new File(PaasContext.getHome()+"/"+scriptsHome+"/"));        		
            		process2 = pb2.start();
            		StringBuilder response = new StringBuilder();
	            	InputStream is = process2.getInputStream();
	                InputStreamReader isr = new InputStreamReader(is);
	                BufferedReader br = new BufferedReader(isr);
	                String temp;
	                while ((temp = br.readLine()) != null) {
	                    response.append(temp+"\n");
	                }
	                int exitValue = -1;
	                try {
	                    exitValue = process2.waitFor();
	                    LOG.INFO(IPMITool.class, "Exit Value for command "+cmd2[2]+" is " + exitValue);
	                } catch (InterruptedException e) {
	                    //ignore
	                }
	                
	                //File log2 =  new File(PaasContext.getHome()+"/"+scriptsHome+"/"+logFile+".txt");
	            	if(exitValue==0){
	            		logString = response.toString();
	            	}
        		}catch(Exception e){
            		LOG.ERROR(IPMITool.class, "error happens during exec ansi2txt>>>"+e.getMessage());
        		} finally {
        			if (null != process2) {
        				try {
        					process2.destroy();
						} catch (Exception ignore) {
							// ignore
						}
        			}
				}
                
            	if(StringUtils.isNotBlank(logString)&&logString.contains("[Hardware Error]")){
            		close=true;
            	}            	
            		            	
        	}catch(Exception e){
        		LOG.ERROR(IPMITool.class, "error happens during getSolActivateLog>>>"+e.getMessage());
        	}
    		finally{
    			File logTxt =  new File(appWorkPath+"/logs/"+logFile+".txt");
                if(logTxt.exists()){
                	logTxt.delete();
                }
    		}
    		
            return logString;
            
    	}catch(Exception e){
    		LOG.ERROR(this, "getSolActivateLog for asset "+assetid+" read or store to cms failed: "+e.getMessage());
    	}finally{
    		if (null != process) {
				try {
					process.destroy();
				} catch (Exception ignore) {
					// ignore
				}
			}
    		if(close){   			
    			if(log.exists()){
    				log.delete();
    			}
    			//String[] cmd = { "bash","-c" ,"screen -X -S test_"+logFile+" quit" };                  
				String[] cmd = { "bash","-c" ,"tmux kill-session -t test_"+sessionName };                
	        	ProcessBuilder pb = new ProcessBuilder(cmd);
	        	String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
	        	File ipmiScripts = new File(PaasContext.getHome()+scriptsHome);
	        	if (!ipmiScripts.exists()) {
	        		ipmiScripts =  new File(PaasContext.getHome()+"/../"+scriptsHome);
	        	}
	        	pb.directory(ipmiScripts);       
	    		try {
					 pb.start();
				} catch (IOException ignore) {}
			}
    	}
		
		return null;
	}


	
	public boolean solDeActivate(String ip, String assetid,String action) {
		
		if(StringUtils.isBlank(ip)) {
			LOG.ERROR(this, "No ip passed");
			return false;
		}
		try{    	
			
			if(StringUtils.equalsIgnoreCase(action, CONSOLEOPEATION.CLOSE.toString())){
				String command = "ipmitool -I lanplus -N 5 -H "+ip+" -U cloudmgr "+
						"-P '" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), ip) + "' sol deactivate" ;
				String localresp = IPMITool.solExec(this, command, 120);
				LOG.INFO(this, "SOL deactivation return status: "+localresp);
			}
	    	String appWorkPath = PaasContext.getProperty("reparo.work.path", "/ebay/config");

    		//String scriptsHome = PaasContext.getProperty("ipmitool.scripts");
    		File log =  new File(appWorkPath+"/logs/"+ip+".log");	    		
    		LOG.INFO(this, "Start to read and store pxeboot log for asset "+assetid+". Log path is "+ log.getPath());
    		
    		String logString = FileUtils.readFileToString(log, "utf-8");
    		LOG.DEBUG(this, "pxeboot log for asset "+assetid+" is >>>"+ logString);
    		
//    		JSONObject userData = StateServer.getInstance().getReparoUserData(assetid);
//            if (userData == null) {
//                userData = new JSONObject();
//            }
            JSONObject pxebootLogData = new JSONObject();
            Pattern pattern = Pattern.compile("(.*)minios-[a-zA-Z0-9]+ login(.*)", Pattern.DOTALL);
            Matcher match = pattern.matcher(logString);
            pxebootLogData.put("result", match.matches());
            pxebootLogData.put("time", System.currentTimeMillis());
            pxebootLogData.put("details", logString);
            
//            userData.put("latest_pxebootlog", pxebootLogData);
//            StateUpdate.setReparoUserData(assetid, userData, "reparo_admin", "Set latest pxeboot log");
            
            //CLCM-5869 Stop Reparo form attaching pxeboot.log files to SNow tickets
            /*
            try {
                Entity ticket = LifeCycleManager.getInstance().checkBreakfixTicket(assetid, false);
                if(ticket != null) {
                    String ticketId = ticket.get(StateConstants.ID);
                    TraceAndSnowService.getService().addAttachment(ticketId, "pxeboot.log", logString, "0", false);
                    LOG.INFO(this, "upload pxe boot log for " + assetid + " to ticket " + ticketId);
                }
            } catch (Exception e) {
                LOG.ERROR(this, "error happens during upload log to trace ticket");
            }*/
            
            try {
                MongoReparoLogfileDao.getInstance().createEntry(assetid, "", "pxe-boot", match.matches() ? "":"error boot into minios", logString, match.matches(),null);
            } catch (Exception e) {
                LOG.ERROR(this, "error happens during write log to mongodb");
            }
            
    	}catch(Exception e){
    		LOG.ERROR(this, "Pxeboot log for asset "+assetid+" read or store to cms failed: "+e.getMessage());
    	}
		
		//Now delete the log file created
		String resp = IPMITool.deleteLog(ip+".log", 120);
		LOG.INFO(this, "Log file delete status: "+resp);
		return true;
	}

	private Entity getDHCPCredential(DHCPUSERS user, boolean factoryDefaults) {
		Entity dhcpUserEntity = new Entity(Entity.MINIOS_SERVICE, "Credentials", user.toString());
		String defaultUser = null;
		String defaultPassword = null;
		String newUser = null;
		String newPassword = null;

		if (factoryDefaults) {
			if (PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username") != null) {
				defaultUser = PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username");
				defaultPassword = PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".password");
			} else {
				defaultUser = PaasContext.getProperty("ipmi.factory.hp.username");
				defaultPassword = PaasContext.getProperty("ipmi.factory.hp.password");
			}
		} else {
			defaultUser = PaasContext.getProperty("ipmi.post.provision.username");
			defaultPassword = PaasContext.getProperty("ipmi.post.provision.password");
		}
     
		switch (user) {
			case CLOUDMGR:
				newUser = PaasContext.getProperty("ipmi.username");
				newPassword = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_ospip);
				break;

			case CONSOLE:
				newUser = PaasContext.getProperty("ipmi.console.username");
				newPassword = PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username"), m_ospip);;
				break;

			default:
		}

		if (StringUtils.isNotBlank(defaultUser) && StringUtils.isNotBlank(defaultPassword) &&
			StringUtils.isNotBlank(newUser) && StringUtils.isNotBlank(newPassword)) {
			dhcpUserEntity.set(StateConstants.DEFAULT_USER, defaultUser);
			dhcpUserEntity.set(StateConstants.DEFAULT_PASSWORD, defaultPassword);
			dhcpUserEntity.set(StateConstants.NEW_USER, newUser);
			dhcpUserEntity.set(StateConstants.NEW_PASSWORD, newPassword);
		} else {
			return null;
		}

		return dhcpUserEntity;
	}
	
	private void delayExecutingCommand() {
		try {
            Thread.sleep(5000);
        } catch (InterruptedException e) {
            //ignore
        }
	}
	
	public Future<String> spcEndpoint() {
		ExecutorService spcThreadService = PaasContext.newFixedThreadPool(1,5000);
		Future<String> future = spcThreadService.submit(new Callable<String> (){
			@Override
			public String call() {
				EntityResult result = StateServer.getInstance().getPolicyGroupFromSubnetByAssetId(BMC.this.m_assetid);
				List<String> testedSpcs = new ArrayList<>();
				int retry = 2;
				boolean testResult = false;
				if(null != result && result.getTotalNum() > 0) {
					for(Entity spcEntity : result.getResult()) {
						String spc = SPCCommonService.bmcEndpoint(spcEntity);
						if(StringUtils.isNotBlank(spc)){
							if(testedSpcs.contains(spc)){
								continue;
							}
							testedSpcs.add(spc);
							for(int i = 0 ; i < retry ; i ++) {
								String spcUrl = spc;
								if (!spcUrl.endsWith("bmc") && !spcUrl.endsWith("bmc/")) {
									spcUrl = spcUrl + (spcUrl.endsWith("/")?"":"/") + "bmc";
								}
								JSONObject params = new JSONObject();
								params.put("spc_endpoint", spcUrl);
								String bmcTestResult = SPCBMCApiClient.getInstance().performCmd(BMC.this, BMCOperation.BMCTEST, params);
								LOG.DEBUG(this, String.format("spc %s test result %s", spc,bmcTestResult));
								if(StringUtils.equalsIgnoreCase(bmcTestResult, "true")) {
									testResult = true;
									spc = spc.startsWith("https://") ? spc.replaceAll("https://", "") : spc;
									spc = spc.startsWith("http://") ? spc.replaceAll("http://", "") : spc;
									spc = spc.contains(":") ? spc.substring(0, spc.indexOf(":")) : spc;
									spcEndPoint = spc;
								}
								if(testResult) break;
							}
						}
						if(testResult) break;
					}
				}
				return spcEndPoint;
			}
		});
		return future;
	}
	
	private static SSHManager connectToSPC(String tar) {
		if (StringUtils.isBlank(tar)) {
			LOG.ERROR(BMC.class, "Target for SPC endpoint is missing.");
			return null;
		}
		String region = null;
		if (!tar.contains(".")) {
			LOG.ERROR(BMC.class, "Target for SPC endpoint(" + tar + ") is invalid and it will use the default one..");
			region = "phx";
		}
		String[] splited = tar.split("\\.");
		if (splited == null || splited.length == 0 || splited.length < 3) {
			LOG.ERROR(BMC.class, "Target for SPC endpoint(" + tar + ") is invalid and it will use the default one.");
			region = "phx";
		} else if(splited.length == 6) {
			//for eaz assets
			LOG.INFO(BMC.class, "connect to eaz spc "+tar);
			region = "phx";
		}else{
			region = splited[2];
		}
		String username = PaasContext.getProperty("ipmi.username", "cloudmgr");
		final SSHManager ssh = new SSHManager(username, tar);
		String keypath = PaasContext.getHome() + "WEB-INF/classes/config/osp/cloudmgr_phx.pkey";
		LOG.DEBUG(BMC.class, "Keypath is " + keypath + ". region is "+region);
		try {
			ssh.setKey(keypath, null);
		} catch (Exception e) {
			LOG.ERROR(BMC.class, e, "Key setting failed.");
			return null;
		}
		try {
			return (ssh.login(CONNECT_TIMEOUT) ? ssh : null);
		} catch (Exception e) {
			LOG.ERROR(BMC.class, e, "LogIn failed.");
			return null;
		}
	}
	
	private String sshExecUserCmd(String action, String spcep, String lomip, int timeout, boolean useCloudMgr) throws Exception {
		SSHManager ssh = connectToSPC(spcep);
		if (ssh==null) {
			throw new Exception("SPC server ssh failed");
		}
		LOG.DEBUG(this, "SSH SPC server successfully.");
		try {
			String command = ("list".equals(action) ? "/dhcp/bin/" + PaasContext.getProperty("ilom.user", "ilom_user")
					: "/dhcp/bin/" + PaasContext.getProperty("ilom.control", "ilom_control"));
			command += " -hw " + m_mfg.toLowerCase() + " -h " + lomip + " -a " + action;
			LOG.DEBUG(this, "BMC ILOM command on SPC server(ssh " + ssh.getIP() + "): " + command);
			String dhcpres = null;
			String duser = null;
			String dpwd = null;
			if (!useCloudMgr) {
				if (PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username") != null) {
					duser = PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username");
					dpwd = PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".password");
				} else {
					duser = PaasContext.getProperty("ipmi.factory.hp.username");
					dpwd = PaasContext.getProperty("ipmi.factory.hp.password");
				}
				// Use the factory default login
				if ((m_auth == null) || m_auth.equals(duser)) {
					// execute CMD
					String result = sshExec(ssh, command+" -u "+duser+" -p "+dpwd, timeout);
					if (isPass(result) || isPoweroff(result) || isConnError(result)) {
						m_auth = duser;
						return result;
					}
					if (dhcpres == null) {
						m_auth = null;
						dhcpres = result;
					}
				}
				try {
					Thread.sleep(5000);
				} catch (InterruptedException e) {
					// ignore
				}
				if ((m_auth == null) || m_auth.equals(PaasContext.getProperty("ipmi.console.username"))) {
					// execute CMD
					String result = sshExec(ssh, command + " -u " + PaasContext.getProperty("ipmi.console.username")
							+ " -p '" + PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username"), lomip)+"'", timeout);
					if (isPass(result) || isPoweroff(dhcpres) || isConnError(result)) {
						m_auth = PaasContext.getProperty("ipmi.console.username");
						return result;
					}
					if (dhcpres == null) {
						m_auth = null;
						dhcpres = result;
					}
				}
			}
			try {
				Thread.sleep(5000);
			} catch (InterruptedException e) {
				// ignore
			}
			if ((m_auth == null) || m_auth.equals(PaasContext.getProperty("ipmi.username"))) {
				String result = sshExec(ssh, command + " -u " + PaasContext.getProperty("ipmi.username") + " -p '"
						+ PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), lomip)+"'", timeout);
				if (isPass(result) || isPoweroff(dhcpres) || isConnError(result)) {
					m_auth = PaasContext.getProperty("ipmi.username");
					return result;
				}
				if (dhcpres == null) {
					m_auth = null;
					dhcpres = result;
				}
			}
			return dhcpres;
		} catch (Exception ex) {
			LOG.DEBUG(this, "CONNERROR ssh [" + action + "]: " + BMC.getDHCPServer(m_tla) + " Error: " + ex.toString());
			return "CONNERROR checking status: " + BMC.getDHCPServer(m_tla) + " Error: " + ex.toString();
		} finally {
			if (ssh != null) {
				disconnect(ssh);
			}
		}
	}
	
	
	private boolean validateBMCModel(){
		if (StringUtils.isBlank(m_rackid) || StringUtils.isBlank(m_mfg) || StringUtils.isBlank(m_ospip)) {
			LOG.DEBUG(this, "Malformed BMC Tools request, missing rack/mfg/lom");
			return false;
		}
		return true;
	}
}
