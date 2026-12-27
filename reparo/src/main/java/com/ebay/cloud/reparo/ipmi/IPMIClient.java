package com.ebay.cloud.reparo.ipmi;

import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.veraxsystems.vxipmi.api.async.ConnectionHandle;
import com.veraxsystems.vxipmi.api.sync.IpmiConnector;
import com.veraxsystems.vxipmi.coding.commands.IpmiVersion;
import com.veraxsystems.vxipmi.coding.commands.chassis.ChassisControl;
import com.veraxsystems.vxipmi.coding.commands.chassis.ChassisControlResponseData;
import com.veraxsystems.vxipmi.coding.commands.chassis.GetChassisStatus;
import com.veraxsystems.vxipmi.coding.commands.chassis.GetChassisStatusResponseData;
import com.veraxsystems.vxipmi.coding.commands.chassis.PowerCommand;
import com.veraxsystems.vxipmi.coding.protocol.AuthenticationType;
import com.vmware.vim25.mo.Task;


public class IPMIClient {
    final private String m_bmcip;
    final private String m_mfg;
    private ConnectionHandle m_handle = null;

    public static final int COMMAND_TIMEOUT = PaasContext.getIntProperty("ipmi.command.timeout", 30);
    
    public IPMIClient(final String bmcip, final String manufacturer) {
        m_bmcip = bmcip;
        m_mfg = manufacturer.toLowerCase();
        LOG.DEBUG(this, "bmc ip is " + m_bmcip + ". mfg is " + m_mfg);
           
        try {
            // Try the cloudmanager login first.  
            // On failure, try the console and lastly the factory default.
            m_handle = IPMIManager.getInstance().startSession(m_bmcip, 
                PaasContext.getProperty("ipmi.console.username"),
                PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.console.username"), m_bmcip));
            LOG.DEBUG(this, "Console IPMI session created");
        } catch (Exception ose) {
            try {
                m_handle = IPMIManager.getInstance().startSession(m_bmcip, 
                    PaasContext.getProperty("ipmi.username"),
                    PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), m_bmcip));
                LOG.DEBUG(this, "Production IPMI session created");
            } catch (Exception cse) {
                try {
                    if (PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username") != null) {
                        m_handle = IPMIManager.getInstance().startSession(m_bmcip, 
                            PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".username"),
                            PaasContext.getProperty("ipmi.factory." + m_mfg.toLowerCase() + ".password"));
                        LOG.DEBUG(this, "Prep " + m_mfg + " IPMI session created");
                    } else {
                        m_handle = IPMIManager.getInstance().startSession(m_bmcip, 
                            PaasContext.getProperty("ipmi.factory.hp.username"),
                            PaasContext.getProperty("ipmi.factory.hp.password"));
                        LOG.DEBUG(this, "Prep " + m_mfg + " IPMI session created (using hp)");
                    }
                } catch (Exception dse) {
                    LOG.ERROR(this, "Cannot connect to IPMI");
                }
            }
        }
    }

    public void close() {
        if (m_handle != null) {
            IPMIManager.getInstance().close(m_handle);
        }
    }
    
	public boolean poweroff() {
	    LOG.DEBUG(this, "IPMI Powering off:"+m_bmcip);
	    if (StringUtils.isEmpty(m_bmcip) || m_handle == null) {
	        return false;
	    }

        final IpmiConnector connector = IPMIManager.getInstance().getConnector();
	    Future<Boolean> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(COMMAND_TIMEOUT * 1000);
	    try {
            future = executor.submit(new Callable<Boolean>() {
                public Boolean call() throws Exception {
                    connector.sendMessage(m_handle, 
                        new ChassisControl(IpmiVersion.V20, 
                            m_handle.getCipherSuite(), 
                            AuthenticationType.RMCPPlus, 
                            PowerCommand.PowerDown));
                    try {
                        Thread.sleep(4000);
                    } catch (InterruptedException e) {
                        //ignore
                    }
                    GetChassisStatusResponseData rd = (GetChassisStatusResponseData)connector.sendMessage(m_handle, 
                        new GetChassisStatus(IpmiVersion.V20,
                            m_handle.getCipherSuite(), 
                            AuthenticationType.RMCPPlus));
                    return !rd.isPowerOn();
                }
            });
	        boolean status = future.get(COMMAND_TIMEOUT, TimeUnit.SECONDS);
	        LOG.INFO(this, "IPMI power down status [" + m_bmcip + "]: " + status);
	        return status;
	    } catch(Exception e) {
	        LOG.ERROR(this, "Failed to power off the asset: " + m_bmcip);
	    } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return false;
	}
	
	public boolean poweron() {
	    LOG.DEBUG(this, "IPMI Powering on:"+m_bmcip);
        if (StringUtils.isEmpty(m_bmcip) || m_handle == null) {
            return false;
        }
        final IpmiConnector connector = IPMIManager.getInstance().getConnector();
	    Future<Boolean> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(COMMAND_TIMEOUT * 1000);
        try {
            future = executor.submit(new Callable<Boolean>() {
                public Boolean call() throws Exception {
                    connector.sendMessage(m_handle, 
                        new ChassisControl(IpmiVersion.V20, 
                            m_handle.getCipherSuite(), 
                            AuthenticationType.RMCPPlus, 
                            PowerCommand.PowerUp));
                    try {
                        Thread.sleep(4000);
                    } catch (InterruptedException e) {
                        //ignore
                    }
                    GetChassisStatusResponseData rd = (GetChassisStatusResponseData)connector.sendMessage(m_handle, 
                        new GetChassisStatus(IpmiVersion.V20,
                            m_handle.getCipherSuite(), 
                            AuthenticationType.RMCPPlus));
                    return rd.isPowerOn();
                }
            });
	        boolean status = future.get(COMMAND_TIMEOUT, TimeUnit.SECONDS);
	        LOG.INFO(this, "IPMI power up status [" + m_bmcip + "]: " + status);
	        return status;
            
        } catch(Exception e) {
            LOG.ERROR(this, "Failed to power on the asset: " + m_bmcip);
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return false;
    }
	
	public boolean powerstatus() {
        LOG.DEBUG(this, "check IPMI Powering status:"+m_bmcip);
        if (StringUtils.isEmpty(m_bmcip) || m_handle == null) {
            return false;
        }

        final IpmiConnector connector = IPMIManager.getInstance().getConnector();
        Future<Boolean> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(COMMAND_TIMEOUT * 1000);
        try {
            future = executor.submit(new Callable<Boolean>() {
                public Boolean call() throws Exception {
                    GetChassisStatusResponseData rd = (GetChassisStatusResponseData)connector.sendMessage(m_handle, 
                        new GetChassisStatus(IpmiVersion.V20,
                            m_handle.getCipherSuite(), 
                            AuthenticationType.RMCPPlus));
                    return rd.isPowerOn();
                }
            });
            boolean status = future.get(COMMAND_TIMEOUT, TimeUnit.SECONDS);
            LOG.INFO(this, "IPMI power status [" + m_bmcip + "]: " + status);
            return status;
        } catch(Exception e) {
            LOG.ERROR(this, "Failed to check power status the asset: " + m_bmcip);
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return false;
    }
}
