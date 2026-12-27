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
Entity metaEntity = null;
if(null != result ){
	metaEntity  = result.getMetadata();
}
%>


<div class="resultdata">
    <h4>C3 Disk Alerts Report</h4><br>
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top>
        <td><b>Disk Alerts</b><br/><div class="btn btn-success btn-large"><%=metaEntity.get("totaldiskalerts")%></div></td>
        <td><b>ReadOnly</b><br/><div class="btn btn-success btn-large"><%=metaEntity.get("totalreadonly")%></div></td>
        <td><b>Overlap</b><br/><div class="btn btn-danger btn-large"><%=metaEntity.get("overlap")%></div></td>
        </tr>
        </tbody>
 </table>
    <% if(null != result && result.getTotalNum() > 0){ %>
       <table id = "sTable" class="tablesorter table table-bordered table-striped table-condensed" style="margin-bottom: 20px;">
       <thead>
        <tr>
	    <th>Asset</th>
	    <th>Host</th>
	    <th>Alerted Date</th>
	    <th>ReadOnly Date</th>
	    <th>Vendor</th>
	    <th>SKU</th>
	    <th>Overlap</th>
       </tr>
       </thead>
       <tbody>
	       <% for(Entity entity : result.getResult()) {
	    	   String assetid = entity.getName();
	    	   String host = entity.get("host");
	    	   String alertedDate = entity.get("diskalertDate");
	    	   String readonlyDate = entity.get("readonlyDate");
	    	   boolean overlap = false;
	    	   if(StringUtils.isNotBlank(alertedDate) && StringUtils.isNotBlank(readonlyDate)){
	    		   overlap = true;
	    	   }
	    	   if(StringUtils.isBlank(readonlyDate)){
	    		   readonlyDate="";
	    	   }
	    	   if(StringUtils.isBlank(alertedDate)){
	    		   alertedDate = "";
	    	   }
	    	   
	       %>
	            <tr>
	             <td><a href="https://reparo.stratus.ebay.com/reparo/v2/heatmap/metricsdetail/<%=entity.getName()%>"><%=entity.getName()%></a>
	             </td>
	             <td><%if(StringUtils.isNotBlank(host)){%>
	                <a href="https://reparo.stratus.ebay.com/reparo/remediate/alertedservers?target=<%=host%>"><%=host%></a>
	              <%}%>
	              </td>
	             <td><%=alertedDate%></td>
	             <td><%=readonlyDate%></td>
	             <td><%=entity.get(StateConstants.MANUFACTURER)%></td>
	             <td><%=entity.get(StateConstants.SKU)%></td>
	             <td>
	             <% if(overlap){ %>
	               <span class="alert-success">Overlapped</span>
	             <%} else{ %>
	               <span class="alert-info"></span>
	             <%} %>
	             </td>
	            </tr>
	        <%} %>
       </tbody>
       </table>
       
    <%}else{ %>
       no records found
    <%} %>
    
</div>

<%@include file="../apifooter.jsp"%>
<script type="text/javascript">
   $("#sTable").tablesorter();
  
     
</script>


