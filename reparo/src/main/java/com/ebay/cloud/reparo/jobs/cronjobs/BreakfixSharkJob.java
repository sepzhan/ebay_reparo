package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.index.Task;
import com.ebay.cloud.reparo.ipmi.IPMIStatus;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Breakfix:  Build the breakfix index periodically.
 */
public class BreakfixSharkJob extends CronJob implements SchedulerJob {

    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "BreakfixShark";
    
    // Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            "Run a complete set of diagnostics on all assets in maintenance and then initiate auto-remediation for remediation actions: " +
            PaasContext.getProperty("diagnostics.autorun.faultaction") +
            ". At most " +
            PaasContext.getProperty("diagnostics.autorun.maxJobs") +
            " are run nightly and all jobs are initiated by the userid " +
            PaasContext.getProperty("diagnostics.autorun.username") +
            ". " + PaasContext.getProperty("job.BreakfixShark.describe") +
            ". Post-breakfix index build the following tasks may execute: " +

            "Run up to " + PaasContext.getProperty("diagnostics.autorun.maxJobs") +
            " diagnostic jobs (i.e. PxeReset, PowerCycle, JIRA tickets) and open up to " +
            PaasContext.getProperty("diagnostics.autorun.maxSASRVJobs") + 
            " SASRV tickets on down boxes. [Enabled: " + 
            PaasContext.getProperty("diagnostics.autorun.enable") + "] " +

            "Check VMs in SACHECK to determine if their hypervisor is down. " +
            "Move up to " + PaasContext.getProperty("diagnostics.autorun.maxJobs") +
            " hypervisors to Maintenance for breakfix nightly.  [Enabled: " + 
            PaasContext.getProperty("diagnostics.vmsacheck.autorun.enable") + "] " +

            "Check servers in SACHECK and move up to " +
            PaasContext.getProperty("diagnostics.faultymaintenance.autorun.maxJobs") +
            " servers to maintenance if they have been down for at least " +
            PaasContext.getProperty("diagnostics.faultymaintenance.externaladmin.minDays") +
            " days.  [Enabled: " + 
            PaasContext.getProperty("diagnostics.faultymaintenance.autorun.enable") + "] " +

            "Check servers that fail to respond to a ping and move up to " + 
            PaasContext.getProperty("diagnostics.pingfailed.autorun.maxJobs") +
            " servers to maintenance if they have been down for at least " +
            PaasContext.getProperty("diagnostics.pingfailed.minDays") +
            " days.  [Enabled: " + 
            PaasContext.getProperty("diagnostics.pingfailed.autorun.enable") + "] " +

            "Check application services that have gone unused and move up to " +
            PaasContext.getProperty("diagnostics.sunset.autorun.maxJobs") +
            " servers to sunset nightly. [Enabled: " + 
            PaasContext.getProperty("diagnostics.sunset.autorun.enable") + "] ");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_BREAKFIXSHARK)) {
            return;
        }

        long lastrunTime = 0;
        final JSONObject jsonResult = cronContext.getJsonResult();
        if (jsonResult.containsKey(JobConstants.START_TIME)) {
            lastrunTime = Long.parseLong(jsonResult.getString(JobConstants.START_TIME));
        }

        final long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);

        Task task = IndexManager.getInstance().getTask(IndexManager.BREAKFIX_INDEX);
        if (task != null && !task.isRunning()) {
            task.execute((Runnable)task, false);
        } else if (task == null) {
            LOG.INFO(this, "Index task not found.");
        } else {
            LOG.INFO(this, "Index task already running.");
        }

        cronContext.setResult(jsonResult);
        LOG.INFO(this, "BreakfixSharkJob fired, index build fired");
        
        
        SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(),
				IndexManager.TYPEAHEAD_INDEX);
        
        String[] ll = new String[] {"10.4.195.221","10.145.169.234","10.145.169.221","10.145.169.48","10.145.169.46","10.145.169.207","10.145.169.41","10.176.185.160","10.176.185.240","10.176.185.170","10.176.188.176","10.176.188.180","10.176.186.28","10.176.187.175","10.176.188.171","10.176.187.241","10.176.188.179","10.176.187.120","10.176.188.155","10.11.65.26","10.162.29.247","10.191.28.20","10.191.28.16","10.162.25.118","10.162.25.111","10.112.171.143","10.31.228.116","10.31.228.114","10.31.228.117","10.31.228.106","10.31.228.104","10.31.228.115","10.31.228.112","10.31.228.118","10.31.228.105","10.198.0.130","10.198.0.139","10.198.0.124","10.198.0.144","10.198.0.122","10.198.0.148","10.198.1.146","10.198.1.105","10.198.0.140","10.198.1.114","10.198.1.116","10.198.1.163","10.182.185.134","10.130.213.147","10.14.38.165","10.14.38.148","10.112.245.146","10.4.10.130","10.31.197.113","10.31.198.114","10.31.197.115","10.31.198.110","10.31.198.108","10.31.198.111","10.31.198.107","10.31.197.105","10.31.198.115","10.31.198.104","10.31.198.112","10.31.198.109","10.31.197.110","10.31.198.106","10.31.197.108","10.31.198.113","10.130.201.204","10.154.216.110","10.14.52.153","10.14.52.238","10.14.58.35","10.182.167.109","10.74.22.175","10.104.51.25","10.37.184.111","10.182.138.142","10.112.213.103","10.178.51.108","10.112.191.230","10.37.219.121","10.96.60.23","10.31.186.109","10.31.186.115","10.31.186.117","10.31.186.114","10.31.186.133","10.31.186.107","10.31.186.113","10.31.186.106","10.31.186.116","10.205.60.132","10.167.78.212","10.220.98.111","10.220.98.105","10.220.98.115","10.31.182.25","10.178.26.139","10.191.104.116","10.191.104.107","10.221.104.118","10.221.104.111","10.162.84.113","10.157.97.118","10.157.96.138","10.157.97.112","10.157.97.120","10.157.97.123","10.221.103.105","10.191.224.133","10.192.161.117","10.192.161.113","10.191.225.105","10.220.160.140","10.220.161.114","10.205.23.127","10.183.66.229","10.183.66.239","10.183.66.225","10.183.66.193","10.183.67.196","10.183.65.180","10.21.28.188","10.183.65.243","10.183.67.202","10.183.67.177","10.183.67.206","10.21.28.216","10.183.66.204","10.183.74.239","10.21.28.224","10.183.74.226","10.21.28.223","10.25.69.116","10.25.71.122","10.25.71.115","10.25.69.115","10.25.69.114","10.25.69.111","10.25.71.116","10.25.71.107","10.25.70.115","10.25.71.114","10.25.71.106","10.25.71.105","10.25.71.104","10.25.69.108","10.25.71.117","10.25.69.109","10.25.69.117","10.25.71.113","10.25.71.112","10.25.70.107","10.205.12.122","10.23.99.229","10.31.166.23","10.31.166.25","10.31.170.25","10.31.170.24","10.31.170.22","10.31.164.29","10.31.164.26","10.31.170.21","10.31.166.24","10.31.166.21","10.31.166.22","10.31.164.28","10.31.170.23","10.31.164.27","10.31.164.30","10.194.39.163","10.203.128.252","10.186.64.122","10.181.47.107","10.191.35.140","10.178.130.113","10.178.129.107","10.221.102.111","10.221.102.115","10.221.102.125","10.221.102.131","10.220.33.113","10.191.102.111","10.191.102.115","10.191.102.105","10.191.102.114","10.191.102.106","10.31.152.32","10.31.152.23","10.31.154.22","10.31.154.26","10.31.152.21","10.31.152.34","10.31.152.25","10.31.154.20","10.31.152.22","10.221.102.117","10.23.19.130","10.154.241.107","10.154.241.229","10.124.17.167","10.124.9.205","10.154.232.118","10.181.221.176","10.55.177.181","10.157.226.204","10.157.203.224","10.157.221.194","10.55.133.171","10.31.224.28","10.31.224.29","10.31.224.27","10.205.226.32","10.31.224.26","10.31.224.30","10.205.226.33","10.205.226.34","10.55.193.109","10.171.192.207","10.124.34.115","10.124.34.182","10.55.198.188","10.191.41.162","10.154.237.136","10.190.106.252","10.74.31.140","10.54.50.144","10.31.182.33","10.31.182.32","10.31.182.31","10.205.227.25","10.31.182.35","10.31.182.34","10.154.115.137","10.23.53.116","10.74.173.113","10.191.99.110","10.191.99.117","10.191.99.123","10.191.99.111","10.191.99.107","10.191.101.105","10.191.99.105","10.191.99.115","10.191.99.112","10.191.99.119","10.191.99.121","10.191.97.104","10.191.99.109","10.191.99.120","10.191.101.120","10.191.99.106","10.191.101.118","10.191.99.114","10.191.99.108","10.157.96.123","10.157.96.129","10.157.96.114","10.157.96.120","10.157.96.116","10.157.96.127","10.157.96.133","10.157.96.111","10.157.96.125","10.157.96.130","10.157.96.119","10.54.215.240","10.54.16.117","10.197.19.126","10.197.19.246","10.197.19.213","10.197.31.220","10.197.29.171","10.197.29.175","10.197.29.113","10.76.123.172","10.33.32.156","10.76.83.237","10.76.83.217","10.76.73.218","10.104.241.129","10.76.131.108","10.23.2.251","10.155.64.115","10.123.248.141","10.123.248.140","10.154.160.118","10.154.160.115","10.154.160.128","10.154.160.132","10.123.251.126","10.74.245.130","10.74.240.139","10.74.246.118","10.31.138.22","10.31.138.23","10.31.138.25","10.31.138.26","10.74.244.135","10.76.58.232","10.76.59.136","10.74.233.108","10.74.238.120","10.222.48.120","10.222.117.108","10.222.179.113","10.191.9.130","10.76.37.133","10.222.94.132","10.222.93.105","10.221.101.115","10.221.98.119","10.221.101.122","10.222.140.126","10.192.32.107","10.191.40.107","10.191.39.105","10.24.119.129","10.99.3.144","10.191.41.138","10.191.41.135","10.24.105.113","10.197.208.113","10.221.96.215","10.221.96.194","10.25.69.113","10.25.69.122","10.25.69.112","10.197.209.105","10.31.140.14","10.31.138.12","10.31.138.11","10.31.146.14","10.31.138.13","10.31.138.15","10.31.146.15","10.31.140.15","10.31.182.23","10.31.140.12","10.31.138.18","10.31.182.24","10.31.138.19","10.31.136.14","10.31.144.15","10.31.138.17","10.31.138.16","10.31.140.11","10.31.134.11","10.31.136.11","10.31.140.20","10.31.146.12","10.31.138.20","10.31.138.14","10.191.35.108","10.191.36.118","10.191.35.138","10.191.37.108","10.191.37.133","10.191.36.107","10.191.37.125","10.191.37.121","10.191.34.119","10.191.36.135","10.191.37.131","10.191.36.129","10.191.36.130","10.191.34.127","10.191.37.140","10.191.34.129","10.191.36.123","10.191.37.107","10.191.36.137","10.191.36.127","10.191.35.107","10.191.34.106","10.191.34.112","10.191.34.134","10.191.35.104","10.191.37.130","10.191.37.124","10.191.37.112","10.191.34.125","10.191.35.105","10.191.35.110","10.191.35.112","10.191.36.105","10.191.34.133","10.191.36.126","10.191.35.137","10.191.36.122","10.191.37.117","10.191.37.104","10.191.37.114","10.191.37.138","10.191.36.132","10.191.35.127","10.191.34.124","10.191.37.128","10.191.37.134","10.191.36.111","10.191.34.136","10.191.35.117","10.191.36.110","10.191.37.116","10.191.37.129","10.191.36.136","10.191.36.109","10.191.37.106","10.191.34.110","10.191.34.128","10.191.37.113","10.191.35.130","10.191.35.119","10.191.37.122","10.191.37.127","10.191.37.137","10.191.36.117","10.25.71.118","10.25.71.120","10.25.71.119","10.25.70.109","10.25.71.111","10.25.71.110","10.25.71.108","10.25.71.109","10.25.69.119","10.25.69.120","10.25.69.121","10.25.69.118","10.25.69.105","10.25.69.104","10.25.69.106","10.25.69.107","10.25.69.123","10.220.32.125","10.220.96.120","10.220.96.112","10.31.182.29","10.31.182.28","10.31.182.26","10.31.182.30","10.191.32.116","10.191.32.129","10.191.32.114","10.191.32.113","10.31.224.22","10.31.224.21","10.31.166.29","10.31.184.35","10.31.184.34","10.31.184.33","10.31.184.32","10.31.190.31","10.31.190.32","10.31.190.33","10.31.190.34","10.31.190.35","10.31.184.21","10.31.184.22","10.31.184.23","10.31.184.24","10.31.184.25","10.31.184.26","10.31.184.27","10.31.184.28","10.31.184.29","10.31.184.30","10.31.174.34","10.31.174.31","10.31.174.32","10.31.174.33","10.31.142.43","10.31.142.42","10.31.142.41","10.31.170.27","10.31.154.34","10.31.154.33","10.31.166.34"};
		List<Entity> entities = sindex.getList();						
		if (null != entities && !entities.isEmpty() || ll.length>0) {
			final String[] nameList = new String[] {"cloudmgr","console","root"};
			ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
			for(String lomIp : ll) {
				try {
	            	executorService.submit(new Callable<Void>() {
						@Override
						public Void call() throws Exception {							
							try {
				    	    	for(String name: nameList) {				
				    	    		String newPassword = (String) CacheManager.getInstance().get("ipmi.username."+name);
			    	    			String password = (String) CacheManager.getInstance().get("ipmi.username."+name+"_"+lomIp);
			    	    			if(!StringUtils.equals(password, newPassword)) {
			    	    				LOG.INFO(PaasContext.class, "breakfix getIPMIPassword for one>>> start checking "+name+" on "+lomIp);
			    	    				PaasContext.getIPMIPasswordForOne(name, lomIp);
			    	    			}else {
			    	    				LOG.INFO(PaasContext.class, "breakfix getIPMIPassword for one>>> skip checking "+name+" on "+lomIp);
			    	    			}						    	    		
				    	    	}
							} catch (Exception e) {
								LOG.ERROR(HeatMapUtil.class, e, "error load asset for "+lomIp);
							}	
							return null;
						}
					});		    		
				}catch(Exception ignore) {}
			}
			for (Entity entity : entities) {
				if (!entity.getType().equals(IndexManager.ASSET)) {
					continue;
				}
				try {
					final String lomIp = entity.get(StateConstants.LOMIP);
	            	executorService.submit(new Callable<Void>() {
						@Override
						public Void call() throws Exception {							
							try {
				    	    	for(String name: nameList) {				
				    	    		String newPassword = (String) CacheManager.getInstance().get("ipmi.username."+name);
			    	    			String password = (String) CacheManager.getInstance().get("ipmi.username."+name+"_"+lomIp);
			    	    			if(!StringUtils.equals(password, newPassword)) {
			    	    				LOG.INFO(PaasContext.class, "breakfix getIPMIPassword for one>>> start checking "+name+" on "+lomIp);
			    	    				PaasContext.getIPMIPasswordForOne(name, lomIp);
			    	    			}else {
			    	    				LOG.INFO(PaasContext.class, "breakfix getIPMIPassword for one>>> skip checking "+name+" on "+lomIp);
			    	    			}						    	    		
				    	    	}
							} catch (Exception e) {
								LOG.ERROR(HeatMapUtil.class, e, "error load asset for "+lomIp);
							}	
							return null;
						}
					});		    		
				}catch(Exception ignore) {}
			}
						
			executorService.shutdown();
            try {
            	executorService.awaitTermination(11, TimeUnit.HOURS);
            } catch (Exception ex) {
            	LOG.DEBUG(HeatMapUtil.class, "breakfix getIPMIPassword timed out");
            }		
		}
		LOG.INFO(this, "BreakfixSharkJob getIPMIPassword done.");
		
	}
}
