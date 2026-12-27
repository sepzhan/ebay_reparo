<%@page import="java.util.*"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.resourcegroup.ResourceGroupManager" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="resourcegroups" />
</jsp:include>
<div class="resultdata span4" >
<% if (ResourceGroupManager.getInstance().resourceGroups().getTotalNum() == 0 || ResourceGroupManager.getInstance().resourceGroups().getResult() == null) { %>
    <b>No Resource Groups Found.</b>
<% } else { %>

    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Total</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#sTable'), '');"><h4><%=ResourceGroupManager.getInstance().resourceGroups().getTotalNum()%></h4></div></td>
    </tr></table>
    
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th>Resource Group</th><th>Managed By</th></tr></thead><tbody>
    <% 
    for (Entity resourceGroups : ResourceGroupManager.getInstance().resourceGroups().getResult()) {
        pageContext.setAttribute("resourcegroup", resourceGroups);
    %>
        <tr valign=top>
        <td><%@include file="helpers/resourcegroupheader.jsp"%></td>
        <td><%=resourceGroups.get("managedBy")%></td></tr>
    <% } %>
    </tbody></table>
<% } %>
<br/><br/>
</div>
<%@include file="../apifooter.jsp"%>
