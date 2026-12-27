<%@page import="com.ebay.cloud.reparo.cache.CacheManager" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.config.Health" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobsManager" %>
<%@page import="com.ebay.cloud.reparo.peers.PeersManager" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<% 
JobsManager jobsManager = JobsManager.getInstance();
CacheManager cache = CacheManager.getInstance();
PeersManager peersManager = PeersManager.getInstance();
String lastCheck = PaasContext.getStatus("healthcheck", null);
List<String> peers = peersManager.getDeployedPeers();
List<Integer> outages = PaasContext.getOutageCodes();
String urlpath = (request.isSecure() ? "https://" : "http://") + PaasContext.getFQDN() + 
    ":" + request.getServerPort();
%>
<div class="container-fluid">
<h2>Reparo Run Book</h2>
    <table class="table table-condensed"><tbody>
    <tr><td><b>Product Owner</b></td><td>Pickard,Jonathan</td>
        <td>jpickard@ebay.com</td></tr>
    <tr><td><b>General Support</b></td><td>Cloud Infrastructure</td>
        <td>Jira CLDINFRA</td>
        <td><a href="https://c3.paypal.com/page/cgi-bin/pagecloud-c3.cgi">On-Call pager</a></td></tr>
    <tr><td><b>Escalation</b></td><td>Suneet Nandwani</td>
        <td>snandwani@ebay.com</td><td></td></tr>
    <tr><td><b>Application</b></td><td colspan="3">
        <table border=0 cellpadding="2" cellspacing="2">
        <tr><td>Name</td><td>reparo-app</td></tr>
        <tr><td>Cal Pool Name</td><td>r1reparo</td></tr>
        <tr><td>Nugget</td><td>reparo</td></tr>
        <tr><td>Team DL</td><td>DL-eBay-Cloud-Remediation</td></tr>
        <tr><td>App Id</td><td><%=PaasContext.getProperty("ctx.appid")%></td></tr>
        <tr><td>Code Repo</td><td>git@github.scm.corp.ebay.com:PaaS/reparo.git</td></tr>
        <tr><td>Build Server</td><td><a target=_blank href="http://d-sjn-sdsm.corp.ebay.com:8080/">http://d-sjn-sdsm.corp.ebay.com:8080/</a></td></tr>
        <tr><td>CMPAAS Deploy</td><td><a target=_blank href="https://cmpaas.vip.ebay.com/dashboard/appservice.jsp?appserviceid=/ENVadohbtoj7vk0/reparo-app__ENVadohbtoj7vk0">reparo-production</a></td></tr>
        </table></td></tr>
    </tbody></table>

    <h4>Escalation Notes</h4>
    The Reparo service is a non-essential cloud service that is repsonsible for 
    remediating faulty hardware.  If the service is found to be mis-behaving
    it and all of it's <a href="#Peers">peer</a> services should be shut down and the
    team notified.  No third-party escalations are required.

    <h4>Architecture</h4>
    The Reparo service is an eBox application with 
    <a href="/admin/v3console/ValidateInternals">ValidateInternals</a> page as well 
    as diagnostics on the home page and this run book where all dependencies are 
    displayed and where appropriate the status of connectivity to those 
    dependencies (these dependent resources are checked every 10 minutes and 
    status is reported on the home page).  The underlying framework is Tomcat 
    and these apps are deployed using the cmpaas portal.
    The <a href="#MySQL">MySQL</a> database which the orchestration 
    engine utilizes is vital to the successful running of this application.
    In addition to this run book, Reparo includes:
        <ul>
        <li> <a href="<%=PaasContext.getProperty("reparo.uri")%>/?logout=true">Introductory Video</a></li>
        <li> <a href="<%=PaasContext.getProperty("reparo.uri")%>/health/index.jsp">Health Monitoring</a> of self and dependent services.</li>
        <li> <a href="<%=PaasContext.getProperty("reparo.uri")%>/reparo/overview">Service Metrics</a> of significant activities.</li>
        <li> <a href="<%=PaasContext.getProperty("reparo.uri")%>/reparo/wadl">API Documentation</a></li>
        <li> <a href="<%=PaasContext.getProperty("reparo.uri")%>/help/newhire.jsp">New Hire On-boarding Guide</a></li>
        <li> <a href="<%=PaasContext.getProperty("reparo.uri")%>/help/index.jsp">Application Documentation</a></li>
        <li> <a href="<%=PaasContext.getProperty("reparo.uri")%>/dashboard/jobdesc.jsp">Self-documenting Jobs</a> (via java reflection)</li>
        <li> <a href="<%=PaasContext.getProperty("reparo.uri")%>/reparo/jobs">Job Instances</a> 
        that describe every action taken.</li>
        <li> Cloud-enabled application with CI, cloud deployment, flex up support, and self-remediation.</li>
        </ul>

    <h4>Logging, Alerting, and Exception Handling</h4>
    All significant job logging is performed through CAL.  Local application 
    logging is done via log4j and the files can be found where the service is 
    installed under the Tomcat directory:  
    <blockquote>/ebay/cronus/software/service_nodes/.reparo-service/manifests/active/reparo/apache-tomcat/logs/catalina.out<br/>
    /ebay/cronus/software/service_nodes/.reparo-service/manifests/active/reparo/apache-tomcat/logs/reparo.log<br/>
    </blockquote>

    <h4>Troubleshooting Tips</h4>
    The service is deployed as a Cronus package which is a tarred, 
    gzipped package with the directory structure defined below:
    <pre>
    /ebay/cronus/service_nodes/.reparo/ # package root directory
      cronus/                           # cronus directory
        cronus.prop                     # prop file describing the package
        scripts/                        # optional scripts directory containing package scripts
            install                     # invoked by agent after package is first untarred
            activate                    # invoked by agent after the parent manifest has been set active
            startup                     # invoked by agent to 'start' a package
            shutdown                    # invoked by agent to 'shut down' a package
            deactivate                  # invoked by agent before parent manifest gets deactivated
            uninstall                   # invoked by agent after parent manifest gets deactivated
            monitors/                   # optional monitoring scripts directory
    </pre>

    To start and stop the service, sudo to 'cronusapp' and execute the 'startup' or
    'shutdown' scripts:<br/>
    <ul>
    <li> <i>startup</i> Starts up the application. 
        Verifies that the application is up. 
        Notifies load balancers indirectly via ValidateInternals to start to 
        direct traffic to this node.</li>
    <li> <i>shutdown</i> Notifies load balancers indirectly via ValidateInternals 
        to shut traffic of this node. Once done, then shuts down the application process.</li>
    </ul>
    The application itself is a pretty standard Tomcat WAR distribution running via ROOT.war.
    If the service fails to start, issues will be logged to catalina.out and will almost 
    certainly be connectivity to the database.  Connectivity to other services is required 
    for the proper running of the application, but it will start if there is not a catastrophic
    failure such as a library mismatch, DNS outage or database hang.  Our <i>top priority</i> is
    to at least get the base server started to our APIs and UI can be used to 
    to diagnose and detect dependent system failures.

    <h4>Build and Deploy</h4>
        Reparo is built and packaged as Cronus application and deployed using 
        <a href="https://cmpaas.vip.ebay.com/dashboard/appservice.jsp?appserviceid=/ENVadohbtoj7vk0/reparo-app__ENVadohbtoj7vk0">cmpaas</a>.
        For production releases, we create a new branch and kick off the 
        <a target=_blank href="http://d-sjn-sdsm.corp.ebay.com:8080/">hudson build</a> 
        (Reparo-Build-Register) using the branch allowing for straightforward patching later. 
        Branch name should follow format as "release_yyyymmdd".  
        The Hudson job builds, tests and uploads the manifest to the CMS for deploy 
        using CMPAAS. 
        All builds are first loaded onto the Reparo QA instance where a full index build
        is initiated and basic UI verification is performed.  Once validated on QA, the
        <i>exact same</i> manifest is build and deployed to Staging where the server
        automatically downloads the production indexes on startup to validate backwards
        compatiblity and again perform basic UI validation.  Finally, we deploy the
        <i>exact same</i> manifest to production.  Note: we look for the environment 
        in the .metadata file maintained by the Cronus agents and pass the environment 
        to Reparo on startup.
        The hudson configuration and tools used to register the package and manifest are
        found in the <i>tools</i> folder at the top level of the Reparo project:
        <blockquote>
        tools/hudson_config.xml
        </blockquote>
    <h4>Production Setup</h4>
    <b>SSL Support</b><br/>
    Reparo includes an authentication page where users are requested to enter their corp
    credentials.  This must always be run on a secure port.  Reparo includes a redirect
    of traffic from port 8080 (eBay LB insecure traffic) to 8082/https via load balancer
    modifications.
    <br/><br/>
    <b>Cloud Security Channel-User</b><br/>
    To utilize the CloudSecurity library (for LDAP authentication and DL lookup/expansion)
    a Channel User must be created and a secure XML key must be created and installed.
    Once you have a channel user and SAML identity file specific to the IP address
    the reparo server is running on, you must install the identity file at:
    <i>/ebay/config/identities/reparo.xml</i> Failure to install this identity file
    will result in <a href="#Authentication">Authentication</a> failures when 
    Cloud Security LDAP is enabled.  
    <br/><br/>
    <b>Firewall Rules</b><br/>
    Reparo communicates with every production and QA server built out for Stratus.
    All <a href="#Firewalls">firewall</a> rules are checked for on startup and the
    service disables itself from loadbalancer traffic, 
    stops the <a href="#Scheduler">Scheduler</a> so no jobs are picked up and
    marks itself unhealthy in the UI and monitoring scripts.

    <h4>Startup Health Check</h4>
        On startup and during Self-Monitoring thereafter, health checks 
        are performed on all dependent systems: 
        <blockquote><a href="#CLAW">CLAW</a>,
	    <a href="#CMS">CMS</a>,
	    <a href="#Cache">Cache</a>,
        <a href="#Firewalls">Firewalls</a>,
        <a href="#IAAS">IAAS</a>,
	    <a href="#Jira">Jira</a>,
	    <a href="#JobsManager">Jobs Manager</a>,
        <a href="#LDAP">LDAP</a>,
        <a href="#Lumos">Lumos</a>,
        <a href="#MySQL">MySQL</a>,
        <a href="#ODB">ODB</a>,
	    <a href="#OpenStratus">C3/Open Stratus</a>,
	    <a href="#PAAS">PAAS</a>,
	    <a href="#Peers">Peers</a>,
	    <a href="#Phantom">Phantom</a>,
        <a href="#Scheduler">Scheduler</a>,
        <a href="#Trace">Trace</a>
        </blockquote>

    <h4>Monitoring</h4>
        <b>Administration Console</b><br/>
        The <a href="/console/index.jsp">Administration Console</a>
        is a password-protected web-based interface that is used
        display status, log levels, deploy indexes and code, and view
        performance, logs, configuration and peer metrics.  It's 
        supplemental to the v3console/ValidateInternals 
        (which is, of course, also available).  The administration console
        is locked down and available to:<br/>
        <blockquote><b>Users:</b> <%=PaasContext.getProperty("auth.admin.users")%><br/>
        <b>Groups:</b> <%=PaasContext.getProperty("auth.admin.groups")%>
        </blockquote>
        <b>Self-Monitoring</b><br/>
        The Reparo service has a cron job that runs repeatedly to check all dependent
        services.  Should any dependent service not respond to a status check, 
        the Reparo service will mark itself unhealthy.
        The health check was last run on this instance: 
            <%=(lastCheck != null) ? lastCheck : "never"%><br/>
        The HealthCheck job schedule is:
        <blockquote>
        <%=PaasContext.getProperty("ctx.crontab.HealthCheck")%>
        </blockquote>
        <b>Check Health</b><br/>
        For third-party applications, there are three methods for checking the application
        health of Reparo.
        <ul><li><a href="<%=urlpath%>/admin/v3console/ValidateInternals">ValidateInternals</a>
        per the operating handbook for any ebox, v3 or raptor application.</li>
        <li><a href="<%=urlpath%>/reparo/checkHealth">CheckHealth</a> provides 
        a simplified response of TrafficEnabled or TrafficDisabled.  The only time
        TrafficDisabled will be returned is if there is a fatal error in Reparo.</li>
        <li><a href="/reparo/admin/ValidateInternals">MonitorInternals</a> provides a
        comprehensive JSON respond indicating system health, dependent system status,
        counters and API metrics.  This API is utilized EVPS (via our cronus appmon.sh 
        extension to return detailed application health metrics for charting and diagnostics.</li> 
        </ul>
        All Stratus infrastructure services should be monitored by EVPS and have standard
        metrics uploaded and available for monitoring via the cloud UI
            (temporarily at http://phx7b02c-1357.stratus.phx.ebay.com:9000/listprofile/).
        The minimal metrics uploaded include:
        <pre>
            "counters":         {
                "API.Requests": 1622,
                "API.Failures": 12,
                "API.Msec": 255
            }
            "systemstatus":         {
                "cpu usage": 1.5,
                "threadcount": 631,
                "memory mb": 3375
            }
        </pre>

    <h4>System Failover/Recovery</h4>
        <b>reparo.overrides</b><br/>
        Reparo loads configuration from the packaged application service, loading
        base.properties first and then overriding those base configurations 
        with production-specific modifications found in prod.properties.  These
        property files are both packaged with the application at build time.  To
        allow for "emergency" overrides at run time, Reparo looks for an 
        override file at startup allowing for the dynamic enabling or disabling
        of virtually any feature of Reparo (the file is checked and reloaded 
        every 5 minutes):
        <blockquote>.
        /ebay/config/reparo.overrides
        </blockquote>
        <b>Authentication Failure</b><br/>
        In production, Reparo utilizes the Keystone for user authentication and get _REPARO_ADMIN token to access other services.
        If authentication fails. Reparo can fall back to LDAP and IAFToken authentication.
        Add the following config entry to reparo.overrides and restart the
        service: 
        <blockquote>
        auth.tfa.enable = false
        auth.ldap.enable = true
        </blockquote>
        <b>Catastrophic DB Failure</b><br/>
        Reparo relies on a <a href="#MySQL">MySQL</a> database for both reporting
        and the <a href="#Scheduler">Quartz Scheduler</a>.  The jobs database is
        necessary for Reparo to run, but historical data is not strictly necessary
        for ongoing operations, so in the event of a total database failure, a new
        database can be setup with minimal effort:
        <ul>
        <li> Identify a new mysql server and change the following configuration varialbes
        in reparo.overrides:
        <blockquote>Jobsched.ds.jdbcurl=jdbc:mysql://cmmysql.vip.ebay.com:3306/reparo_orch<br/>
        Jobsched.ds.jdbcuid=reparo<br/>
        Jobsched.ds.jdbcpw=xxxx<br/>
        Jobsched.ds.jdbcdb=reparo_orch<br/>
        </blockquote>
        </li>
        <li> Install the Reparo schemas for jobs and reports found in the application
        distribution: 
        <blockquote>resources/scripts/quartz.sql<br/>
        resources/scripts/reports.sql<br/>
        </blockquote>
        </li>
        <li> Restart the Reparo service(s) and choose one peer and go the
        <a href="/console/index.jsp">Admin Console</a> and enable the cron
        jobs found on the main page.  These cron jobs perform the scheduled
        tasks such as building indexes and initiating nightly breakfix work.
        </li>
        <li> Finally, verify the jobs framework is working cleanly by kicking off a job
        and verifying it is visible on each peer.</li>
        </ul>
        <br/>
        <b>Hardware Failure/Flexdown</b><br/>
        Reparo maintains a list of <a href="#Peers">peers</a> in memory that is loaded
        once a day.  So the peers list "self corrects" within 24 hours. 
        The peers list is used for:
        <ul>
        <li> Maintain a roster of memcache/hazelcast servers for service caching.  
        Flexing down a server that happens to be in the cache service list will 
        slow performance but have no other impact.</li>
        <li> Health monitoring of other services in the group.  Other than signaling
        the administrator that a peer is unhealthy (via hourly email 
        and console UI notification), there is no impact to Reparo operations
        when a peer is down. 
        </ul>
        <b>Hardware Failure/Flexup</b><br/>
        When flexing up, the peers list will be out of sync for up to 24 hours, but other
        than monitoring and notification of peer health, there is no impact to adding a new
        server.  Since <a href="#Firewalls">firewalls</a> are checked for at startup, the new peer 
        will disable itself on startup if any rule check signals unavailable access.
        The service must be restarted once the firewall rules are configured in order
        to start properly.
        <br/><br/>
        <b>Dependent Systems Failure</b><br/>
        Contact DL-eBay-CloudOperations for the status of any cloud infrastructure
        dependent system failure.

    <h4>Interdependencies</h4>
        Reparo depends on a <a href="#MySQL">MySQL</a> database which must 
        be started before bringing the service up.  In addition to the database, 
        the services it is dependent on are as follows:
        <a name="Authentication"><h5>Authentication
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_AUTH)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Authentication Facility:
                <% if (PaasContext.getBooleanProperty("auth.tfa.enable", false)) { %>
                    Keystone
                <% } else if (PaasContext.getBooleanProperty("auth.reparo.enable", false)) { %>
                    PROD REPARO <%=PaasContext.getProperty("auth.reparo.uri")%>
                <% } else if (PaasContext.getBooleanProperty("auth.ldap.enable", false)) { %>
                    LDAP <%=PaasContext.getProperty("auth.ldap.uri")%>
                <% } else { %>
                    CloudSecurity LDAP
                <% } %>
            <br/>
            Auth Token/Cookie Timeout: <%=PaasContext.getProperty("auth.cookie.age")%> sec<br/>
            <hr/>
            Admin Users: <%=PaasContext.getProperty("auth.admin.users")%><br/>
            Admin Groups: <%=PaasContext.getProperty("auth.admin.groups")%><br/>
            <hr/>
            Core Users: <%=PaasContext.getProperty("auth.core.users")%><br/>
            Core Groups: <%=PaasContext.getProperty("auth.core.groups")%><br/>
            </div>
            Authentication of users logging into Reparo can be performed a remote proxy
            login facility such as IAAS or natively using the CloudSecurity LDAP.
        <a name="Cache"><h5>Cache</h5></a>
            <div class="alert alert-block">
            Max Nodes: <%=PaasContext.getProperty("memcache.maxnodes")%><br/>
            </div>
            Caching is used to coordinate some tasks among the Reparo cluster and
            speed up operations that only one server need perform. 
            See the Administrator console <a href="/console/caches.jsp">Caches</a>
            page for more details. The Hazelcast framework utilized for caching
            is integrated into jobs, Lumos health checking and other core
            components of Reparo.  Cache status is:
            <% if (cache != null) {  %>
                <% if (cache.isRunning()) { %>
                    <span class="alert-success">Running</span>
                <% } else if (cache.isPaused()) { %>
                    <span class="alert-error">Paused</span>
                <% } else { %>
                    <span class="alert-error">Not Running</span>
                <% } %>
            <% } else { %>
                <span class="alert-error">Not Initialized</span>
            <% } %>
        <a name="CLAW"><h5>CLAW
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_CLAW)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            CLAW Portal <%=PaasContext.getProperty("claw.portal.uri")%><br/>
            CLAW Service: <%=PaasContext.getProperty("claw.rest.uri")%><br/>
            Escalation: <%=PaasContext.getProperty("claw.escalation")%><br/>
            Health Check: We make an HTTP call to the CLAW Portal URI to check connectivity. 
            If it fails, we record it as a CLAW outage.<br/>
            </div>
            The CLAW service is used to flex up and flex down V3/Ebox 
            application services when remediating a fault hypervisor or 
            performing tech refresh on an asset.  CLAW subsequently utilizes Turboroller
            to install the latest V3 software on the service instance.
            As well, when reimaging a VM, Reparo will leave the service instance 
            in BRCHECK, thereby relying on Turboroller to detect the admin status 
            and install the latest application service software.
        <a name="CMPAAS"><h5>CMPAAS</h5></a>
            <div class="alert alert-block">
            CMPAAS Service: <%=PaasContext.getProperty("cmpaas.uri")%><br/>
            Escalation: <%=PaasContext.getProperty("cmpaas.escalation")%><br/>
            </div>
            CMPAAS is utilized indirectly for all application flex up requests.  Reparo
            calls <a href="#PAAS">PAAS</a> to perform the flex up, but the raptor
            environment relies on background sharks in cmpaas to perform the application
            deploy on the new service instance.  As well, when reimaging a VM, Reparo
            will leave the service instance in BRCHECK, thereby relying on CMPAAS to
            detect the admin status and install the latest application service software.
        <a name="CMS"><h5>CMS
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_CMS)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Enabled: <%=PaasContext.getProperty("cms.enable")%><br/>
            CMS Portal: <%=PaasContext.getProperty("cms.uri")%><br/>
            CMS Service: <%=PaasContext.getProperty("cms.rest.uri")%><br/>
            Auth User: <%=PaasContext.getProperty("cms.onboard.username")%><br/>
            Health Check: We first check if the CMS port is active. If the portal, 
            responds to a basic HTTP check, we check for resources via CMS Reset call.
            If either call fails, we record it as a CMS outage. This is tried 3 times.<br/>
            </div>
        <a name="DHCP"><h5>DHCP</h5></a>
            <div class="alert alert-block">
            DHCP Service: spc.vip.slc.ebay.com, spc.vip.phx.ebay.com, spc.vip.lvs.ebay.com<br/>
            Escalation: sinstenes@ebay.com<br/>
            </div>
            Reparo depends on the DHCP service to get and check iLom ips during onboarding and remediation.
        <a name="DNS"><h5>DNS
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_DNS)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            DNS Service: <%=PaasContext.getProperty("dns.uri")%><br/>
            Escalation: sinstenes@ebay.com<br/>
            Health Check: We make a HTTP call to the DNS REST URI. 
            If it fails, we record it as a DNS outage.<br/>
            </div>
            Reparo depends on the DNS service during onboarding and remediation to create iLom FQDNs.
        <a name="Email"><h5>Email</h5></a>
            <div class="alert alert-block">
            Enabled: <%=PaasContext.getProperty("ctx.mail.enable")%><br/>
            Server: <%=PaasContext.getProperty("ctx.mail.server")%><br/>
            Sender: <%=PaasContext.getProperty("ctx.mail.from")%><br/>
            Notification: <%=PaasContext.getProperty("ctx.email")%><br/>
            </div>
            Reparo utilizes email to communicate with users who initiated jobs
            when their job has failed as well as to notify the development team
            of nightly job status.  This communication is non-critical as all
            of the information communicated is available via the dashboard, but
            is helpful in optimizing work.
        <a name="Firewalls"><h5>Firewalls
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_FIREWALLS)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Prod &amp; QA Assets: ICMP (ping)<br/>
            Prod &amp; QA TCP ports: 22, 80, 443, 5000 (flask), 8080, 12020 (agent)<br/>
            Prod &amp; QA UDP port: 623 (IPMI) <i>bi-directional</i><br/>
            TCP 636: ldapdmz.corp.ebay.com<br/>
            TCP 443: jirap.corp.ebay.com</br>
            Health Check: At startup, we check whether the service has access to all
            ports specified above by querying both QA and Production assets to check
            for connectivity, as well as email and LDAP access.
            If we detect any firewall failures, we shut down the job scheduler, pause
            the job manager, mark the service as unhealthy, and indicate an 
            initialization failure.  This check ensures a flex-up server does not
            attempt to process job requests until it is capable of performing all
            required functionality.<br/>
            </div>
            Reparo communicates with every production and QA server built out for Stratus.
            The above firewall rules are checked for at startup and the service will disable
            taking traffic and jobs (disabling the <a href="#Scheduler">Scheduler</a> 
            should any port not be available.
        <a name="IAAS"><h5>IAAS
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_IAAS)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            IAAS Service: <%=PaasContext.getProperty("iaas.uri")%><br/>
            Escalation: <%=PaasContext.getProperty("iaas.escalation")%><br/>
            Health Check: IAAS connectivity check is tried 3 times by making an HTTP 
            call to the IAAS URI and verify that IAAS can respond to the environments
            query. If this check fails, we record an IAAS outage.<br/>
            Auth Check: We check if IAAS authentication works. If this fails, 
            we record an AUTH outage.<br/>
            </div>
            IAAS provides provisioning and remediation APIs for bare meta and ESX VMs.
            There are few if any Reparo services that can be effectively run unless
            IAAS is up and healthy.
        <a name="Indexes"><h5>Indexes</h5></a>
            <div class="alert alert-block">
            Indexes: <%=StringUtils.join(IndexManager.INDEXES, ", ")%>
            </div>
            Reparo depends on a set of indexes that are built nightly off of the
            various Stratus data stores (<a href="#ODB">ODB</a> and
            <a href="#CMS">CMS</a>).  These indexes
            are the source of typeahead search, breakfix, ticketing and discovery.  
            All indexes can be manually kicked off from the Admin Console 
            <a href="/console/indexes.jsp">Indexes</a> page and are scheduled to build
            automatically every night. In addition, when a new instance is 
            brought up, either via flex up or new service installation, the instance 
            contacts all <a href="#Peers">Peers</a> in an attempt to load a full set of
            indexes.  This startup job is triggered on all production and staging
            Reparo instances.
        <a name="Initialization"><h5>Initialization
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_INITIALIZED)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Environment: <%=PaasContext.getEnvironment()%> &nbsp; / &nbsp; <%=PaasContext.getAppName()%><br/>
            Service URI: <%=PaasContext.getProperty("reparo.uri")%><br/>
            Start Time: <%=new Date(PaasContext.getStartTime())%><br/>
            </div>
            During Tomcat server initialization, all dependent components are initialized and
            their startup success or failure is logged in the <i>catalina.out</i> log file.
            Should any of these systems not be able to be startup, typically due to a library
            mismatch or connectivity issue, the server should still start up and register
            it is unable to operate correctly and indicate an Initialization outage.
        <a name="Installsvc"><h5>Installsvc
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_INSTALLSVC)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Installsvc Service: <%=PaasContext.getProperty("installsvc.slc.uri")%>, <%=PaasContext.getProperty("installsvc.phx.uri")%>, <%=PaasContext.getProperty("installsvc.lvs.uri")%>, <%=PaasContext.getProperty("installsvc.lux.uri")%>, <%=PaasContext.getProperty("installsvc.ams.uri")%>, <%=PaasContext.getProperty("installsvc.syd.uri")%><br/>
            Health Check: We make a HTTP call to the Installsvc URIs for all the six regions: SLC, PHX, LVS, AMS, SYD and LUX. 
            If any of the four regions fail, we record it as an Installsvc outage.<br/>
            </div>
            Installsvc acts a config and log repository for onboarding and provisioning stratus gear. 
            Reparo depends on it to gather the facter payload required for onboarding hardware.
        <a name="IRC"><h5>IRC</h5></a>
            <div class="alert alert-block">
                Enabled: <%=PaasContext.getProperty("irc.enable")%><br/>
                IRC Service: <%=PaasContext.getProperty("irc.host")%>:<%=PaasContext.getProperty("irc.port")%> <%=PaasContext.getProperty("irc.channel")%><br/>
            </div>
            IRC is use to notify the SEC when performing a breakfix action on a production
            server.  Tasks that communicate via IRC when taking action include:
            FlexUp, FlexDown, Instance Operation (reboot, reset), Restart Server.
        <a name="Jira"><h5>Jira Ticketing
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_JIRA)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Enabled: <%=PaasContext.getProperty("jira.enable")%><br/>
            Jira Service: <%=PaasContext.getProperty("jira.uri")%><br/>
            Auth User: <%=PaasContext.getProperty("jira.username")%><br/>
            Health Check: We make a REST call to the Jira server. If it fails, 
            we record it as a Jira outage.<br/>
            </div>
        <a name="JobsDB"><h5>Jobs Database
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_JOBS)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Service: 
                <% if (JobsManager.IN_MEMORY_SCHEDULER) { %>
                    In Memory Scheduler
                <% } else { %>
                    <%=PaasContext.getProperty("Jobsched.ds.jdbcurl")%>
                <% } %>
            </div>
            The Jobs Database is monitored by checking for active jobs listing.  If this
            service is down, it typically indicates a fundamental problem with the
            <a href="#Scheduler">Scheduler</a>.
        <a name="JobsManager"><h5>Jobs Manager
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_JOBS)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Health Check: We check to see if the Jobs Manager has started cleanly 
            and verify the administrator has not paused job processing.
            On instantiation failure or if paused, we record it as a Jobs Manager outage.<br/>
            </div>
            The Jobs Manager is the "wrapper" around the Quartz scheduler that coordinates
            all Reparo operations.  The Jobs Manager can be manually paused using the 
            <a href="/console/index.jsp">Admin Console</a>, thereby preventing any new jobs
            from being accepted for execution by the server.  
            See <a href="#Scheduler">Scheduler</a> for supplemental job management details.
            The current Jobs Manager status is: 
                <% if (jobsManager == null) { %>
                    <span class="alert-error">FAILED STARTUP</span>
                <% } else if (jobsManager.isPaused()) { %>
                    <span class="alert-error">Paused</span>
                <% } else { %>
                    <span class="alert-success">Running</span>
                <% } %>
        <a name="LBMS"><h5>LBMS
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_LBMS)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            LBMS Service: <%=PaasContext.getProperty("lb.rest.health.uri")%><br/>
            Escalation: ypatil@ebay.com<br/>
            Health Check: ECV check is performed for LBMS. 
            If it fails, we record it as LBMS outage.<br/>
            </div>
            LBMS service is essential to Reparo for various service lifecycle related tasks and
             remediation of live vms and bare metals.
        <a name="LDAP"><h5>LDAP
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_LDAP)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            LDAP Service: ldapdmz.corp.ebay.com<br/>
            Health Check: Corp authentication is performed to check LDAP connectivity. 
            If it fails, we record it as a LDAP outage.<br/>
            </div>
            When enabled, LDAP is used for authentication of users and <i>importantly</i>
            groups so that various access controls can be applied to users logins.
        <a name="Lumos"><h5>Lumos</h5></a>
            <div class="alert alert-block">
            Health Check: Customized health checks of dozens of infrastructure services
            utilized by the eBay cloud.<br/>
            </div>
            Lumos is the infrastructure health monitoring framework utilized by Reparo
            to determine the appropriatness of performing remediation on faulty assets.
        <a name="MMI"><h5>MMI
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_MMI)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Enabled: <%=PaasContext.getProperty("trace.enable")%><br/>
            Trace Service: <%=PaasContext.getProperty("trace.uri")%><br/>
            </div>
            The Trace service includes the MMI (Mother May I) facility which
            indicates whether there is a site outage in effect.  Reparo monitors
            the ActiveMQ facility to check and report on an outage.  While none
            of the Reparo facilities are degrated during a Site Outage, Reparo
            will signal it is not healthy as only breakfix services by the SEC
            should be performed during this period.  The MMI status is
            currently:
                <% if (!PaasContext.getBooleanProperty("trace.enable", true)) { %>
                    <span class="alert-info">Not Enabled</span>
                <% } else if (PaasContext.isSiteOutage()) { %>
                    <span class="alert-error">DENY (site outage)</span>
                <% } else { %>
                    <span class="alert-success">Approved</span>
                <% } %>
        <a name="MySQL"><h5>MySQL
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_MYSQL)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            JDBC URL: <%=PaasContext.getProperty("Jobsched.ds.jdbcurl")%><br/>
            User: <%=PaasContext.getProperty("Jobsched.ds.jdbcuid")%><br/>
            DB: <%=PaasContext.getProperty("Jobsched.ds.jdbcdb")%><br/>
            Escalation: <%=PaasContext.getProperty("Jobsched.ds.escalation")%><br/>
            Health Check: A SQL query (<%=PaasContext.getProperty("Jobsched.health.query")%>)
            is made to the MySQL database to check for connectivity. 
            If it fails, we record it as a MySQL outage.<br/>
            </div>
            See the Administrator console <a href="/console/db.jsp">MySQL</a>
            page for more details on the size of the tables utilized by Quartz.
            The MySQL cluster in production setup using <a href="https://wiki.vip.corp.ebay.com/display/mpdba/Galera%20Cluster%20for%20MySQL">Galera</a>.
        <a name="Network Config Automation"><h5>Network Config Automation
            </h5></a>
            <div class="alert alert-block">
            Netranger add device: <%=PaasContext.getProperty("nas.adddevice.runbook.endpoint")%><br/>
            Flask Server: <%=PaasContext.getProperty("nas.flask.endpoint")%><br/>
            Switch validation: <%=PaasContext.getProperty("nas.validation.runbook.url")%>
            </div>
            
        <!--<a name="ODB"><h5>ODB
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_ODB)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            ODB Service: <a href="<%=PaasContext.getProperty("odb.rest.uri")%>"><%=PaasContext.getProperty("odb.rest.uri")%></a><br/>
            ODB Escalations: On-Call number 408-967-6625<br/>
            Health Check: We make a HTTP call to the ODB URI to check for ODB connectivity. 
            If it fails, we record it as an ODB outage.<br/>
            </div>-->
        <a name="OpenStratus"><h5>C3/Open Stratus
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_OPENSTRATUS)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Enabled: <%=PaasContext.getProperty("nova.enable")%><br/>
            Nova PHX URI: <%=PaasContext.getProperty("nova.phx.uri")%><br/>
            Nova SLC URI: <%=PaasContext.getProperty("nova.slc.uri")%><br/>
            Nova LVS URI: <%=PaasContext.getProperty("nova.lvs.uri")%><br/>
            Escalation: <%=PaasContext.getProperty("nova.escalation")%><br/>
            Auth Tenant: <%=PaasContext.getProperty("nova.auth.tenantname")%><br/>
            Auth User: <%=PaasContext.getProperty("nova.auth.username")%><br/>
            Health Check: We check if the Nova port is active and we are able to retrive 
            the zones. If it fails, we record it as an Open Stratus outage. 
            This is tried 3 times.<br/>
            </div>
            Open Stratus is an Open Stack implementation that forms the foundation
            of the next-generation Stratus cloud implementation.  When managing VMs 
            on ESX hypervisors Reparo uses <a href="#IAAS">IAAS</a> for all operations,
            when managing VMs on KVM hypervisors, Reparo uses the Open Stratus Nova service(s).
        <a name="PAAS"><h5>PAAS
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_PAAS)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            PAAS Service: <%=PaasContext.getProperty("paas.rest.uri")%><br/>
            Escalation: <%=PaasContext.getProperty("paas.escalation")%><br/>
            Auth User: <%=PaasContext.getProperty("iaas.auth.username")%><br/>
            Health Check: We make an HTTP call to the PAAS REST URI. 
            If it fails, we record it as a PAAS outage.<br/>
            </div>
            The PAAS service is used to manage Stratus Raptor application services
            and their service instances, including: flex up, flex down, and decommission APIs.
            PAAS subsequently relies on <a href="#CMPAAS">CMPAAS</a> to perform the
            actual software deploy after a flex up operation.
        <a name="Peers"><h5>Peers</h5></a>
            <div class="alert alert-block">
            Service ID: <%=StringUtils.defaultString(PaasContext.getServiceId(), "n/a")%><br/>
            <% if ((lastCheck != null) && (peers != null)) { %>
                Peers Health: <%=PaasContext.getStatus("peers.health", "")%><br/>
            <% } %>
            <% if (peers != null) { %>
                <% for (String peer : peers) { %>
                    <a target=_blank href="http://<%=peer%>:8080/"><%=peer%></a><br/>
                <% } %>
            <% } %><br/>
            Health Check: An HTTP call is made to each peer's validate internal page 
            and we check if the health status is NORMAL. We log the health of the 
            peers in the logs.<br/>
            </div>
            Reparo is runs in a cluster and of servers and maintains contact
            with the peers regularly to monitor their health and report on
            their status.  A peer outage will not result in a pool outage
            but can be checked for on the Administration Console
            <a href="/console/peers.jsp">Peers</a> page.  The peers list is derived by
            querying for the service instances associated with the Reparo service id.
            Each Reparo service queries for the peer list on startup.  Should the pool
            be flexed up, the service instances should all be restarted to update their
            peer lists and reflect the new instance(s) added.
        <a name="Phantom"><h5>Phantom
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_PHANTOM)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Phantom Service: <%=PaasContext.getProperty("phantom.uri")%><br/>
            Escalation: <%=PaasContext.getProperty("phantom.escalation")%><br/>
            Health Check: Phatom connectivity check is tried 3 times by making an HTTP 
            call to the Phantom URI and verify that Phantom can respond to the status
            query. If this check fails, we record an Phantom outage.<br/>
            </div>
            Phantom provides C3 asset onboarding and remediation APIs for hypervisors.
        <a name="Scheduler"><h5>Scheduler
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_SCHEDULER)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Scheduler: <%=PaasContext.getProperty("Jobsched.scheduler_type")%><br/>
            DB: <% if (JobsManager.IN_MEMORY_SCHEDULER) { %>
                    In Memory Scheduler
                <% } else { %>
                    <%=PaasContext.getProperty("Jobsched.ds.jdbcurl")%>
                <% } %>
                <br/>
            Check Interval: <%=PaasContext.getProperty("Jobsched.checkin_interval")%> sec<br/>
            Stage Interval: <%=PaasContext.getProperty("Jobsched.stage_interval")%> sec<br/>
            Poll Frequency: <%=PaasContext.getProperty("Jobsched.jobPollFrequency")%> sec<br/>
            Max Job Time: <%=PaasContext.getProperty("Jobsched.max_time_for_job")%> sec<br/>
            Health Check: If the scheduler has not been started,or jobs are blocked we record it as a 
            scheduler outage.<br/>
            </div>
        <a name="Trace"><h5>Trace Ticketing
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_TRACE)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Enabled: <%=PaasContext.getProperty("trace.enable")%><br/>
            Trace Portal: <%=PaasContext.getProperty("trace.portal.uri")%><br/>
            Trace Service: <%=PaasContext.getProperty("trace.uri")%><br/>
            Auth User: <%=PaasContext.getProperty("trace.user")%><br/>
            Health Check: We check to see if this service is up by checking whether 
            a Trace ticket creation is allowed or not. We also check if the Trace 
            portal is up by making an HTTP call to the portal URI. If these checks fail, 
            we record a Trace outage.<br/>
            </div>            
        <!-- 
        <a name="Stackstash"><h5>Stackstash
            <i class="<%=(outages == null || !outages.contains(Health.OUTAGE_STACKSTASH)) ?
                "icon-thumbs-up" : "icon-thumbs-down"%>"></i>
            </h5></a>
            <div class="alert alert-block">
            Health Check: We check to see if this stackstash elasticsearch cluster is up and healty by checking whether 
            the cluster health status is green.Reparo use stachstash index data for techrefresh automation. <br/>
            </div>
		-->
      <br/><br/>
  <%@include file="../footer.jsp"%>
</div>
</body>
</html>
