<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="SACHECK" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No SACHECK servers found/indexed.</b>
<% } else { %>
    <span style="float:right;font-size:.8em">
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
    </span>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>SACHECK</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>    
    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#sTable'), 'ticket', ['Asset']);"><h4><%=result.countContains(StateConstants.TICKET)%></h4></div></td>
    </tr></table>    
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>healthStatus</b></td>
        <% 
        Map<String, Integer> healthstatusmap = result.getMap(StateConstants.HEALTHSTATUS, true, false);
        if (healthstatusmap != null) {
            TreeSet<String> sorted = new TreeSet(healthstatusmap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = healthstatusmap.get(key);
                num++;
                if (num > 15) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['HealthStatus']);"><h4><%=count%></h4></div></td>
<%
            }
        }
%>
    </tr></table>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Computes</b></td>
<%
        Map<String, Integer> computemap = result.getMap(StateConstants.COMPUTETYPE, true, false);
        if (computemap != null) {
            TreeSet<String> sorted = new TreeSet(computemap.keySet());
            for (String key : sorted) {
                Integer count = computemap.get(key);
%>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Compute']);"><h4><%=count%></h4></div></td>
<%
            }
        }
%>
    </tr></table>
    
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Faults</b></td>
        <% 
        Map<String, Integer> faultmap = result.getMap(StateConstants.FAULTCODE, false, true);
        if (faultmap != null) {
            TreeSet<String> sorted = new TreeSet(faultmap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = faultmap.get(key);
                num++;
                if (num > 15) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), '<%=key%>', ['Fault']);"><h4><%=count%></h4></div></td>
<%
            }
        }
%>
    </tr></table>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Name</th><th>COS</th><th>Compute</th><th>Asset</th><th>HealthStatus</th><th>Fault</th><th>Days</th>
        <th>Description</th></tr></thead><tbody>
    <% 
    for (Entity search : result.getResult()) { 
    %>
        <tr valign=top><td nowrap>
        <a href="/reparo/servers/<%=search.get(StateConstants.IP)%>?rackid=<%=search.get(StateConstants.RACKID)%>&assetid=<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a>
        </td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.CLASS_OF_SERVICE))%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.COMPUTETYPE), StateConstants.COMPUTETYPE_UNKNOWN)%></td>
        <td nowrap>
        <% if (search.contains(StateConstants.ASSETID)) { %>
            <a href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.get(StateConstants.ASSETID)%></a>
            <% if (search.contains(StateConstants.TICKET)) { %>
                <span style="display:none">ticket</span>
                <% pageContext.setAttribute("ticket", search.get(StateConstants.TICKET)); %>
                <%@include file="helpers/ticket.jsp"%>
            <% } %>
            <% if (search.contains(StateConstants.FAULT) && !"SACHECK".equals(search.get(StateConstants.FAULTCODE))) { %>
                <a href="#" id="<%=search.getName()%>" rel="popover" data-placement="bottom" data-content="<%=search.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
            <% } %>
        <% } %>
        </td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.HEALTHSTATUS), StateConstants.COMPUTETYPE_UNKNOWN)%></td>
        <td><span style="background:#faa732"><a title="Run Diagnostics" onClick="$('body').addClass('loading');" href="/reparo/diagnostics/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><i class="icon-eye-open"></i></a></span><small>
        <%=(search.contains(StateConstants.FAULTCODE) ? search.get(StateConstants.FAULTCODE) : "No fault analyzed/detected.")%>
        </small></td>
        <td><small><%=search.get(StateConstants.FAULTDAYS)%></small></td>
        <td><small><%=search.get(StateConstants.OSPROFILE)%> /
            <%=search.get(StateConstants.MANUFACTURER)%>
        </small></td></tr>
    <% } %>
    </tbody></table>
    <script type="text/javascript">
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
