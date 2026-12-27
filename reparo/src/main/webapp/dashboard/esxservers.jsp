<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.diagnostics.FaultReport" %>

<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="esx" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No ESX servers found.</b>
<% } else { %>
    <% Entity metadata = result.getMetadata(); %>
	<% if (result.getResult().size() > 0) { %>
	<table class="table table-condensed table-nonfluid"><tbody><tr>
	<td style="text-align:center"><b>Total</b><br/><div class="btn btn-small btn-danger" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=metadata.get("totalCount")%></h4></div></td>
    <td style="text-align:center"><b>root</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), 'root', ['SSH']);"><h4><%=metadata.get("rootCount")%></h4></div></td>
    <td style="text-align:center"><b>Server down</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), 'Server down', ['SSH']);"><h4><%=metadata.get("serverDownCount")%></h4></div></td>
    <td style="text-align:center"><b>Login failed</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), 'Login failed', ['SSH']);"><h4><%=metadata.get("loginFailedCount")%></h4></div></td>
    <td style="text-align:center"><b>n/a</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), 'n/a', ['SSH']);"><h4><%=metadata.get("naCount")%></h4></div></td>
    </tr></tbody></table>

    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Server</th><th>COS</th><th nowrap>OS Profile</th><th>Ping Status</th><th>SSH</th><th>VCenter</th></tr></thead><tbody>
    <% for (Entity search : result.getResult()) {     
        pageContext.setAttribute("entity", search);
    %>
        <tr valign=top >
        <td nowrap>
        <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a>
        </td>
        <td><%=search.get(StateConstants.CLASS_OF_SERVICE)%></td>
        <td><%=search.get(StateConstants.OSPROFILE)%></td>
        <td>
        <% if (!search.contains("pingstatus")) { %>
            <span class='alert-info'><i class='icon-question-sign'></i></span>
        <% } else if ("false".equals(search.get("pingstatus"))) { %>
            <span class='alert-error'><i class='icon-thumbs-down'></i></span>
        <% } else { %>
            <span class='alert-success'><i class='icon-thumbs-up'></i></span>
        <% } %>
        </td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.SSH)) %>
        <td><% 
	        String serviceFault = StringUtils.defaultString(search.get(StateConstants.SERVICE_FAULT));
	        if (serviceFault.contains(FaultReport.FAULT.VCENTER.toString())) { %>
	            <span class='alert-error'><i class='icon-thumbs-down'></i></span>
	        <% } %>
        </td>
        </tr>
    <% } %>
    </tbody></table>
   <% } %>
<% } %>
</div>
<script type="text/javascript">
$("#sTable").tablesorter();
</script>
<%@include file="../apifooter.jsp"%>
