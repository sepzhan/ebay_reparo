<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.heatmap.base.MetricConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.lcm.LifeCycleManager.AssetHealthStatus" %>
<%@page import="java.util.List" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="net.sf.json.JSONArray" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.Arrays" %>
<%@page import="java.util.Calendar" %>
<%@page import="com.ebay.cloud.reparo.heatmap.action.TicketAction" %>
<%@page import="com.ebay.cloud.reparo.heatmap.MetricType" %>
<%@include file="../header.jsp"%>
<style type="text/css">
  .box{
  line-height:25px;
  border:1px solid #e1e3e2;
  padding:5px;
  height:30px;
  text-align:center;
  max-width: 60px;
  min-width: 30px;
  border-radius:3px 3px 3px 3px;
  box-shadow: 3px 3px 2px 1px rgba(34, 25, 25, 0.5);
  display:inline-block;
  margin-left:5px;
  margin-bottom:10px;
  font-weight: bold;
}  

.healthy{
  color: #468847;
  background-color: #dff0d8;
  border-color: #dff0d8;
}
.disable{
  background-color:#A9A9A9;
  border-color:	#A9A9A9;
}
.warn{
   background-color:#DC143C;
   border-color:#DC143C;
}
    
</style>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="alertsreport" />
</jsp:include>

<%

EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());

%>

<div class="resultdata">
    <h6>Alerted Assets Remediation Report</h6><br>
    <% if(null != result && result.getTotalNum() > 0){ %>
       <table id = "sTable" class="tablesorter table table-bordered table-striped table-condensed" style="margin-bottom: 20px;">
       <thead>
        <tr>
	    <th>Target</th>
	    <th>Type</th>
	    <th>Item</th>
	    <th>status</th>
	    <th>Detail</th>
       </tr>
       </thead>
       <tbody>
	       <% for(Entity entity : result.getResult()) {
	    	   String status = entity.get("status");
	    	   boolean resolved = StringUtils.equalsIgnoreCase(status, "Resolved");
	       %>
	            <tr>
	             <td><a onclick="open_detail(this)">Target : <%=entity.getName()%></a>
	             <ul style="display: none">
	             <% for(String ts: StringUtils.split(entity.get(TicketAction.TARGETS),",")){ %>
	                  <li><a href="https://reparo.stratus.ebay.com/reparo/v2/heatmap/metricsdetail/<%=ts%>"><%=ts%></a></li>
	             <% }%>
	             </ul>
	             </td>
	             <td><%=entity.get("type")%></td>
	             <td><%=entity.get("item")%></td>
	             <td>
	             <% if(resolved){ %>
	               <span class="alert-success"><%=status%></span>
	             <%} else{ %>
	               <span class="alert-info"><%=status%></span>
	             <%} %>
	             </td>
	             <td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid=<%=entity.get(TicketAction.TICKET)%>"><%=entity.get(TicketAction.TICKET)%></a></td>
	            </tr>
	        <%} %>
       </tbody>
       </table>
       
    <%}else{ %>
       no remediation actions performed
    <%} %>
    
</div>

<%@include file="../apifooter.jsp"%>
<script type="text/javascript">
   $("#sTable").tablesorter();
   
   function open_detail(obj){
	   console.log("open");
	   var ul = $(obj).next();
	   var isVisible = $(ul).is(":visible")
	   if(isVisible){
		   $(ul).hide();
	   }else{
		   $(ul).show();
	   }
	   
   }
     
</script>


