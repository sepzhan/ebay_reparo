package com.ebay.cloud.reparo.diagnostics;

import java.net.URL;
import java.text.DecimalFormat;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;
import com.ebay.cloud.reparo.util.LOG;
import com.vmware.vim25.GuestDiskInfo;
import com.vmware.vim25.GuestInfo;
import com.vmware.vim25.HostConnectSpec;
import com.vmware.vim25.HostSystemConnectionState;
import com.vmware.vim25.VirtualHardware;
import com.vmware.vim25.VirtualMachineConfigInfo;
import com.vmware.vim25.VirtualMachineQuickStats;
import com.vmware.vim25.VirtualMachineRuntimeInfo;
import com.vmware.vim25.VirtualMachineSummary;
import com.vmware.vim25.mo.Folder;
import com.vmware.vim25.mo.HostSystem;
import com.vmware.vim25.mo.InventoryNavigator;
import com.vmware.vim25.mo.ServiceInstance;
import com.vmware.vim25.mo.Task;
import com.vmware.vim25.mo.VirtualMachine;

/**
 * Perform diagnostic inspection of vcenter connectivity
 */
public class Vcenter {

    private final String m_url;
    private final String m_serverip;
    private final Entity m_server;
    private final Entity m_asset;
    private final SSH m_ssh;
    private final boolean m_pingable;
    public final static String ESX = "esxserver";
    private static final String USERID = PaasContext.getProperty("vcenter.username");
    private static final String PWD = PaasContext.getProperty("vcenter.password");
    private static final double BASE = 1024, KB = BASE, MB = KB*BASE, GB = MB*BASE;
    private static final DecimalFormat df = new DecimalFormat("#.##");
    private static final int RETRIES = PaasContext.getIntProperty("vcenter.health.retries", 2);
    private static final int CONNECT_TIMEOUT = PaasContext.getIntProperty("vcenter.connect.timeout", 40000);
    private static final int COMMAND_TIMEOUT = PaasContext.getIntProperty("vcenter.command.timeout", 10000);
    private static final int WAIT_RUNDELAY = PaasContext.getIntProperty("vcenter.wait.runDelay", 3000);
    private static final int WAIT_QUEUEDELAY = PaasContext.getIntProperty("vcenter.wait.queueDelay", 10000);

    private final static String COMMAND_RESTART_MGMT_VMWARE = PaasContext.getProperty("vcenter.restart.mgmt", "/sbin/service mgmt-vmware restart  < /dev/null");
    private final static String COMMAND_RESTART_VPXA_VMWARE = PaasContext.getProperty("vcenter.restart.vpxa", "/sbin/service vmware-vpxa restart < /dev/null");
    private final static String COMMAND_START_MGMT_VMWARE = PaasContext.getProperty("vcenter.start.mgmt", "/sbin/service mgmt-vmware start < /dev/null");
    private final static String COMMAND_START_VPXA_VMWARE = PaasContext.getProperty("vcenter.start.vpxa", "/sbin/service vmware-vpxa start < /dev/null");
    private final static String COMMAND_AUTOSTART = PaasContext.getProperty("vcenter.autostart", "grep '%s' /etc/vmware/hostd/vmAutoStart.xml");
    private final static String FAIL_KEYWORD = "FAILED";
    
    public Vcenter(final Entity asset, final Entity server, final SSH ssh, boolean pingable) {
        m_server = server;
        m_asset = asset;
        m_serverip = server.get("ipaddress");
        m_url = server.get("manager");   
        m_ssh = ssh;
        m_pingable = pingable;
    }
    
    public Vcenter(final Entity asset, final Entity server, final String fqdn) {
        m_server = server;
        m_asset = asset;
        m_serverip = fqdn;
        m_url = server.get("manager"); 
        m_pingable = NetworkUtil.ping(m_server.getName());
        m_ssh = new SSH(m_asset, m_server, m_pingable);
    }

    public FaultReport.STATUS status(FaultReport report) {
        boolean healthy = true;
        boolean connected = false;
        final String vcenterurl = getVcenterURL(m_url);
        if (!StringUtils.isBlank(vcenterurl)) {
            report.addStatus("vcenter_url", vcenterurl);
        }
        if (!StringUtils.isBlank(m_serverip)) {
            report.addStatus("vcenter_esx_server", m_serverip);
        }

        if (StringUtils.isBlank(m_serverip)) {
            report.addFault(FaultReport.FAULT.STRATUSMODEL, 
                "vcenter_failure", "No node server.",
                "Node server IP not found.");
            return FaultReport.STATUS.WARNING;
        }
        
        if (StringUtils.isBlank(m_url) || StringUtils.isBlank(vcenterurl)) {
            report.addFault(FaultReport.FAULT.ODB, 
                "vcenter_failure", "Vcenter manager attribute not found in CMS.",
                "Vcenter manager url is missing for this ESX server.");
            return FaultReport.STATUS.WARNING;
        }
        
        report.addDetails("VCenter manager " + m_url);

        // Force a restart of the VCenter Manager interfaces if errorCode 1114 in Health
        // field (Failued to customize the VM)
        boolean forceRestart = false;
        if (PaasContext.getBooleanProperty("vcenter.health.forcerestart.enable", false)) {
            if ("Maintenance".equalsIgnoreCase(m_asset.get(StateConstants.HEALTHSTATUS)) &&
                !report.isInteractive()) {
                String health = m_asset.get(StateConstants.HEALTH);
                if (!StringUtils.isBlank(health) && (health.indexOf("1114") > 0)) {
                    forceRestart = true;
                    LOG.DEBUG(this, "Forcing restart of VCenter servers on: " + m_asset.getName());
                }
            }
        }
        
        LOG.DEBUG(this, "Vcenter url lookup: " + vcenterurl);
        ServiceInstance si;
        boolean restartSuccess = false;
        try {
            si = new ServiceInstance(new URL(vcenterurl), USERID, PWD, true);
            InventoryNavigator invi = new InventoryNavigator(si.getRootFolder());
            final HostSystem hostSystem = (HostSystem) invi.searchManagedEntity("HostSystem", m_serverip);
            report.addDetails("Vcenter connection status is " + hostSystem.getRuntime().connectionState);
           if (!forceRestart && 
                HostSystemConnectionState.connected.equals(hostSystem.getRuntime().connectionState)) {
                connected =  true;
           } else {
                if (restartVcenterMGMT(report)) {
                    try {
                        // Wait 5 seconds for the daemons to starutp
                        Thread.sleep(5000);
                    } catch (InterruptedException e) {
                        //ignore
                    }
                }

                connected = HostSystemConnectionState.connected.equals(hostSystem.getRuntime().connectionState) ? true : false;
                // Don't bother trying to reconnect vcenter if server ping failed.
                if (!connected && m_ssh.canPing()) {
                    connected = reconnectVcenter(report, hostSystem, vcenterurl, 
                        PaasContext.getProperty("vcenter.hypervisor.username"),
                        PaasContext.getProperty("vcenter.hypervisor.password"));
                }
            }

            // Connected isn't sufficient, also check if the host system can be contacted
            // for status.
            if (connected &&
                PaasContext.getBooleanProperty("vcenter.health.forcerefresh.enable", false)) {

                if (hostSystem.getRuntime().isInMaintenanceMode()) {
                    healthy = false;
//                    report.addFault(FaultReport.FAULT.VCENTER, 
//                        "vcenter_failure", "Vcenter host in maintenance",
//                        "Host system health shows maintenance, vcenter: " + vcenterurl);
                } else {
                    // Unclear if this actually hits the server to refresh it's health.
                    // Awaiting a test "connected, but can't login" box from Travis to exercise
                    // a true health check.
                    try {
                        LOG.DEBUG(this, "Checking host health status.");
                        hostSystem.getHealthStatusSystem().refreshHealthStatusSystem();
                        LOG.DEBUG(this, "Host health status refreshed.");
                    } catch (Exception hex) {
                        healthy = false;
                        String message = hex.getMessage();
                        if (hex.getCause() != null) {
                            message = hex.getCause().getMessage();
                        }
                        if (message == null) {
                            message = "Host health failed";
                        }
                        LOG.ERROR(this, "Failure connecting to the vcenter:  Error: " + message);
//                        report.addFault(FaultReport.FAULT.VCENTER, 
//                                "vcenter_failure", "Vcenter host health failed " + vcenterurl + ".",
//                                "Failure checking host system health from vcenter: " + vcenterurl +
//                                " Error: " + message);
                    }
                }
            }
            si.getServerConnection().logout();
        } catch (Exception ex) {
            String message = ex.getMessage();
            if (ex.getCause() != null) {
                message = ex.getCause().getMessage();
            }
            if (message == null) {
                message = "Vcenter down";
            }
            LOG.ERROR(this, "Failure connecting to the vcenter:  Error: " + message);
//            report.addFault(FaultReport.FAULT.VCENTER, 
//                    "vcenter_failure", "Vcenter down " + vcenterurl + ".",
//                    "Failure connecting to the vcenter: " + vcenterurl +
//                    " Error: " + message);
        } 
        if (connected) {
        	return FaultReport.STATUS.OK;
        } else {
//        	report.addFault(FaultReport.FAULT.VCENTER, 
//        			"vcenter_failure", "ESX not connected to vcenter " + vcenterurl + ".",
//        			"Failure connecting to the vcenter: " + vcenterurl);
            if (!healthy) {
        		report.addDetails("VCenter Manager system health failure: " + m_url);
        		return FaultReport.STATUS.DOWN;
            }
        	if (FaultReport.STATUS.DOWN.toString().equals(managerStatus(report).toString())) {
        		report.addDetails("VCenter Manager is down: " + m_url);
        		return FaultReport.STATUS.DOWN;
        	} else {
        		return FaultReport.STATUS.DOWN;
        	}
        }
    }

    private String getVcenterURL(final String vcenterURL) {
        if (StringUtils.isBlank(vcenterURL)) {
            return null;
        }
        String url = "https://" + vcenterURL + "/sdk";   
        return url;
    }
    
    public FaultReport.STATUS managerStatus(FaultReport report) {
        boolean connected = false;
        final String vcenterurl = "https://" + m_url;
        if (StringUtils.isBlank(m_url) || StringUtils.isBlank(vcenterurl)) {
            report.addFault(FaultReport.FAULT.ODB, 
                "vcenter_failure", "Vcenter manager attribute not found in CMS.",
                "Vcenter manager url is missing for this ESX server.");
            return FaultReport.STATUS.DOWN;
        }
        try {
            connected = NetworkUtil.checkURL(vcenterurl, NetworkUtil.OpType.GET, 
                NetworkUtil.CHECK_TIMEOUT);
        } catch (Exception ex) {
            String message = ex.getMessage();
            if (ex.getCause() != null) {
                message = ex.getCause().getMessage();
            }
            if (message == null) {
                message = "Vcenter Manager down";
            }
            LOG.ERROR(this, "Failure connecting to the vcenter:  Error: " + message);
//            report.addFault(FaultReport.FAULT.VCENTER, 
//                    "vcenter_failure", "Vcenter Manager is down " + vcenterurl + ".",
//                    "Vcenter manager is down: " + vcenterurl +
//                    " Error: " + message);
        }
        return connected ? FaultReport.STATUS.OK : FaultReport.STATUS.DOWN;
    }
    
    public boolean reconnectVcenter(FaultReport report, 
        final HostSystem hostSystem, final String vcenterurl, 
        final String username, final String password) {
        LOG.DEBUG(this, "Reconnecting vcenter");
        Future<String> future = null;
        final ExecutorService executor = PaasContext.newFixedThreadPool(1, 20000);

        try {
            future = executor.submit(new Callable<String>() {
                public String call() throws Exception {
                    final HostConnectSpec hostspec = new HostConnectSpec();
                    hostspec.force = true;
                    hostspec.userName = username;
                    hostspec.password = password; 
                    Task task = hostSystem.reconnectHost_Task(hostspec);
                    String reconnectStatus = task.waitForTask(WAIT_RUNDELAY, WAIT_QUEUEDELAY);
                    return reconnectStatus;
                }
            });
            String status = future.get(CONNECT_TIMEOUT, TimeUnit.MILLISECONDS);
            LOG.DEBUG(this, "status:"+status);
            if (Task.SUCCESS.equals(status)){
                return true;
            }   
        } catch (TimeoutException ex) {
            String message = (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString());
            if (message == null) {
                message = "ESX server is disconnected";
            }
            LOG.ERROR(this, "Failure connecting to the vcenter:  Error: " + message);
            report.addDetails("Failure connecting to the vcenter:  Error: " + message);
        } catch(Exception e) {
            String message = (e.getCause() != null ? e.getCause().getMessage() : e.toString());
            if (message == null) {
                message = "ESX server is disconnected";
            }
            LOG.ERROR(this, "Failure connecting to the vcenter:  Error: " + message);
            report.addDetails("Failure connecting to the vcenter:  Error: " + message);
        } finally {
            if (future != null) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return false;        
    }
    
    public synchronized boolean getVMstats(Entity entity) {      
        if (StringUtils.isEmpty(m_url) || StringUtils.isEmpty(m_serverip)) {
            return true;
        }

        String vcenterurl = getVcenterURL(m_url);
        try {
            ServiceInstance si = new ServiceInstance(new URL(vcenterurl), 
                USERID, PWD, true);  
            if (si == null) {
                return true;
            }

            final Folder rootFolder = si.getRootFolder();
            Future<GuestDiskInfo> future = null;
            final ExecutorService executor = PaasContext.newFixedThreadPool(1, COMMAND_TIMEOUT);
            try {
                future = executor.submit(new Callable<GuestDiskInfo>() {
                    public GuestDiskInfo call() throws Exception {
                        VirtualMachine vm = (VirtualMachine)new InventoryNavigator(rootFolder).searchManagedEntity("VirtualMachine", m_serverip);   
                        if (vm != null && vm.getGuest() != null && vm.getGuest().disk != null) {
                            GuestDiskInfo[] diskInfo = vm.getGuest().disk;
                            GuestDiskInfo disk = diskInfo[0];
                            return disk;
                        }
                        return null;                      
                    }
                });

                GuestDiskInfo disk = future.get(COMMAND_TIMEOUT, TimeUnit.MILLISECONDS);
                if(disk != null) {    
                    entity.set("vmcapacity", formatDiskSize(disk.capacity)); 
                    entity.set("vmfreespace", formatDiskSize(disk.freeSpace)); 
                }     
            } catch (Exception e) {
                LOG.ERROR(this, "Failure getting capacity/freespace info from VM: " + 
                    (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
            } finally {
                if (future != null) {
                    future.cancel(true);
                }
                executor.shutdownNow();
                si.getServerConnection().logout();
            }
        } catch(Exception ex) {
            LOG.ERROR(this, "Failure getting capacity/freespace from VM: " + 
                ex.toString());
            return false;
        }
        return true;
    }
    
    public static String formatDiskSize(double size) {
        if(size >= GB) {
            return df.format(size/GB) + " GB";
        }
        if(size >= MB) {
            return df.format(size/MB) + " MB";
        }
        if(size >= KB) {
            return df.format(size/KB) + " KB";
        }
        return "" + (int)size + " bytes";
    }
       
       
    public boolean restartVcenterMGMT(FaultReport report) {
        LOG.INFO(this, "Restarting VCenter MGMT: " + m_server.get(StateConstants.FQDN));
        boolean mgmtsucceeded = false;
        boolean vpxasucceeded = false;        
        if (!m_ssh.canLogin() || !ESX.equals(m_server.get("type"))) {
            final String msg = "VCenter MGMT restart failed, can't login as root to server: " + 
                m_server.get(StateConstants.FQDN);
            report.addStatus("vcenter_info", msg);
            LOG.INFO(this, msg);
            return false;
        }

        SSHManager instance = null;
        try {
            instance = m_ssh.connect();
            if (instance == null) {
                final String msg = "Could not SSH to the server: " + 
                    m_server.get(StateConstants.FQDN);
                report.addStatus("vcenter_info", msg);
                LOG.ERROR(this, msg);
                return false;
            }

            if (!m_ssh.isRoot()) {
                final String msg = "VCenter MGMT restart failed, can't login as root to server: " + 
                    m_server.get(StateConstants.FQDN);
                report.addStatus("vcenter_info", msg);
                LOG.INFO(this, msg);
                return false;
            }

            if (!isVMAutoStart(instance)) {
                mgmtsucceeded = restartMGMTService(instance);
                if (!mgmtsucceeded) {
                    mgmtsucceeded = startMGMTService(instance);
                }
             
                vpxasucceeded = restartVPXAService(instance);
                if (!vpxasucceeded) {
                    vpxasucceeded = startVPXAService(instance);
                }
            } else {
                LOG.DEBUG(this, "VM is configured AutoStart/ShutDown on ESX");
                report.addStatus("vcenter_info", 
                    "VCenter configured AutoStart/ShutDown on ESX");
                return true;
            }
        
            if (mgmtsucceeded && vpxasucceeded) {
                report.addStatus("vcenter_info", "VCenter service restarted on ESX");
                return true;
            }
        } finally {
            if  (instance != null) {
                instance.logout();
            }
        }
        report.addStatus("vcenter_info", "VCenter service restart failed on ESX");
        return false;
    } 

    private boolean sendCommandToManager(SSHManager instance, String command, String keyword) {
        if (instance == null) {
            return false;
        }

        SSHResponse result = instance.sendCommand(command, 10);
        if (result == null || result.getResponse() == null) {
            LOG.ERROR(this, "Failure sending command " +  command + " to " + m_serverip);
            return false;
        }
        LOG.DEBUG(this, "SSH command [" + m_serverip + "]: " + result.toString());
        return isSucceed(result.getResponse(), keyword);
    }

    private boolean restartMGMTService(SSHManager instance) {
        LOG.DEBUG(this, "Attempting msgmt restart to " + m_serverip);
        return  sendCommandToManager(instance, COMMAND_RESTART_MGMT_VMWARE, FAIL_KEYWORD);
    }

    private boolean restartVPXAService(SSHManager instance) {
        LOG.DEBUG(this, "Attempting vpxa restart to " + m_serverip);
        return  sendCommandToManager(instance, COMMAND_RESTART_VPXA_VMWARE, FAIL_KEYWORD);
    }

    private boolean startMGMTService(SSHManager instance) {
        LOG.DEBUG(this, "Attempting msgmt start to " + m_serverip);
        return  sendCommandToManager(instance, COMMAND_START_MGMT_VMWARE, FAIL_KEYWORD);
    }

    private boolean startVPXAService(SSHManager instance) {
        LOG.DEBUG(this, "Attempting vpxa start to " + m_serverip);
        return  sendCommandToManager(instance, COMMAND_START_VPXA_VMWARE, FAIL_KEYWORD);
    }

    private boolean isSucceed(String result, String keyword) {
        if (FAIL_KEYWORD.equals(keyword)) {
            if (result.contains(keyword)) {
                return false;
            } else {
                return true;
            }
        } else {
            if (result.contains(keyword)) {
                return true;
            } else {
                return false;
            }
        }
    }

    private boolean isVMAutoStart(SSHManager instance) {
        //Check whether the VM is configured to autostart on ESX
        //http://kb.vmware.com/selfservice/microsites/search.do?cmd=displayKC&docType=kc&docTypeID=DT_KB_1_1&externalId=1000163
        String keyword = "<enabled>true</enabled>";
        String cmd = COMMAND_AUTOSTART + keyword;
        LOG.DEBUG(this, "Reached auto start: " + m_server.getName());
        return sendCommandToManager(instance, cmd, keyword);
    }
    
    public synchronized boolean getVMDetails(final Entity entity) {      
        if (StringUtils.isEmpty(m_url) || StringUtils.isEmpty(m_serverip)) {
            return true;
        }
        String vcenterurl = getVcenterURL(m_url);
        try {
            ServiceInstance si = new ServiceInstance(new URL(vcenterurl), 
                USERID, PWD, true);  
            if (si == null) {
                return true;
            }

            final Folder rootFolder = si.getRootFolder();                   
            final VirtualMachine vm = (VirtualMachine) new InventoryNavigator(rootFolder).searchManagedEntity("VirtualMachine", m_serverip);   
            if (vm != null) {
                ExecutorService executor = PaasContext.newFixedThreadPool(4, 10000);
                try {
                    Future<String> vmDiskFuture = executor.submit(new Callable<String>() {
                        public String call() throws Exception {                  
                            populateDiskInfo(vm, entity);
                            return null;  
                        }
                    });
                    Future<String> vmSummaryFuture = executor.submit(new Callable<String>() {
                        public String call() throws Exception {                  
                            populateVMSummary(vm, entity);
                            return null;  
                        }
                    });
                    Future<String> vmRuntimeFuture = executor.submit(new Callable<String>() {
                        public String call() throws Exception {                  
                            populateVMRuntime(vm, entity);
                            return null;  
                        }
                    });
                    Future<String> vmConfigFuture = executor.submit(new Callable<String>() {
                        public String call() throws Exception {                  
                            populateVMConfig(vm, entity);
                            return null;  
                        }
                    });

                    executor.shutdown();
                    // Wait until all threads are finish
                    executor.awaitTermination(COMMAND_TIMEOUT, TimeUnit.MILLISECONDS);
                } catch(Exception ex) {
                    LOG.ERROR(this, "Failure getting details from VM: " + 
                        (ex.getCause() != null ? ex.getCause().getMessage() : ex.toString()));
                    return false;
                } finally {
                    executor.shutdownNow();
                    si.getServerConnection().logout();
                }
            }
        } catch(Exception se) {
            LOG.ERROR(this, "Failure getting details from vm " + se.toString());
            return false;
        }
        return true;
    }
    
    private void populateDiskInfo(VirtualMachine vm, Entity entity) {
    	GuestInfo guestInfo = vm.getGuest();
    	if (guestInfo != null) {
    		if (guestInfo.disk != null) {
    			GuestDiskInfo[] diskInfo = guestInfo.disk;
    			GuestDiskInfo disk = diskInfo[0];
    			if (disk != null) {    
    				entity.set("vmcapacity", formatDiskSize(disk.capacity)); 
    				entity.set("vmfreespace", formatDiskSize(disk.freeSpace));
    			}
    		}
    		entity.set("vmipaddress", guestInfo.ipAddress);
    	}
    	
    }
    
    private void populateVMSummary(VirtualMachine vm, Entity entity) {
		VirtualMachineSummary summary = vm.getSummary();
		if (summary != null) {
			VirtualMachineQuickStats quickStats = summary.getQuickStats();
			if (quickStats != null) {
				int mem = quickStats.guestMemoryUsage.intValue();
				if (mem < 1024) {
					entity.set("vmguestmemusage", String.valueOf(mem) + " MB");
				} else {
					entity.set("vmguestmemusage", String.valueOf(mem / 1024) + " GB");
				}
				entity.set("vmuptime", DateUtil.formatDuration(((long) quickStats.uptimeSeconds.intValue()) * 1000));
				int cpu = quickStats.overallCpuUsage.intValue();
				if (cpu < 1024) {
					entity.set("vmoverallcpuusage", String.valueOf(cpu) + " Mhz");
				} else {
					entity.set("vmoverallcpuusage", String.valueOf(cpu / 1024) + " GHz");
				}
			}
		}
    }
    
    private void populateVMRuntime(VirtualMachine vm, Entity entity) {
    	VirtualMachineSummary summary = vm.getSummary();
		VirtualMachineRuntimeInfo runTime = summary.getRuntime();
		if (runTime != null) {
			int cpu = runTime.maxCpuUsage .intValue();
			if (cpu < 1024) {
				entity.set("vmmaxcpuusage", String.valueOf(cpu) + " MHz");
			} else {
				entity.set("vmmaxcpuusage", String.valueOf(cpu / 1024) + " GHz");
			}
			int mem = runTime.maxMemoryUsage.intValue();
			if (mem < 1024) {
				entity.set("vmmaxmemoryusage", String.valueOf(mem) + " MB");
			} else {
				entity.set("vmmaxmemoryusage", String.valueOf(mem / 1024) + " GB");
			}
			entity.set("vmpowerstate", runTime.powerState.toString());
		}
    }
    
    private void populateVMConfig(VirtualMachine vm, Entity entity) {
		VirtualMachineConfigInfo info = vm.getConfig();
		if (info != null) {
			entity.set("vmguestos", info.getGuestFullName());
			VirtualHardware vmHardware = info.hardware;  
			if (vmHardware != null) {
				entity.set("vmnumcpu", String.valueOf(vmHardware.numCPU));
				int mem = vmHardware.memoryMB;
				if (mem < 1024) {
					entity.set("vmmemory", String.valueOf(mem) + " MB");
				} else {
					entity.set("vmmemory", String.valueOf(mem / 1024) + " GB");
				}
			}
        }
    }
    
    public static void main(String[] args) {
        String vcenterurl = "https://px-vcenter06.phx.ebay.com/sdk";
        ServiceInstance si; 
        try {
            si = new ServiceInstance(new URL(vcenterurl), "cloudtools", "Stratusp1e", true);
            InventoryNavigator invi = new InventoryNavigator(si.getRootFolder());
            final HostSystem hostSystem = (HostSystem) invi.searchManagedEntity("HostSystem", "10.86.80.15");
           System.out.println("Vcenter connection status is " + hostSystem.getRuntime().connectionState);
           final HostConnectSpec hostspec = new HostConnectSpec();
           hostspec.userName = PaasContext.getProperty("vcenter.hypervisor.username");
           hostspec.password = PaasContext.getProperty("vcenter.hypervisor.password");
           Task task = hostSystem.reconnectHost_Task(hostspec);
           String reconnectStatus = task.waitForTask(WAIT_RUNDELAY, WAIT_QUEUEDELAY);
           System.out.println("reconnectStatus:"+reconnectStatus);
           si.getServerConnection().logout();
        } catch (Exception ex) {
            String message = ex.getMessage();
            if(ex.getMessage() == null) {
                message = "Vcenter down";
            }
            System.out.println(message);
        } 
    }
}
