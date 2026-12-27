<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No assets associated with the rack.
<% } else {
    int onprobation = result.countEntities("healthstatus", "OnProbation");
%>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Servers</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Used</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Used', ['State']);"><h4><%=result.countEntities("state", "Used")%></h4></div></td>
    <td style="text-align:center"><b>Free</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), 'Free', ['State']);"><h4><%=result.countEntities("state", "Free")%></h4></div></td>
    <td style="text-align:center"><b>Healthy</b><br/><div class="btn btn-small btn-success" onclick="$.uiTableFilter($('#dTable'), 'Healthy', ['Health']);"><h4><%=result.countEntities("healthstatus", "Healthy")%></h4></div></td>
    <% if (onprobation > 0) { %>
        <td style="text-align:center"><b>Probation</b><br/><div class="btn btn-small btn-info" onclick="$.uiTableFilter($('#dTable'), 'OnProbation', ['Health']);"><h4><%=onprobation%></h4></div></td>
    <% } %>
    <td style="text-align:center"><b>Maintenance</b><br/><div class="btn btn-small btn-danger" onclick="$.uiTableFilter($('#dTable'), 'Maintenance', ['Health']);"><h4><%=result.countEntities("healthstatus", "Maintenance")%></h4></div></td>
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-small btn-warning" onclick="$.uiTableFilter($('#dTable'), 'ticket', ['Asset']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th></th><th>Asset</th><th>Mfg</th><th>Serial</th><th>Tag</th>
        <th>State</th><th>Health</th>
        <th>LOM MAC</th><th>LOM IP</th><th>LOM FQDN</th></tr></thead><tbody>
    <%
    int row = 0;
    for (Entity entity : result.getResult()) {
        row++;
        if (entity.contains("ticket")) {
            pageContext.setAttribute("ticket", entity.get("ticket"));
        }
    %>
        <tr valign=top><td><%=row%></td><td nowrap>
            <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=ServletUtils.urlEncode(it.getId())%>/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.getName()%></a> &nbsp;
            <span style="background:#faa732"><a title="Run Diagnostics" onClick="$('body').addClass('loading');" href="/reparo/diagnostics/<%=ServletUtils.urlEncode(entity.get("rackid"))%>/<%=ServletUtils.urlEncode(entity.getName())%>"><i class="icon-eye-open"></i></a></span>
        <% if (entity.contains("ticket")) { %>
            <span style="display:none">ticket</span>
            <%@include file="helpers/ticket.jsp"%>
        <% } %>
        <% if (entity.contains("fault")) { %>
            <a href="#" id="<%=entity.getName()%>" rel="popover" data-placement="bottom" data-content="<%=entity.get("fault")%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
        <% } %>
        </td>
        <td><%=entity.get(StateConstants.MANUFACTURER)%></td>
        <td><%=entity.get(StateConstants.SERIAL)%></td>
        <td><%=entity.get(StateConstants.TAG)%></td>
        <td><%=entity.get(StateConstants.STATE)%></td>
        <td>
            <% if ("Healthy".equalsIgnoreCase(entity.get("healthstatus"))) { %>
                <span class="alert-success">Healthy</span>
            <% } else if (StringUtils.isBlank(entity.get("healthstatus"))) { %>
                <span class="alert-info">Unknown</span>
            <% } else if ("OnProbation".equalsIgnoreCase(entity.get("healthstatus"))) { %>
                <span class="alert-info">OnProbation</span>
            <% } else if ("Maintenance".equalsIgnoreCase(entity.get("healthstatus"))) { %>
                <span class="alert-error">Maintenance</span>
            <% } else { %>
                <span class="alert-error"><%=entity.get("healthstatus")%></span>
            <% } %>
        </td>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.MAC))%></td>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.LOMIP))%></td>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.LOMFQDN))%></td>
        </tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
<script type="text/javascript">
    $.tablesorter.addWidget({
        id: "indexCol",
        // format is called when the on init and when a sorting has finished
        format: function(table) {
            // loop all tr elements and set the value for the first column
            for(var i=0; i <= table.tBodies[0].rows.length; i++) {
                $("tbody tr:eq(" + (i - 1) + ") td:first",table).html(i);
            }
        }
    });
    $("#dTable").tablesorter({sortList: [[0,0]], widgets: ['indexCol']});
</script>
<%@include file="../apifooter.jsp"%>
