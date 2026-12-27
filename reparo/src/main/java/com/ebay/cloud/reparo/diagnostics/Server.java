package com.ebay.cloud.reparo.diagnostics;

import java.io.BufferedReader;
import java.io.StringReader;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.LoadUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;

/**
 * Perform server diagnostics
 */
public class Server {

    private final SSH m_ssh;
    private final Entity m_asset;
    private final Entity m_server;
    
    private final static int DISK_ERROR = -1;
    private final static int DISK_TIMEOUT = PaasContext.getIntProperty("diagnostics.disk.timeout", 10);
    private final static int DISK_MAX = PaasContext.getIntProperty("diagnostics.disk.max", 95);
    private final static String DISK_COMMAND = PaasContext.getProperty("diagnostics.disk.usage", "df -P /");
    private final static String DISK_MOUNTS = PaasContext.getProperty("diagnostics.disk.mounts", "df -h");
    private final static String DISK_AGENT_CLEANUP1 = PaasContext.getProperty("diagnostics.disk.agent.cleanup1");
    private final static String DISK_AGENT_CLEANUP2 = PaasContext.getProperty("diagnostics.disk.agent.cleanup2");
    private final static String UPTIME = PaasContext.getProperty("diagnostics.server.uptime", "uptime");

    private final static String CHECKRAID_NAME = PaasContext.getProperty("diagnostics.checkraid.name", "checkraid.pl");
    private final static String CHECKRAID_SCRIPT = PaasContext.getProperty("diagnostics.checkraid.script", "/WEB-INF/classes/scripts/checkraid.pl");
    private final static String CHECKRAID_COMMAND = PaasContext.getProperty("diagnostics.checkraid.command", "perl checkraid.pl");
    private final static String CHECKRAID_COMPUTETYPE = PaasContext.getProperty("diagnostics.checkraid.computetype", StateConstants.COMPUTETYPE_CASSINI);
    
    public Server(final SSH ssh, final Entity asset, final Entity server) {
        m_ssh = ssh;
        m_asset = asset;
        m_server = server;
    }

    // Only fail if we can get the disk space and it's above 95%.  Disks ok if we can't read.
    public FaultReport.STATUS status(FaultReport report) {
        final SSHManager manager = m_ssh.connect();
        if (manager == null) {
            report.addStatus("disk_failure", "Failure SSH into server");
            return FaultReport.STATUS.WARNING;
        }

        try {
            int ipercent = getDiskPercent(report, manager);
            if (ipercent >= DISK_MAX && diskCleanup(report, manager)) {
                ipercent = getDiskPercent(report, manager);
            }
            if (ipercent == DISK_ERROR) {
                return FaultReport.STATUS.WARNING;
            }

            report.addStatus("disk_usage", Integer.toString(ipercent));
            if (ipercent >= DISK_MAX) {
                report.addFault(FaultReport.FAULT.DISKFULL, 
                    "disk_failure", "Disk usage alert: " + ipercent + "%.", null);
            } else {
                report.addDetails("Disk usage fine at " + ipercent + "%.");
            }

            boolean raidok = true;
            if (PaasContext.getBooleanProperty("diagnostics.checkraid.enable", false)) {
                final String computetype = m_server.get(StateConstants.COMPUTETYPE);
                if ((computetype != null) && (CHECKRAID_COMPUTETYPE.indexOf(computetype) >= 0)) {
                    raidok = checkRaid(report, manager);
                }
            }

            boolean diskUsageStatus = getDiskUsage(report, manager);
            boolean uptimeStatus = getUptime(report, manager);

            if (ipercent >= DISK_MAX || !raidok) {
                return FaultReport.STATUS.DOWN;
            }

            return (diskUsageStatus && uptimeStatus) ? 
                FaultReport.STATUS.OK : FaultReport.STATUS.WARNING;
        } finally {
            if (manager != null) {
                manager.logout();
            }
        }
    }

    public int getDiskPercent(final FaultReport report, final SSHManager manager) {
    	BufferedReader reader = null;
        try {
            SSHResponse resp = manager.sendCommand(DISK_COMMAND, DISK_TIMEOUT);
            if (resp == null || resp.getResponse() == null) {
                report.addStatus("disk_failure", "Failed sending command " + DISK_COMMAND);
                return DISK_ERROR;
            }
            reader = new BufferedReader(new StringReader(resp.getResponse()));
            String line;
            String lastline = null;
            while ((line = reader.readLine()) != null) {
                lastline = line;
            }
            
            String[] parts = lastline.split("\\s+");
            if (parts.length == 6) {  
                String percent = parts[4];
                if (percent.endsWith("%")) {
                    return Integer.parseInt(percent.substring(0, percent.length() - 1));
                }
            }
            report.addStatus("disk_failure", 
                "Unexpected response to df command: " + lastline);
            return DISK_ERROR;
        } catch (Exception e) {
            LOG.ERROR(this, "Failure checking disks on " + m_ssh.getHost() + 
                " Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
            report.addStatus("disk_failure", "Failure checking disks: " + e.toString());
        } finally
        {
            if (reader != null) {
                try {
                	reader.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
        }
        return DISK_ERROR;
    }

    public boolean diskCleanup(final FaultReport report, final SSHManager manager) {
        if (diskCleanup(manager, DISK_AGENT_CLEANUP1) &&
            diskCleanup(manager, DISK_AGENT_CLEANUP2)) {
            report.addStatus("disk_cleanup", "Agent logs cleaned up");
            try {
                // Wait 3 seconds for df to reflect cleanup
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                //ignore
            }
            return true;
        }
        report.addStatus("disk_cleanup", "Failure cleaning up logs");
        return false;
    }

    private boolean diskCleanup(final SSHManager manager, final String command) {
        if (StringUtils.isBlank(command)) {
            return true;
        }
        try {
            SSHResponse resp = manager.sendCommand(command, DISK_TIMEOUT);
            if (resp == null || resp.getResponse() == null) {
                return false;
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, "Failure cleaning up agent logs on " + m_ssh.getHost() + 
                " Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        }
        return false;
    }
    
    public boolean getDiskUsage(final FaultReport report, final SSHManager manager) {
    	BufferedReader reader = null;
        try {
            SSHResponse resp = manager.sendCommand(DISK_MOUNTS, DISK_TIMEOUT);
            if (resp == null || resp.getResponse() == null) {
                report.addStatus("disk_failure", "Failed sending command: " + DISK_MOUNTS);
                return false;
            }
            
            reader = new BufferedReader(new StringReader(resp.getResponse()));
            String line;
            boolean first = true;
            Entity e = new Entity(Entity.DIAGNOSTICS_SERVICE, "diskusage", null);
            double actualDiskSize = 0;
            while ((line = reader.readLine()) != null) {
            	if (first) {
            		first = false;
            		continue;
            	}
                String[] parts = line.split("\\s+");
                if (parts.length == 6) {  
                	String total = parts[1];
                	String percentUsed = parts[4];
                	String mountedOn = parts[5];
                	e.set(mountedOn, percentUsed + " of " + total);
                	double size = 0;
                	String unit = "";
                	if (total.endsWith("M") || total.endsWith("MB")) {
                		size = Double.parseDouble(total.substring(0, total.indexOf("M")).trim());
                		unit = "MB";
                	} else if (total.endsWith("G") || total.endsWith("GB")) {
                		size = Double.parseDouble(total.substring(0, total.indexOf("G")).trim());
                		unit = "GB";
                	} else if (total.endsWith("T") || total.endsWith("TB")) {
                		size = Double.parseDouble(total.substring(0, total.indexOf("T")).trim());
                		unit = "TB";
                	}
                	actualDiskSize += convertToKB(size, unit);
                }
            }
            report.addChild("diskusage", e);
        } catch (Exception e) {
            LOG.ERROR(this, "Failure checking disks on " + m_ssh.getHost() + 
                " Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
            report.addStatus("disk_failure", "Failure checking disks: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        } finally
        {
            if (reader != null) {
                try {
                	reader.close();
                } catch (Exception oe) {
                    LOG.DEBUG(LoadUtil.class, oe, "Failure closing input stream");
                }
            }
        }
        return true;
    }
    
    public boolean getUptime(final FaultReport report, final SSHManager manager) {
        try {
            SSHResponse resp = manager.sendCommand(UPTIME, 5);
            if (resp == null || resp.getResponse() == null) {
                report.addStatus("uptime", "Failed sending command: " + UPTIME);
                return false;
            }
            report.addStatus("uptime", resp.getResponse());
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, "Failure getting uptime on " + m_ssh.getHost() + 
                " Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
            report.addStatus("uptime", "Failure getting uptime: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        }
        return false;
    }
    
    public boolean checkRaid(final FaultReport report, final SSHManager manager) {
        try {
            SSHResponse resp = manager.uploadFile(PaasContext.getHome() + CHECKRAID_SCRIPT, 
                CHECKRAID_NAME, null, 10);
            if (resp != null) {
                resp = manager.sendCommand(CHECKRAID_COMMAND, 20);
            }
            if (resp == null || StringUtils.isBlank(resp.getResponse())) {
                report.addStatus("raid", FaultReport.STATUS.WARNING.toString());
                report.addStatus("raid_response", 
                    "No response to RAID check: " + CHECKRAID_COMMAND);
                return true;
            }
            if ((resp.getResponse().indexOf("CRITICAL") >= 0) ||
                (resp.getResponse().indexOf("ERROR") >= 0)) {
                report.addStatus("raid", FaultReport.STATUS.DOWN.toString());
                report.addFault(FaultReport.FAULT.RAID, 
                    "raid_response", "RAID drive failure.", "RAID " + resp.getResponse());
                return false;
            }
            report.addDetails("RAID " + resp.getResponse());
            report.addStatus("raid_response", resp.getResponse());
            report.addStatus("raid", FaultReport.STATUS.OK.toString());
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, "Failure checking RAID on " + m_ssh.getHost() + 
                " Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
            report.addStatus("raid_response", "Failure checking RAID: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        }
        return false;
    }
    
    private double convertToKB(double size, String unit) {
        if ("MB".equals(unit) || "M".equals(unit)) {
        	size *= 1024;
        } else if ("GB".equals(unit) || "G".equals(unit)) {
        	size *= 1024 * 1024;
        } else if ("TB".equals(unit) || "T".equals(unit)) {
        	size *= 1024 * 1024 * 1024;
        }
        return size;
    }
}
