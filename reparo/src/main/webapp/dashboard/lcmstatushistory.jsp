<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="./navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");

if (it == null || it.getResult()==null ||it.getResult().getTotalNum()==0) {
%>
    <b>entity not found.</b>
<% 
} else {
%>
<br/>
<br/>
<table width="100%" border="1">
<tr width="100%"><th align="left">AssetID</th><th align="left">LCM Status</th><th align="left">Update Time</th><th align="left">Operation Name</th><th align="left">Operation Detail</th></tr>
<%    
    List<Entity> results = it.getResult().getResult();
   
	
	if (results!=null && results.size()>0){
		for (Entity e : results){
			
			String assetid = e.get("asset_id");
			String status = e.get("status");
			String updateTime = e.get("update_time");
			String operationName = e.get("operation_name");
			String operationDetail = e.get("operation_detail");	
    
%>
    <tr><td align="left"><%=assetid %></td><td align="left"><%=status %></td><td align="left"><%=updateTime %></td><td align="left"><%=operationName %></td><td align="left"><%=operationDetail %></td></tr>
<% }} %>
</table>
<%} %>
</div>

<%@include file="../apifooter.jsp"%>
