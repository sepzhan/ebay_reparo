<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.lcm.LifeCycleManager.AssetHealthStatus" %>
<%@page import="com.ebay.cloud.reparo.util.Chart" %>
<%@page import="java.util.List" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="net.sf.json.JSONArray" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.HashMap" %>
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
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
%>

<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="FaultyAlerts" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062657,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<%
if (result == null) { %>
     <b>No Faulty Events found.</b>
<% } else { 

Map<String,Map<String,Integer>> alertTypeMap = new HashMap();
Map<String,Integer> alertTypeTotalMap = new HashMap();
for(Entity alert : result.getResult()){
	String type = alert.get("alertType");
	String subType = alert.get("subType");
	Map<String,Integer> itemCountMap  = null;
	if(alertTypeMap.containsKey(type)){
		itemCountMap = alertTypeMap.get(type);
	}else{
		itemCountMap = new HashMap();
	}
	if(itemCountMap.containsKey(subType)){
		itemCountMap.put(subType, itemCountMap.get(subType)+ 1);
	}else{
		itemCountMap.put(subType, 1);
	}
	alertTypeMap.put(type, itemCountMap);
	if(alertTypeTotalMap.containsKey(type)){
		alertTypeTotalMap.put(type, alertTypeTotalMap.get(type) + 1);
	}else{
		alertTypeTotalMap.put(type, 1);
	}
}
if (StringUtils.isNotBlank(it.getFilter())){
%>
      <div style="clear:both;	display:block;text-align:left; box-shadow: 2px 2px 1px 1px rgba(34, 25, 25, 0.5);center;margin-top:30px; " class="alert alert-warning">
    		<h4>Filtered By : <%=it.getFilter()%> <a style="display:inline-block;float:right;" href="/reparo/v2/heatmap/faultyalerts">Clear Filters</a></h4>
    </div>
<%} %>
<div class="content-box map-box" style="height:380px !important;margin-bottom: 20px;">
				<div class="content-box-header">
                    Faulty Events Report (Last 30 days)
				</div>
				<% if(PaasContext.getBooleanProperty("alertedhypervisors.graph.enable",true)) { %>
				<div class="row-fluid">
                   <% Chart.faultyAlertChart(out); %>
			    </div>
			    <%} %>
</div>

 <table class="table table-condensed table-nonfluid">
    <tr>
    <td style="text-align:center"><b>Faulty Events</b><br/><div class="btn btn-danger btn-large" ><%=result.getResult().size()%></div></td>
     <% for (String datacenter : PaasContext.getListProperty("ctx.datacenters")) { %>
        <td style="text-align:center"><b><%=datacenter%></b><br/><div class="btn btn-large" onclick="filterContent('datacenter:=<%=datacenter%>')"><%=result.countEntitiesLike(StateConstants.DATACENTER, datacenter)%></div></td>
    <% } %>
 </tr>
</table>   
    

<% for(Map.Entry<String,Map<String,Integer>> entry : alertTypeMap.entrySet()) { 
	
	String type = entry.getKey();
   %>
 <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b><%=entry.getKey().toUpperCase()%></b><br/><div class="btn btn-danger btn-large" onclick="filterContent('alertType:=<%=type%>')"><%=alertTypeTotalMap.get(type)%></div></td>
       
        <% for(Map.Entry<String,Integer> itemEntry : entry.getValue().entrySet()) {%>
           <td style="text-align:center"><b><%=itemEntry.getKey()%></b><br/><div class="btn btn-large" onclick="filterContent('alertType:=<%=type%>,subType:=<%=itemEntry.getKey()%>')"><%=itemEntry.getValue()%></div></td>
        <%} %>
        </tr>
        </tbody>
 </table>
    
<%} %>
    
 <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Resource</b></td>
   <%
        Map<String, Integer> resourcemap = result.getMap(StateConstants.RESERVED_RESOURCE, true, false);
        if (resourcemap != null) {
            TreeSet<String> sorted = new TreeSet(resourcemap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = resourcemap.get(key);
                num++;
                if (num > 10) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><b><%=key%></b><br/><div class="btn btn-large" onclick="filterContent('reservedResource:=<%=key%>')"><%=count%></div></td>
<%
            }
        }
%>
    </tr>
</table>
   
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr>
    <th>Target</th>
    <th>Type</th>
    <th>Alert</th>
    <th>Faulty</th>
   <!--  <th>State</th> -->
    <th>Rack</th>
    <th>SKU</th>
    <th>Mfg</th>
    <th>RR</th>
    <th>DataCenter</th>
    <th>CreateTime</th>
    <th>ProcessTime</th>
    </tr></thead><tbody>
 
    <% 
    for (Entity search : result.getResult()) {
    %>
        <tr valign=top  class = "dataLine">
        <td nowrap>
        <a href="/reparo/v2/heatmap/metricsdetail/<%=search.getName()%>" target="_blank"><%=search.getName()%></a>
        </td>
        <td><%=search.get("alertType")%></td>
        <td><%=search.get("subType") %></td>
        <td><%=search.get("faulty")%></td>
        <td><%=search.get(StateConstants.RACKID)%></td>
       <%--  <td><%=search.get("status")%></td> --%>
        <td><%=search.get(StateConstants.SKU)%></td>
        <td><%=search.get(StateConstants.MANUFACTURER)%></td>
        <td><%=search.get(StateConstants.RESERVED_RESOURCE)%></td>
        <td><%=search.get(StateConstants.DATACENTER)%></td>
        <td><%=search.get("createTime")%></td>
        <% if(StringUtils.isBlank(search.get("processTime")) || StringUtils.equalsIgnoreCase(search.get("processTime"), "null")) { %>
         <td></td>
        <%}else{ %>
          <td><%=search.get("processTime")%></td>
        <%} %>
       
        </tr>
    <% } %>
    </tbody></table>
    
<% } %>
<br/><br/>
* Faulty Alerts generated based on Alerted assets which should be real issue that requires customer's attention<br/>
</div>
<%@include file="../apifooter.jsp"%>

<script type="text/javascript">
    $("#sTable").tablesorter();
    function filterContent(value) {
    	var param = REPAROUTIL.getURLParam("filter");
    	if (param != "") {
    		if (param.indexOf(value) >= 0) {
    			return;
    		}
    		param += ","+value;
    	} else {
    		param = value;
    	}
    	if (param.indexOf("all") >=0 ) {
    		window.location.href = "/reparo/v2/heatmap/faultyalerts?filter=all";
    	} else {
    		window.location.href = "/reparo/v2/heatmap/faultyalerts?filter="+param;    		
    	}   	
    } 
</script>
