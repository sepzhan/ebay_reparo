<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="reports" />
</jsp:include>
<div class="resultdata">
    <h4>Reparo Reports</h4>
    <table class="tablesorter table table-bordered table-condensed"><tbody>
    <tr valign=top style="background:#efefef"><th>Usage Reports</th><th>All reports break out status of assets by datacenter 
        and status:
            <span class="label label-success">Active</span>
            <span class="label label-important">Faulty</span>
            <span class="label label-warning">Not Normal</span>
            <span class="label label-info">Warm Cache</span>
    </th></tr>
    <tr valign=top><th nowrap><a href="/reparo/overview/usage?page=/dashboard/usagefaulty.jsp&filter=Faulty">Asset</a></th><td>
    Physical asset usage by account and datacenter. This report can be further 
    filtered by reserved resource (i.e. RR-Global-Prod). In addition, this
    report details the status associated with each provisioned server.
    </td></tr>
    <tr valign=top><th nowrap><a href="/reparo/overview/usage?filter=Account">Account</a></th><td>
    Asset usage by account. Provisioned servers are detailed by datacenter and status.
    </td></tr>
    <tr valign=top><th nowrap><a href="/reparo/overview/usage?filter=Manufacturer">Manufacturer</a></th><td>
    Asset usage and capacity broken down by manufacturer (i.e. Dell, Sun, HP).  Assets are
    broken down by datacenter and status.
    </td></tr>
    <tr valign=top><th nowrap><a href="/reparo/overview/usage?filter=Resource">Reserved-Resource</a></th><td>
    Asset usage broken down by reserved resource (i.e. RR-Global-Prod, RR-Cassini, RR-Hadoop).
    </td></tr>
    <tr valign=top><th nowrap><a href="/reparo/overview/usage?filter=Compute">Server</a></th><td>
    Asset usage broken down by compute type associated with provisioned 
    server (i.e. hypervisorESX, cassini, hadoop).
    </td></tr>
    <tr valign=top><th nowrap><a href="/reparo/overview/usage?page=/dashboard/usagevms.jsp&filter=VMs">VMs</a></th><td>
    VM usage broken down by account and status.
    </td></tr>
    <tr valign=top><th nowrap><a href="/reparo/overview/capacity">VM Capacity</a></th><td>
    VM capacity available by reserved resource and datacenter.
    </td></tr>
    <tr valign=top><th nowrap><a href="/reparo/overview/usage?filter=WarmCache">Warm Cache</a></th><td>
    Unprovisioned assets by reserved resource, datacenter and status.
    </td></tr>

    <tr style="height:20px"><td colspan=2></td></tr>
    <tr valign=top style="background:#efefef"><th>Rack Reports</th><th>Metrics related to bootstrapping of racks</th></tr>
    <tr valign=top><th nowrap><a href="/reparo/racks/rackValidationReport">Validation Report</a></th><td>
    Success and failures associated with onboarding of racks including asset 
    onboarding failures categorized by fault and vendor.
    </td></tr>

    <tr style="height:20px"><td colspan=2></td></tr>
    <tr valign=top style="background:#efefef"><th>Job Reports</th><th>Job execution reports</th></tr>
    <tr valign=top><th nowrap><a href="/reparo/status/jobreport">Job Report</a></th><td>
    Success and failures associated with all jobs executed, categorized by 
    user, job name and failure code.
    </td></tr>
    <tr valign=top><th nowrap><a href="/reparo/status/reclamationreport">Custom Job Reporting</a></th><td>
    Custom job report by job name, status code, executor, period etc.  Exportable as CSV and 
    output as a time-sequence report.
    </td></tr>
    <tr valign=top><th nowrap><a href="/reparo/tickets/customticketreport">Custom Ticket Reporting</a></th><td>
    Custom ticket report by ticket type, ticket subtype, requester, assignee etc.  Exportable as CSV and 
    output as a time-sequence report.
    </td></tr>

    <tr style="height:20px"><td colspan=2></td></tr>
    <tr valign=top style="background:#efefef"><th>Ticket Reports</th><th>Breakfix ticket reports</th></tr>
    <tr valign=top><th nowrap><a href="/reparo/tickets/ticketreport">Breakfix Ticketing</a></th><td>
    Breakfix ticketing breakdown by vendor, fault and user.
    </td></tr>
    </tbody></table>
</div>
<%@include file="../apifooter.jsp"%>
