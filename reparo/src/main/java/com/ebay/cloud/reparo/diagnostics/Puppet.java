package com.ebay.cloud.reparo.diagnostics;

import java.io.BufferedReader;
import java.io.StringReader;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import net.sf.json.JSONObject;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.index.LoadUtil;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;

public class Puppet {
    private final SSH m_ssh;
    private final Entity m_asset;
    private final Entity m_server;

    private final static int DISK_MAX = PaasContext.getIntProperty("diagnostics.disk.max", 95);

    public Puppet(SSH ssh, Entity asset, Entity server) {
    	m_ssh = ssh;
    	m_asset = asset;
    	m_server = server;
    }

    public FaultReport.STATUS status(FaultReport report) {
        if (PaasContext.getBooleanProperty("puppet.service.enable", true)) {
            return getPuppetReport(report);
        } else {
    	    String computetype = m_server.get(StateConstants.COMPUTETYPE);
            if (!DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI,m_asset.getName())) { 
        	    report.addStatus("puppet_failure", "Puppet not installed.");
                return FaultReport.STATUS.WARNING;
            }
    	
            final SSHManager manager = m_ssh.connect();
            if (manager == null) {
                report.addStatus("puppet_failure", "Unable to login to server.");
                return FaultReport.STATUS.WARNING;
            }
    
            try {
        	    return getPuppetReport(report, manager);
            } finally {
                if (manager != null) {
                    manager.logout();
                }
            }
        }
    }

    public FaultReport.STATUS getPuppetReport(final FaultReport report, 
        final SSHManager manager) {
        FaultReport.STATUS status = FaultReport.STATUS.WARNING;
        int timeout = PaasContext.getIntProperty("puppet.facter.timeout", 10);
        BufferedReader reader = null;
        try {
            SSHResponse resp = manager.sendCommand(PaasContext.getProperty("puppet.facter.command", "sudo facter"), timeout);
            if (resp.getResponse() == null) {
                report.addStatus("puppet_failure", "Failed sending command: " + 
                    PaasContext.getProperty("puppet.facter.command", "sudo facter"));
                return status;
            }
            
            StringBuilder failure = new StringBuilder();
            Entity facter = new Entity(Entity.DIAGNOSTICS_SERVICE, "facter", null);
            String response = resp.getResponse();
            if (StringUtils.isBlank(response)) {
                failure.append("Failure executing facter command.");
            } else if (response.startsWith("Error:")) {
                failure.append(response);
            } else {
                reader = new BufferedReader(new StringReader(response));
                String line;
                while ((line = reader.readLine()) != null) {
            	    int idx = line.indexOf("=>");
            	    if (idx != -1) {
            		    facter.set(line.substring(0, idx).trim(), line.substring(idx + 2).trim());
            	    }
                }

                processFacter(report, facter, failure);
            }
            
            if (failure.length() > 0) {
            	report.addStatus("puppet_failure", failure.toString());
            } else {
                status = FaultReport.STATUS.OK;
            }
            report.addChild("facter_report", facter);
            return status;
        } catch (Exception e) {
            LOG.ERROR(this, "Failure getting facter report on " + m_ssh.getHost() + 
                " Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
            report.addStatus("puppet_failure", "Failure running facter command: " + 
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
        return status;
    }

    public FaultReport.STATUS getPuppetReport(final FaultReport report) {
        FaultReport.STATUS status = FaultReport.STATUS.WARNING;
        final int timeout = PaasContext.getIntProperty("puppet.facter.timeout", 10);
        Future<String> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);

        try {
            final String url = PaasContext.getProperty("puppet.service.uri") + 
                "/api/hosts/" + m_server.get(StateConstants.FQDN) + "/facts?per_page=200";
            future = executor.submit(new Callable<String>() {
                public String call() throws Exception {
                    String auth = new String(Base64.encodeBase64((
                        PaasContext.getProperty("puppet.service.username") + ":" + 
                        PaasContext.getProperty("puppet.service.password")).getBytes()));
                    return NetworkUtil.perform(url, null, NetworkUtil.OpType.GET,
                        auth, PaasContext.getProperty("puppet.service.username"),
                        null, null, null, timeout * 1000, true);
                }
            });
            String response = future.get(timeout, TimeUnit.SECONDS);
            if (response == null) {
                report.addStatus("puppet_failure", 
                    "Failed sending facter command: " + url);
                return status;
            }
            
            JSONObject json = EntityUtil.getJSON(response);
            if (!json.containsKey(m_server.get(StateConstants.FQDN))) {
                report.addStatus("puppet_failure", 
                    "No facter data returned: " + url);
                return status;
            }

            JSONObject details = json.getJSONObject(m_server.get(StateConstants.FQDN));
            if (details == null) {
                report.addStatus("puppet_failure", 
                    "Server facter data not returned: " + url);
                return status;
            }

            StringBuilder failure = new StringBuilder();
            Entity facter = new Entity(Entity.DIAGNOSTICS_SERVICE, "facter", null);
            for (Object key : details.keySet()) {
                if (key instanceof String) {
                    facter.set((String)key, details.getString((String)key));
                }
            }

            processFacter(report, facter, failure);
            if (failure.length() > 0) {
            	report.addStatus("puppet_failure", failure.toString());
            } else {
                status = FaultReport.STATUS.OK;
            }
            report.addChild("facter_report", facter);
            return status;
        } catch (Exception e) {
            LOG.ERROR(this, "Failure getting facter report on " + 
                m_server.get(StateConstants.FQDN) +
                " Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
            report.addStatus("puppet_failure", "Failure running facter command: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return status;
    }

    private void processFacter(final FaultReport report, 
        final Entity facter, StringBuilder failure) {
        try {
            Entity puppet = new Entity(Entity.DIAGNOSTICS_SERVICE, "puppet", null);

            String facterMemory = facter.get("memorytotal");
            if (!StringUtils.isBlank(facterMemory)) {
                puppet.set("facter_memory", facterMemory);
                long fMemory = 0;
                fMemory = ConverterUtils.sizeFromString(facterMemory);
                if (fMemory < 0) {
                    fMemory = 0;
                }
            
                long aMemory = 0;
                String assetMemory = DiagnosticsUtil.getAssetMemory(m_asset, m_server);
                if (!StringUtils.isBlank(assetMemory)) {
                    aMemory = ConverterUtils.sizeFromString(assetMemory);
                    if (aMemory < 0) {
                        aMemory = 0;
                    }
                }

                long slush = PaasContext.getLongProperty("puppet.memory.slush", 1073741824);
                if ((fMemory > aMemory - slush) && (fMemory < aMemory + slush)) {
            	    puppet.set("memory_ok", "true");
                } else {
            	    puppet.set("memory_ok", "false");
            	    failure.append("Memory outside acceptable range. ");
                }
            
                puppet.set("expected_memory", assetMemory);
            }

            String facterRaid = facter.get("raid_status");
            if (!StringUtils.isBlank(facterRaid)) {
                puppet.set("facter_raid", facterRaid);
                if (facterRaid.toLowerCase().startsWith("error") || 
                    facterRaid.toLowerCase().startsWith("critical")) {
                    puppet.set("raid_ok", "false");
                    failure.append("RAID check indicates drive failure. ");
                } else {
                    puppet.set("raid_ok", "true");
                }
            }
            
            boolean diskok = true;
            String bootvol = facter.get("bootvolpercent");
            if (!StringUtils.isBlank(bootvol)) {
                try {
                    int percent = Integer.parseInt(bootvol);
                    if (percent >= DISK_MAX) {
                        diskok = false;
                        failure.append("Boot disk volumn " + percent + "% full. ");
                    } else if (percent > 0) {
                        puppet.set("facter_bootvol", Integer.toString(percent) + "%");
                    }
                } catch (Exception nfe) {
                    //ignore bogus disk space
                }
            } else {
                bootvol = facter.get("bootvolfree");
                if (!StringUtils.isBlank(bootvol)) {
                    try {
                        long minsize = ConverterUtils.sizeFromString(PaasContext.getProperty("puppet.bootvol.min", "500MB"));
                        long size = ConverterUtils.sizeFromString(bootvol);
                        if (size > 0 && size < minsize) {
                            diskok = false;
                            failure.append("Boot disk volumn close to full [" + 
                                bootvol + "]. ");
                        } else {
                            puppet.set("facter_bootvol", bootvol + " free");
                        }
                    } catch (Exception nfe) {
                        //ignore bogus disk space
                    }
                }
            }

            String ebayvol = facter.get("ebayvolpercent");
            if (!StringUtils.isBlank(ebayvol)) {
                try {
                    int percent = Integer.parseInt(ebayvol);
                    if (percent >= DISK_MAX) {
                        diskok = false;
                        failure.append("Ebay disk volumn " + percent + "% full. ");
                    } else if (percent > 0) {
                        puppet.set("facter_ebayvol", Integer.toString(percent) + "%");
                    }
                } catch (Exception nfe) {
                    //ignore bogus disk space
                }
            } else {
                ebayvol = facter.get("ebayvolfree");
                if (!StringUtils.isBlank(ebayvol)) {
                    try {
                        long minsize = ConverterUtils.sizeFromString(PaasContext.getProperty("puppet.ebayvol.min", "500MB"));
                        long size = ConverterUtils.sizeFromString(ebayvol);
                        if (size > 0 && size < minsize) {
                            diskok = false;
                            failure.append("Ebay disk volumn close to full [" + 
                                ebayvol + "]. ");
                        } else {
                            puppet.set("facter_ebayvol", ebayvol + " free");
                        }
                    } catch (Exception nfe) {
                        //ignore bogus disk space
                    }
                }
            }

            puppet.set("disk_ok", Boolean.toString(diskok));
            
            report.addChild("puppet_report", puppet);
        } catch (Exception e) {
            LOG.ERROR(this, "Failure processing facter results for " + 
                m_server.get(StateConstants.FQDN) +
                " Error: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
            failure.append("Failure processing facter results: " + 
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        }
    }

}
