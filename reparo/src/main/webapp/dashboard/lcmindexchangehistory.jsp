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
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");

if (it == null || it.getResult()==null ||it.getResult().getTotalNum()==0) {
%>
    <b>entity not found.</b>
<% 
} else {
	
	String indextime = "";
	List<Entity> results = it.getResult().getResult();
	if (results!=null && results.size()>0){
		indextime = results.get(0).get("index_time");
		if (indextime==null){
			indextime = "";
		}
	}
			
	int hCount = it.getResult().countEntities("new_status", "healthy");
	int mCount = it.getResult().countEntities("new_status", "maintenance");
	
%>
<br/>
From last to the new index time(<%=indextime%>):&nbsp;&nbsp;<b><font color="green"><%=hCount%></font></b> assets changed to healthy. &nbsp;<b><font color="red"><%=mCount%></font></b> assets changed to maintenance.  
<br/>
<div class="resultdata">
<table id="dTable" class="tablesorter table table-bordered table-condensed" width="100%">
<thead><tr width="100%" ><th align="left" bgcolor="lightgrey">Asset ID</th><th align="left" bgcolor="lightgrey">Rack ID</th><th align="left" bgcolor="lightgrey">Compute Type</th><th align="left"  bgcolor="lightgrey">Old Status</th><th align="left" bgcolor="lightgrey">New Status</th><th align="left" bgcolor="lightgrey">User ID</th><th align="left" bgcolor="lightgrey">Comment</th><th align="left" bgcolor="lightgrey">Change Time</th></tr></thead>
<tbody>
<%    
	
    //List<Entity> results = it.getResult().getResult();
   
	
	if (results!=null && results.size()>0){
		for (Entity e : results){
			String rackId = e.get("rack_id");
			String assetId = e.get("asset_id");
			String oldStatus = e.get("old_status");
			String newStatus = e.get("new_status");
			String userId = e.get("user_id");
			String computeType = e.get("compute_type");
			String comment = e.get("comment");
			String changeTime = e.get("change_time");
			String indexTime = e.get("index_time");	
    
%>
    <tr>
    <td align="left"><a href="/reparo/assets/<%=ServletUtils.urlEncode(rackId)%>/<%=assetId%>"><%=assetId%></a></td>
    <td align="left"><%=rackId%></td>
    <td align="left"><%=computeType %></td>
    <td align="left"><%=oldStatus %></td>
    <td align="left" <%if(newStatus.equalsIgnoreCase("healthy")){%>bgcolor="#32cd32"<%}%><%if(newStatus.equalsIgnoreCase("maintenance")){%>bgcolor="#ff66666"<%}%>><%=newStatus %></td>
    <td align="left"><%=userId%></td><td align="left"><%=comment %></td><td align="left" nowrap><%=changeTime %></td>
    </tr>
<% }} %>
</tbody>
</table>
<%} %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter({sortList: [[7,1]],headers: {6: { sorter:'shortDate' }}});
</script>
<%@include file="../apifooter.jsp"%>
