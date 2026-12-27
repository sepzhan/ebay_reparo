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
    <jsp:param name="header" value="assetdiagnostics" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No diagnostics found/indexed; the diagnostics index is built each Saturday.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    String filter = it.getFilter();
    %>
    <span style="float:right"><small>
        Last Indexed: <%=DateUtil.format(result.getIndexTime())%></small></span>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total Assets</b><br/><div class="btn btn-small" onclick="filterContent('all');"><h4><%=metaData.get("totalcount")%></h4></div></td>
    <td style="text-align:center"><b>Model Error</b><br/><div class="btn btn-small btn-danger" onclick="filterContent('modelstatus:!OK');"><h4><%=metaData.get("modelerror")%></h4></div></td>
    <td style="text-align:center"><b>Network Error</b><br/><div class="btn btn-small btn-danger" onclick="filterContent('networkstatus:!OK');"><h4><%=metaData.get("networkerror")%></h4></div></td>
    <td style="text-align:center"><b>LOM Error</b><br/><div class="btn btn-small btn-danger" onclick="filterContent('status:!Healthy');"><h4><%=metaData.get("unhealthy")%></h4></div></td>
    </tr></tbody></table>
<% if (metaData.getChildren("lomStatuses") != null) { %>
    <table class="table table-condensed table-nonfluid"><tbody>
       <tr valign=top><td><b>LOM Status</b></td>
       <% for (Entity lomStatus : metaData.getChildren("lomStatuses")) { %>
            <td style="text-align:center"><small><b><%=lomStatus.get("name")%></b></small><br/><div class="btn btn-small" onclick="filterContent('status:=<%=lomStatus.get("name")%>');"><h4><%=lomStatus.get("count")%></h4></div></td>
        <% } %>
    </tr></tbody></table>
<% } %>
<% if (metaData.getChildren("lomMethods") != null) { %>
    <table class="table table-condensed table-nonfluid"><tbody>
       <tr valign=top><td><b>Methods</b></td>
       <% for (Entity lomMethod : metaData.getChildren("lomMethods")) { %>
            <td style="text-align:center"><small><b><%=lomMethod.get("name")%></b></small><br/><div class="btn btn-small" onclick="filterContent('method:=<%=lomMethod.get("name")%>');"><h4><%=lomMethod.get("count")%></h4></div></td>
        <% } %>
    </tr></tbody></table>
<% } %>

<% if (result.getResult().size() > 0) { %>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Asset</th><th>Rack</th><th>COS</th>
    <th>LOM</th><th>LomStatus</th><th>LomDetails</th>
    <th nowrap>Model</th><th>Network</th><th>Details</th></tr></thead><tbody>
    <% 
    for (Entity e : result.getResult()) { 
        pageContext.setAttribute("entity", e);
    %>
        <tr valign=top>
        <td nowrap><a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=e.get(StateConstants.RACKID)%>/<%=e.getName()%>"><%=e.getName()%></a></td>
        <td nowrap><a href="/reparo/racks/<%=e.get(StateConstants.RACKID)%>"><%=e.get(StateConstants.RACKID)%></a></td>
        <td><%=StringUtils.defaultString(e.get(StateConstants.CLASS_OF_SERVICE))%></td>
        <td nowrap><%=StringUtils.defaultString(e.get("method"))%>
        <%=StringUtils.defaultString(e.get(StateConstants.LOMIP))%></td>
        <td><%=StringUtils.defaultString(e.get(StateConstants.STATUS))%></td>
        <td><%=StringUtils.defaultString(e.get("details"))%></td>
        <td><%=StringUtils.defaultString(e.get("modelstatus"))%></td>
        <td><%=StringUtils.defaultString(e.get("networkstatus"))%></td>
        <td><%=StringUtils.defaultString(e.get("diagnostics"))%></td>
        </tr>
    <% } %>
    </tbody></table>
 <% } else { %>
    <div class="selectFilter">
        <p class="info"> Select a filter above to display the results</p>
    </div>
 <% } %>
    <script type="text/javascript">
    function filterContent(value) {
    	if (value.indexOf("all") >=0 ) {
    		window.location.href = "/reparo/search/assetdiagnostics?filter=all";
    	} else {
    		window.location.href = "/reparo/search/assetdiagnostics?filter="+encodeURIComponent(value);    		
    	}
    	
    }
    $("#sTable").tablesorter();
    </script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
