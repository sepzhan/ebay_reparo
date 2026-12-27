package com.ebay.cloud.reparo.api.v2;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Slf4j
@Path("/v2/health/overview")
public class HealthOverview {

    @GET
    @Path("")
    @Produces("application/json")
    public Response getHealthOverview(@Context HttpHeaders headers, @Context HttpServletRequest request) {
        EntityResponse r = new EntityResponse("HealthOverview", "HealthOverview", null, headers, request);
        if (!r.hasPermission(request, true)) {
            return r.finish("json", null, null);
        }
        try {
            List<Integer> outages = PaasContext.getOutageCodes();
            List<Entity> entities = new ArrayList<>();

            for (int outage : Health.OUTAGES) {
                boolean isOutage = (outages != null && outages.contains(outage));

                String key = PaasContext.getProperty("ctx.outage." + outage + ".name", "Uncategorized");

                // Special case for MMI
                if ("MMI".equals(key) && PaasContext.isSiteOutage()) {
                    isOutage = true;
                }

                Entity entity = new Entity("HealthStatus", String.valueOf(outage), "HealthStatus");
                entity.set("code", String.valueOf(outage));
                entity.set("name", key);
                entity.set("isOutage", String.valueOf(isOutage));

                // Add detailed content based on service type
                switch (key) {
                    case "Authentication":
                        addAuthenticationDetails(entity);
                        break;
                    case "CMS":
                        addCMSDetails(entity);
                        break;
                    case "DNS":
                        addDNSDetails(entity);
                        break;
                    case "Firewalls":
                        addFirewallDetails(entity);
                        break;
                    case "Initialization":
                        addInitializationDetails(entity);
                        break;
                    case "Installsvc":
                        addInstallsvcDetails(entity);
                        break;
                    case "Jira":
                        addJiraDetails(entity);
                        break;
                    case "JobsDB":
                        addJobsDBDetails(entity);
                        break;
                    case "LBMS":
                        addLBMSDetails(entity);
                        break;
                    case "JobsManager":
                        addJobsManagerDetails(entity);
                        break;
                    case "MMI":
                        addMMIDetails(entity);
                        break;
                    case "MySQL":
                        addMySQLDetails(entity);
                        break;
                    case "Scheduler":
                        addSchedulerDetails(entity);
                        break;
                }

                entities.add(entity);
            }

            EntityResult result = new EntityResult();
            result.setResult(entities);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);

        } catch (Exception e) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
        }

        return r.finish("json", null, null);
    }

    private void addAuthenticationDetails(Entity entity) {
        StringBuilder content = new StringBuilder();

        content.append("Authentication Facility: ");
        if (PaasContext.getBooleanProperty("auth.tfa.enable", false)) {
            content.append("Keystone\n");
        } else if (PaasContext.getBooleanProperty("auth.reparo.enable", false)) {
            content.append("PROD REPARO ").append(PaasContext.getProperty("auth.reparo.uri", "")).append("\n");
        } else if (PaasContext.getBooleanProperty("auth.ldap.enable", false)) {
            content.append("LDAP ").append(PaasContext.getProperty("auth.ldap.uri", "")).append("\n");
        } else {
            content.append("CloudSecurity LDAP\n");
        }

        content.append("Auth Token/Cookie Timeout: ")
               .append(PaasContext.getProperty("auth.cookie.age", "N/A"))
               .append(" sec");
        entity.set("content", content.toString());
        entity.set("description", "Authentication of users logging into Reparo can be performed a remote proxy login facility such as IAAS or natively using the CloudSecurity LDAP.");
    }

    private void addCMSDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("Enabled: ")
               .append(PaasContext.getBooleanProperty("cms.enable", false)).append("\n");
        content.append("CMS Portal: ")
               .append(PaasContext.getProperty("cms.uri", "N/A")).append("\n");
        content.append("CMS Service: ")
               .append(PaasContext.getProperty("cms.rest.uri", "N/A")).append("\n");
        content.append("Auth User: ")
               .append(PaasContext.getProperty("cms.onboard.username", "N/A")).append("\n");
        content.append("Health Check: We first check if the CMS port is active. If the portal, responds to a basic HTTP check, we check for resources via CMS Reset call. If either call fails, we record it as a CMS outage. This is tried 3 times.");

        entity.set("content", content.toString());
    }

    private void addDNSDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("DNS Service: ")
               .append(PaasContext.getProperty("dns.uri", "N/A")).append("\n");
        content.append("Escalation: sinstenes@ebay.com").append("\n");
        content.append("Health Check: We make a HTTP call to the DNS REST URI. If it fails, we record it as a DNS outage.").append("\n");

        entity.set("content", content.toString());
        entity.set("description", "Reparo depends on the DNS service during onboarding and remediation to create iLom FQDNs.");

    }

    private void addFirewallDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("Prod &amp; QA Assets: ICMP (ping)\nProd &amp; QA TCP ports: 22, 80, 443, 5000 (flask), 8080, 12020 (agent)\nProd &amp; QA UDP port: 623 (IPMI) <i>bi-directional</i>\nTCP 636: ldapdmz.corp.ebay.com\nTCP 443: jirap.corp.ebay.com\nHealth Check: At startup, we check whether the service has access to all ports specified above by querying both QA and Production assets to check for connectivity, as well as email and LDAP access. If we detect any firewall failures, we shut down the job scheduler, pause the job manager, mark the service as unhealthy, and indicate an initialization failure.  This check ensures a flex-up server does not attempt to process job requests until it is capable of performing all required functionality.");

        entity.set("content", content.toString());
        entity.set("description", "Reparo communicates with every production and QA server built out for Stratus. The above firewall rules are checked for at startup and the service will disable taking traffic and jobs (disabling the Scheduler should any port not be available.");

    }

    private void addInitializationDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("Environment: ")
               .append(PaasContext.getEnvironment()).append("/").append(PaasContext.getAppName()).append("\n");
        content.append("Service URI: ")
               .append(PaasContext.getProperty("reparo.uri")).append("\n");
        content.append("Start Time: ")
                .append(new Date(PaasContext.getStartTime()));
        entity.set("content", content.toString());
        entity.set("description", "During Tomcat server initialization, all dependent components are initialized and their startup success or failure is logged in the catalina.out log file. Should any of these systems not be able to be startup, typically due to a library mismatch or connectivity issue, the server should still start up and register it is unable to operate correctly and indicate an Initialization outage.");
    }

    private void addInstallsvcDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("Installsvc Service: ")
               .append(PaasContext.getProperty("installsvc.slc.uri", "N/A")).append(", ")
               .append(PaasContext.getProperty("installsvc.phx.uri", "N/A")).append(", ")
               .append(PaasContext.getProperty("installsvc.lvs.uri", "N/A")).append(", ")
               .append(PaasContext.getProperty("installsvc.lux.uri", "N/A")).append(", ")
               .append(PaasContext.getProperty("installsvc.ams.uri", "N/A")).append(", ")
               .append(PaasContext.getProperty("installsvc.syd.uri", "N/A")).append("\n")
               .append("Health Check: We make a HTTP call to the Installsvc URIs for all the six regions: SLC, PHX, LVS, AMS, SYD and LUX. If any of the four regions fail, we record it as an Installsvc outage.");
        entity.set("content", content.toString());
        entity.set("description", "Installsvc acts a config and log repository for onboarding and provisioning stratus gear. Reparo depends on it to gather the facter payload required for onboarding hardware.");
    }

    private void addJiraDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("Enable: ")
               .append(PaasContext.getBooleanProperty("jira.enable", false)).append("\n");
        content.append("Jira Service: ")
               .append(PaasContext.getProperty("jira.uri", "N/A")).append("\n");
        content.append("Auth User: ")
               .append(PaasContext.getBooleanProperty("jira.username", false)).append("\n");
        content.append("Health Check: We make a REST call to the Jira server. If it fails, we record it as a Jira outage.");

        entity.set("content", content.toString());
    }

    private void addJobsDBDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("Service: ");

        if (JobsManager.IN_MEMORY_SCHEDULER) {
            content.append("In Memory Scheduler");
        } else {
            content.append(PaasContext.getProperty("Jobsched.ds.jdbcurl", "N/A"));
        }
        entity.set("content", content.toString());
        entity.set("description", "The Jobs Database is monitored by checking for active jobs listing. If this service is down, it typically indicates a fundamental problem with the Scheduler.");
    }

    private void addLBMSDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("LBMS Service: ")
               .append(PaasContext.getProperty("lb.rest.health.uri", "N/A")).append("\n");
        content.append("Escalation: ypatil@ebay.com\nHealth Check: ECV check is performed for LBMS. If it fails, we record it as LBMS outage.");
        entity.set("content", content.toString());
    }

    private void addJobsManagerDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("Health Check: We check to see if the Jobs Manager has started cleanly and verify the administrator has not paused job processing. On instantiation failure or if paused, we record it as a Jobs Manager outage");
        entity.set("content", content.toString());
        StringBuilder description = new StringBuilder();
        description.append("The Jobs Manager is the wrapper around the Quartz scheduler that coordinates all Reparo operations. The Jobs Manager can be manually paused using the Admin Console, thereby preventing any new jobs from being accepted for execution by the server. See Scheduler for supplemental job management details.The current Jobs Manager status is:");
        JobsManager jobsManager = JobsManager.getInstance();
        if (jobsManager == null) {
            description.append("FAILED STARTUP");
        } else if (jobsManager.isPaused()) {
            description.append("Paused");
        } else {
            description.append("Running");
        }
        entity.set("description", description.toString());

    }

    private void addMMIDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("Enabled: ")
               .append(PaasContext.getProperty("trace.enable", "N/A")).append("\n");
        content.append("Trace Service: ")
               .append(PaasContext.getProperty("trace.uri", "N/A"));
        entity.set("content", content.toString());
        StringBuilder description = new StringBuilder();

        description.append("The Trace service includes the MMI (Mother May I) facility which indicates whether there is a site outage in effect. Reparo monitors the ActiveMQ facility to check and report on an outage. While none of the Reparo facilities are degrated during a Site Outage, Reparo will signal it is not healthy as only breakfix services by the SEC should be performed during this period. The MMI status is currently: ");
        if (!PaasContext.getBooleanProperty("trace.enable", true)) {
            description.append("Not Enabled");
        } else if (PaasContext.isSiteOutage()) {
            description.append("DENY (site outage)");
        } else {
            description.append("Approved");
        }
        entity.set("description", description.toString());

    }

    private void addMySQLDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("JDBC URL: ")
               .append(PaasContext.getProperty("Jobsched.ds.jdbcurl", "N/A")).append("\n");
        content.append("User: ")
                .append(PaasContext.getProperty("Jobsched.ds.jdbcuid", "N/A")).append("\n");
        content.append("DB: ")
                .append(PaasContext.getProperty("Jobsched.ds.jdbcdb", "N/A")).append("\n");
        content.append("Escalation: ")
                .append(PaasContext.getProperty("Jobsched.ds.escalation", "N/A")).append("\n");
        content.append("Health Check: A SQL query (")
                .append(PaasContext.getProperty("Jobsched.health.query", "N/A"))
                .append(")is made to the MySQL database to check for connectivity. If it fails, we record it as a MySQL outage.");
        entity.set("content", content.toString());
        entity.set("description", "See the Administrator console MySQL page for more details on the size of the tables utilized by Quartz. The MySQL cluster in production setup using Galera.");
    }

    private void addSchedulerDetails(Entity entity) {
        StringBuilder content = new StringBuilder();
        content.append("Scheduler: ")
               .append(PaasContext.getProperty("Jobsched.scheduler_type", "N/A")).append("\n");
        content.append("DB: ");
        if (JobsManager.IN_MEMORY_SCHEDULER) {
            content.append("In Memory Scheduler");
        } else {
            content.append(PaasContext.getProperty("Jobsched.ds.jdbcurl", "N/A"));
        }
        content.append("Check Interval: ")
            .append(PaasContext.getProperty("Jobsched.checkin_interval", "N/A")).append(" sec\n");
        content.append("Stage Interval: ")
            .append(PaasContext.getProperty("Jobsched.stage_interval", "N/A")).append(" sec\n");
        content.append("Poll Interval: ")
                .append(PaasContext.getProperty("Jobsched.jobPollFrequency", "N/A")).append(" sec\n");
        content.append("Max Job Time: ")
                .append(PaasContext.getProperty("Jobsched.max_time_for_job", "N/A")).append(" sec\n");
        content.append("Health Check: If the scheduler has not been started,or jobs are blocked we record it as a scheduler outage.");

        entity.set("content", content.toString());
    }
    @GET
    @Path("/status")
    @Produces("application/json")
    public Response getHealthStatus(@QueryParam("output") String output, @QueryParam("callback") String callback,
                                    @Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("HealthOverviewStatus", "HealthOverviewStatus", uriInfo, headers, request);
        if (!r.hasPermission(request, true)) {
            return r.finish("json", callback, null);
        }
        try {
            List<Entity> entities = new ArrayList<>();
            Entity entity = new Entity("HealthOverviewStatus", "HealthOverviewStatus", "HealthOverviewStatus");
            String peersHealth = PaasContext.getStatus("peers.health", "");
            entity.set("peersHealth", org.apache.commons.lang.StringUtils.defaultString(peersHealth));

            String cpuUsage = PaasContext.getStatus("cpu.average.usage", "");

            if (!org.apache.commons.lang.StringUtils.isBlank(cpuUsage)) {
                entity.set("cpuAverageUsage", cpuUsage);
                entity.set("memoryAverageUsage", PaasContext.getStatus("memory.average.usage", ""));
                entity.set("threadsAverageUsage", PaasContext.getStatus("threads.average.usage", ""));
            }
            entities.add(entity);
            EntityResult result = new EntityResult(entities);
            r.setResult(result);
            r.setStatusMessage(PaasStatus.OK, "");

        } catch (Exception e) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
        }

        return r.finish("json", null, null);
    }
}

