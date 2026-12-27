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
<head>
    <style type="text/css">
       a:link {color: black;}      /* unvisited link */
       a:visited {color: black;}   /* visited link */
       a:hover {color: black;}     /* mouse over link */
       a:active {color: black;}    /* selected link */
    </style>
</head>
<div class="resultdata">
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
			
	int count = it.getResult().getTotalNum();
	
	
%>
<br/>
Latest Non-Ticket Faulty Asset Number:&nbsp;&nbsp;<b><font color="black"><%=count%></font></b>  
<br/>
<table width="100%" border="2" class="tablesorter" id="nTable">
<thead>
<tr width="100%" ><th align="left" bgcolor="lightgrey">AssetID</th><th align="left" bgcolor="lightgrey">RackID</th><th align="left"  bgcolor="lightgrey">Faulty Action</th><th align="left" bgcolor="lightgrey">Non-ticket Reason</th></tr>
</thead>
<tbody>
<%    
	
    //List<Entity> results = it.getResult().getResult();
   
	
	if (results!=null && results.size()>0){
		for (Entity e : results){
			
			String assetId = e.get("asset_id");
			String action = e.get("faulty_action");
			String comment = e.get("comment");
			String jobLink = null;
			if (StringUtils.isNotBlank(comment)&&comment.indexOf("id: ")>-1 && !comment.endsWith("id: ")){
				jobLink = comment.substring(comment.indexOf("id: ")+4);
			}
			String rackId = e.get("rackid");
    
%>
    <tr><td align="left"><a href="/reparo/assets/<%=rackId%>/<%=assetId %>"><%=assetId %></a></td><td align="left"><%=rackId%></td><td align="left"><%=action %></td><td align="left" <%if(comment.startsWith("in expectation")){%>bgcolor="#32cd32"<%}%><%if(comment.startsWith("blocked")){%>bgcolor="#ff66666"<%}%>><%if(jobLink!=null){%><%=comment.substring(0,comment.indexOf("id: ")+4)%><a href="/reparo/jobs/details/<%=jobLink%>"><%=jobLink%></a><%}else{%><%=comment%><%}%></td></tr>
<% }} %>
</tbody>
</table>
<%} %>
</div>
<script type="text/javascript">
$(document).ready(function() 
	    { 
	        $("#nTable").tablesorter(); 
	    } 
	); 
</script>
<%@include file="../apifooter.jsp"%>
