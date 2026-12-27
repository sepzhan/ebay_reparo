<%@include file="/header.jsp"%>
<% String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME); %>
<div class="container-fluid">
    <h3>Remediation Service Help</h3>
    The first target for the remediation service is to enable tech refresh of assets.
    In order to do this, we must correctly identify all the application services
    on a particular asset and be able to perform the following migration steps:
    <ul>
    <li> Gracefully drain traffic from the service (i.e. disable via /admin/ValidateInternals)</li>
    <li> Reprovision a new machine for the application pool on another rack (Stratus 1.5 initially and eventually Open Stratus)</li>
    <li> Deprovision the service from the asset being refreshed</li>
    <li> Cleanup all ODB entries associated with the service and server</li>
    <li> Mark the asset in maintenance and notify the appropriate team</li>
    </ul>
    <p/>
    Initially we will support v3 and raptor services. Once successful with these
    we will move to stateful services such as Cassini, Zoom and Hadoop. Migration of
    services will be a manual process, first supported at the individual asset and
    eventually supported at the rack level.  As these migrations are potentially
    multi-day processes coordination jobs among IAAS, OpenStratus and CLAW we will
    use the EOE 2.0 engine and provide a GUI for visualizing the initial task as
    well as ongoing job status in much the same way as 
    <a href="https://cmpaas.vip.ebay.com">cmpaas</a>.  In fact, the framework
    utilized on the remediation service consists of a similar flavor of the
    cmpaas framework.
    <p/>
    Once tech refresh is well supported, we will enhance the platform to support
    more sophisticated diagnostic and breakfix capabilities. We will leverage the
    work done by CLCM and ceilometer to do the following:
    <ul>
    <li> Interrogate via IPMI and/or LOM the health of the box and display it on demand.</li>
    <li> Auto-fix issues such as disconnects from vcenter where possible</li>
    <li> Initiate the migration steps (above) and open the appropriate SASRV 
    (service has capacity) or SEC (service out of capacity) ticket for hardware breakfix.</li>
    <li> Provide links in that breakfix ticket to reintroduce the asset when fixed 
    (Optional, what happens now???).</li> 
    <li> Perform tests on the asset (via IAAS) to verify it can be provisioned or reopen
    the breakfix ticket should it fail (???)</li>
    </ul>
    <p/>
    Finally, once we have a solid breakfix platform, we will add a proactive element
    that periodically interrogates all cloud assets and initiates a breakfix as
    needed.
    <p/>
    Notes: ODB will be used as the "source of truth" for all asset information until
    such a time as CMS is available.  Prior to performing proactive (nightly?) diagnostics 
    we must have a fast and reliable datastore for assets (ideally CMS).  CLAW and Stratus
    will handle all provision and deprovision services via APIs including firewalls, certs
    and software deploy.  Stateful services such as Cassini will be identified and only
    a subset of steps will be available, namely shutdown service and open breakfix tickets
    with diagnostics as these services cannot be migrated via automation. 
    <br/>
    <table border=0 cellspacing=4>
    <tr valign=top><td nowrap colspan=4>
    <hr/><br/><b>Engineering Documentation<b><br/><hr/>
    </td></tr>
    <tr valign=top><td nowrap>
    <ul>
    <li><a href="overview.jsp">Remediation Overview</a></li>
        <ul>
        <li><a href="overview.jsp#JobLog">Job Status</a></li>
        <li><a href="overview.jsp#WADL">WADL/JavaDoc APIs</a></li>
        <li><a href="overview.jsp#Dashboard">Dashboard</a></li>
        <li><a href="overview.jsp#Admin">Administration Console</a></li>
        <li><a href="diagnostics.jsp">Diagnostic Rules</a></li>
        <li><a href="deploy.jsp">Build and Deploy</a></li>
        </ul>
    </ul>
    </td><td nowrap>
    <ul>
    <li><a href="server.jsp">Server Architecture</a></li>
        <ul>
        <li><a href="server.jsp#System">System Design</a></li>
        <li><a href="server.jsp#Servers">Server Deployment</a></li>
        <li><a href="server.jsp#Context">Startup Context</a></li>
        <li><a href="server.jsp#Health">Health Check</a></li>
        <li><a href="server.jsp#Database">MySQL Database</a></li>
        <li><a href="server.jsp#Configuration">Tomcat Configuration</a></li>
        </ul>
        <br/>
    </ul>
    </td><td nowrap>
    <ul>
    <li><a href="setup.jsp">Production Setup</a></li>
        <ul>
        <li><a href="setup.jsp#SSL">SSL Support</a></li>
        <li><a href="setup.jsp#ChannelUser">Cloud Security Channel-User</a></li>
        <li><a href="setup.jsp#Firewall">Firewall Rules</a></li>
         <li><a href="setup.jsp#NetworkAutomation">Network Automation Service</a></li>
        </ul>
        <br/>
    </ul>
    </td><td nowrap>
    <ul>
    <li><a href="movemaint.jsp">Move to Maintenance (via API)</a></li>
    <li><a href="newhire.jsp">New Hire Self-Study</a></li>
    <li><a href="movingassetsinrr.jsp">Moving Assets in Reserved Resources</a></li>
    </td></tr>
    <tr valign=top><td nowrap>
    <ul>
    <li><a href="code.jsp">Source Code Highlights</a></li>
        <ul>
        <li><a href="code.jsp#Started">Git Setup</a></li>
        <li><a href="code.jsp#Building">How To Build</a></li>
        <li><a href="code.jsp#Context">StartupListener</a></li>
        <li><a href="code.jsp#API">Public APIs</a></li>
        <li><a href="code.jsp#Security">Security</a></li>
        <li><a href="code.jsp#StateServer">StateServer Queries</a></li>
        <li><a href="code.jsp#AgentQuery">Agent Queries</a></li>
        <li><a href="code.jsp#Workflows">Workflows Implementation</a></li>
        <li><a href="code.jsp#ModuleConfig">Module Configuration</a></li>
        <li><a href="code.jsp#SystemConfig">System Configuration</a></li>
        <li><a href="code.jsp#NewBuild">Create New Build</a></li>
        </ul>
        <br/>
    </ul>
    </td><td nowrap>
    <ul>
    <li><a href="tasks.jsp">Tasks</a></li>
        <ul>
        <li><a href="tasks.jsp#JobMonitor">Job Monitor</a></li>
        <li><a href="tasks.jsp#JobCleanup">Job Cleanup</a></li>
        <li><a href="tasks.jsp#ReportShark">Report Shark</a></li>
        </ul>
        <br/>
    </ul>
    </td><td nowrap>
    <ul>
    <li><a href="howto.jsp">How To</a></li>
        <ul>
        <li><a href="howto.jsp#DownloadIndexes">Download Indexes</a></li>
        <li><a href="demo.jsp">Demo Script</a></li>
        <li><a href="https://wiki.vip.corp.ebay.com/display/CLOUD/Stratus%20Baremetal%20Provisioning%20Runbook">Baremetal Provisioning Runbook</a></li>
        <li><a href="deploypaypal.jsp">Deploy PayPal Instance</a></li>
        </ul>
        <br/>
    </ul>
    </td></tr>
    </table>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
