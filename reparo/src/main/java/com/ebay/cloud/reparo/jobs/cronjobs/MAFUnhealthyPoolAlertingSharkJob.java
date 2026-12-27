package com.ebay.cloud.reparo.jobs.cronjobs;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang.StringUtils;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessAccountService;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;


/**
 * MAFUnhealthyPoolAlertingShark: Alert (email/ticket) unhealthy pool owners once every 2 weeks
 * 
 */
public class MAFUnhealthyPoolAlertingSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "MAFUnhealthyPoolAlertingSharkJob";
	
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.MAFUnhealthyPoolAlertingShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		try {
			LOG.INFO(this, String.format("MAFUnhealthyPoolAlertingSharkJob started: %s", ctx.getJobId().toString()));
		} catch (Exception e) {
			// ignore
		}

		PaasResponse r = new EntityResponse(JobsCronManager.JOB_MAFUNHEALTHYPOOLALERTINGSHARK, JobsCronManager.JOB_MAFUNHEALTHYPOOLALERTINGSHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_MAFUNHEALTHYPOOLALERTINGSHARK)){
				LOG.ERROR(this, "Acquire Lock for MAFUnhealthyPoolAlertingSharkJob failed");
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_MAFUNHEALTHYPOOLALERTINGSHARK)) {
				LOG.ERROR(this, "MAFUnhealthyPoolAlerting Shark NOT PERFORMING tasks, Reparo DB/quartz scheduler is not healthy.");
				return;
			}
		} catch (final Exception e) {
			LOG.ERROR(this, e, "MAFUnhealthyPoolAlerting CronContext initialization failed");
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);

		LOG.INFO(this, "MAFUnhealthyPoolAlertingSharkJob started.");
		try {
			List<Entity> epools = MafDao.getUnhealthyPools("all", null);
			for (Entity epool:  epools) {
				String poolkey = epool.get("pool");
				try {
					//get the userlist and jira and update the DB - to display pools summary on dashboard
					String domain = epool.get("domain");
					String users = null;
					String jira = null;
					
					if (StringUtils.equalsIgnoreCase(domain, "Cassini")) {
						users = "DL-eBay-Ops-Search";
						jira = null;	
						
					} else if (StringUtils.equalsIgnoreCase(domain, "Tess")) {
						String[] nug = poolkey.split("\\|");
						String snamespace = nug[0];
						
						//set default DL for tessmaster/saltmaster etc where below APIs fail
						String ulist = PaasContext.getProperty("ctx.mail.maf.tess.notify.to", "DL-eBay-tess-fleet");
						try {
							String account = TessAccountService.getAccountByNamespace(snamespace);
							String group = TessAccountService.getGroupByAccount(account);
							String[] ausers = TessAccountService.getMembersByGroup(group);
							List<String> userList = Arrays.asList(ausers);
							String userListStr = userList.toString();
							ulist = userListStr.substring(1, userListStr.length()-1);
						} catch (Exception e) {
							LOG.ERROR(this, e, "Exception fetching users for " + poolkey);
						}
						
						users = ulist;
						jira = "TESS";
						
					} else if (StringUtils.equalsIgnoreCase(domain, "C3")) {
						if (StringUtils.startsWith(poolkey, "db_cluster")) {
							users = "DL-ebay-nosqldba";
							jira = "NOSQL";
							
						} else {
							//------C3 appsvc - get users and jira-key from CMS
							String spool = poolkey.trim();
							if (poolkey.contains("%")) {
								spool = poolkey.substring(0, poolkey.indexOf("(") - 1);
							}				
							String app = "ApplicationService[@resourceId=\"" + spool + "\"]";
							// Get userData.authRoles from CMS
							Entity uData = StateServer.getInstance().getAppUserData(app);
							boolean hasAuthRoles = false;
							String dlinfo = null;
							if (uData != null) {
								String managedBy = uData.get("managedBy");
								String authRoles = uData.get("authRoles");
								LOG.INFO(this, "App details: " + app + ", managedby: " + managedBy + ", authRoles: " + authRoles);
								if (StringUtils.isNotBlank(authRoles)) {
									dlinfo = authRoles;
									hasAuthRoles = true;
								}
							}
							// Get dedicated team from CMS
							if (!hasAuthRoles) {
								LOG.INFO(this, "Fetching dedicated team from CMS since no userData found for app: " + app);
								dlinfo = StateServer.getInstance().getAppDL(app);
							}
							users = dlinfo;
							// Get Jira
							jira = StateServer.getInstance().getAppJira(app);
						}
					}
					
					if (StringUtils.isNotBlank(users) || StringUtils.isNotBlank(jira)) {
						MafDao.updatePoolDetails(poolkey, domain, users, jira, null, null);
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Exception fetching and updating pool details for " + poolkey);
				}
			}
			
			/*//for all the pools with last_identified within < 24hrs:
			List<Entity> updatedPools = MafDao.getUnhealthyPools("all");
			for (Entity upool:  updatedPools) {
				String poolkey = upool.get("pool");
				try {
					String domain = upool.get("domain");
					String action = upool.get("action");
					String lastIdentified = upool.get("last_identified");
					String lastNotified = upool.get("last_notified");
					String users = upool.get("users");
					String jira = upool.get("jira");
					
					SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
					Date dlastIdentified = null;
					Date todate = null;
					if (!StringUtils.isBlank(lastIdentified)) {
						dlastIdentified = formatter.parse(lastIdentified);
					}
					Calendar nowDate = Calendar.getInstance();
					nowDate.add(Calendar.HOUR, -24);
					Date d = nowDate.getTime();
					todate = formatter.parse(formatter.format(d)); //convert Calendar date to required date format
					
					Date dlastNotified = null;
					Date tondate = null;
					if (!StringUtils.isBlank(lastNotified)) {
						dlastNotified = formatter.parse(lastNotified);
					}
					Calendar nownDate = Calendar.getInstance();
					nownDate.add(Calendar.DATE, -14);
					Date nd = nownDate.getTime();
					tondate = formatter.parse(formatter.format(nd)); //convert Calendar date to required date format
					
					if (dlastIdentified.after(todate)) {
						if (StringUtils.isBlank(lastNotified) || dlastNotified.before(tondate)) {
							//not required to get users/jira info again as the data is just refreshed
							Calendar c = Calendar.getInstance();
							Date modifiedDate = c.getTime();
							
							if (StringUtils.isBlank(action)) {
								LOG.INFO(this, "-----Taking action for the first time");
								//take action: //decide jira/ticket/both based on domain 
								//set action value
								//set email alert content
								//get access to all new jira projects, get needed jira component-values, get default assignee for each project
								//send email
								//update action+last_notified+users+jira fields
								//MafDao.updatePoolDetails(poolkey, domain, users, jira, action, new java.sql.Timestamp(modifiedDate.getTime()));
							} else {
								if (StringUtils.equals(action, "email")) {
									LOG.INFO(this, "-----Resending email");
									//resend email
									//set action value
									//update action+last_notified+users+jira fields
								} else {
									LOG.INFO(this, "-----Check prev jira status and comment/create again");
									//check jira ticket status
									//create another ticket if prev ticket is closed
									//or comment ticket if still open)
									//set action value
									//update action+last_notified+users+jira fields
								}
							}
						}
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Exception sending alert for: " + poolkey);
				}
				
			}*/
			
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "MAFUnhealthyPoolAlertingSharkJob failed with an exception: " + ex.getMessage());
		}
		LOG.INFO(this, "MAFUnhealthyPoolAlertingSharkJob completed.");
	}
	
}