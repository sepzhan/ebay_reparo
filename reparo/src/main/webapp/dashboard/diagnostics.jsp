<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.Set" %>
<%@page import="java.util.TreeSet" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.ipmi.BMC" %>
<%@page import="com.ebay.cloud.reparo.index.BuildTickets" %>
<%@page import="com.ebay.cloud.reparo.index.TicketIndex" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.Validator" %>
<%@page import="com.ebay.cloud.reparo.util.ConverterUtils" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.snow.SnowClient" %>

<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062652,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<%
String[] categoryList = new String[] { "CPU SKU: Count", "CPU SKU: Model", "CPU SKU: Other",
		"CPU: CATERR/IERR", "CPU: Other", "CPU: Overtemp", "Disk SKU: Logical Count", "Disk SKU: Other",
		"Disk SKU: Physical Count", "Disk SKU: Total Size Mismatch", "Disk: Other",
		"Disk: Read or I/O Errors", "Disk: SMART Short Self Test Failed", "Disk: SMART Tripped",
		"Fan: Fault", "Fan: Other", "Firmware SKU: BIOS Version", "Firmware SKU: BMC Version",
		"Firmware SKU: Raid Controller Version", "Firmware: Chassis Version", "Firmware: Other",
		"Logical: CMS Issue", "Logical: Imaging Failed", "Logical: Network API Issue",
		"Logical: OS Configuration Issue", "Logical: Other", "Logical: PXE to MiniOS Failed",
		"Logical: Reparo Issue", "Logical: SPC / DHCP Issue", "Memory SKU: Other",
		"Memory SKU: Total Memory", "Memory: Corrected Errors Over Threshold", "Memory: Other",
		"Memory: Uncorrected Errors", "Network: Cabling Issue", "Network: Other",
		"Network: Subnet Mismatch", "Network: Throughput", "Network: Unreachable via IPMI",
		"Network: Unreachable via SSH", "NIC SKU: Count", "NIC SKU: Other", "NIC SKU: Speed",
		"NIC: Management Link Down", "NIC: Other Link Down", "NIC: Prod Link Down", "NIC: RX/TX Errors",
		"Other SKU: Mismatch", "Other: Chassis Issue", "Other: Environmental / Temperature Issue",
		"Other: Hardware Issue", "Other: Performance Testing Failed", "Other: Server Unstable",
		"Other: Underperforming", "Other: User Specified", "Ping: Management Unpingable",
		"Ping: Other Unpingable", "Ping: Prod Unpingable", "Power: Cabling Issue", "Power: Other",
		"Power: Powered Down Unexpectedly", "Power: Won't Power Off", "Power: Won't Power On",
		"PSU: Logicl Fault Detected", "PSU: Other", "PSU: Visual Fault Light", "Raid SKU: Controller Model",
		"Raid SKU: Raid Level", "Raid: Configuration Issue", "Raid: Controller Battery",
		"Raid: Failed Cache Module", "Raid: Other" };
String all = "brakane,_REPARO_ADMIN,deayers,smbarker,antcampbell,chagray,sgritsevicz,dojuhola,trlu,elumactud,dnatter,tosborn,mraganit,conscott,cthang,julmer,dlepak,ramillard,dapardue,roclifford,jlaguio,stspindler,smichaelsen";
String contact = StringUtils.isNotBlank((String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))
? (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)
: "Default to be ticket owner";
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity asset = result.getSingle();

    String tkt = null;
    if (asset.contains(StateConstants.TICKET)) { 
        tkt = asset.get(StateConstants.TICKET);
    } else if (asset.contains(StateConstants.RACKTICKET)) {
        tkt = asset.get(StateConstants.RACKTICKET); 
    }
    pageContext.setAttribute("asset", asset);
    Entity rack = asset.hasSingleChild("rack") ? asset.getSingleChild("rack") : null;
    boolean allowBreakfix = (tkt == null || 
            !TicketIndex.hasTicketType(asset, BuildTickets.TYPE_BREAKFIX));
    boolean allowSearchOps = (tkt == null || 
            !TicketIndex.hasTicketType(asset, BuildTickets.TYPE_SEARCHOPS));
    boolean allowCloudOps = true;
    if (rack != null) {
        allowCloudOps = Validator.isStratusRack(rack.get(StateConstants.OWNER)) &&
            !StateServerUtil.isRackBlacklisted(rack.getName()) &&
            !TicketIndex.hasTicketType(asset, BuildTickets.TYPE_CLOUDOPS);
    } else {
        allowCloudOps = !TicketIndex.hasTicketType(asset, BuildTickets.TYPE_CLOUDOPS);
    }
    Entity phyServer = asset.getSingleChild("phy_server");

    Entity diagnostics = asset.getSingleChild("diagnostics");
    Entity actions = diagnostics.hasSingleChild("possibleActions") ? 
        diagnostics.getSingleChild("possibleActions") : null;
    String lomip = diagnostics.contains("ipmi_ipaddress") ? 
        diagnostics.get("ipmi_ipaddress") : diagnostics.get("bmc_ipaddress");
    String lomuser = diagnostics.contains("ipmi_user") ? 
        diagnostics.get("ipmi_user") : diagnostics.get("bmc_user");
    String faults = diagnostics.contains("faults") ? 
        diagnostics.get("faults") : "";
    String tla = StateServerUtil.getRackTLA(asset.get(StateConstants.RACKID));
    boolean showMaintenance = false;
    // ILCM won't work on cassini or voyager boxes; search ops team handles these.
    if ("CASSINIADMIN".equals(diagnostics.get("action")) ||
        "VOYAGERADMIN".equals(diagnostics.get("action"))) {
        allowCloudOps = false;
    } else if (phyServer != null && 
        (StateConstants.COMPUTETYPE_CASSINI.equals(phyServer.get(StateConstants.COMPUTETYPE)) ||
         StateConstants.COMPUTETYPE_VOYAGER.equals(phyServer.get(StateConstants.COMPUTETYPE)))) {
        allowCloudOps = false;
    }
%>
    <%@include file="helpers/assetheader.jsp"%>
    <br style="clear:both"/>
    <% if ("HEALTHY".equals(diagnostics.get("action"))) { %>
        <div class="span11 alert alert-success" style="margin:4px">This asset appears Healthy.</div>
    <%}else if ("TECHREFRESH".equals(diagnostics.get("action"))) { %>
        <div class="span11 alert alert-error" style="margin:4px"><b>This asset is in the process of tech refresh. No remediation action is recommended.</b></div>
    <% } else if (diagnostics.contains("fault")) { %>
        <div class="span11 alert alert-error" style="margin:4px"><b>Unhealthy Asset:</b> <%=diagnostics.get("fault")%></div>
    <% } %>
    <br style="clear:both"/>
    <div class="span11" style="margin:4px">
    <% if (!"true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
        <b>Reparo Core or Administrator role required for remediation action [<%=diagnostics.get("action")%>]</b>
    <% } else if ("SASRVTICKET".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-openticket" class="btn btn-mini btn-danger" href="#openticket" data-toggle="modal">Open SASRV Ticket</a>
        <a href="#" id="sasrvPop" rel="popover" data-content="The SASRV ticket will be populated with all of the Diagnostic Details and forwarded to the Breakfix team.  SASRV tickets should only be opened for hardware failures." data-original-title="SASRV Ticket"><i class="icon-question-sign"></i></a>
    <% } else if ("RESETASSET".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-resetasset" class="btn btn-mini btn-danger" href="/reparo/remediate/reset/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">Reset Asset</a>
        <a href="#" id="resetPop" rel="popover" data-content="To reset an asset, we first delete the node server if one is assigned, then PXE boot the box to reregister it with IAAS, next we rollback the compute to cleanup ODB and finally create and delete a test compute on the box.  If successful, the asset should come out of this process marked healthy." data-original-title="Reset Asset"><i class="icon-question-sign"></i></a>
    <% } else if ("FIXASSET".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-fixasset" class="btn btn-mini btn-danger" href="/reparo/remediate/fixasset/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">Fix Asset</a>
        <a href="#" id="fixassetPop" rel="popover" data-content="Run through the fix asset flow to do asset automatic remedy and open bf tickets if necessary." data-original-title="Fix Asset"><i class="icon-question-sign"></i></a>
    <% } else if ("RESETESX".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-resetesx" class="btn btn-mini btn-danger" href="/reparo/remediate/resetesx/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">Reset ESX</a>
        <a href="#" id="resetesxPop" rel="popover" data-content="To resetesx an asset, we first delete all the vms, then remove the hypervisor, then PXE boot the box to reregister it with IAAS." data-original-title="Reset ESX"><i class="icon-question-sign"></i></a>
    <% } else if ("POWERCYCLE".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-powercycle" class="btn btn-mini btn-danger" href="/reparo/remediate/powercycle/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">Powercycle Asset</a>
        <a href="#" id="powerPop" rel="popover" data-content="Power cycling uses IPMI to cycle the power on the server.  The LOM must be up for this to succeed." data-original-title="Power Cycle Asset"><i class="icon-question-sign"></i></a>
    <% } else if ("PXERESET".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-pxereset" class="btn btn-mini btn-danger" href="/reparo/remediate/pxereset/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">PXE Boot/Re-register Asset</a>
        <a href="#" id="pxeresetPop" rel="popover" data-content="The PXE Reset is designed to remedy Stratus Model issues in ODB/CMS. The job unregisters the asset with IAAS, then PXE boots the asset and finally creates and deletes a test compute. If successful, the asset should come out of this process marked healthy." data-original-title="PXE Reset"><i class="icon-question-sign"></i></a>
    <% } else if ("MOVESACHECK".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-sacheck" class="btn btn-mini btn-danger" href="/reparo/assets/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>?page=/dashboard/changestatus.jsp">Move Server to SACHECK / Take out Traffic</a>
        <a href="#" id="sacheckPop" rel="popover" data-content="Move the server to SACHECK, thereby disabling traffic and ensuring the node server can be worked on.  Subsequent diagnostics checks will likely indicate a Jira or SASRV ticket is necessary." data-original-title="Move to SACHECK"><i class="icon-question-sign"></i></a>
    <% } else if ("BOOTSTRAPASSET".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-bootstrap" class="btn btn-mini btn-success" onclick="return confirm('The asset will be pxe booted, thereby kicking off the bootstrap flow.');" href="/reparo/remediate/pxeboot/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">Bootstrap Asset</a>
        <a href="#" id="bootstrapPop" rel="popover" data-content="An otherwise healthy asset without a fault domain assigned to the asset is a candidate for bootstrap." data-original-title="Bootstrap Asset"><i class="icon-question-sign"></i></a>
    <% } else if ("REGISTERASSET".equals(diagnostics.get("action"))) { %>
        <a type="button" class="btn btn-mini btn-danger" href="#bootstrapasset" id="ttbootstrapasset" rel="popover" data-trigger="hover" data-toggle="modal">Register Asset </a>
    <% } else if ("REBOOT".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-rebootserver" class="btn btn-mini btn-danger" href="/reparo/remediate/reboot/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">Reboot Server</a>
        <a href="#" id="rebootPop" rel="popover" data-content="Rebooting Server sometimes fixes PING failures" data-original-title="Reboot Server"><i class="icon-question-sign"></i></a>   
    <% } else if ("FIXLOM".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-fixlom" class="btn btn-mini btn-danger" href="/reparo/bootstrap/ilom/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">Fix Lom</a>
        <a href="#" id="fixlomPop" rel="popover" data-content="There is no LOM object in CMS associated with this asset or IAAS has reported an issue using this LOM, but the asset appears to have a functioning LOM in our tests.  This must be fixed before any other remediation or provisioning occurs." data-original-title="Fix LOM"><i class="icon-question-sign"></i></a>   
    <% } else if (false && "MIGRATE".equals(diagnostics.get("action")) && 
        "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) &&
        !"Healthy".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
    	<a type="button" id="btn-migrate" class="btn btn-mini btn-danger" onclick="return confirm('In case of Migrate Asset Failure, you are responsible for talking to the appropriate team specified in the job');" href="/reparo/remediate/faultyesxmigrate/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">Faulty ESX Migrate</a>
        <a href="#" id="migratePop" rel="popover" data-content="Migration is designed to remedy a faulty asset. The job flexes up vm's if they belong to Raptor or CLAW. And then it flexes down all the vm's. If they dont belong to CLAW or Raptor, it just deletes those vm's. Once it is successful, it force deletes the hypervisor." data-original-title="Migrate"><i class="icon-question-sign"></i></a>
    <% } else if (false && "MIGRATELIVE".equals(diagnostics.get("action"))) {
        showMaintenance = true;
    %>
        <b>Auto-remediation not available for LIVE ESX servers. 
        No action should be taken on this server until the fault affects the VMs on this server.  
        Once this server fails (hard), Reparo will automatically migrate the assets off and 
        open a breakfix ticket.</b>
    <% } else if ("TICKETOPEN".equals(diagnostics.get("action"))) { %>
        <b>A ticket 
        <% if (!StringUtils.isBlank(tkt)) { %>
            <a target="_blank" href="<%=(tkt.startsWith("SCTASK") ? (PaasContext.getProperty("snow.portal.uri") +  tkt) : ( SnowClient.isSnowSCTicket(tkt) ? (PaasContext.getProperty("snow.transid.uri") + tkt) : (PaasContext.getProperty("jira.browse.uri") + "/browse/" + tkt)))%>"><i class="icon-tags"></i> <%=tkt%></a>
        <% } %> 
        is already open on this asset.</b>
    <% } else if ("JOBRUNNING".equals(diagnostics.get("action"))) { %>
        <b>The job <a href="/reparo/jobs/details/<%=ServletUtils.urlEncode(diagnostics.get("jobid"))%>"><%=diagnostics.get("jobname")%></a> is currently running on this asset.</b>
    <% } else if ("ONBOARDING".equals(diagnostics.get("action"))) { %>
        <b>The unregistered asset was last updated <%=diagnostics.get("updated")%>.  Until the asset has been idle for <%=PaasContext.getProperty("diagnostics.unregistered.idleDays")%> days, we assume OnBoarding is still being performed.</b>
    <% } else if ("RACKMAINTENANCE".equals(diagnostics.get("action"))) { 
        showMaintenance = true;
    %>
        <b>Auto-remediation unavailable because the Rack is in maintenance.  
        Typically this indicates that some bootstrapping or network operation 
        is in progress.</b>
    <% } else if ("EVALADMIN".equals(diagnostics.get("action"))) { 
        showMaintenance = true;
    %>
        <b>Auto-remediation unavailable for RR-Eval resource group.</b>
    <% } else if ("MOPSADMIN".equals(diagnostics.get("action"))) { 
        showMaintenance = true;
    %>
        <b>Auto-remediation unavailable for secure or non-stratus resource groups.  
        These machines need to be remediated via managed ops.</b>
    <% } else if ("CASSINIADMIN".equals(diagnostics.get("action")) ||
        "HADOOPADMIN".equals(diagnostics.get("action")) ||
        "VOYAGERADMIN".equals(diagnostics.get("action")) ||
        "ZOOMADMIN".equals(diagnostics.get("action")) ||
        "CALADMIN".equals(diagnostics.get("action")) ||
        "OPENSTRATUSADMIN".equals(diagnostics.get("action"))) { 
        showMaintenance = true;
    %>
        <b>Auto-remediation disabled, asset is managed by <%=diagnostics.get("action")%>.</b>
    <% } else if (!"Healthy".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)) &&
        "HEALTHY".equals(diagnostics.get("action"))) { %>
        <a type="button" id="btn-healthyasset" class="btn btn-mini btn-success" href="/reparo/remediate/healthyasset/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">Test and Mark Asset Healthy</a>
    <% } else if (!"HEALTHY".equals(diagnostics.get("action"))) { 
        showMaintenance = true;
    %>
        <b>Auto-remediation not yet enabled for action: <%=diagnostics.get("action")%></b>
    <% } %>
    <br/>
    <% if (phyServer != null && 
        ("CASSINIADMIN".equals(diagnostics.get("action")) ||
         "VOYAGERADMIN".equals(diagnostics.get("action")) ||
         StateConstants.COMPUTETYPE_CASSINI.equals(phyServer.get(StateConstants.COMPUTETYPE)) ||
         StateConstants.COMPUTETYPE_VOYAGER.equals(phyServer.get(StateConstants.COMPUTETYPE))) &&
        ("NORMAL".equals(phyServer.get(StateConstants.ADMINSTATUS)) ||
         "OK".equals(diagnostics.get("netranger")))) {
        allowBreakfix = false;
    %>
        <b>Search boxes must be in SACHECK and out of traffic before ticketing is allowed.</b><br/>
    <% } %>

    <a href="#" id="btn-details">Diagnostics Details &gt;&gt;</a> &nbsp; &nbsp; &nbsp; 
    <% if (actions != null) { %>
        <a href="#" id="btn-actions">Possible Actions&gt;&gt;</a> &nbsp; &nbsp; &nbsp; 
    <% } %>
    <% if (showMaintenance && 
        (allowCloudOps || "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) &&
        "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
        &nbsp; &nbsp; &nbsp;
        <a type="button" class="btn btn-mini btn-warning" href="/reparo/assets/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>?page=/dashboard/changestatus.jsp">Modify Status</a> (Health, Admin, Asset, VM Status)
    <% } %>

    <span style="float:right;margin-right:100px">

<% if (allowBreakfix) { %>
	<a href="#openticket" data-toggle="modal"><i class="icon-tag"></i> Open Ticket</a><br/>
<% } %>

<% if (diagnostics.contains("maintenanceDays")) { %>
        <span class="badge badge-warning"><%=diagnostics.get("maintenanceDays")%></span> Days in Maintenance<br/>
<% } %>
<% if (diagnostics.contains("sacheckDays")) { %>
        <span class="badge badge-warning"><%=diagnostics.get("sacheckDays")%></span> Days in SACHECK<br/>
<% } %>

<% if (diagnostics.contains("jobCount") && diagnostics.getChildren("jobs") != null) { %>
        <a href="/reparo/jobs/<%=ServletUtils.urlEncode(asset.getName())%>"><%=diagnostics.get("jobCount")%> Jobs</a> the past week...<br/>
        <% for (Entity job : diagnostics.getChildren("jobs")) { %>
            <span class="badge"><%=job.get("attempts")%></span> <%=job.getName()%><br/>
        <% } %>
<% } %>
    </span>
    <br/>
    <div class="row-fluid details-container hide">
        <br/>
        <table class="table table-condensed table-bordered">
        <tr class="info"><td>Diagnostic action recommended: 
            <%=diagnostics.get("action")%> for faults
            <%=diagnostics.get("faults")%></td></tr>
        <tr class="warning"><td><pre><%=StringEscapeUtils.escapeHtml(diagnostics.get("details"))%></pre></td></tr>
        </table></br>
    </div>
    <% if (actions != null && actions.getAll() != null) { %>
        <div class="row-fluid actions-container hide">
            <br/>
            <table class="table table-condensed table-bordered">
            <tr class="info"><td colspan=2>
            Based on the status of the asset, the possible actions are listed below and
            are available in the cog pulldown in the asset header.
            </td></tr>
            <% 
            TreeSet<String> sactions = new TreeSet(actions.getAll().keySet());
            for (String action : sactions) {
            %>
                <tr class="warning"><td><b><%=action%></b></td>
                    <td><%=actions.get(action)%></td></tr>
            <% } %>
            </table><br/>
        </div>
    <% } %>
    <table class="table table-condensed"><tbody>
    <tr valign=top><td nowrap><b>Vendor </b>
    <a href="#" id="vendorPop" rel="popover" data-content="Vendor is the manufacturer of the asset." data-original-title="Vendor"><i class="icon-question-sign"></i></a></td>
        <td colspan=2><%=asset.get(StateConstants.MANUFACTURER)%></td></tr>
<% if (phyServer != null && phyServer.contains(StateConstants.COMPUTETYPE)) { %>
    <tr valign=top><td nowrap><b>Compute </b><a href="#" id="computePop" rel="popover" data-content="Compute specifies the reserved resource/compute-type to which the asset belongs." data-original-title="Compute"><i class="icon-question-sign"></i></a></td>
        <td colspan=2><%=StringUtils.defaultString(asset.get(StateConstants.RESERVED_RESOURCE), "No Reserved Resource")%> /
        <%=phyServer.get(StateConstants.COMPUTETYPE)%><br/>
        <% if (PaasContext.getProperty("computetype." + phyServer.get("computetype") + ".name") != null) { %>
            <i class="icon-user"></i> <a target=_blank href="<%=PaasContext.getProperty("computetype." + phyServer.get("computetype") + ".website")%>"><%=PaasContext.getProperty("computetype." + phyServer.get("computetype") + ".name")%></a> &nbsp;
            <i class="icon-envelope"></i> <%=ServletUtils.formatEmail(PaasContext.getProperty("computetype." + phyServer.get("computetype") + ".email"))%>
        <% } %>
    </td></tr>
<% } else { %>
    <tr valign=top><td nowrap><b>Resource </b><a href="#" id="resourcePop" rel="popover" data-content="Resource specifies the reserved resource to which the asset belongs." data-original-title="Resource"><i class="icon-question-sign"></i></a></td>
        <td colspan=2><%=StringUtils.defaultString(asset.get(StateConstants.RESERVED_RESOURCE))%></td></tr>
<% } %>
<% if (diagnostics.contains("vmcount")) { %>
    <tr valign=top><td nowrap><b>VMs</b></td>
        <td colspan=2><%=diagnostics.get("vmcount")%> provisioned</td></tr>
<% } %>
<% if (diagnostics.contains("ping")) { %>
    <tr valign=top><td nowrap><b>Ping </b><a href="#" id="pingPop" rel="popover" data-content="Ping check verifies if the IP is reachable." data-original-title="Ping"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("ping"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td>IP: <%=diagnostics.get("ping_ip")%>
        </td></tr>
<% } %>
<% if (diagnostics.contains("model")) { %>
    <tr valign=top><td nowrap><b>Stratus Model </b><a href="#" id="modelPop" rel="popover" data-content="Stratus Model check specifies if the asset is compatible with the ODB/CMS model by verifying if it has valid used capacity, LOMIP, node server, fqdn and fault domain." data-original-title="Stratus Model"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("model"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) && !"JOBRUNNING".equals(diagnostics.get("action")) && diagnostics.contains("lom_dangling")) { %>                
                <small>[ 
                <a target=_blank href="<%=PaasContext.getProperty("odb.rest.uri")%>/search.do?query=<%=diagnostics.get("dangling_lom_pingable")%>">ODB Browser</a> 
                <a target=_blank href="<%=PaasContext.getProperty("cms.search.uri")%>/search?query=<%=diagnostics.get("dangling_lom_pingable")%>">CMS Browser</a> 
                ]</small>
                <br/>
            <% } %>
            
            <%=StringUtils.defaultString(diagnostics.get("model_failure"))%>
            <% if (diagnostics.contains("model_failure") &&
                diagnostics.contains("minios_failure")) { %>
                This failure issue is likely an expected outcome of the server
                not booting into MiniOS and register itself correctly (see MiniOS below).
            <% } else if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) && 
                diagnostics.contains("lom_notfound")) { %>
                <a class="btn btn-danger btn-mini" href="/reparo/bootstrap/ilom/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>")%>Fix Lom</a>
            <% } %>
        </td></tr>
<% } %>
<% if (diagnostics.contains("bmc")) { %>
    <tr valign=top><td nowrap><b>BMC </b><a href="#" id="bmcPop" rel="popover" data-content="BMC check specifies the status of the server by connecting through BMC IP." data-original-title="BMC"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("bmc"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td style="max-width:700px;word-wrap:break-word">
            <% if (!diagnostics.contains("bmc_ipaddress")) { %>
                IP: No LOM IP found via DHCP. Asset not PXE booted or not a Stratus rack.<br/>
            <% } else { %>
                IP: <a target=_blank href="https://<%=diagnostics.get("bmc_ipaddress")%>"><%=diagnostics.get("bmc_ipaddress")%></a>, 
                <% if (!StringUtils.isBlank(diagnostics.get("bmc_ipalternate"))) { %>
                    Alternate: <a target=_blank href="https://<%=diagnostics.get("bmc_ipalternate")%>"><%=diagnostics.get("bmc_ipalternate")%></a>, 
                <% } %>
                <a target=_blank href="/reparo/smartProxyApi/dhcp/search/lomip/<%=asset.get(StateConstants.RACKID)%>/<%=asset.get(StateConstants.MAC)%>?output=json">dhcp ilom ip</a>
                ,
                pingable: <%=diagnostics.get("bmc_ping")%>,
                listening (port 22): <%=diagnostics.get("bmc_listening")%>,
                <% if (!StringUtils.isBlank(diagnostics.get("bmc_user"))) { %>
                    user: <%=diagnostics.get("bmc_user")%>,
                <% } %>
                status: <%=diagnostics.get("bmc_status")%><br/>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("bmc_users"))) { %>
                ILOM users: <%=diagnostics.get("bmc_users")%><br/>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("lom_description"))) { %>
                <%=diagnostics.get("lom_description")%><br/>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("bmc_reset"))) { %>
                <%=diagnostics.get("bmc_reset")%><br/>
            <% } %>
            
        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) &&
            (!StringUtils.isBlank(diagnostics.get("bmc_ipaddress")) && 
             !StringUtils.isBlank(diagnostics.get("bmc_ipalternate")) && 
             !diagnostics.get("bmc_ipaddress").equals(diagnostics.get("bmc_ipalternate"))) ||
            (!StringUtils.isBlank(diagnostics.get("ipmi_ipaddress")) && 
             !StringUtils.isBlank(diagnostics.get("bmc_ipalternate")) && 
             !diagnostics.get("ipmi_ipaddress").equals(diagnostics.get("bmc_ipalternate")))) { %>
                <a class="btn btn-danger btn-mini" href="/reparo/bootstrap/ilom/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>")%>Fix Lom</a>
        <% } %>
        </td></tr>
<% } %>
<% if (diagnostics.contains("network_status")) { %>
    <tr valign=top><td nowrap><b>Network </b><a href="#" id="networkPop" rel="popover" data-content="Network Check validates the correctness of assets subnet vlan and other possible network aspects." data-original-title="NETWORK"><i class="icon-question-sign"></i></a></td><td>
	<%pageContext.setAttribute("diagnostic", diagnostics.get("network_status"));%>
    <%@include file="helpers/diagnosticstatus.jsp"%>
    </td><td style="max-width:700px;word-wrap:break-word">
    <% if (!StringUtils.isBlank(diagnostics.get("vlan_status"))) { %>
                <%=diagnostics.get("vlan_status")%><br/>
    <% } %>
    <% if (!StringUtils.isBlank(diagnostics.get("subnet_status"))) { %>
                <%=diagnostics.get("subnet_status")%><br/>
    <% } %>
    <% if (!StringUtils.isBlank(diagnostics.get("nodeserver_status"))) { %>
                <%=diagnostics.get("nodeserver_status")%><br/>
    <% } %>
    
<% } %>
<% if (diagnostics.contains("ipmi")) { %>
    <tr valign=top><td nowrap><b>IPMI </b><a href="#" id="ipmiPop" rel="popover" data-content="IPMI check specifies the status of the server by connecting through LOM IP (Checks status of chassis, fans, processor and power supply)." data-original-title="IPMI"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("ipmi"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td style="max-width:700px;word-wrap:break-word">
            IP: <a target=_blank href="https://<%=diagnostics.get("ipmi_ipaddress")%>"><%=diagnostics.get("ipmi_ipaddress")%></a>, 
            <% if (!StringUtils.isBlank(diagnostics.get("ipmi_user"))) { %>
                user: <%=diagnostics.get("ipmi_user")%>
            <% } %>
            <br/>
            <% if (!diagnostics.contains("bmc") &&
                !StringUtils.isBlank(diagnostics.get("bmc_users"))) { %>
                ILOM users: <%=diagnostics.get("bmc_users")%><br/>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("lom_description"))) { %>
                <%=diagnostics.get("lom_description")%><br/>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("ipmi_firmware"))) { %>
                <%=diagnostics.get("ipmi_firmware")%><br/>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("ipmi_failure"))) { %>
                <%=diagnostics.get("ipmi_failure")%><br/>
                <% if (diagnostics.contains("bmc")) { %>
                    Falling back to BMC tools for alternate IPMI checking.<br/>
                <% } %>
            <% } %>
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) &&
                !StringUtils.isBlank(diagnostics.get("ipmi_ipaddress")) && 
                !StringUtils.isBlank(diagnostics.get("bmc_ipalternate")) && 
                !diagnostics.get("ipmi_ipaddress").equals(diagnostics.get("bmc_ipalternate"))) { %>
                    <a class="btn btn-danger btn-mini" href="/reparo/bootstrap/ilom/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>")%>Fix Lom</a>
            <% } %>
            <% if (diagnostics.getChildren("ipmi") != null) { %>
                <a href="#" id="ipmi-details"><span style="background:#faa732"></span> IPMI Details &gt;&gt;</a><br/>
                <div class="row-fluid ipmi-container hide">
                <table border=0 cellpadding="2" cellspacing="0">
                <tr><td><b>Sensor</b></td><td><b>Status</b></td><td><b>Reading</b></td></tr>
                <% for (Entity ipmi : diagnostics.getChildren("ipmi")) { %>
                    <tr><td><%=ipmi.getName()%></td><td>
                    <% if ("Ok".equalsIgnoreCase(ipmi.get("status"))) { %>
                        <span class="alert-success">Ok</span>
                    <% } else { %>
                        <span class="alert-error"><%=ipmi.get("status")%></span>
                    <% } %>
                    </td><td><%=StringUtils.defaultString(ipmi.get("reading"))%></td></tr>
                <% } %>
                </table></div>
            <% } %>
        </td></tr>
<% } %>
<% if (!StringUtils.isBlank(lomip)) { %>
    <tr valign=top><td nowrap><b>Console Logs </b><a href="#" id="consolelogsPop" rel="popover" data-content="Connects to the console logging service and stores a 30 minutes log in installsvc, when Start Logging button is clicked." data-original-title="Console Logs"><i class="icon-question-sign"></i></a></td><td colspan=2>
        <a class="btn btn-mini" onClick="return enableLogging();">Start Logging</a> <small>(log for 30 minutes)</small>
        &nbsp; &nbsp; &nbsp;
        <a class="btn btn-mini" href="ssh://<%=lomuser%>@<%=lomip%>">SSH to LOM</a> &nbsp; &nbsp;
        <a target=_blank href="http://installsvc.vip.<%=tla%>.ebay.com/logs/consolelogs-<%=asset.get("serial")%>">Saved Logs</a><br/>
        </td></tr>
<% } %>
<% if (diagnostics.contains("minios")) { %>
    <tr valign=top><td nowrap><b>MiniOS </b><a href="#" id="miniosPop" rel="popover" data-content="MiniOS is a basic OS kernel program that runs as soon as the asset is powered on during PXE boot process." data-original-title="MiniOS"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("minios"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td>
            <% if (!StringUtils.isBlank(diagnostics.get("bmc_ethmacip"))) { %>
                Ethmac IP: <%=diagnostics.get("bmc_ethmacip")%><br/>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("minios_retries"))) { %>
                Bootstrap Attempts: <%=diagnostics.get("minios_retries")%><br/>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("minios_log"))) { %>
                Logs: <a target=_blank href="<%=diagnostics.get("minios_log")%>"><%=diagnostics.get("minios_log")%></a><br/>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("minios_iaasjobid"))) { %>
            	<% if (Validator.isReparoJob(diagnostics.get("minios_iaasjobid"))) {  %>
            		Job: <a target=_blank href="/reparo/jobs/details/<%=diagnostics.get("minios_iaasjobid")%>?respformat=xml"><%=diagnostics.get("minios_iaasjobid")%></a><br/>
            	<% } else { %>
                Job: <a target=_blank href="<%=PaasContext.getProperty("iaas.uri")%>job/<%=diagnostics.get("minios_iaasjobid")%>?respformat=xml"><%=diagnostics.get("minios_iaasjobid")%></a><br/>
                <% } %>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("minios_failure"))) { %>
                <%=diagnostics.get("minios_failure")%><br/>
            <% } %>
        </td></tr>
<% } %>

<% if (diagnostics.contains("vcenter")) { %>
    <tr valign=top><td nowrap><b>Vcenter</b></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("vcenter"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td>
            <% if (!StringUtils.isBlank(diagnostics.get("vcenter_url"))) { 
                if ("DOWN".equals(diagnostics.get("vcenter"))) { %>
                    This asset is not connected to the Vcenter. Please connect manually.</br>                
            	<% } %>
            	
                 <% if (!StringUtils.isBlank(diagnostics.get("vcenter_manager"))) { %>
                     Manager: <%=diagnostics.get("vcenter_url")%> 
               		  <% if ("DOWN".equalsIgnoreCase(diagnostics.get("vcenter_manager"))) { %>
                         <span class="alert-error"><i class="icon-thumbs-down"></i> down</span>
                      <% } else { %>
                         <span class="alert-success"><i class="icon-thumbs-up"></i> ok</span>
                      <% } %>
                 <% } %>
                 <br/>
            <% } else { %>
                Manager: No Vcenter manager configured.<br/>
            <% } %>
            <% if (diagnostics.contains("vcenter_failure")) { %>
                <%=StringUtils.defaultString(diagnostics.get("vcenter_failure"))%><br/>
            <% } %>
            <% if (diagnostics.contains("vcenter_info")) { %>
                <%=StringUtils.defaultString(diagnostics.get("vcenter_info"))%><br/>
            <% } %>
        </td></tr>
<% } %>
<% if (diagnostics.contains("health")) { %>
    <tr valign=top><td nowrap><b>Provision Health </b><a href="#" id="healthPop" rel="popover" data-content="Checks if there are any provisioning errors and displays the error message if any." data-original-title="Health"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("health"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td><%=StringEscapeUtils.escapeHtml(StringUtils.defaultString(diagnostics.get("health_failure")))%></td></tr>
<% } %>
<% if (false) { %>
    <tr valign=top><td nowrap><b>NetRanger </b><a href="#" id="netrangerPop" rel="popover" data-content="Net Ranger sets a particular traffic threshold and verifies if the asset is serving traffic within the range." data-original-title="Net Ranger"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("netranger"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td>
            <%=StringUtils.defaultString(diagnostics.get("netranger_status"))%><br/>
            <% if (!StringUtils.isBlank(diagnostics.get("netranger_response"))) { %>
                <%=diagnostics.get("netranger_response")%><br/>
            <% } %>
            <% 
            int i = 1;
            while (!StringUtils.isBlank(diagnostics.get("netranger_url" + i))) {
                out.write(diagnostics.get("netranger_url" + i));
                out.write("<br/>");
                i++;
            } 
            %>
        </td></tr>
<% } %>
<% if (phyServer != null) { %>
    <tr valign=top><td nowrap><b>Server </b><a href="#" id="serverPop" rel="popover" data-content="Checks if SSH into server is successful and the disk usage < 95%." data-original-title="Server"><i class="icon-question-sign"></i></a></td><td>
    <% if (diagnostics.contains("server")) { %>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("server"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td>
            <% if (!StringUtils.isBlank(diagnostics.get("disk_cleanup"))) { %>
                <%=diagnostics.get("disk_cleanup")%><br/>
            <% } %>
            <% if (!StringUtils.isBlank(diagnostics.get("disk_failure"))) { %>
                <%=diagnostics.get("disk_failure")%>
            <% } else { 
             %>
             <table class="table table-striped table-condensed">
                <tr><td>Uptime</td>
                    <td><span class='alert-success'><i class='icon-thumbs-up'></i></span></td>
                    <td><%=diagnostics.get("uptime")%></td></tr>
                <% if (diagnostics.contains("raid")) { %>
                    <tr><td>RAID</td><td>
                        <% if ("DOWN".equals(diagnostics.get("raid"))) { %>
                            <span class='alert-error'><i class='icon-thumbs-down'></i></span>
                        <% } else if ("WARNING".equals(diagnostics.get("raid"))) { %>
                            <span class='alert-info'><i class='icon-hand-right'></i></span>
                        <% } else { %>
                            <span class='alert-success'><i class='icon-thumbs-up'></i></span>
                        <% } %>
                    </td><td><%=diagnostics.get("raid_response")%></td></tr>
                <% } %>
                <%
            	Entity diskusage = diagnostics.getSingleChild("diskusage");
            	if (diskusage != null) {
              		Set<String> keys = diskusage.getKeys();
                	TreeSet<String> sorted = new TreeSet<String>(keys);
	            	for (String key : sorted) {
            	%>
                	<tr><td colspan=2><%=key%></td><td>Used <%=diskusage.get(key)%></td></tr>
             	   <% } %>
             <% } %>
             </table>
            <% } %>
    <% } else if(false) { %>
        <%pageContext.setAttribute("diagnostic", "WARNING");%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td>Unable to login to server.
    <% } %>
        </td></tr>
<% } %>
<% if (diagnostics.contains("services")) { %>
    <tr valign=top><td nowrap><b>Service/Agent </b><a href="#" id="servicePop" rel="popover" data-content="Service/Agent specifies if the agent installed on the asset is up and displays the details such as OS profile, app running on it." data-original-title="Service/Agent"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("services"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td>
            <%
            List<Entity> services = diagnostics.getChildren("services");
            if (services != null && services.size() > 0) {
            %>
                <table class="table table-striped table-condensed"><thead>
                <tr><th>IP</th><th></th>
                    <th>OS Profile</th><th>App</th><th>Arch</th>
                    <th>Status</th><th>Ping</th><th>Agent</th><th>Service</th><th>Usage</th></tr>
                </thead><tbody>
            <%
                for (Entity server : services) {
                    String astatus = server.get(StateConstants.AGENTSTATUS);
                    String sstatus = server.get(StateConstants.SERVICESTATUS);
            %>
                    <tr valign=top><td><a href="/reparo/servers/<%=server.getName()%>?assetid=<%=asset.getName()%>&rackid=<%=asset.get(StateConstants.RACKID)%>"><%=server.getName()%></a></td>
                    <td>
                    <% if ("vm".equalsIgnoreCase(server.get(StateConstants.TYPE))) { 
                        pageContext.setAttribute("vmentity", server);
                    %>
                        <div class="navcog"><%@include file="helpers/vmcog.jsp"%></div>
                    <% } %>
                    <td><%=StringUtils.defaultString(server.get(StateConstants.OSPROFILE))%></td>
                    <td>
                    <% if (server.contains(StateConstants.INSTANCE_ID)) { %>
                        <a href="/reparo/serviceInstances/details/<%=server.get(StateConstants.INSTANCE_ID)%>"><%=server.get(StateConstants.APPSERVICE)%></a>
                    <% } else { %>
                        <% if ("live".equalsIgnoreCase(server.get(StateConstants.ASSETSTATUS))) { %>
                            <span class="label label-success">live</span>
                        <% } else { %>
                            <span class="label label-warning"><%=server.get(StateConstants.ASSETSTATUS)%></span>
                        <% } %>
                    <% } %>
                    </td>
                    <td><%=StringUtils.defaultString(server.get(StateConstants.ARCHITECTURE))%></td>
                    <td>
                        <% if ("NORMAL".equals(server.get(StateConstants.ADMINSTATUS))) { %>
                            <span class="alert-success">NORMAL</span>
                        <% } else { %>
                            <span class="alert-error"><%=server.get(StateConstants.ADMINSTATUS)%></span>
                        <% } %>
                    </td>
                    <td>
                    <% if (!server.contains(StateConstants.PINGSTATUS)) { %>
                        <span class='alert-info'><i class='icon-question-sign'></i></span>
                    <% } else if ("false".equals(server.get(StateConstants.PINGSTATUS))) { %>
                        <span class='alert-error'><i class='icon-thumbs-down'></i></span>
                    <% } else { %>
                        <span class='alert-success'><i class='icon-thumbs-up'></i></span>
                    <% } %>
                    </td>
                    <td><a target=_blank href="<%=server.get("agent_status_uri")%>">
                    <% if ("false".equals(astatus) || "DOWN".equals(astatus)) { %>
                        <span class='alert-error'><i class='icon-thumbs-down'></i></span>
                    <% } else if (StringUtils.isBlank(astatus) || "WARNING".equals(astatus)) { %>
                        <span class='alert-info'><i class='icon-hand-right'></i></span>
                    <% } else { %>
                        <span class='alert-success'><i class='icon-thumbs-up'></i></span>
                    <% } %>
                    </a>
                    <% if (server.contains("agent_status_version")) { %>
                        <small>V <%=server.get("agent_status_version")%></small>
                    <% } %>
                    </td>
                    <td><a target=_blank href="<%=server.get("service_status_uri")%>">
                    <% if ("false".equals(sstatus) || "DOWN".equals(sstatus)) { %>
                        <span class='alert-error'><i class='icon-thumbs-down'></i></span>
                    <% } else if (StringUtils.isBlank(sstatus) || "WARNING".equals(sstatus)) { %>
                        <span class='alert-info'><i class='icon-question-sign'></i></span>
                    <% } else { %>
                        <span class='alert-success'><i class='icon-thumbs-up'></i></span>
                    <% } %>
                    </a></td>
                    <td>
                    	<% if (!server.contains(StateConstants.SHERLOCK_CPU_STATUS) && !server.contains(StateConstants.SHERLOCK_MEMORY_STATUS) && !server.contains(StateConstants.SHERLOCK_DISK_STATUS)) { %>
                    	N/A
                    	<% } %>
                    	<% if (server.contains(StateConstants.SHERLOCK_CPU_STATUS)) { %>
                    		CPU : <%=server.get(StateConstants.SHERLOCK_CPU_STATUS) %>%</br>
                    	<% } %>
                    	
                    	<% if (server.contains(StateConstants.SHERLOCK_MEMORY_STATUS)) { %>
                    		Memory : <%=ConverterUtils.readableSize(Long.valueOf(server.get(StateConstants.SHERLOCK_MEMORY_STATUS)), true) %></br>
                    	<% } %>
                    	<% if (server.contains(StateConstants.SHERLOCK_DISK_STATUS)) { %>
                    		Disk : <%=server.get(StateConstants.SHERLOCK_DISK_STATUS) %>%</br>
                    	<% } %>
                    </td>
                    </tr>
            <%
                }
            %>
                </tbody></table>
            <%
            }
            %>
        </td></tr>
<% } %>

<% if (false) { %>
    <tr valign=top><td nowrap><b>Puppet Facts </b><a href="#" id="puppetPop" rel="popover" data-content="Checks if the puppet service is installed on the server and is running fine." data-original-title="Puppet Facts"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("puppet"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td>
            <% if (diagnostics.contains("puppet_failure")) { %> 
            	<%=diagnostics.get("puppet_failure")%><br/>
            <% } %>

            <% 
            if (diagnostics.hasSingleChild("puppet_report") &&
                diagnostics.hasSingleChild("facter_report")) { 
                Entity puppet = diagnostics.getSingleChild("puppet_report");
                Entity facter = diagnostics.getSingleChild("facter_report");
            %>
                <table class="table table-striped table-condensed" >

                <% if (puppet.contains("facter_memory")) { %>
                    <tr><td>Memory</td><td>
                    <% if ("true".equals(puppet.get("memory_ok"))) { %>
                        <span class='alert-success'><i class='icon-thumbs-up'></i></span>
                    <% } else { %>
                        <span class='alert-error'><i class='icon-thumbs-down'></i></span>
                    <% } %>
                    </td><td><%=puppet.get("facter_memory")%> (actual) vs 
                        <%=puppet.get("expected_memory")%> (expected)</td></tr>
                <% } %>

                <% if (puppet.contains("facter_bootvol") ||
                    puppet.contains("facter_ebayvol")) { %>
                    <tr><td>Disk</td><td>
                    <% if ("true".equals(puppet.get("disk_ok"))) { %>
                        <span class='alert-success'><i class='icon-thumbs-up'></i></span>
                    <% } else { %>
                        <span class='alert-error'><i class='icon-thumbs-down'></i></span>
                    <% } %>
                    </td><td>
                        <% if (puppet.contains("facter_bootvol")) { %>
                            Boot Volumn <%=puppet.get("facter_bootvol")%> &nbsp; &nbsp;
                        <% } %>
                        <% if (puppet.contains("facter_ebayvol")) { %>
                            Ebay Volumn <%=puppet.get("facter_ebayvol")%>
                        <% } %>
                    </td></tr>
                <% } %>

                <% if (puppet.contains("facter_raid")) { %>
                    <tr><td>Raid</td><td>
                    <% if ("true".equals(puppet.get("raid_ok"))) { %>
                        <span class='alert-success'><i class='icon-thumbs-up'></i></span>
                    <% } else { %>
                        <span class='alert-error'><i class='icon-thumbs-down'></i></span>
                    <% } %>
                    </td><td><%=puppet.get("facter_raid")%></td></tr>
                <% } %>
                </table>
                <a href="#" id="puppet-details"><span style="background:#faa732"></span> Facter Details &gt;&gt;</a><br/>
                <div class="row-fluid puppet-container hide">
                    <table class="table table-striped table-condensed"><thead>
                    <tr valign=top><th>Property</th><th>Value</th></tr></thead><tbody>
                    <%
	                Set<String> keys = facter.getKeys();
                    TreeSet<String> sorted = new TreeSet<String>(keys);
	                for (String key : sorted) {
	                %>
	                    <tr valign=top><td><%=key%>
                        <td style="word-wrap:break-word;max-width:400px;"><%=facter.get(key)%></td></tr>
	                <% } %>
                    </tbody></table></div>
            <% } %>
        </td></tr>
<% } %>
<% if (diagnostics.contains("sku_report")) { %>
	<tr valign=top><td nowrap><b>SKU Validation </b><a href="#" id="skuPop" rel="popover" data-content="SKU Validation verifies if the SKU details (such as processor and raid configurations) of the asset matches with SKU information in ODB/CMS." data-original-title="SKU Validation"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("sku_report"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td>
            <% if (!StringUtils.isBlank(diagnostics.get("sku_report_fault"))) { %>
                <%=diagnostics.get("sku_report_fault")%>
                &nbsp; &nbsp;
            <% } %>
            <a href="/reparo/sku/validate/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>">SKU Report</a>
        </td></tr>
<% } %>
<% if (diagnostics.contains("c3_health_diagnostics")) { %>
    <tr valign=top><td nowrap><b>C3 Health Diagnostics </b><a href="#" id="healthPop" rel="popover" data-content="Gets hypervisor health status via Phantom." data-original-title="C3 Health Diagnostics"><i class="icon-question-sign"></i></a></td><td>
        <%pageContext.setAttribute("diagnostic", diagnostics.get("c3_health_diagnostics"));%>
        <%@include file="helpers/diagnosticstatus.jsp"%>
        </td><td><% if (diagnostics.contains("c3_diagnostics") && !StringUtils.isBlank(diagnostics.get("c3_diagnostics"))) { %>
                <%=diagnostics.get("c3_diagnostics")%>
                &nbsp; &nbsp;
            <% } %></td></tr>
<% } %>
    </tbody></table>   
    <% if (diagnostics.contains("_diagnosticTimeTaken")) { %>
        <span style="float:right">Load Time: <%=diagnostics.get("_diagnosticTimeTaken")%></span>
    <% } %>	
    </div>
    
    <div class="modal fade hide" id="bootstrapasset">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Register Asset</h3>
        </div>
        <div class="modal-body">
        We will re-run the MiniOS payload through the register asset flow.  
        This action should have no impact on an existing node server.<br/>
        <form id="ba-form" method="POST" >
        
        <h5>Reserved Resource:
        <%= asset.get(StateConstants.RESERVED_RESOURCE) == null ? "RR label not found" : asset.get(StateConstants.RESERVED_RESOURCE) %>
        
        <h5>Resource Capability:
        <%= asset.get(StateConstants.CLASS_OF_SERVICE) == null ? "COS not found" : asset.get(StateConstants.CLASS_OF_SERVICE) %> 
        
        <label>
       		<input type="checkbox" name="movetoironic" value="true">&nbsp; <b> Register To Ironic</b>
        </label>
        </h5>
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="bootstrapAsset()">Register</a>
        </div>
    </div>
    
    <div class="modal fade hide" id="openticket">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Open Ticket</h3>
        </div>
        <div class="modal-body modal-body-auto">
        <% 
        String tfault = diagnostics.get("fault");
        if (StringUtils.isBlank(tfault)) {
            tfault = "Asset appears healthy"; 
        }
        String taction = diagnostics.get("action");
        if (diagnostics.contains("vmcount") && !"0".equals(diagnostics.get("vmcount"))) {
        %>
            <font color="#990033"><b>WARNING!
                Server contains <%=diagnostics.get("vmcount")%> VMs, MIGRATE BEFORE SASRV ticketing!<br/>
            </b></font>
        <% 
        }

        if (!StringUtils.isBlank(taction) &&
            !"SASRVTICKET".equals(taction) &&
            !"SEARCHTICKET".equals(taction) &&
            !"JIRATICKET".equals(taction) &&
            !"HADOOPTICKET".equals(taction) &&
            !taction.endsWith("ADMIN")) {
        %>
            <font color="#990033" size="3"><b>
            <% if (asset.contains("ticket")) { %>
                 Ticket <%=asset.get("ticket")%> is already Open!<br/>
            <% } %> 
            Please note:</b></br></font>
	        <font color="#990033" size="1">
	        Cold Breakfix:</br>
			  <li>Server is already down or breakfix is OK to take down server for diagnostics and repair</br>
			  <li>This may cause data loss re-image or hard drive logical disk repair may happen</br>
			  <li>Admin Status in Normal or HV has VMs unmigrated are not allowed to open breakfix</br>
			Live Breakfix:</br>
			  <li>Server still on traffic but hot swappable component(PSU/HDD/FAN) is requested to be hot-swapped</br>
			  <li>Server still on traffic with some part failed and want breakfix to schedule downtime with you</br>
			  <li>Server still has unmigrated VMs and you would like to open breakfix without migrating</li></br>
	        </font><br/>
        <% } %>
        <form id="ticket-form" method="post" enctype="multipart/form-data">
        <select onchange='changesubtypeoption();' id="ticket-type" name="tickettype">
             <option value="<%=BuildTickets.TYPE_BREAKFIX%>" >Cold Breakfix</option>
             <option value="<%=BuildTickets.TYPE_LIVEBREAKFIX%>" selected>Live Breakfix</option>
        </select>
        <input id="ticket-rackid" type="hidden" name="rackid" value="<%=asset.get(StateConstants.RACKID)%>">
        <input id="ticket-assetid" type="hidden" name="assetid" value="<%=asset.getName()%>">
        <input id="ticket-assettag" type="hidden" name="assettag" value="<%=asset.get(StateConstants.TAG)%>">
        <input id="ticket-faults" type="hidden" name="faults" value="<%=faults%>">
        <input id="ticket-rresource" type="hidden" name="rresource" value="<%=StringUtils.defaultString(asset.get(StateConstants.RESERVED_RESOURCE), "")%>">
        <% if (phyServer != null) { %>
            <input id="ticket-serverfqdn" type="hidden" name="serverfqdn" value="<%=phyServer.getName()%>">
            <input id="ticket-fqdn" type="hidden" name="fqdn" value="<%=phyServer.get("fqdn") %>">
        <% } %>
        <input id="ticket-cos" type="hidden" name="cos" value="<%=asset.get("classOfService")%>">
        <select id="ticket-subtype">
            <option value="DiskHotfix">Disk hot-fix</option>
		    <option value="FanHotfix">Fan hot-fix</option>
		    <option value="LOMHotfix">LOM hot-fix</option>
		    <option value="PSUHotfix">PSU hot-fix</option>
		    <option selected value="PreserveData">Preserve data only</option>
        </select><br/>
        <select id="ticket-category">
            <% for (String c : categoryList) {  %>
            	<option value="<%=c%>"><%=c%></option>
			<% } %>
		    <option selected value="Unknown">Unknown</option>
        </select>
        <select id="ticket-priority">	
	        <option <% if ("Low".equals(diagnostics.get("priority"))) { out.write("selected"); } %>>Low</option>			
	        <option <% if ("Standard".equals(diagnostics.get("priority"))) { out.write("selected"); } %>>Standard</option>			
	        <option <% if ("High".equals(diagnostics.get("priority"))) { out.write("selected"); } %>>High</option>			
	        <option <% if ("Urgent".equals(diagnostics.get("priority"))) { out.write("selected"); } %>>Urgent</option>			
	    </select><br/>
        <b>Title</b><br/>
        <input id="ticket-title" type="text" class="input-xxlarge" name="title" value="<%=tfault%>"><br/>
        
        <b>Issue Detailed Description:</b><br/>
        <font color="#990033" size="1">(Please include all relevant logs/details that can help breakfix understand/identify your issue)<br/></font>
        <textarea id="ticket-desc" rows="6" class="field span12"><%=diagnostics.get("details")%></textarea>
        <b>CC Users</b><br/>
        <input id="ticket-notify" type="text" class="input-xxlarge" name="cc" value=""><br/>
        
        <% if (phyServer != null && "NORMAL".equals(phyServer.get(StateConstants.ADMINSTATUS))) { %>
            <label class="checkbox inline">
              <input type="checkbox" name="serversacheck" id="serversacheck" checked> Move Server to SACHECK
            </label></br>
        <% } %>
        
        <% if ("HEALTHY".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
        <label class="checkbox inline">
              <input type="checkbox" name="assethealth" id="assetmaintenance"> Move server to Maintenance
        </label>
        <% } %>
        <% if (phyServer != null && StringUtils.containsIgnoreCase(all, contact)) { %>
        <label class="checkbox inline">
              <input type="checkbox" name="ignorevmcheck" id="ignorevmcheck"> Ignore VM Check
        </label>
        <% } %>
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="createTicket()">Create Ticket</a>
        </div>
    </div>
    <script type="text/javascript">
    function changesubtypeoption() {
		if($('#ticket-type').val() == '<%=BuildTickets.TYPE_LIVEBREAKFIX%>') {
			$('#ticket-subtype')
		    .find('option')
		    .remove()
		    .end()
		    .append('<option value="DiskHotfix">Disk hot-fix</option>')
		    .append('<option value="FanHotfix">Fan hot-fix</option>')
		    .append('<option value="LOMHotfix">LOM hot-fix</option>')
		    .append('<option value="PSUHotfix">PSU hot-fix</option>')
		    .append('<option value="PreserveData">Preserve data only</option>')
		    .val('PreserveData').show();
		}else{
			$('#ticket-subtype')
		    .find('option')
		    .remove()
		    .end()
		    .append('<option value="Provision">Provisioning</option>')
		    .append('<option value="PostProvision">Post-provisioning</option>')
		    .append('<option value="WarmCache">Warm cache</option>')
		    .append('<option value="Validation">Validation</option>')
		    .append('<option value="Performance">Performance</option>')
		    .val('Validation').hide();	
		}		
		return true;
	}
        function updateCB(ss, method) {
            if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
                handleSuccess(ss.JSON.status.message);
            }
        }
        function enableLogging() {
            handleSuccess("Enabling logging on asset, please wait one moment...");
            SS.call("assets/consoleLogging/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>?output=json",
                {   'lomip': '<%=lomip%>' },
                updateCB);
            return false;
        }
        
        function bootstrapAsset() {
            $('#bootstrapasset').modal('hide');
            handleSuccess("Initiating asset bootstrap, please wait one moment...");
            $('body').addClass('loading');
            var url = "/reparo/bootstrap/registerasset/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(asset.getName())%>";
            $("#ba-form").attr("action", url);
            $("#ba-form").attr("type", "POST");
            $("#ba-form").submit();
        }
       
        function createTicket() {
            $('#openticket').modal('hide'); 
            $("#btn-openticket").hide();
            handleSuccess("Opening ticket, please wait one moment...");
            SS.call("tickets/create",
                {   'type': $('#ticket-type').val(),
                    'rackid': $('#ticket-rackid').val(),
                    'assetid': $('#ticket-assetid').val(),
                    'assettag': $('#ticket-assettag').val(),
                    'fqdn': $('#ticket-fqdn').val(),
                    'nodeserverip': $('#ticket-serverfqdn').val(),
                    'subtype': $('#ticket-subtype').length ? $('#ticket-subtype option:selected').val() : "PreserveData",
                    'category': $('#ticket-category').length ? $('#ticket-category option:selected').val() : "Unknown",
                    'priority': $('#ticket-priority').val(),
                    'faults': $('#ticket-faults').val(),
                    'cos': $('#ticket-cos').val(),
                    'rresource': $('#ticket-rresource').val(),
                    'title': $('#ticket-title').val(),
                    'notify': $('#ticket-notify').val(),
                    'parentTicketId': $('#ticket-parentid').val(),
                    'movetosacheck' : $('#serversacheck').attr('checked'),
                    'movetomaintenance' : $('#assetmaintenance').attr('checked'),
                    'ignorevmcheck' : $('#ignorevmcheck').attr('checked'),
                    'description': $('#ticket-desc').val()
                },
                updateCB);
        }
        
        $('#btn-details').click(function(event) {
            event.preventDefault();
            $(".details-container").toggle();
        });
        $('#btn-actions').click(function(event) {
            event.preventDefault();
            $(".actions-container").toggle();
        });
        $('#ipmi-details').click(function(event) {
            event.preventDefault();
            $(".ipmi-container").toggle();
        });
        $('#facter-details').click(function(event) {
            event.preventDefault();
            $(".facter-container").toggle();
        });
        $('#puppet-details').click(function(event) {
            event.preventDefault();
            $(".puppet-container").toggle();
        });
        
        $(function () {
            $("#ttbootstrapasset").popover({
                title: 'Bootstrap Asset',
                content: 'Re-run the MiniOS payload through the register asset flow. This action should have no impact on an existing node server. <br/><a href="/dashboard/jobdesc.jsp?job=BootstrapJob">Job Design BootstrapJob</a><br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
        });
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
