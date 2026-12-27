<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="vcenters" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No servers found.</b>
<% } else { %>
    <% 
    Entity metadata = result.getMetadata();
    String vcenter = "";
    if (metadata != null) {
    	vcenter = metadata.get(StateConstants.VCENTER);
    }
    %>
	<% if (result.getResult().size() > 0) { 
	   int count = 0;
	%>
  <div class="span11 box" style="margin:4px">
    <div class="box-header" style="background:#EFEFEF">
       <i class="icon-list"></i> VCenter: <%=vcenter%>
    </div>
  <div class="box-table">
   <div class="content-inner">
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th></th><th>Server</th><th>COS</th><th>Compute</th><th nowrap>OS Profile</th><th>Status</th><th>Asset</th></tr></thead><tbody>
    <% for (Entity search : result.getResult()) {     
        pageContext.setAttribute("entity", search);
        count++;
    %>
        <tr valign=top >
        <td><%=count%></td>
        <td nowrap>
        <a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a>
        </td>
        <td><%=search.get(StateConstants.CLASS_OF_SERVICE)%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.COMPUTETYPE), StateConstants.COMPUTETYPE_UNKNOWN)%></td>
        <td><%=search.get(StateConstants.OSPROFILE)%></td>
        <td><%=StringUtils.defaultString(search.get(StateConstants.ASSETSTATUS), "unknown")%></td>
        <td><%=search.get(StateConstants.ASSETID)%></td>
        </tr>
    <% } %>
    </tbody></table></div></div></div>
   <% } %>
<% } %>
</div>
<script type="text/javascript">
$("#sTable").tablesorter();
</script>
<%@include file="../apifooter.jsp"%>
