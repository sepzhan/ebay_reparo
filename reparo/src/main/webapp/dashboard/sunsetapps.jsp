<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="sunsetapps" />
</jsp:include>
<div class="resultdata">
<% if (result == null) { %>
    <b>No sunset apps found.</b>
<% } else { 
     Entity metadata = result.getMetadata(); 
   %>
	<% if (result.getResult().size() > 0) { 
	   int count = 0;
	%>
	<table class="table table-condensed table-nonfluid"><tbody><tr>
	<td style="text-align:center"><b>Total</b><br/><div class="btn btn-small btn-danger" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=metadata.get("totalcount")%></h4></div></td>
    <td style="text-align:center"><b>Sunset</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), 'SUNSET', ['Status']);"><h4><%=metadata.get("sunsetcount")%></h4></div></td>
    <td style="text-align:center"><b>Decommed</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#sTable'), 'DECOMMED', ['Status']);"><h4><%=metadata.get("decommedcount")%></h4></div></td>
    </tr></tbody></table>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th></th><th>App</th><th>COS</th><th>Status</th><th>Sunset/Decom Days</th><th>Managed By</th><th>Nugget</th><th>Arch</th><th>Instances</th><th>Tagged By Ceilometer?</th></tr></thead>
    <tbody>
    <%
    StateServer stateServer = StateServer.getInstance();
    for (Entity entity : result.getResult()) {     
        pageContext.setAttribute("entity", entity);
        count++;
        String comments = StringUtils.defaultString(entity.get(StateConstants.COMMENTS));
        if (StringUtils.isNotBlank(comments) && comments.indexOf("ceilometer") >= 0) {
            comments = "Yes";
        } else {
            comments = "No";
        }
    %>
        <tr valign=top >
        <td><%=count%></td>
        <td nowrap>
            <a href="/reparo/applicationServices/details/<%=entity.get(StateConstants.APPSERVICE_ID)%>"><%=entity.getName()%></a>
        </td>
        <td><%=entity.get(StateConstants.CLASS_OF_SERVICE)%></td>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.STATUS))%></td>
        <td><%=DateUtil.daysBefore(StringUtils.defaultString(entity.get(StateConstants.STATUS_DATE)))%></td>
        <td><%=entity.get(StateConstants.MANAGEDBY)%>
        <td><%=StringUtils.defaultString(entity.get(StateConstants.NUGGET))%></td>
        <td><%=entity.get(StateConstants.ARCHITECTURE)%></td>
        <td><a href="/reparo/serviceInstances/<%=entity.get(StateConstants.APPSERVICE_ID)%>"><%=entity.get("size")%></a></td>
        <td><%=comments%></td>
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
