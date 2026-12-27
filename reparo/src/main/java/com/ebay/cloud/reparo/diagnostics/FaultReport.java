package com.ebay.cloud.reparo.diagnostics;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.sf.json.JSONObject;
import vjo.dsf.utils.Currency;

import org.apache.commons.lang.StringUtils;
import org.jsoup.helper.StringUtil;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.Phantom;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.diagnostics.diskreadonly.DiskReadOnlyCheckUtil;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.IPMIManager;
import com.ebay.cloud.reparo.jobs.JobMap;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.net.NoSManager;
import com.ebay.cloud.reparo.network.NetworkValidationTools;
import com.ebay.cloud.reparo.network.PortAutomationManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.nova.phantom.HypervisorData;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NotifyCustomerUtil;
import com.ebay.cloud.reparo.util.ProcessPayload;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.esf.org.apache.jasper.tagplugins.jstl.core.Set;
import com.ebay.trace.ws.client.common.vo.KeyValue;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * FaultReport to capture diagnostic inspection
 */
public class FaultReport {

    public enum STATUS {
        OK, WARNING, DOWN
    };

    /*
     * Important!  These FAULT codes are mapped in base.properties:
     *      diagnostics.fault.<CODE>.contact
     *      diagnostics.fault.<CODE>.description
     * When adding a new fault, the team owner and description
     * must be added to base.properties as well.
     */
    public enum FAULT {
        AGENT, BIOS, BMC, CLAW, CMS, DHCP, DNS, DISKFULL, HARDWARE, PXEBOOT, IAAS, IPMI, LOM, LOMIP, MINIOS, BOOTORDER, BOOTORDEREXECUTION, SERIALMISMATCH, POWER, MEMORY, MAINBOARD, CPU, GPU, NIC, SKU,
        NETDB, ODB, PAAS, PAYLOAD, PING, POWEROFF, PROCTOR, RAID, SALT, STATEHUB, STRATUSMODEL, STRATUSERROR, 
        VCENTER, FLASK, TRACE, ZSTORE, NETRANGER, NOVA, CEPH, NETWORKCONFIG, RACKLEVEL, CYCLADE, CASSINIERROR, FAN,
        SWITCHBUILD, PHANTOM, CMPAAS, C3ERROR, IRONIC, TESS, RAS, NEUTRON, DISKREADONLY, WORKFLOW, DISK, OLDPAYLOAD, HWVALIDATIONNOEXECUTE,NOS, PERFORMANCE, TASK_FAILURE
    };

    public enum REMEDIATION {
        BIOSBOOT, BOOTSTRAPASSET, C3NONHVADMIN, CALADMIN, CASSINIADMIN, DELETECOMPUTE, 
        EVALADMIN, FIXLOM, HADOOPADMIN, HADOOPTICKET, HEALTHY, 
        JIRATICKET, JOBRUNNING, MARKHEALTHY, MARKUNHEALTHY, 
        MIGRATE, LIVEMIGRATION, MOPSADMIN, MOVENORMAL, MOVESACHECK, NONSTRATUS,
        ONBOARDING, OFFBOARDC3HYPERVISOR, OPENSTRATUSADMIN, 
        PAYPAL, PXEBOOT, PXEREBOOT, PXERESET, POWERCYCLE, 
        RACKMAINTENANCE, REBOOT, REGISTERASSET, RESETASSET, RESETESX, SASRVTICKET, FIXASSET, SEARCHTICKET, 
        TESTVM, TICKETOPEN, UNBOOTSTRAP, VOYAGERADMIN, ZOOMADMIN, IRONICADMIN, INFRAHVADMIN, FIXC3HYPERVISOR,
        TECHREFRESH, NULL
    };

    private final Entity m_rack;
    private final Entity m_status;
    private final Entity m_asset;
    private final Entity m_server;
    private final int m_vmcount;
    private final boolean m_interactive;
    private final boolean m_hardcheck;
    private final boolean m_bypassboot;
    private final boolean m_stratusrack;
    private final StringBuffer m_fault;
    private final StringBuffer m_hwfault;
    private final List<FAULT> m_faults;
    private final List<FAULT> m_hwfaults;
    private StringBuffer m_details;
    private boolean m_pingable = false;
    private boolean m_skiplomcheck = false;
    
	private int m_miniosretries = 0;
    private String m_adminstatus = null;
    private String m_assetstatus = null;
    private JobMap m_jobmap = null;
    private REMEDIATION action = null;
    private Map<String, DOMAIN> m_domains = new ConcurrentHashMap<>();

    public void setSkiplomcheck(boolean skiplomcheck) {
		this.m_skiplomcheck = skiplomcheck;
	}
    
	public FaultReport() {
        m_rack = null;
        m_asset = null;
        m_server = null;
        m_vmcount = 0;
        m_fault = new StringBuffer();
        m_hwfault = new StringBuffer();
        m_details = new StringBuffer();
        m_faults = new ArrayList<FAULT>();
        m_hwfaults = new ArrayList<FAULT>();
        m_status = new Entity(Entity.DIAGNOSTICS_SERVICE, "internal", "generic");
        // Is this run via the UI (additional tests are run)
        m_interactive = false;
        m_hardcheck = false;
        m_bypassboot = true;
        m_stratusrack = true;
    }
    
    public FaultReport(Entity rack, Entity asset, Entity server, int vmcount, 
            boolean hardcheck, boolean interactive, boolean bypassboot) {
    	this(rack, asset, server, vmcount, hardcheck, interactive, bypassboot, null);
    }

    public FaultReport(Entity rack, Entity asset, Entity server, int vmcount, 
        boolean hardcheck, boolean interactive, boolean bypassboot, Boolean hasVMs) {
        m_rack = rack;
        m_asset = asset;
        m_server = server;
        m_vmcount = vmcount;
        m_fault = new StringBuffer();
        m_hwfault = new StringBuffer();
        m_details = new StringBuffer();
        m_faults = new ArrayList<FAULT>();
        m_hwfaults = new ArrayList<FAULT>();
        m_status = new Entity(Entity.DIAGNOSTICS_SERVICE, "internal", asset.getName());
        // Is this run via the UI (additional tests are run)
        m_interactive = interactive;
        // Elevate some WARNING to ERROR if hard checks enforced.
        m_hardcheck = hardcheck;
        // Bypass minios and health check associated with PXE boot/register asset
        m_bypassboot = bypassboot;
        m_stratusrack = Validator.isStratusRack(m_rack.get(StateConstants.OWNER));

        if (m_server != null) {
            m_adminstatus = m_server.get(StateConstants.ADMINSTATUS);
            m_assetstatus = m_server.get(StateConstants.ASSETSTATUS);
        }

        if ("Maintenance".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS))) {
            m_status.set("maintenanceDays", 
                Integer.toString(DateUtil.daysBefore(m_asset.get(StateConstants.UPDATED))));
        }
    
        if ((m_server != null) && "SACHECK".equalsIgnoreCase(m_adminstatus)) {
            m_status.set("sacheckDays", 
                Integer.toString(DateUtil.daysBefore(m_server.get(StateConstants.UPDATED))));
        }

        if (!StringUtils.isBlank(m_asset.get(StateConstants.UPDATED))) {
            m_status.set(StateConstants.UPDATED, m_asset.get(StateConstants.UPDATED));
        }

		if (hasVMs == null) {
			hasVMs = StateServerUtil.hasVMs(m_asset) || StateServerUtil.hasVMs(m_server);
		}
		if (m_server != null && hasVMs) {
			m_status.set("vmcount", Integer.toString(vmcount));
		}
    }
    
    //test only
    public void setPingable(boolean pingable){
    	m_pingable = pingable;
    }
    
    public void run(String trigger) {
        ExecutorService executor = PaasContext.newFixedThreadPool(10, 90000);
        List<Future<Void>> futures = new ArrayList<Future<Void>>();
        final FaultReport report = this;
        long start = System.currentTimeMillis();
        final SSH ssh;
        try {
            if (m_server != null) {
                m_pingable = NetworkUtil.ping(m_server.getName());
                m_status.set("ping", Boolean.toString(m_pingable));
                m_status.set("ping_ip", m_server.getName());
                ssh = new SSH(m_asset, m_server, m_pingable);
                if (!m_pingable) {
                    addFault(FaultReport.FAULT.PING,
                        "ping_failure", "PING failed.",
                        "PING FAILED " + m_server.getName());
                }
            } else {
                m_status.set("ping_ip", "No node server");
                ssh = null;
            }
            final Model model = new Model(m_asset, m_server, false);
            STATUS mstatus = model.status(this);
            m_status.set("model", mstatus.toString());

            if(!m_skiplomcheck){
	            futures.add(executor.submit(new Callable<Void>() {
	                public Void call() throws Exception {                       
	                    STATUS bmc = STATUS.OK;                                        
	                    BMCTools bmctools = new BMCTools(m_rack.getName(), m_asset.getName(),
	                        m_asset.get(StateConstants.MANUFACTURER), 
	                        m_asset.get(StateConstants.MAC), 
	                        m_asset.get(StateConstants.ETHMAC), 
	                        model.getLomIP(), 
	                        m_asset.get(StateConstants.BMC_IPADDRESS),
	                        model.getLomFQDN(), 
	                        (m_server == null));
	                    // Perform BMC reset if we can login to the box
	                    bmctools.setSSH(ssh);
	                                        
	                    bmc = bmctools.status(report);
	                	m_status.set("bmc", bmc.toString());
	                    
						if ((bmc == STATUS.OK)
								&& PaasContext.getBooleanProperty("bmc.userlist.enable", false)) {
							String users = null;
							SKUReport skureport = new SKUReport(m_rack.getName(), m_asset);
							String payload = skureport.loadYamlPayload(skureport, null, trigger);
							if (!StringUtils.isBlank(payload)) {
								ProcessPayload converter = new ProcessPayload(payload);
								users = converter.getBmcUsers();
								LOG.INFO(this, "user list from minios payload: " + users);
							}
							if (!StringUtils.isBlank(users)) {
								m_status.set("bmc_users", users);
							} else {
								users = bmctools.getBMC().bmcLOMUsers();
								if (!StringUtils.isBlank(users)) {
									m_status.set("bmc_users", users);
								}
							}
						}
	                    return null;  
	                }
	            }));
            }

            futures.add(executor.submit(new Callable<Void>() {
                public Void call() throws Exception {
                	if(m_interactive){
                		m_jobmap = new JobMap(JobMap.FILTER.ID, m_asset.getName(), -7);
                	}
                    return null;
                }
            }));

            // If no Node server AND (!Healthy || !faultdomain) check minios 
            // unless told to bypass
            if (!m_bypassboot &&
                (m_server == null) &&
                (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN)) ||
                !"Healthy".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS)))) {
                futures.add(executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {                  
                        MiniOS mdiag = new MiniOS(m_rack.getName(), 
                        m_asset.get("serial"), m_asset.get("classOfService"), 
                        StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN)));
                        STATUS minios = mdiag.status(report);
                        m_status.set("minios", minios.toString());
                        if (m_status.contains("minios_retries")) {
                            m_miniosretries = Integer.parseInt(m_status.get("minios_retries"));
                        }
                        return null;
                    }
                }));
            }

            if (m_server != null) {
            	//get C3 diagnostics
            	if ( DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,m_asset.getName()) &&
                        "RR-OpenStratus".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE))){
                    if(m_vmcount > 0) {
	            		futures.add(executor.submit(new Callable<Void>() {
	                        public Void call() throws Exception {
	                        	Phantom phantom = new Phantom();
	                        	STATUS c3status = phantom.status(report, m_server.get(StateConstants.FQDN));
	                        	m_status.set("c3_health_diagnostics", c3status.toString());
	                            return null;
	                        }
	                    }));
	                }

					/*
                    if (m_pingable) {
						final String ssh_host = m_server.get(StateConstants.FQDN);
						futures.add(executor.submit(new Callable<Void>() {
							public Void call() throws Exception {
								Boolean writable = DiskReadOnlyCheckUtil.isRootFSWritable(ssh_host);
								if (writable != null && !writable) {
									report.addFault(FaultReport.FAULT.DISKREADONLY, "disk_readonly_failure",
											"DISKREADONLY check failed.", "DISK READONLY in " + m_server.getName());
								}
								return null;
							}
						}));
					}*/
				}

                // Check netranger to determine if server is in traffic            
                futures.add(executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {                  
                        NetRanger netranger = new NetRanger(m_asset, m_server);
                        STATUS netstatus = netranger.status(report);
                        m_status.set("netranger", netstatus.toString());
                        return null;
                    }
                }));
                
                
                // Only run Service tests if in UI/interative mode, not nightly.
                if (m_interactive) {
                    futures.add(executor.submit(new Callable<Void>() {
                        public Void call() throws Exception {                  
                            Service svcs = new Service(m_asset, m_server, m_pingable);
                            STATUS svcsstatus = svcs.status(report);
                            m_status.set("services", svcsstatus.toString());
                            return null;
                        }
                    }));
                }

                // Note: Disk usage limited to ESX boxes for now
                if (ssh != null && ssh.canLogin()) {
                    futures.add(executor.submit(new Callable<Void>() {
                        public Void call() throws Exception {                  
                            Server server = new Server(ssh, m_asset, m_server);
                            STATUS serverstatus = server.status(report);
                            m_status.set("server", serverstatus.toString());
                            return null;
                        }
                    }));
                }
                
                // get puppet facts                 
                if (m_interactive && 
                    (PaasContext.getBooleanProperty("puppet.service.enable", true) ||
                     (ssh != null))) {
                    futures.add(executor.submit(new Callable<Void>() {
                        public Void call() throws Exception {                  
                            Puppet puppet = new Puppet(ssh, m_asset, m_server);
                            STATUS puppetstatus = puppet.status(report);
                            m_status.set("puppet", puppetstatus.toString());
                            return null;
                        }
                    }));
                }

                if (Vcenter.ESX.equals(m_server.get("type"))) {
                    futures.add(executor.submit(new Callable<Void>() {
                        public Void call() throws Exception {                  
                            Vcenter vcenter = new Vcenter(m_asset, m_server, ssh, m_pingable);
                            STATUS vcenterManagerStatus = vcenter.managerStatus(report);
                            m_status.set("vcenter_manager", vcenterManagerStatus.toString());
                            STATUS vcenterstatus = vcenter.status(report);
                            m_status.set("vcenter", vcenterstatus.toString());
							if (vcenterstatus == STATUS.DOWN) {
								m_status.set(StateConstants.SERVICE_FAULT, FaultReport.FAULT.VCENTER.toString());
							}
                            return null;
                        }
                    }));
                }

				if (m_asset.get(StateConstants.ETHMAC) != null) {
					futures.add(executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							NetworkValidationTools nvt = new NetworkValidationTools(m_rack.getName(), m_asset,
									m_server);
							STATUS network_status = nvt.validateNodeServerandSubnet(report);
							m_status.set("network_status", network_status.toString());
							return null;
						}
					}));
				}
            }
            
            //run sku report
            try {
                SKUReport skureport = new SKUReport(m_rack.getName(), m_asset);
                boolean reportStatus = skureport.run(trigger);
                if (!reportStatus) {
                	addReport(skureport);
                    if (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN))) {
                        m_status.set("sku_report", STATUS.DOWN.toString());                        
                    } else {
                        m_status.set("sku_report", STATUS.WARNING.toString());
                    }
                    m_status.set("sku_report_fault", skureport.getStatus("details"));
                    if (StringUtils.isNotBlank(skureport.getStatus("details"))) {
                    	m_details.append("\nSKU Validation: " + skureport.getStatus("details") +"\n");
                    }
                } else {
                    m_status.set("sku_report", STATUS.OK.toString());
                }
            } catch (Exception ex) {
                LOG.DEBUG(this, "Expception occured while running SKU Report");
            }
            
            executor.shutdown();
            // Wait for up to 4 minutes for all threads to finish
            try {
                executor.awaitTermination(240, TimeUnit.SECONDS);
            } catch (Exception ex) {
                LOG.DEBUG(this, "Executor timed out");
            }
        } finally {
            for (Future<Void> future : futures) {
                if (!future.isDone()) {
                    future.cancel(true);
                }
            }
            executor.shutdownNow();
        }
            
        // Must have passed minios or have a fault domain to check health
        if (!m_bypassboot &&
            (!StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN)) ||
             STATUS.OK.toString().equals(m_status.get("minios")))) {
            Health health = new Health(m_asset, m_server, m_hardcheck || m_interactive);
            STATUS hstatus = health.status(this);
            m_status.set("health", hstatus.toString());
        }

        // Check burn-in has passed
//        try {
//            JSONObject userData = StateServer.getInstance().getReparoUserData(m_asset.getName());
//            if (userData != null) {
//                JSONObject burninData = userData.getJSONObject("latest_burnin");
//                if (burninData != null) {
//                    if (burninData.containsKey("result") && !burninData.getBoolean("result")) {
//                    	
//                    	if(!burninData.containsKey("details") || 
//                    			(StringUtils.isNotBlank(burninData.getString("details")) && burninData.getString("details").toLowerCase().indexOf("timed out after")>-1)){
//                    		//ignore burn-in failure here
//                    	}else{
//                    		String details = "Burn-in failed";
//	                    	if (burninData.containsKey("details") && StringUtils.isNotBlank(burninData.getString("details"))) {
//	                    		details = burninData.getString("details");
//	                    	}
//	                        this.addFault(FAULT.DISK, "Burn-in failed", "Burn-in failed", details);
//                    	}
//                    }
//                }
//            }
//        } catch (Exception e) {
//            LOG.ERROR(e, "Failed to check burn-in result");
//        }
        
        
        // Check hw-validation has passed
        try {
            if(!Boolean.parseBoolean(PaasContext.getProperty("hw.diagnostic.dryrun", "true"))) {
                JSONObject userData = StateServer.getInstance().getReparoUserData(m_asset.getName());
                if (userData != null) {
                    JSONObject hwValidationData = userData.getJSONObject("latest_hwvalidation");
                    if (hwValidationData != null) {
                        if (hwValidationData.containsKey("result") && !hwValidationData.getBoolean("result")) {
                            if(hwValidationData.containsKey("reason") && FaultReport.FAULT.STRATUSERROR.toString().equals(hwValidationData.get("reason"))) {
                                if(hwValidationData.containsKey("details")) {
                                    this.addFault(FAULT.HWVALIDATIONNOEXECUTE, "HW validation not execute correctly", "HW validation no execute", hwValidationData.getString("details"));
                                } else {
                                    this.addFault(FAULT.HWVALIDATIONNOEXECUTE, "HW validation not execute correctly", "HW validation no execute", "HW validation no execute");
                                }
                            } else if(hwValidationData.containsKey("reason") && StringUtils.isNotBlank(hwValidationData.getString("reason")) && hwValidationData.getString("reason").toLowerCase().contains("crash")) {
                            	this.addFault(FAULT.HARDWARE, "HW validation failed", "System crashed during cpu/memory stress testing", hwValidationData.getString("reason"));
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(e, "Failed to check hw-validation result");
        }

        m_status.set("action", getAction().toString());
        m_status.addChild("possibleActions", getPossibleActions());
        m_status.set("fault", m_fault.toString().trim());
        // Determine subtype for ticket: BootStrap | ILOM | Provisioning
        m_status.set("subtype", (m_faults.contains(FAULT.LOM) ? "ILOM" :
            (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN)) ? 
                "WarmCache" : "Provision")));

        if (DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,m_asset.getName())) {
            m_status.set("app", "Hadoop");
        } else if (DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI,m_asset.getName())) {
            m_status.set("app", "Cassini");
        } else if ("RR-Voyager".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) ||
            ((m_server != null) && StateConstants.COMPUTETYPE_VOYAGER.equals(m_server.get(StateConstants.COMPUTETYPE)))) {
            m_status.set("app", "Search");
        } else if ("RR-Global-Prod".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) && 
        		(m_server != null) && !DomainConfigManager.getInstance().isDomain(DOMAIN.STRATUSESX,m_asset.getName())
        		&& (m_server.contains(StateConstants.APPSERVICE)) &&
        		(PaasContext.getProperty("genesys.apps").indexOf(m_server.get(StateConstants.APPSERVICE)) >= 0)) {
        	m_status.set("app", "Genesys");
        } else {
            m_status.set("app", "Other");
        }

        if (m_faults.size() > 0) {
            m_status.set("faults", getFaults());
            if (m_vmcount > 0) {
                addDetails("Server contains " + m_vmcount + " VMs, MIGRATE BEFORE TICKETING OR REPAIRING DISKS!");
            }
            if (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN))) {
                addDetails("Bootstrap attemted " + m_miniosretries + " times.");
            }
        }

        // Prepend details for operations regarding rack/asset/traffic information
        prependDetails();
        m_status.set("details", m_details.toString().trim());
        long end = System.currentTimeMillis();
        m_status.set("_diagnosticTimeTaken", ((end - start) / 1000) + " seconds");
        LOG.DEBUG(this, "Time taken to complete:"+((end - start) / 1000) + " seconds");
    }

    public boolean isInteractive() {
        return m_interactive;
    }

    public Entity getStatus() {
        return m_status;
    }
    public void addStatus(String name, String status) {
        m_status.set(name, status);
    }
    public boolean hasStatus(String name) {
        return m_status.contains(name);
    }
    public String getStatus(String name) {
        return m_status.get(name);
    }

    public void addChild(String area, Entity child) {
        m_status.addChild(area, child);
    }

    public void addChildren(String area, List<Entity> entities) {
        m_status.addChildren(area, entities);
    }

    public void addDetails(String details) {
        if (m_details.length() > 0) {
            m_details.append("\n");
        }
        m_details.append(details);
    }

    public static boolean isFault(String faultcode) {
        for (FAULT fault : FAULT.values()) {
            if (fault.toString().equals(faultcode)) {
                return true;
            }
        }
        return false;
    }

    // Merge Fault codes and strings from SKUReport
    public void addReport(SKUReport report) {
        if (report.hasFault()) {
            for (FaultReport.FAULT fault : report.getFaults()) {
                if (!m_faults.contains(fault)) {
                    m_faults.add(fault);
                }
                if(isHWFault(fault)){                	
                	if (!m_hwfaults.contains(fault)) {
                        m_hwfaults.add(fault);
                    }
                }
            }
            if (m_fault.length() > 0) {
                m_fault.append(' ');
            }
            m_fault.append(report.getFault());
            
            if (m_hwfault.length() > 0) {
                m_hwfault.append(' ');
            }
        	m_hwfault.append(report.getHWFaultsDetails());
        }
    }

    public synchronized void addFault(String fault) {
        if (m_fault.length() > 0) {
            m_fault.append(' ');
        }
        m_fault.append(fault);
    }
    

	//fix a potential concurrent bug:
	//addFault() is called in parallel in several futures in run()
	//we are lucky that it seldom causes ConcurrentModificationException since m_faults is not thread safe

    public synchronized void addFault(FAULT fault, String faultname, String problem, String details) {
        // Fault already raised?  Avoid duplicate logging between MiniOS and Service
        if (m_faults.contains(fault) && (m_fault.indexOf(problem) >= 0)) {
            return;
        }
        if(isHWFault(fault)){
        	if (m_hwfault.length() > 0) {
                m_hwfault.append(' ');
            }
        	m_hwfault.append(fault+"{"+details+"}");
        	if (!m_hwfaults.contains(fault)) {
                m_hwfaults.add(fault);
            }
        }
        if (m_fault.length() > 0) {
            m_fault.append(' ');
        }
        m_fault.append(problem);
        if (!m_faults.contains(fault)) {
            m_faults.add(fault);
        }
        if (faultname != null) {
            String fdetails = getStatus(faultname);
            if (fdetails == null) {
                addStatus(faultname, (details == null ? problem : details));
            } else {
                addStatus(faultname, fdetails + " " + (details == null ? problem : details));
            }
        }
        if (details != null) {
            addDetails(details);
        }
    }
    
    public synchronized void removeFault(FAULT fault) {
        try {
            if (m_faults.contains(fault)) {
                m_faults.remove(fault);
            }
            if (isHWFault(fault) && m_hwfaults.contains(fault)) {
                m_hwfaults.remove(fault);
                Pattern pattern = Pattern.compile("(.*)(" + fault.toString() + "\\{.*?\\})(.*)");
                LOG.INFO(this, "m_hwfaults is " + m_hwfault);
                Matcher matcher = pattern.matcher(m_hwfault.toString());
                if (matcher.matches() && matcher.groupCount() > 2) {

                    String match = matcher.group(2);
                    int start = m_hwfault.indexOf(match);
                    if (start >= 0) {
                        int end = match.length();
                        m_hwfault.replace(start, start + end, "");
                    }

                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error happens during remove fault " + fault);
        }
    }

    public boolean hasFault(boolean skipOnlyLom) {
        // If only issue is LOM and there is a live node server, consider it healthy
        if (skipOnlyLom && (m_server != null) && (m_faults != null) && 
            m_faults.contains(FAULT.LOM) && (m_faults.size() == 1)) {
            return false;
        }

        return !(m_faults == null || m_faults.size() == 0);
    }
    
    public boolean hasFault(FAULT fault) {
        if(m_faults == null) {
            return false;
        }
        return m_faults.contains(fault);
    }

    public String getPrimaryFault() {
        if (m_faults == null || m_faults.size() == 0) {
            return REMEDIATION.HEALTHY.toString();
        }
        // FIX THIS sambar - ideally we should return the most severe fault
        return m_faults.get(0).toString();
    }
    public String getFaults() {
        if (m_faults == null || m_faults.size() == 0) {
            return REMEDIATION.HEALTHY.toString();
        }
        return StringUtils.join(m_faults, ", ");
    }

    public String getHWFaults() {
        if (m_hwfaults == null || m_hwfaults.size() == 0) {
            return "None";
        }        
        return StringUtils.join(m_hwfaults, ", ");
    }
    
    public boolean needSendToVendor() {
        if (m_hwfaults == null || m_hwfaults.size() == 0) {
            return false;
        }else{
        	for (FAULT fault : m_hwfaults){
        		switch (fault) {
	            	case DISK:	
	            	case CPU:
	            	case GPU:
	            	case MEMORY:
	            	case FAN:	
	            	case NIC:
	            	case MAINBOARD:	 
	            	case POWER:
	            	case HARDWARE:
	            	case SKU:
	                	return true;
	            }	            
        	}
        }
        return false;
    }
    
    public String getHWFaultsDetails() {
    	if(StringUtils.isBlank(m_hwfault.toString())){        
            return "None";
    	}else{        
    		return m_hwfault.toString();
    	}
    }
    
    public String getMayHWFaultsDetails() {
        String result = "May have hardware issue: ";
        if(m_faults == null) {
            return result;
        }
        result += m_faults.contains(FAULT.HWVALIDATIONNOEXECUTE) ? FAULT.HWVALIDATIONNOEXECUTE.toString() : "";
        return result;
    }
    
	public String getHWHTMLFaultsDetails() {
		Pattern replace = Pattern.compile("\\\\n");
		Matcher matcher = replace.matcher(getHWFaultsDetails().toString());
		return matcher.replaceAll("<br>");
	}
	
	public String getHWNewLineFaultsDetails() {
        Pattern replace = Pattern.compile("\\\\n");
        Matcher matcher = replace.matcher(getHWFaultsDetails().toString());
        return matcher.replaceAll("\n");
    }
    
    public boolean isHWFault(FAULT fault) {
        switch (fault) {
        	case DISK:
            case DISKFULL:
            case HARDWARE:
            case PERFORMANCE:
            case PXEBOOT:
            case IPMI:
            case LOM:                            
            case RAID:
            case POWER:
            case MEMORY:
            case FAN:
            case CPU:
            case GPU:
            case NIC:
            case SKU:
            case MAINBOARD:
            case BOOTORDER:
            case SERIALMISMATCH:
            	return true;
        }
        return false;
    }

	public int getFaultsSize() {
		if (m_faults == null) {
			return 0;
		} else {
			return m_faults.size();
		}
	}
	
	public int getHWFaultsSize() {
		if (m_hwfaults == null) {
			return 0;
		} else {
			return m_hwfaults.size();
		}
	}
	
	public static JSONObject getTinkerPrefixResult(String server) {
		String url = PaasContext.getProperty("tinker.prefix.uri") + server;
		try {
			String result = NetworkUtil.perform(url, null, 
                    NetworkUtil.OpType.GET, null, null, null, 
                    null, null, NetworkUtil.IAAS_TIMEOUT, false);
			if (result == null) {
				return null;
			}

			if (!StringUtils.isBlank(result)) {
				LOG.DEBUG(NotifyCustomerUtil.class, "Result:" + result);
				return JSONObject.fromObject(result);
			}
		} catch (Exception se) {
			LOG.WARN(FaultReport.class, se, "Failure calling Tinker API");
		}
		return null;
	}

    // Get remediation options based on asset/server configs.
    public String getPossibleRemediations(Boolean hasVMs) {
        List<REMEDIATION> remediations = new ArrayList<REMEDIATION>();
        
        boolean searchServer = false;
        
        long start = System.currentTimeMillis();
        REMEDIATION radmin = getExternalAdmin(m_pingable, "SACHECK".equalsIgnoreCase(m_adminstatus));
        if (REMEDIATION.CASSINIADMIN.equals(radmin) ||
            REMEDIATION.VOYAGERADMIN.equals(radmin)) {
            searchServer = true;
        } 
        LOG.DEBUG(FaultReport.class, "Time of loading getExternalAdmin: " + Long.toString(System.currentTimeMillis() - start));
        
        //Tara: No possible remediations yet for ironic hypervisors
//        if(REMEDIATION.IRONICADMIN.equals(radmin)){
//        	return REMEDIATION.IRONICADMIN.toString();
//        }
         
      //Tara: No possible remediations yet for Infra hypervisors
        if(REMEDIATION.INFRAHVADMIN.equals(radmin)){
        	return REMEDIATION.INFRAHVADMIN.toString();
        }
 
        start = System.currentTimeMillis();
        Map<String, Boolean> serverType = assetType(m_asset);
        LOG.DEBUG(FaultReport.class, "Time of new assetType: " + Long.toString(System.currentTimeMillis() - start));
        
        boolean esxServer = serverType.get("isExtServer");
        boolean c3Hypervisor = serverType.get("isC3Hv");
        
        if (m_stratusrack) {
            if (!"Maintenance".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS))) {
                remediations.add(REMEDIATION.MARKUNHEALTHY);
            } else {
            	if (searchServer) {
            		if (!"NORMAL".equalsIgnoreCase(m_adminstatus)) {
            			remediations.add(REMEDIATION.MARKHEALTHY);
            		}
            	} else {
            		remediations.add(REMEDIATION.MARKHEALTHY);
            	}
            }
        }
        
        start = System.currentTimeMillis();
        boolean pingable = false;
        if (m_server != null) {
            pingable = NetworkUtil.pingUsingBash(m_server.getName());
            if (!"SACHECK".equalsIgnoreCase(m_adminstatus)) {
                remediations.add(REMEDIATION.MOVESACHECK);
            } else if (!"NORMAL".equalsIgnoreCase(m_adminstatus)) {
                remediations.add(REMEDIATION.MOVENORMAL);
            }
        }
        LOG.DEBUG(FaultReport.class, "Time of loading ping server: " + Long.toString(System.currentTimeMillis() - start));
        
        //if no node server
        if (m_stratusrack && m_server == null) {
            remediations.add(REMEDIATION.UNBOOTSTRAP);
        }

        // Only allow remediation work on assets without node servers or
        // assets in Maintenance/node servers in SACHECK
        if (!PaasContext.isProduction() ||
            !pingable ||
            (m_server == null) ||
            "Maintenance".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS)) ||
            "SACHECK".equalsIgnoreCase(m_adminstatus)) {

            remediations.add(REMEDIATION.POWERCYCLE);
            remediations.add(REMEDIATION.PXEBOOT);
            remediations.add(REMEDIATION.BIOSBOOT);
            if (m_stratusrack) {
                //remediations.add(REMEDIATION.PXERESET);
            
                if (esxServer || c3Hypervisor) {
                    if (m_server != null && !pingable && !c3Hypervisor) {
                        remediations.add(REMEDIATION.RESETESX);
                    }

                    if (m_vmcount > 0) {
                        if (!pingable) {
                            remediations.add(REMEDIATION.MIGRATE); 
                        } else {
                            remediations.add(REMEDIATION.LIVEMIGRATION);  
                        }
                    }
                
                    if (!pingable && "decommed".equalsIgnoreCase(m_assetstatus)) {
                        remediations.add(REMEDIATION.MIGRATE);
                    }
                }
                
                if (c3Hypervisor && "Maintenance".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS))) {
                    if (m_vmcount == 0 && StateServer.getInstance().isNovaCompute(m_asset.getName())) {
                        remediations.add(REMEDIATION.OFFBOARDC3HYPERVISOR); 
                    }
                }
                
                // Don't allow DELETE compute on any search server or server with VMs
				if (!searchServer && m_server != null && m_vmcount == 0) {
					remediations.add(REMEDIATION.DELETECOMPUTE);
					if (hasVMs == null) {
						hasVMs = (StateServerUtil.hasVMs(m_asset) || StateServerUtil.hasVMs(m_server));
					}

					if (hasVMs && "Maintenance".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS))) {
						if (!pingable && esxServer) {
							remediations.add(REMEDIATION.MIGRATE);
						}
					}
				}

				if (m_server != null && esxServer) {
					if (hasVMs == null) {
						hasVMs = (StateServerUtil.hasVMs(m_asset) || StateServerUtil.hasVMs(m_server));
					}
					if (hasVMs) {
						remediations.add(REMEDIATION.TESTVM);
					}
				}

                if (m_server != null && !StringUtils.isBlank(m_server.get(StateConstants.FQDN))) {
                    remediations.add(REMEDIATION.REBOOT);
                    remediations.add(REMEDIATION.PXEREBOOT);
                }

                if (canReset(hasVMs)) {
                    if (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN))) {
                        remediations.add(REMEDIATION.BOOTSTRAPASSET);
                    } else {
                        remediations.add(REMEDIATION.RESETASSET);
                    }
                }
            }
        } 
        return StringUtils.join(remediations, ", ");
    }

    public boolean isExternalAdmin() {
        return (getExternalAdmin(true, "SACHECK".equalsIgnoreCase(m_adminstatus)) != null);
    }
    
    private REMEDIATION getExternalAdmin(boolean pingable, boolean sacheck) {
        // Some groups (Cassini, Hadoop, Voyager, Zoom, Ironic) have their own administrators
        if (m_server != null) {
            final String computetype = m_server.get(StateConstants.COMPUTETYPE);
            //Tara: Adding to skip infra hv remediation 
            if (StateConstants.COMPUTETYPE_INFRA_HV.equals(m_server.get(StateConstants.COMPUTETYPE))) {
                return REMEDIATION.INFRAHVADMIN;
            }
            return remediation(m_asset, pingable, sacheck, computetype);
        }
		return null;
    }
    
    public Map<String, Boolean> assetType(final Entity asset) {
		Map<String, Boolean> res = new HashMap<String, Boolean>();

		if(m_domains.containsKey(asset.getName())) {
    		res.put("isC3Hv", m_domains.get(asset.getName()).equals(DOMAIN.C3HV));
    		res.put("isExtServer", m_domains.get(asset.getName()).equals(DOMAIN.STRATUSESX));
    		LOG.DEBUG(FaultReport.class, "Using the known domain name to get asset type");
    		return res;
    	}

		Map<String, Future<Boolean>> tasks = new HashMap<String, Future<Boolean>>();
		ExecutorService executor = PaasContext.newFixedThreadPool(2, 300000);
		Future<Boolean> isExtTask = executor.submit(new Callable<Boolean>() {
			@Override
			public Boolean call() throws Exception {
				return (DomainConfigManager.getInstance().isDomain(DOMAIN.STRATUSESX, asset.getName())
						&& !"RR-OpenStratus".equalsIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE)));
			}
		});
		tasks.put("isExtServer", isExtTask);

		Future<Boolean> isc3hvTask = executor.submit(new Callable<Boolean>() {
			@Override
			public Boolean call() throws Exception {
				return DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV, asset.getName());
			}
		});
		tasks.put("isC3Hv", isc3hvTask);
		Iterator<String> iterator = tasks.keySet().iterator();
		while (iterator.hasNext()) {
			String key = iterator.next();
			try {
				Boolean is = tasks.get(key).get();
				res.put(key, is);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to get result from the task for " + key + ".");
			}
		}
		reclaimResource(executor);
		return res;
	}
    
    private void reclaimResource(ExecutorService executor) {
		try {
			executor.shutdown();
			executor.awaitTermination(300, TimeUnit.SECONDS);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Force to shutdown the executor.");
			executor.shutdownNow();
		}
	}
    
	public REMEDIATION remediation(final Entity asset, final boolean pingable, final boolean sacheck,final String computeType) {
		DOMAIN domain = null;
		if (m_domains.containsKey(asset.getName())) {
			domain = m_domains.get(asset.getName());
		} else {
			domain = DomainConfigManager.getInstance().identifyDomains(asset.getName(), DOMAIN.values());
			if(domain == null) {
				domain = DOMAIN.DEFAULT;
			}
			m_domains.put(asset.getName(), domain);
		}

		REMEDIATION res = null;
		switch (domain) {
			case HADOOP:
				return REMEDIATION.HADOOPADMIN;
			case CASSINI:
				res = (pingable || !sacheck) ? REMEDIATION.CASSINIADMIN : null;
				break;
			case CAL:
				return REMEDIATION.OPENSTRATUSADMIN;
			case C3HV:
				return REMEDIATION.OPENSTRATUSADMIN;
			default:
				final String computetype = m_server.get(StateConstants.COMPUTETYPE);
				// voyager
				res = ((pingable || !sacheck) && (StateConstants.COMPUTETYPE_VOYAGER.equals(computetype) ||
		                "RR-Voyager".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)))) ? REMEDIATION.VOYAGERADMIN : null;
				// zoom 
				if (res==null) {
					res = StateConstants.COMPUTETYPE_ZOOM.equals(computetype) || "RR-Zoom".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) ||
			                "RR-Zoom-QA".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) ? REMEDIATION.ZOOMADMIN : null;
				}
				// c3hv
				if (res==null) {
					res = "RR-OpenStratus".equalsIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE)) ? REMEDIATION.OPENSTRATUSADMIN : null;
				}
				// eval
				if (res==null) {
					res = ("RR-Eval".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) || "RR-Eval-QA".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE))) ? REMEDIATION.EVALADMIN : null;
				}
				if (res==null) {
					res = ("RR-Global-MP-Non-Stratus".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) ||
			                "RR-IT".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) ||
			                "RR-Enterprise".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) ||
			                "RR-Trinity".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) ||
			                "RR-Non-Compute".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) ||
			                "RR-QATE".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) ||
			                "GPIReclaim".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE))) ? REMEDIATION.MOPSADMIN : null;
				}
				break;
		}
		return res;
	}
	
    public String getFault() {
        return m_fault.toString();
    }

	public REMEDIATION getAction() {
		if (this.action == null) {
			this.action = deduceAction();
		}
		return this.action;
	}

    private REMEDIATION deduceAction(){
        if (!m_stratusrack) {
            return REMEDIATION.NONSTRATUS;
        }
        
        if ("RR-PayPal".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE))) {
            return REMEDIATION.PAYPAL;
        }
        
//        if (m_jobmap == null) {
//            LOG.ERROR(this, "Failure generating job map for: " + m_asset.getName());
//        }

        // Check for running jobs.  Query for both ASSET.name and SERVER.FQDN 
        // set jobid and jobname in m_status and return JOBRUNNING
        if (m_jobmap != null && m_jobmap.hasJobs()) {
            addStatus("jobCount", Integer.toString(m_jobmap.jobCount()));
            m_status.addChildren("jobs", m_jobmap.getJobs());
            StringBuilder buf = new StringBuilder();
            buf.append("\nRecent Jobs: ");
            for (Entity jentity : m_jobmap.getJobs()) {
                if (buf.length() > 15) {
                    buf.append(", ");
                }
                buf.append(jentity.getName() + " [" + jentity.get("attempts") + "]");
            }
            m_details.append(buf.toString()).append('\n');
        }

//        if (m_jobmap != null && m_jobmap.isRunning()) {
//            JobStatusDetails jobDetails = m_jobmap.getActiveJob();
//            addStatus("jobid", jobDetails.getId().toString());
//            addStatus("jobname", JobUtil.getJobName(jobDetails.getId().toString()));
//            return REMEDIATION.JOBRUNNING;
//        }

        if (m_asset.contains("ticket")) {      
        	List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(m_asset.getName());
			if (tickets!=null && tickets.size()>0){           
				for (Entity ticket : tickets) {
                    if (ticket!=null && (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))) && !"TRUE".equalsIgnoreCase(ticket.get("resolved"))) {
                    	LCMState state = LifeCycleManager.loadState(m_asset.getName());
                    	                    		
                		String title = ticket.get("title");  
                		String pending_status = ticket.get("pending_on");
                		String wfinc_category = ticket.get("wfinc_category");
                		String status = ticket.get("sysadminservice_status");
                		  
                		String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas");				
        				String requester_login = ticket.get("requester_login");	
                		if(BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) ||  "Test Ticket".equalsIgnoreCase(wfinc_category) ||
                				"Performance Validation".equalsIgnoreCase(pending_status) || "EXTENDED BURN-IN".equalsIgnoreCase(pending_status) || "VENDOR".equalsIgnoreCase(pending_status) || "L1".equalsIgnoreCase(pending_status) || (StringUtils.containsIgnoreCase(pending_status, "VENDOR") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) || (StringUtils.containsIgnoreCase(pending_status, "L1") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) ||
                				"OTHER".equalsIgnoreCase(pending_status)){
                			return REMEDIATION.TICKETOPEN;
                		}                	
                    }
                }
            }                              
        }

        // Check for a rack-level bootstrap ticket
        Entity ticket = IndexManager.getInstance().ticket(IndexManager.getInstance().getMaster(), m_rack.getName());
        if ((ticket != null) && 
            !StringUtils.isBlank(ticket.get(StateConstants.ID)) &&
            !BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get("type")) &&
            (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN)) ||
             (m_faults.size() > 0))) {
            return REMEDIATION.TICKETOPEN;
        }

        // If the Rack is in maintenance, do nothing (check CMS and ODB state)
        if ("Maintenance".equalsIgnoreCase(m_rack.get(StateConstants.ADMINSTATUS)) ||
            "Maintenance".equalsIgnoreCase(m_rack.get(StateConstants.HEALTH_STATE))) {
            return REMEDIATION.RACKMAINTENANCE;
        }
        
        // If the Rack or asset is in tech refresh, do nothing, it is taken care by tech refresh flow
        if ("seedetail".equalsIgnoreCase(m_rack.get(StateConstants.ADMINSTATUS)) ||
        	"seedetail".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS)) ||
        	"techrefresh".equalsIgnoreCase(m_asset.get(StateConstants.CAPACITY_SUBSTATE))) {
            return REMEDIATION.TECHREFRESH;
        }

        // If owned by RR-Eval, do nothing (including BOOTSTRAP) as this could be 
        // a new SKU being tested/evaluated.
        if ("RR-Eval".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE)) ||
            "RR-Eval-QA".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE))) {
            return REMEDIATION.EVALADMIN;
        }
        
        if ("RR-Global-MP-Non-Stratus".equalsIgnoreCase(m_asset.get(StateConstants.RESERVED_RESOURCE))) {
            return REMEDIATION.MOPSADMIN;
        }
        
        boolean esxServer = false;
        if (DomainConfigManager.getInstance().isDomain(DOMAIN.STRATUSESX,m_asset.getName()) ||
        		DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,m_asset.getName())) {
            esxServer = true;
        }
        
        boolean c3nonHypervisor = false;
        if (m_server != null && m_server.contains(StateConstants.COMPUTETYPE) &&
            (StateConstants.COMPUTETYPE_C3_NONHV.equals(m_server.get(StateConstants.COMPUTETYPE)))) {
        	c3nonHypervisor = true;
        }
        
        //Disable C3 non hypervisors from remediating.
        if (m_server != null  && c3nonHypervisor) {
        	return REMEDIATION.C3NONHVADMIN;
        }
        
		//Enable C3 boxes for remediation
		if (m_server != null && DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,m_asset.getName())) {
			LCMState state = LifeCycleManager.loadState(m_asset.getName());
			if(m_pingable || LCMState.InRepair==state || LCMState.Repaired==state){
				return REMEDIATION.FIXASSET;
			}

//			if (!m_pingable || m_faults.contains(FAULT.DISKREADONLY)) {
//
////				if (m_jobmap != null) {
////					int tried = m_jobmap.getJobAttempts("OffBoardJob");
////					if (tried >= PaasContext.getIntProperty("diagnostics.migration.retries", 5)) {
////						m_details
////								.append("FaultyESXMigrationJob/OffboardJob run " + tried + " times, manual remediation needed.")
////								.append("\n");
////						return REMEDIATION.JIRATICKET;
////					}
////				}
//				if("decommed".equalsIgnoreCase(m_assetstatus)){//already in offboarding, continue to retry
//					return REMEDIATION.FIXC3HYPERVISOR;
//				}
//
//				return REMEDIATION.FIXC3HYPERVISOR;
//			}
			//we do it with cautions: if encountered with issues other than down/readonly
			//we temporarily keep them the old way
//			if ((m_faults.size() == 0) &&
//		            "Healthy".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS))) {
//		            return REMEDIATION.HEALTHY;
//		        }

//			if ((m_faults.size() == 0) &&
//		            "Maintenance".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS))) {
//				try{
//					HypervisorData data = PhantomManager.getInstance().hypervisorInfo(m_server.get(StateConstants.FQDN));
//					if (data != null && !data.getProperties().isDisabled()){
//						return REMEDIATION.MARKHEALTHY;
//					}
//				}catch(Exception e){
//					LOG.ERROR(this, "Encountered error in talking to phantom:" + e.getMessage());
//				}
//			}

			return REMEDIATION.FIXC3HYPERVISOR;
		}
        
        //Tara : Disable ironic boxes from remediation.
        if (m_server != null  && DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,m_asset.getName()) &&
        		"ironic".equalsIgnoreCase(m_asset.get(StateConstants.OWNER))) {
            return REMEDIATION.IRONICADMIN;
        }
        
        //Tara: Infra hv - no auto-remediation for now
        if (m_server != null && StateConstants.COMPUTETYPE_INFRA_HV.equals(m_server.get(StateConstants.COMPUTETYPE))) {
            return REMEDIATION.INFRAHVADMIN;
        }
        
        // Check the date the healthstatus was last updated for onboarding
        // UNLESS there is a hardware fault logged.  Ticket HARDWARE errors
        // these immediately.
        if (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN)) &&
            !StringUtils.isBlank(m_asset.get(StateConstants.UPDATED)) &&
            !m_faults.contains(FAULT.HARDWARE)) {
            try {
                int daysBetween = DateUtil.daysBefore(m_asset.get(StateConstants.UPDATED));
                if (daysBetween < PaasContext.getIntProperty("diagnostics.unregistered.idleDays", 2)) {
                    return REMEDIATION.ONBOARDING;
                }
            } catch (Exception e) {
                LOG.WARN(this, "Failure checking onboarding activity: " + e.getMessage());
            }
        }

        // Don't auto-bootstrap assets left on-probation.  This is a holder state for some
        // assets.
//        if ((m_faults.size() == 0) &&
//            StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN)) &&
//            !"probation".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS)) &&
//            !"OnProbation".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS))) {
//            return REMEDIATION.BOOTSTRAPASSET;
//        }

//        if ((m_faults.size() == 0) &&
//            "Healthy".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS))) {
//            return REMEDIATION.HEALTHY;
//        }

        // Some groups (Cassini, Hadoop, Voyager, Zoom) have their own administrators
        // Make sure we don't run something like HealthyAssetJob on servers we don't
        // have responsibility for!
//        if (m_server != null) {
//            REMEDIATION radmin = getExternalAdmin(m_pingable, "SACHECK".equalsIgnoreCase(m_adminstatus));
//            if (radmin != null) {
//				if (hasHardFault()
//					 && ("NORMAL".equalsIgnoreCase(m_adminstatus) || 
//					 "SACHECK".equalsIgnoreCase(m_adminstatus))
//					 && REMEDIATION.VOYAGERADMIN.equals(radmin)) {
//                    // For Voyager HARDWARE maintenance issues where the app
//                    // is NORMAL, open an SASRV for Search Ops.  
//                    // Per Ali Ashtiani, Chris Anderson and Brent Busby
//					m_status.set("subtype", "OS");
//					m_status.set("app", "Cassini");
//					return REMEDIATION.SEARCHTICKET;
//				} else if (REMEDIATION.CASSINIADMIN.equals(radmin) && "Maintenance".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS))) {
//					if ("NORMAL".equalsIgnoreCase(m_adminstatus) ) {
//						m_status.set("subtype", "OS");
//						m_status.set("app", "Cassini");
//						return REMEDIATION.SEARCHTICKET;
//					} else if ("SACHECK".equalsIgnoreCase(m_adminstatus)) {
//						if (!m_pingable) {
//							m_status.set("subtype", "OS");
//							m_status.set("app", "Cassini");
//							return REMEDIATION.FIXASSET;
//						} else {
//							if ((m_jobmap != null) &&
//		                            ((m_jobmap.getJobAttempts("HealthyAssetJob") >=
//		                            PaasContext.getIntProperty("diagnostics.healthyasset.retries", 3)))) {
//						        return REMEDIATION.FIXASSET;
//						    } else {
//						        return REMEDIATION.HEALTHY;
//						    }
//						}						
//					}
//				} else if (hasHardFault()
//						&& ("SACHECK".equalsIgnoreCase(m_adminstatus))
//						&& (REMEDIATION.HADOOPADMIN.equals(radmin))
//						&& "Maintenance".equalsIgnoreCase(m_asset
//								.get(StateConstants.HEALTHSTATUS))) {
//					
//						m_status.set("subtype", "Provisioning");
//                        m_status.set("app", "Hadoop");
//						return REMEDIATION.FIXASSET;
//					
//                 } else if ("SACHECK".equalsIgnoreCase(m_adminstatus)
//						&& (REMEDIATION.CALADMIN.equals(radmin))
//						&& "Maintenance".equalsIgnoreCase(m_asset
//								.get(StateConstants.HEALTHSTATUS))) {
//					JSONObject result = getTinkerPrefixResult(m_server.get(StateConstants.FQDN));
//					if (result != null && result.containsKey("application_name") && 
//							result.containsKey("flexup_down") && result.containsKey("breakfix") &&
//							result.containsKey("success")) {
//						boolean jsonSuccess = result.getBoolean("success");
//						boolean jsonFlexup = result.getBoolean("flexup_down");
//						boolean jsonBreakfix = result.getBoolean("breakfix");
//						if (jsonSuccess && jsonBreakfix && !jsonFlexup) {
//							return REMEDIATION.FIXASSET;
//						}
//					}				
//                 } else if ((m_faults.size() == 0) && "NORMAL".equalsIgnoreCase(m_adminstatus)) {  
//                    //If the asset belongs to external admin and if node server is NORMAL and no faults, then change it to healthy. No reason for it to be in Maintenance.
//                    return REMEDIATION.FIXASSET;
//                }
//
//                if (!REMEDIATION.OPENSTRATUSADMIN.equals(radmin) ||
//                    !PaasContext.getBooleanProperty("diagnostics.openstratus.remediate.enable", false)) {
//                    return REMEDIATION.FIXASSET;
//                }
//            }
//        }

//        if (m_faults.size() == 0) {
//            // If the asset is not healthy and we've tried to run 
//            // HealthyAsset or HealthStatus three times recommend a JIRA ticket
//            if (!"Healthy".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS)) &&
//                (m_jobmap != null) &&
//                ((m_jobmap.getJobAttempts("HealthyAssetJob") >=
//                    PaasContext.getIntProperty("diagnostics.healthyasset.retries", 3)) ||
//                 (m_jobmap.getJobAttempts("HealthStatusJob") >=
//                    PaasContext.getIntProperty("diagnostics.healthstatus.retries", 3)))) {
//                m_details.append("HealtyAsset job run " + 
//                    m_jobmap.getJobAttempts("HealthyAssetJob") 
//                    + " times, manual remediation needed.").append("\n");
//                return REMEDIATION.JIRATICKET;
//            }
//
//            return REMEDIATION.HEALTHY;
//        }

        // If the BMC is working but there is no LOM, this is a model error we need to fix
//        if ((m_faults.contains(FAULT.LOM) ||
//            !m_asset.contains(StateConstants.LOMIP)) &&
//            !m_faults.contains(FAULT.LOMIP) &&
//            !m_faults.contains(FAULT.MINIOS)) {
//            if ((m_jobmap == null) ||
//                (m_jobmap.getJobAttempts("FixNodeLomJob") <
//                 PaasContext.getIntProperty("diagnostics.fixlom.retries", 2))) {
//                return REMEDIATION.FIXLOM;
//            } else {
//                m_details.append("FIX Node LOM job run " + 
//                    m_jobmap.getJobAttempts("FixNodeLomJob") 
//                    + " times, manual remediation needed.").append("\n");
//                return REMEDIATION.JIRATICKET;
//            }
//        }

//        if ((m_server == null) && 
//            (m_faults.contains(FAULT.MINIOS) ||
//             m_faults.contains(FAULT.LOMIP) ||
//             m_faults.contains(FAULT.HARDWARE) ||
//             m_faults.contains(FAULT.STRATUSMODEL))) {
//
//            if (!hasHardwareFault(false)) {
//                if ((m_jobmap == null) ||
//                    (m_jobmap.getJobAttempts("PXEResetJob") <
//                     PaasContext.getIntProperty("diagnostics.pxereset.retries", 2))) {
//                    return REMEDIATION.PXERESET;
//                } else {
//                    m_details.append("PXE Reset job run " + 
//                        m_jobmap.getJobAttempts("PXEResetJob") 
//                        + " times, manual remediation needed.").append("\n");
//                    this.addFault(FAULT.HARDWARE, "bmc_failure", 
//                        "Unable to PXE Boot", "PXE Reset job run " + 
//                        m_jobmap.getJobAttempts("PXEResetJob") 
//                        + " times, manual remediation needed.");
//                    return REMEDIATION.FIXASSET;
//                }
//            }
//
//            return hasHardwareFault(true) ? REMEDIATION.FIXASSET : REMEDIATION.JIRATICKET;
//        }

        // If only issue is LOM and there is a live node server, consider it healthy
//        if ((m_server != null) && m_faults.contains(FAULT.LOM) && (m_faults.size() == 1)) {
//            return REMEDIATION.HEALTHY;
//        }
        
        // If only issue is VCENTER connectivity and there no node server, powercycle it
//        if ((m_server == null || 
//            (esxServer && (m_vmcount == 0)) || 
//            "SACHECK".equalsIgnoreCase(m_adminstatus)) && 
//            m_faults.contains(FAULT.VCENTER) && (m_faults.size() == 1)) {
//			// try Powercycling 2 times, otherwise Migrate it
//			if ((m_jobmap.getJobAttempts("PowercycleJob") < 
//                PaasContext.getIntProperty("diagnostics.powercycle.retries", 2))) {
//				return REMEDIATION.POWERCYCLE;
//			}  
//			return REMEDIATION.FIXASSET;
//		}

        // Recommend SACHECK if not out of traffic
        if ((m_server != null) && 
            !isOutOfTraffic() && 
            hasHardwareFault(true, true) && 
            (m_vmcount == 0) && !DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,m_asset.getName()) &&
            !("SACHECK".equalsIgnoreCase(m_adminstatus) ||
              "DECOM".equalsIgnoreCase(m_adminstatus) ||
              "CMCHECK".equalsIgnoreCase(m_adminstatus))) {
            //changing flow instead of (return REMEDIATION.MOVESACHECK;)
        	return REMEDIATION.FIXASSET;
        }

        // POWEROFF check. If fewer than N (2) PowerCycleJob attempts, 
        // return POWERCYCLE otherwise, return SASRVTICKET
//        if (m_faults.contains(FAULT.POWEROFF)) {
//            if ((m_jobmap == null) || 
//                (m_jobmap.getJobAttempts("PowercycleJob") <
//                 PaasContext.getIntProperty("diagnostics.powercycle.retries", 2))) {
//                return REMEDIATION.FIXASSET;
//            } else if (esxServer && (m_vmcount > 0)) {
//                if (!"decommed".equalsIgnoreCase(m_assetstatus) && !m_pingable) {
//                    return REMEDIATION.FIXASSET;
//				} else if (m_pingable && !vmsHealth(m_server)) {
//					return REMEDIATION.FIXASSET;
//				} else if ("decommed".equalsIgnoreCase(m_assetstatus) && !m_pingable && ((m_jobmap == null) || 
//                        (m_jobmap.getJobAttempts("FaultyESXMigrationJob") <
//                        PaasContext.getIntProperty("diagnostics.migration.retries", 2)))) { 
//                    
//                    return REMEDIATION.FIXASSET;
//                } else if ("decommed".equalsIgnoreCase(m_assetstatus) && !m_pingable && ((m_jobmap == null) || 
//                        (m_jobmap.getJobAttempts("FaultyESXMigrationJob") >=
//                        PaasContext.getIntProperty("diagnostics.migration.retries", 2)))) {
//                        // Original DECOM failed, requries manual check
//                        return REMEDIATION.JIRATICKET;
//                }  
//                else {
//                    return REMEDIATION.LIVEMIGRATION;
//                }
//            } else {
//                m_details.append("Power cycle job run " + 
//                    m_jobmap.getJobAttempts("PowercycleJob") 
//                    + " times, manual remediation needed.").append("\n");
//                return REMEDIATION.FIXASSET;
//            }
//        }
//
//        
//        // ESX server
//        if (esxServer && (StateServerUtil.hasVMs(m_asset) || StateServerUtil.hasVMs(m_server))) {
//            if (hasVMCleanup()) {
//                return REMEDIATION.JIRATICKET;
//            } else if (!m_pingable && !"decommed".equalsIgnoreCase(m_assetstatus) &&
//                ((m_jobmap == null) || 
//                (m_jobmap.getJobAttempts("RestartServerJob") <
//                    PaasContext.getIntProperty("diagnostics.esxreboot.retries", 2)))) {
//                return REMEDIATION.REBOOT;
//            } else if (!"decommed".equalsIgnoreCase(m_assetstatus) && !m_pingable) {
//                return REMEDIATION.MIGRATE;
//		    } else if (m_pingable && !vmsHealth(m_server)) {
//			    return REMEDIATION.MIGRATE;
//		    } else if ("decommed".equalsIgnoreCase(m_assetstatus) && !m_pingable && ((m_jobmap == null) || 
//                (m_jobmap.getJobAttempts("FaultyESXMigrationJob") <
//                PaasContext.getIntProperty("diagnostics.migration.retries", 2)))) { 
//                // Original DECOM failed, requries manual check
//                return REMEDIATION.MIGRATE;
//            } else if ("decommed".equalsIgnoreCase(m_assetstatus) && !m_pingable && ((m_jobmap == null) || 
//                    (m_jobmap.getJobAttempts("FaultyESXMigrationJob") >=
//                    PaasContext.getIntProperty("diagnostics.migration.retries", 2)) && m_vmcount > 0 &&
//                    DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,m_asset.getName()))) {
//                    // Original DECOM failed, requries manual check
//                    return REMEDIATION.JIRATICKET;
//            } else if (m_vmcount == 0) {
//                return REMEDIATION.SASRVTICKET;
//            } else {
//                return REMEDIATION.LIVEMIGRATION;
//            }
//        }
        
//
//        if (canReset() && m_faults.contains(FAULT.LOMIP)) {
//            if ((m_jobmap == null) || 
//                    (m_jobmap.getJobAttempts("PXEResetJob") <
//                            PaasContext.getIntProperty("diagnostics.pxereset.retries", 2))) {
//                return REMEDIATION.PXERESET;            
//            } else {
//                return REMEDIATION.FIXASSET;
//            }
//            
//        }
//        
//        //if(hashardwarefault && RR-Global-Prod && !esxserver) - CALL TINKER PRE-FIX API in future
//
//        if (hasHardwareFault(true)) {
//            // Hardware or connectivity issue == Backend Services
//            return REMEDIATION.FIXASSET;
//        }
//
//        // If the only hardware issue is not pingable, attempt to powercycle the box
//        if (m_faults.contains(FAULT.PING)) {
//            if ((m_jobmap == null) || 
//                (m_jobmap.getJobAttempts("PowercycleJob") <
//                PaasContext.getIntProperty("diagnostics.powercycle.retries", 2))) {
//                return REMEDIATION.POWERCYCLE;
//            }
//
//            return REMEDIATION.FIXASSET;
//        }

        
//        if (m_jobmap != null) {
//			int tried = m_jobmap.getJobAttempts("OffBoardJob");		
//			if (tried >= PaasContext.getIntProperty("diagnostics.migration.retries", 5)) {
//				m_details.append("FaultyESXMigrationJob/OffboardJob run " + tried + " times, manual remediation needed.\n");
//				return REMEDIATION.JIRATICKET;
//			}
//		}
        
        // Server is not in use
//        if (canReset()) {
//
//            // If there is a VCENTER issue, try to power cycle before opening a ticket
//            if (m_faults.contains(FAULT.VCENTER)) {
//                if ((m_jobmap == null) || 
//                    (m_jobmap.getJobAttempts("PowercycleJob") <
//                        PaasContext.getIntProperty("diagnostics.powercycle.retries", 1))) {
//                    return REMEDIATION.POWERCYCLE;
//                }
//            }
//
//            // Stratus internal issues: IAAS, MINIOS, NETDB, ODB, PAAS, STRATUSERROR
//            if (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN))) {
//                if ((m_miniosretries < 
//                    PaasContext.getIntProperty("diagnostics.bootstrapasset.retries", 2)) &&
//                    ((m_jobmap == null) ||
//                     (m_jobmap.getJobAttempts("PXEBootJob") <
//                        PaasContext.getIntProperty("diagnostics.bootstrapasset.retries", 2)))) {
//                    return REMEDIATION.BOOTSTRAPASSET;
//                }
//            } else if ((m_jobmap == null) || 
//                (m_jobmap.getJobAttempts("ResetAssetJob") <
//                    PaasContext.getIntProperty("diagnostics.resetasset.retries", 2))) {
//                return REMEDIATION.RESETASSET;
//            }
//        }

        return REMEDIATION.FIXASSET;
    }

    /*
    ** For external admin and others, return all possible/suggested actions based on
    ** the status and faults.
    */
    public Entity getPossibleActions() {

        boolean esxServer = false;
        if (DomainConfigManager.getInstance().isDomain(DOMAIN.STRATUSESX,m_asset.getName()) ||
        		DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV,m_asset.getName())) {
            esxServer = true;
        }
    
        Entity e = new Entity(Entity.DIAGNOSTICS_SERVICE, "possibleActions", "actions");
        if (!m_stratusrack) {
            e.set(REMEDIATION.NONSTRATUS.toString(),
                    "Auto-remediation not available for NONSTRATUS assets.");
            return e;
        }
        if (!m_asset.contains("ticket")) {
            // Check for a rack-level bootstrap ticket
            Entity ticket = IndexManager.getInstance().ticket(IndexManager.getInstance().getMaster(), m_rack.getName());
            if (ticket != null) {
                e.set(REMEDIATION.JIRATICKET.toString(),
                    "Open an ILCM Jira ticket to request help from Cloud Engineering.");
            }
        }

        if (StringUtils.isBlank(m_asset.get(StateConstants.FAULTDOMAIN))) {
            e.set(REMEDIATION.BOOTSTRAPASSET.toString(), 
                "Attempt to re-onboard the asset.  This is useful for fixing up Stratus model such as the missing fault domain.  Important! This action will PXE boot the server; ensure this server is out of traffic.");
        }

        // Some groups (Cassini, Hadoop, Voyager, Zoom, Ironic, InfraHV) have their own administrators
        // Make sure we don't run something like HealthyAssetJob on servers we don't
        // have responsibility for!
        if (m_server != null) {
            REMEDIATION radmin = getExternalAdmin(m_pingable, "SACHECK".equalsIgnoreCase(m_adminstatus));
            if (REMEDIATION.CASSINIADMIN.equals(radmin) ||
                REMEDIATION.VOYAGERADMIN.equals(radmin)) {
                e.set(REMEDIATION.SEARCHTICKET.toString(),
                    "Open an Search SASRV ticket to request help from Search Operations.");
            } else if (REMEDIATION.HADOOPADMIN.equals(radmin) && !m_pingable) {
            	e.set(REMEDIATION.FIXASSET.toString(),
                "Open an SASRV ticket to request help from the Breakfix team.");
            } else if (REMEDIATION.HADOOPADMIN.equals(radmin) && m_pingable) {
            	e.set(REMEDIATION.HADOOPTICKET.toString(),
                "Open a HADOOP Jira ticket to request help from the DPE team.");
            } else if (REMEDIATION.IRONICADMIN.equals(radmin)) {
            	e.set(REMEDIATION.IRONICADMIN.toString(),
                "Open a Jira ticket to request help from the Nova-Ironic team.");
            } else if (REMEDIATION.INFRAHVADMIN.equals(radmin) && m_pingable) {
            	e.set(REMEDIATION.INFRAHVADMIN.toString(),
                "Open a Jira ticket to request help from the Infra-hypervisors(L2) team.");
            }
        }

        if ((m_faults.size() == 0) &&
            !"Healthy".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS))) {
            e.set(REMEDIATION.HEALTHY.toString(),
                "Confirm basic diagnostics and mark the asset healthy. No faults were detected on asset.");
        }

        if (!m_pingable ||
            (m_server == null) ||
            "Maintenance".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS)) ||
            "SACHECK".equalsIgnoreCase(m_adminstatus)) {
            e.set(REMEDIATION.BIOSBOOT.toString(),
                "Boot the box to BIOS and leave it there for debugging.");
            e.set(REMEDIATION.PXEREBOOT.toString(),
                "PXE boot the asset to reregister LOM, model SKU details." +
                (hasHardwareFault(false, true) ? " PXE booting is not likely to fix the hardware fault identified." : ""));
        }

        if (hasHardwareFault(true, true)) {
            e.set(REMEDIATION.FIXASSET.toString(),
                "Open an SASRV ticket for the Breakfix team if hardware issue detected.  If the server still pingable or in traffic, will prevent opening ticket.");
        }

        // If only issue is VCENTER connectivity and there no node server, powercycle it
        if (m_server == null || "SACHECK".equalsIgnoreCase(m_adminstatus)) {
            e.set(REMEDIATION.POWERCYCLE.toString(),
                "Power cycle the server.  The asset appears out of traffic.");
            e.set(REMEDIATION.REBOOT.toString(),
                "Reboot the server.  The asset appears out of traffic.");
        } else {
            e.set(REMEDIATION.POWERCYCLE.toString(),
                "Power cycle the server.  IMPORTANT!  The server is not in SACHECK; verify the server is out of traffic.");
            e.set(REMEDIATION.REBOOT.toString(),
                "Reboot the server.  IMPORTANT!  The server is not in SACHECK; verify the server is out of traffic.");
        }

        if (m_vmcount > 0 && esxServer && !m_pingable) {
            e.set(REMEDIATION.MIGRATE.toString(),
                "Migrate the VMs off the server (flexup/flexdown) so this server can be remediated; migration is only available for servers that are not pingable.");
        }

        if (canReset(null)) {
            e.set(REMEDIATION.RESETASSET.toString(),
                "Attempt to reset this asset: delete the compute if found, PXE reregister and then attempt to provision/deprovision the asset.  This feature is typically used to resurect broken ESX servers with no VMs.");
        }

        return e;
    }

    private boolean shouldESXReboot() {
        if (!m_faults.contains(FAULT.PING)) {
            return false;
        }

        for (FAULT fault : m_faults) {
            switch (fault) {
                case PING:
                case VCENTER:
                case C3ERROR:
                    break;
                default:
                    return false;
            }
        }
        return true;
    }

    // Trigger a JIRA ticket if all faults are "fixable" rather than force migrate
    private boolean hasVMCleanup() {
        for (FAULT fault : m_faults) {
            switch (fault) {
                case CLAW:
                case DISKFULL:
                case ODB:
                case IAAS:
                case LOMIP:
                case VCENTER:
                case STRATUSERROR:
                case STRATUSMODEL:
                    break;
                default:
                    return false;
            }
        }
        return true;
    }
    

    public boolean hasHardwareFault(boolean checkping, boolean checkipmi) {
    	//checkping = false;
        for (FAULT fault : m_faults) {
            if (checkping && fault == FAULT.PING) {
                return true;
            }
            switch (fault) {
                case DISKFULL:
                case DISK:
                case PERFORMANCE:
                case HARDWARE:
                case PXEBOOT:
                case LOM:
                case RAID:
                case POWER:
                case MEMORY:
                case FAN:
                case CPU:
                case GPU:
                case NIC:
                case SKU:
                case MAINBOARD:
                case BOOTORDER:
                case SERIALMISMATCH:
                    return true;

                case IPMI:
                    if(checkipmi) return true;
                    break;
            }
        }
        return false;
    }
    
    public boolean hasPingFault() {
        for (FAULT fault : m_faults) {            
            switch (fault) {
                case PING:                               
                    return true;                    
            }
        }
        return false;
    }
    
    
    public boolean hasOldPayloadFault() {
        for (FAULT fault : m_faults) {            
            switch (fault) {
                case OLDPAYLOAD:                               
                    return true;                    
            }
        }
        return false;
    }
    
    public boolean deduceHardwareFault(boolean checkping, LCMState lcm, boolean checkipmi) {
        return hasHardwareFault(checkping, checkipmi) || ((LCMState.Repaired.equals(lcm) || LCMState.Error.equals(lcm) || LCMState.Registered.equals(lcm)) && hasFault(FAULT.HWVALIDATIONNOEXECUTE));
    }

	private boolean canReset(Boolean hasVMs) {
		if (hasVMs == null) {
			try {
				hasVMs = StateServerUtil.hasVMs(m_asset) || StateServerUtil.hasVMs(m_server);
			}catch(Exception e) {
				LOG.ERROR(FaultReport.class, e.getMessage()); 
				hasVMs = false;
			}
		}
		return (m_server == null || (m_vmcount == 0 && hasVMs));
	}

    private boolean isOutOfTraffic() {
        // If netranger indicates the box is taking traffic, it is.
        if (FaultReport.STATUS.OK.toString().equals(m_status.get("netranger"))) {
            return false;
        }
        return (!m_pingable ||
                "SACHECK".equalsIgnoreCase(m_adminstatus) ||
                "CMCHECK".equalsIgnoreCase(m_adminstatus) ||
                "BRCHECK".equalsIgnoreCase(m_adminstatus));
    }
    
    
    public String getSummay() {
        StringBuffer details = new StringBuffer();
        
        details.append("Vendor: ").append(m_asset.get(StateConstants.MANUFACTURER)).append("\n");
        details.append("Location: ").append(m_rack.getName()).append('\n');
        details.append("Asset: ").append(m_asset.getName()).append('\n');
        if (m_server != null) {
            details.append("Server: ").append(m_server.get(StateConstants.FQDN)).append("\n");
            if (m_server.contains(StateConstants.COMPUTETYPE) &&
                !StateConstants.COMPUTETYPE_UNKNOWN.equals(m_server.contains(StateConstants.COMPUTETYPE))) {
                details.append("Application: ").append(m_server.get(StateConstants.COMPUTETYPE)).append("\n");
            }
        }
        details.append("COS: ").append(m_asset.get(StateConstants.CLASS_OF_SERVICE)).append('\n');
        
        
        details.append("BMC IP: ").append(m_asset.contains(StateConstants.BMC_IPADDRESS)?m_asset.get(StateConstants.BMC_IPADDRESS):"").append("\n");
        details.append("BMC MAC: ").append(m_asset.contains(StateConstants.MAC)?m_asset.get(StateConstants.MAC):"").append("\n");
        details.append("Prod IP: ").append(m_asset.contains(StateConstants.IPADDRESS)?m_asset.get(StateConstants.IPADDRESS):"").append("\n");
        details.append("Prod MAC: ").append(m_asset.contains(StateConstants.ETHMAC)?m_asset.get(StateConstants.ETHMAC):"").append("\n");
        details.append("Tag: ").append(m_asset.contains(StateConstants.TAG)?m_asset.get(StateConstants.TAG):"").append("\n");
        details.append("Parent Tag: ").append(m_asset.contains(StateConstants.PARENTTAG)?m_asset.get(StateConstants.PARENTTAG):"").append("\n");
        details.append("Serial: ").append(m_asset.contains(StateConstants.SERIAL)?m_asset.get(StateConstants.SERIAL):"").append("\n");
        details.append("Model: ").append(m_asset.contains(StateConstants.MODEL)?m_asset.get(StateConstants.MODEL):"").append("\n");
        details.append("Type: ").append(m_asset.contains(StateConstants.SUBTYPE)?m_asset.get(StateConstants.SUBTYPE):"").append("\n");
        if(StringUtils.isBlank(m_asset.get(StateConstants.SKU)) && StringUtils.equalsIgnoreCase(m_asset.get(StateConstants.SUBTYPE), "Chassis")){
        	String sku = StateServer.getInstance().getSkuByChassis(m_asset.getName());
        	details.append("SKU: ").append(StringUtils.isNotBlank(sku)?sku:"").append("\n");
        }else {
        	details.append("SKU: ").append(m_asset.contains(StateConstants.SKU)?m_asset.get(StateConstants.SKU):"").append("\n");
        }
        
                
        if (m_asset.contains(StateConstants.RESERVED_RESOURCE)) {
            details.append("Resource: ").append(m_asset.get(StateConstants.RESERVED_RESOURCE)).append("\n");
        }
        
        details.append("Status: ");
        if (m_server != null) {
            details.append(m_adminstatus);
            if (m_vmcount > 0) {
                details.append(" VMs on server [" + m_vmcount + " vms].");
            }
            if (!m_pingable) {
                details.append(" Server is not pingable.");
            } else if (isOutOfTraffic()) {
                details.append(" Server is ALREADY OUT OF TRAFFIC.");
            } else {
                details.append(" Server is LIVE and taking traffic.");
                if (!"CMCHECK".equalsIgnoreCase(m_adminstatus) &&
                    !"SACHECK".equalsIgnoreCase(m_adminstatus)) {
                    details.append(" Move server to SACHECK to take out of traffic");
                }
            }

            details.append("\n");
        } else {
            details.append("No node server; ALREADY OUT OF TRAFFIC\n");
        }
        
        try {
	        List<Entity> entities = SnowClient.getService().queryWCStateById(m_asset.getName());
			if(entities!=null && entities.size()>0) {
				String state = entities.get(0).get("x_ebay_dc_asset_u_capacity_state");
				String substate = entities.get(0).get("x_ebay_dc_asset_u_capacity_substate");
				if(StringUtils.isBlank(state)) {
					state = "";
				}
				if(StringUtils.isBlank(substate)) {
					substate = "";
				}
				details.append("State: ").append(state).append("\n");
				details.append("SubState: ").append(substate).append("\n");
			}
        }catch(Exception ignore) {}

        
        if (m_server != null && m_server.contains("contact")) {
            details.append("Team Contact: ");
            details.append(m_server.get("contact")).append(' ');
            details.append(m_server.get("contactnumber")).append(' ');
            details.append(m_server.get("teamdl")).append("\n");
        }
        if (m_server != null && m_server.contains("escalation")) {
            details.append("Escalation Contact: ");
            details.append(m_server.get("escalation")).append(' ');
            details.append(m_server.get("escalationnumber")).append(' ');
        }
        if (m_server != null && PaasContext.getProperty("computetype." + m_server.get(StateConstants.COMPUTETYPE) + ".name") != null) {
            details.append("Compute Support: ");
            details.append(PaasContext.getProperty("computetype." + m_server.get(StateConstants.COMPUTETYPE) + ".name")).append(' ');
            details.append(PaasContext.getProperty("computetype." + m_server.get(StateConstants.COMPUTETYPE) + ".email")).append("\n");
        }
        
        return details.toString();
    }
    
    
    private void prependDetails() {
        StringBuffer details = new StringBuffer();
        details.append("Rack: ").append(m_rack.getName()).append('\n');
        details.append("Asset: ").append(m_asset.getName()).append('\n');
        details.append("COS: ").append(m_asset.get(StateConstants.CLASS_OF_SERVICE)).append('\n');
        details.append("Vendor: ").append(m_asset.get(StateConstants.MANUFACTURER)).append("\n");
        if (m_asset.contains(StateConstants.RESERVED_RESOURCE)) {
            details.append("Resource: ").append(m_asset.get(StateConstants.RESERVED_RESOURCE)).append("\n");
        }
        if (m_server != null) {
            details.append("Server: ").append(m_server.get(StateConstants.FQDN)).append("\n");
            if (m_server.contains(StateConstants.COMPUTETYPE) &&
                !StateConstants.COMPUTETYPE_UNKNOWN.equals(m_server.contains(StateConstants.COMPUTETYPE))) {
                details.append("Application: ").append(m_server.get(StateConstants.COMPUTETYPE)).append("\n");
            }
        }
        details.append("Serial: ").append(m_asset.get(StateConstants.SERIAL)).append("\n");
        details.append("Tag: ").append(m_asset.get(StateConstants.TAG)).append("\n");

        details.append("Status: ");
        if (m_server != null) {
            details.append(m_adminstatus);
            if (m_vmcount > 0) {
                details.append(" VMs on server [" + m_vmcount + " vms].");
            }
            if (!m_pingable) {
                details.append(" Server is not pingable.");
            } else if (isOutOfTraffic()) {
                details.append(" Server is ALREADY OUT OF TRAFFIC.");
            } else {
                details.append(" Server is LIVE and taking traffic.");
                if (!"CMCHECK".equalsIgnoreCase(m_adminstatus) &&
                    !"SACHECK".equalsIgnoreCase(m_adminstatus)) {
                    details.append(" Move server to SACHECK to take out of traffic");
                }
            }

            details.append("\n");
        } else {
            details.append("No node server; ALREADY OUT OF TRAFFIC\n");
        }

        if (m_server != null) { 
            REMEDIATION radmin = getExternalAdmin(m_pingable, "SACHECK".equalsIgnoreCase(m_adminstatus));
            if ((radmin != null) && 
                "NORMAL".equalsIgnoreCase(m_adminstatus) &&
                (REMEDIATION.CASSINIADMIN.equals(radmin) ||
                REMEDIATION.VOYAGERADMIN.equals(radmin))) {
                m_status.set("subtype", "OS");
                m_status.set("app", 
                    (REMEDIATION.VOYAGERADMIN.equals(radmin) ? "Search" : "Cassini"));
                details.append("Search Ops: Verify server not in use before Breakfix.\n");
            }
        }

        try {
            details.append("Diagnostics: ");
            details.append(PaasContext.getProperty("reparo.uri"));
            details.append("/reparo/diagnostics/");
            details.append(URLEncoder.encode(m_rack.getName(), "UTF-8")).append('/');
            details.append(URLEncoder.encode(m_asset.getName(), "UTF-8")).append("\n");

            details.append("Mark Healthy/Reregister: ");
            details.append(PaasContext.getProperty("reparo.uri"));
            details.append("/reparo/remediate/healthyasset/");
            details.append(URLEncoder.encode(m_rack.getName(), "UTF-8")).append('/');
            details.append(URLEncoder.encode(m_asset.getName(), "UTF-8")).append("\n");
        } catch (java.io.UnsupportedEncodingException uee) {
            //ignore
        }

        if (m_server != null && m_server.contains("contact")) {
            details.append("Team Contact: ");
            details.append(m_server.get("contact")).append(' ');
            details.append(m_server.get("contactnumber")).append(' ');
            details.append(m_server.get("teamdl")).append("\n");
        }
        if (m_server != null && m_server.contains("escalation")) {
            details.append("Escalation Contact: ");
            details.append(m_server.get("escalation")).append(' ');
            details.append(m_server.get("escalationnumber")).append(' ');
        }
        if (m_server != null && PaasContext.getProperty("computetype." + m_server.get(StateConstants.COMPUTETYPE) + ".name") != null) {
            details.append("Compute Support: ");
            details.append(PaasContext.getProperty("computetype." + m_server.get(StateConstants.COMPUTETYPE) + ".name")).append(' ');
            details.append(PaasContext.getProperty("computetype." + m_server.get(StateConstants.COMPUTETYPE) + ".email")).append("\n");
        }

        details.append('\n').append(m_details);
        m_details = details;
    }
    
    private static boolean vmsHealth(Entity nodeserver) {
    	int vmpingable = 0;
        List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeserver.getName(), StateServer.SOURCE.DEFAULT).getResult();
        ExecutorService executor = PaasContext.newFixedThreadPool(10, 25000);
        List<Future<Boolean>> futuresList = new ArrayList<Future<Boolean>>();
		if (virtualMachines != null && virtualMachines.size() > 0) {
			for (final Entity vm : virtualMachines) {
                Future<Boolean> vmExtFuture = executor.submit(new Callable<Boolean>() {
                    public Boolean call() throws Exception {                                         
                        DiscoveryUtil.pingStatus(vm);
                        return Boolean.parseBoolean(vm.get(StateConstants.PINGSTATUS));
                    }
                });
                futuresList.add(vmExtFuture);  
            }
			for(Future<Boolean> future: futuresList){
				try {
					Boolean resp = future.get(10, TimeUnit.SECONDS);
					if(resp.booleanValue()){
						vmpingable++;
					}
				} catch (InterruptedException e) {
					LOG.ERROR(FaultReport.class, e.getMessage()); 
				} catch (TimeoutException e) {
					LOG.ERROR(FaultReport.class, e.getMessage());
				} catch (Exception e) {
					LOG.ERROR(FaultReport.class, e.getMessage());
				}
			}			
		}
		if(vmpingable > 0) {
    		return true;
		} else {
			return false;
		}
    }

	public Entity compareNetworkInfo() {
		Entity attributes = new Entity("validationattributes", "attributes", "validationattributes");
		Entity lomAttributes = new Entity("lomattr", "lom", "lomattr");
		Entity ethAttributes = new Entity("netdbattr", "netdb", "netdbattr");
		boolean validation = true;

		try {
			String lomMac = m_asset.get(StateConstants.MAC);
			String ethMac = m_asset.get(StateConstants.ETHMAC);

			if (lomMac == null || ethMac == null) {
				return attributes;
			}

			// Lom
			validation = getInterfaceNetworkInfo(lomAttributes, "Lom", lomMac);

			// Eth
			Boolean res = getInterfaceNetworkInfo(ethAttributes, "Eth", ethMac);
			validation = validation && res;

		} catch (Exception e) {
			LOG.ERROR(this, "Failure comparing port, vlan for " + m_asset.getName() + " interfaces: " + e.getMessage());
		}

		attributes.addChild("interfaces", lomAttributes);
		attributes.addChild("interfaces", ethAttributes);
		attributes.set("validation", Boolean.toString(validation));
		return attributes;
	}

	private Boolean getInterfaceNetworkInfo(Entity interfaceAttributes, String type, String mac) throws Exception {
		boolean validation = true;
		NoSManager netManager = NoSManager.getInstance();

		Entity cmsData = new Entity("odbattr", "odb", "odbattr");
		cmsData.set("intf", type);
		cmsData.set("mac", mac);
		List<Entity> entitylist = StateServer.getInstance().getPortFromInterface(mac, SOURCE.DEFAULT);
		String port = null;
		if (entitylist != null && entitylist.size() == 1) {
			port = entitylist.get(0).getName();
		}
		cmsData.set("port", port == null ? "N/A" : port);

		String vlanOnInterface = null;
		List<Entity> vlans = StateServer.getInstance().getAllVlansFromInterface(mac, SOURCE.DEFAULT);
		if (vlans != null) {
			SortedSet<String> vlanOnInterfaceSet = new TreeSet<>();
			for (Entity vlan : vlans) {
				vlanOnInterfaceSet.add(vlan.getName());
			}
			vlanOnInterface = vlanOnInterfaceSet.isEmpty() ? null : JacksonUtil.toJSon(vlanOnInterfaceSet);
		}

		cmsData.set("vlanOnInterface", vlanOnInterface == null ? "N/A" : vlanOnInterface);
		if (port == null) {
			cmsData.set("vlanOnPort", "N/A");
		} else {
			// String vlan = StateServer.getInstance().getVlan(port,
			// StateServer.SOURCE.DEFAULT);
			// odb.set("vlanOnPort", vlan==null?"N/A":vlan);
			List<Entity> vlansOnPortEntities = StateServer.getInstance().getAllVlan(port, StateServer.SOURCE.DEFAULT);
			SortedSet<String> vlansOnPortSet = new TreeSet<>();
			for (Entity vlan : vlansOnPortEntities) {
				vlansOnPortSet.add(vlan.getName());
			}
			String vlanOnPort = vlansOnPortSet.isEmpty() ? null : JacksonUtil.toJSon(vlansOnPortSet);
			cmsData.set("vlanOnPort", vlanOnPort == null ? "N/A" : vlanOnPort);
		}

		// Adding lom to odb attributes
		interfaceAttributes.addChild("odb", cmsData);
		interfaceAttributes.addChild("portStatus", getPortStatusEntity(mac));

		Entity netdb = new Entity("netdbattr", "netdb", "netdbattr");
		netdb.set("intf", type);
		String netport = netManager.getPort(mac);
		SortedSet<String> netVlans = netManager.getAllVlans(mac);
		String netvlan = netVlans.isEmpty() ? null : JacksonUtil.toJSon(netVlans);
		netdb.set("port", netport == null ? "N/A" : netport);
		netdb.set("vlan", netvlan == null ? "N/A" : netvlan);
		interfaceAttributes.addChild("netdb", netdb);

		if ((cmsData.get("port").equals("N/A")) || (netdb.get("port").equals("N/A"))
				|| (!cmsData.get("port").equals(netdb.get("port")))) {
			validation = false;
		}
		if ((cmsData.get("vlanOnInterface").equals("N/A")) || (netdb.get("vlan").equals("N/A"))
				|| (!cmsData.get("vlanOnInterface").equals(netdb.get("vlan")))) {
			validation = false;
		}
		if ((cmsData.get("vlanOnPort").equals("N/A")) || (netdb.get("vlan").equals("N/A"))
				|| (!cmsData.get("vlanOnPort").equals(netdb.get("vlan")))) {
			validation = false;
		}
		return validation;
	}

	private Entity getPortStatusEntity(String mac) {
		Entity entity = new Entity("portStatusAttr", "portStatus", "portStatusAttr");
		ObjectNode portStatusInfo = null;
		try {
			portStatusInfo = PortAutomationManager.instance().getPortStatus(mac);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to get port status by mac " + mac);
		}
		entity.set("status", JacksonUtil.toJSon(portStatusInfo));
		return entity;
	}

	public static String getPortStatusJsonFromEntity(Entity entity) {
//		ObjectNode json = new ObjectNode(JsonNodeFactory.instance);
//		if (entity == null || entity.getKeys().isEmpty()) {
//			return "{}";
//		}
//		for (String key : entity.getKeys()) {
//			json.put(key, entity.get(key));
//		}
//		return json.toString();
		ObjectNode json = JacksonUtil.readValue(entity.get("status"), ObjectNode.class);
		return json.toString();
	}

    public Map<String, DOMAIN> getM_domains() {
		return m_domains;
	}

	public void setM_domains(Map<String, DOMAIN> m_domains) {
		this.m_domains = m_domains;
	}
}
