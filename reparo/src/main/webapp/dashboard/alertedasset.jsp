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
<%@page import="java.util.List" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="net.sf.json.JSONArray" %>
<%@page import="java.util.ArrayList" %>
<%@page import="com.ebay.cloud.reparo.util.LOG" %>
<%@page import="java.util.HashMap" %>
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
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
String header = request.getParameter("type");

if(StringUtils.isBlank(header)){
	header = "alertedAsset";
}
%>

<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="<%=header%>" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062657,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
    
    function setfilter(){
    	$('#exebtn').prop('disabled', true);
    	//alert($('#filter').val());
    	var url = "/reparo/v2/heatmap/alerted?type=<%=header%>&filter="+$('#filter').val();
		window.location.href = url;
    }
//]]>
</script>
<div class="resultdata">
<% String jsonStr = "";
int totalAssets = 0;
int warmCount = 0;
if (result == null) { 
	if (StringUtils.isNotBlank(it.getFilter())){
%>
<%--     <div style="clear:both;	display:block;text-align:left; box-shadow: 2px 2px 1px 1px rgba(34, 25, 25, 0.5);center;margin-top:30px; " class="alert alert-warning">
    	<h4>Filtered By : <%=it.getFilter()%> <a style="display:inline-block;float:right;" href="/reparo/v2/heatmap/alerted<%if(!StringUtils.equalsIgnoreCase(header, "alertedAsset")){%>?type=<%=header%> <%}%>">Clear Filters</a></h4>
    </div> --%>
    
    <div style="clear:both;	display:block;text-align:left; box-shadow: 2px 2px 1px 1px rgba(34, 25, 25, 0.5);center;margin-top:30px; " class="alert alert-warning">
   		<h4>Filtered By : <input type="text" id="filter" style="width:1000px" value='<%=StringUtils.equalsIgnoreCase(it.getFilter(),"null")?"":it.getFilter()%>'> &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<input id="exebtn" class="btn btn-primary" style="position:relative;top:0px;width:100px" onclick="setfilter();" value="Submit"></h4>
   		example: owner:=tess,alert:@PingLogin,rackid:=RNO__MCC10__01-0710__33__01
   	</div>
    
<%}else { %>
     <b>No Alerted Assets found.</b>
<%} %>    
<% } else {
	List<Entity> alerts = result.getResult();
	JSONArray jsonResult = new JSONArray();
	for(Entity alert: alerts){
		JSONObject jsonAlert = new JSONObject();
		jsonAlert.put("assetid", alert.getName());
		for(String key : alert.getKeys()){
			if(!StringUtils.startsWith(key, "_")){
				jsonAlert.put(key, alert.get(key));
			}
		}
		jsonResult.add(jsonAlert);
	}
	jsonStr = jsonResult.toString();
	
	Map<String, Integer> alertMap = result.getMap(StateConstants.RAW_ALERT, false, true);
	Map<String,Map<String,Integer>> alertTypeMap = new HashMap();
	
	if(alertMap != null){
		TreeSet<String> sorted = new TreeSet(alertMap.keySet());
        int num = 0;
        for (String key : sorted) {
            Integer count = alertMap.get(key);
            String alertName = key;
            String type = alertName.split("\\.")[0];
            Map<String,Integer> itemCountMap = null;
            if(alertTypeMap.containsKey(type)){
            	itemCountMap = alertTypeMap.get(type);
            }else{
            	itemCountMap = new HashMap();
            }
            
            String item = alertName.split("\\.")[1];
           
            itemCountMap.put(item, count);
            alertTypeMap.put(type, itemCountMap);
            
	}
	
	if(StringUtils.containsIgnoreCase(it.getFilter(),"sensor.PSU.needalert:=true")){
	    EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
	 		      "asset*", 999999, true);	            
	    if (sresult != null && sresult.getResult() != null) {
	    	totalAssets = sresult.getTotalNum();    	
	        for (Entity s : sresult.getResult()) {
	        	if(s.contains(StateConstants.HEALTHSTATUS) && StringUtils.equalsIgnoreCase(s.get(StateConstants.HEALTHSTATUS), "seedetail")) {
	        		continue;
	        	}
	            if (s.contains(StateConstants.COMPUTETYPE)) {
	            	String computetype = s.get(StateConstants.COMPUTETYPE);
	            	if(StringUtils.equalsIgnoreCase(computetype, "warm cache")) {
	            		warmCount ++;
	            	}
	            }
	        }        
	    }
	}
 }
	
%>
    <span style="float:right;font-size:.8em">
        Total Assets: <%=result.getTotalScanned()%> &nbsp; &nbsp;
    </span>
    
   	<div style="clear:both;	display:block;text-align:left; box-shadow: 2px 2px 1px 1px rgba(34, 25, 25, 0.5);center;margin-top:30px; " class="alert alert-warning">
   		<h4>Filtered By : <input type="text" id="filter" style="width:1000px" value='<%=StringUtils.equalsIgnoreCase(it.getFilter(),"null")?"":it.getFilter()%>'> &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<input id="exebtn" class="btn btn-primary" style="position:relative;top:0px;width:100px" onclick="setfilter();" value="Submit"></h4>
   		example: owner:=tess,alert:@PingLogin,rackid:=RNO__MCC10__01-0710__33__01
   	</div>
    
    
    <table class="table table-condensed table-nonfluid">
    <tr>
    <td style="text-align:center"><b>Alerted</b><br/><div class="btn  btn-large" onclick="$.uiTableFilter($('#sTable'), '');"><%=result.getTotalNum()%></div></td>
    <% for (String datacenter : PaasContext.getListProperty("ctx.datacenters")) { %>
        <td style="text-align:center"><b><%=datacenter%></b><br/><div class="btn btn-large" onclick="filterContent('datacenter:=<%=datacenter%>');"><%=result.countEntitiesLike(StateConstants.DATACENTER, datacenter)%></div></td>
    <% } %>
    </tr></table>
     
    
    <%for(Map.Entry<String,Map<String,Integer>> entry : alertTypeMap.entrySet() ){
     String type = entry.getKey();
    %>
      <table class="table table-condensed table-nonfluid">
        <tr valign=top><td><b><%=type.toUpperCase()%></b></td>
        <%for(Map.Entry<String,Integer> itemEntry : entry.getValue().entrySet()){ 
        	String filterKey = entry.getKey()+"."+itemEntry.getKey()+".needalert";
        %>
           <td style="text-align:center"><b><%=itemEntry.getKey()%></b><br/><div class="btn btn-large" onclick="filterContent('<%=filterKey%>:=true');"><%=itemEntry.getValue()%></div></td>
        <%} %>
         </tr>
     </table>
         
    <%} %>
   
    
    
     <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>ReservedResource</b></td>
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
                <td style="text-align:center"><b><%=key%></b><br/><div class="btn btn-large" onclick="filterContent('reservedResource:=<%=key%>');"><%=count%></div></td>
<%
            }
        }
%>
    </tr></table>
       <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>ComputeType</b></td>
<%
        Map<String, Integer> computemap = result.getMap(StateConstants.COMPUTETYPE, true, false);
		int warmAlertCount = 0;
		int serverAlertCount = 0;
        if (computemap != null) {
        	
            TreeSet<String> sorted = new TreeSet(computemap.keySet());
            int num = 0;
            //int tesstotal = 0;
            for (String key : sorted) {
                Integer count = computemap.get(key);
                if(StringUtils.equalsIgnoreCase(key, "Warm Cache")){
                	warmAlertCount = count;
                }else{
                	serverAlertCount += count;
                }
                num++;
                /* if(StringUtils.equalsIgnoreCase(key, "hadoop") || StringUtils.equalsIgnoreCase(key, "cassini") || StringUtils.equalsIgnoreCase(key, "nudata") || StringUtils.equalsIgnoreCase(key, "tess")){
                	tesstotal+=count;
                } */
                if (num > 15) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><b><%=key%></b><br/><div class="btn btn-large" onclick="filterContent('computetype:=<%=key%>');"><%=count%></div></td>
<%
            }%> 
            
        <%}
%>
    </tr></table>
    
     <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>HealthStatus</b></td>
   <%
        Map<String, Integer> statusmap = result.getMap(StateConstants.HEALTHSTATUS, true, false);
        if (statusmap != null) {
            TreeSet<String> sorted = new TreeSet(statusmap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = statusmap.get(key);
                num++;
                if (num > 10) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><b><%=key%></b><br/><div class="btn btn-large" onclick="filterContent('healthstatus:=<%=key%>');"><%=count%></div></td>
<%
            }
        }
%>
    </tr></table>
    
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Owner</b></td>
   <%
        Map<String, Integer> ownermap = result.getMap(StateConstants.OWNER, true, false);
        if (ownermap != null) {
            TreeSet<String> sorted = new TreeSet(ownermap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = ownermap.get(key);
                num++;
                if (num > 10) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><b><%=key%></b><br/><div class="btn btn-large" onclick="filterContent('owner:=<%=key%>');"><%=count%></div></td>
<%
            }
        }
%>
    </tr></table>
    
   <table class="table table-condensed table-nonfluid"><tbody>
	    <tr>
	    <td style="text-align:center" ><a href="/reparo/v2/heatmap/faultyalerts"><b>Alerts</b></a></td>
	    <%if(StringUtils.isNotBlank(header) && !StringUtils.equalsIgnoreCase(header, "alertedAsset")){ 
	      String typeStr = header+".faultAlertedAsset";
	      Entity metaEntity = result.getMetadata();
	      if(metaEntity.contains(typeStr)){
	    	  Integer faultyCount = Integer.valueOf(metaEntity.get(typeStr));
	      
	    %>
	     <td style="text-align:center"><b><%=header.toUpperCase()%></b><br/><div class="btn btn-danger btn-large"><%=faultyCount%></div></td>
	    <%}} else {%>
	    <%
	     for(MetricType metricType : MetricType.values()) { 
	    	String typeStr = metricType.getType()+".faultAlertedAsset";
	    	Entity metaEntity = result.getMetadata();
	    	if(metaEntity.contains(typeStr)){
	    		String countStr = metaEntity.get(typeStr);
	    		Integer faultyCount = Integer.valueOf(metaEntity.get(typeStr));
	    	
	    %>
	    <td style="text-align:center"><b><%=metricType.getType().toUpperCase()%></b><br/><div class="btn btn-danger btn-large"><%=faultyCount%></div></td>
	    
	    
	          
	    <%}} }%>
	    
	    <% if(StringUtils.containsIgnoreCase(it.getFilter(),"sensor.PSU.needalert:=true") && totalAssets>0 && warmCount>0){%>
	    	<td style="text-align:center" >( PSU Alert Ratio | Server: <%=String.format("%.03f", (float)serverAlertCount*100/(totalAssets-warmCount))+"%"%> , Warmcache: <%=String.format("%.03f", (float)warmAlertCount*100/warmCount)+"% )"%></td>
	    <%} %>
	    
	    </tr>
    </table>
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr>
    <th>Name</th>
    <th>Rack</th>
    <th>Alerts <a href="#" id="alertPop" rel="popover" data-content="hardware status change to abnormal" data-original-title="Alerts"><i class="icon-question-sign"></i></a></th>
    <th>SKU</th>
    <th>Mfg</th>
    <th>DataCenter</th>
    <th>AlertDate</th>
    <th>Ticket</th>
    </tr></thead><tbody>
   <!--  <tr>
    <td><input type="text" style="min-width: 80px;max-width: 140px;" id = "search_assetid" oninput="static_filter()"/></td>
    <td><input type="text" id = "search_rackid"  oninput="static_filter()"/></td>
    <td><input type="text" id = "search_alerts" oninput="static_filter()" /></td>
    <td><input type="text" id = "search_sku" oninput="static_filter()" /></td>
    <td><input type="text" style="min-width: 30px;max-width: 60px;" id = "search_mfg" oninput="static_filter()"/></td>
    <td><input type="text" style="min-width: 30px;max-width: 60px;" id = "search_dc" oninput="static_filter()"/></td>
    <td><input type="text" style="min-width: 30px;max-width: 60px;" id = "search_mfg" oninput="static_filter()"/></td>
    <td><input type="text" style="min-width: 30px;max-width: 60px;" id = "search_dc" oninput="static_filter()"/></td>
    </tr> -->
    <% 
    for (Entity search : result.getResult()) {
    	String ticket = search.get(StateConstants.TICKET);
    	if(StringUtils.isBlank(ticket)) {
    		ticket="";
    	}
    %>
        <tr valign=top  class = "dataLine">
        <td nowrap>
        <a href="/reparo/v2/heatmap/metricsdetail/<%=search.getName()%>"><%=search.getName()%></a>
        </td>
        <td><a href="/reparo/racks/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a></td>
        <td><%=search.get(StateConstants.ALERT) %></td>
        <td><%=search.get(StateConstants.SKU)%></td>
        <td><%=search.get(StateConstants.MANUFACTURER)%></td>
        <td><%=search.get(StateConstants.DATACENTER)%></td>
        <td><%=search.get(StateConstants.ALERT_DATE)%></td>
        <td><%=ticket%></td>
        </tr>
    <% } %>
    </tbody></table>
    
<% 

} %>
<br/><br/>
* Managed assets are all assets with a faultdomain assigned.  
Assignment of a fault domain indicates the asset has completed the bootstrap process.<br/>
* Unregistred assets are all assets without a faultdomain.
Assignment of a fault domain is the final step of the bootstrap process.<br/>
</div>
<%@include file="../apifooter.jsp"%>

<script type="text/javascript">
    $("#sTable").tablesorter();
    function filterContent(value) {
    	var type = "<%=header%>";
    	if(type == 'alertedAsset'){
    		type = '';
    	}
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
    		window.location.href = "/reparo/v2/heatmap/alerted?filter=all&type="+type;
    	} else {
    		window.location.href = "/reparo/v2/heatmap/alerted?filter="+param+"&type="+type;    		
    	}   	
    } 
    function static_filter(){
    	var totalResult = '<%=jsonStr%>';
    	var assetid = $("#search_assetid").val();
    	var rackid = $("#search_rackid").val();
    	var alerts = $("#search_alerts").val();
    	var sku = $("#search_sku").val();
    	var mfg = $("#search_mfg").val();
    	var dc = $("#search_dc").val();
    	
    	var jsonResult = JSON.parse(totalResult);
    	var filterResult = []
    	for(var index in  jsonResult){
    		var comparedCount = 6;
    		var alert = jsonResult[index];
    		try {
        		if(assetid != ''){
        			if(alert.assetid.indexOf(assetid) > -1 || alert.assetid.indexOf(assetid.toUpperCase()) > -1){
        				comparedCount -= 1;
        			}
        		}else{
        			comparedCount -= 1;
        		}
        		if(rackid != ''){
        			if(alert.rackid.indexOf(rackid) > -1 || alert.rackid.indexOf(rackid.toUpperCase())> -1){
        				comparedCount-=1;
        			}
        		}else{
        			comparedCount -= 1;
        		}
        		if(alerts != ''){
        			if(alert.alert.indexOf(alerts) > -1 || alert.alert.indexOf(alerts.toUpperCase())> -1){
        				comparedCount-=1;
        			}
        		}else{
        			comparedCount -= 1;
        		}
        		if(sku!= ''){
        			if(alert.sku.indexOf(sku)> -1 || alert.sku.indexOf(sku.toUpperCase()) > -1){
        				comparedCount -= 1;
        			}
        		}else{
        			comparedCount -= 1;
        		}
        		if(mfg!= ''){
        			if(alert.manufacturer.indexOf(mfg) > -1 || alert.manufacturer.indexOf(mfg.toUpperCase()) > -1){
        				comparedCount -= 1;
        			}
        		}else{
        			comparedCount -= 1;
        		}
        		if(dc != ''){
        			if(alert.datacenter.indexOf(dc) > -1 || alert.datacenter.indexOf(dc.toUpperCase()) > -1){
        				comparedCount -= 1;
        			}
        		}else{
        			comparedCount -= 1;
        		}
        		if(comparedCount == 0){
        			filterResult.push(alert);
        		}
			} catch (e) {
				console.log('error alert '+JSON.stringfy(alert));
			}
    	}
    	
    	var filterTrs = '';
    	var fields = ['assetid','rackid','alert','sku','manufacturer','datacenter']
    	var trs = '';
    	for(var index in filterResult){
    		var alert = filterResult[index];
    		var assetid = alert.assetid;
    		var rackid  = alert.rackid;
    		var tr = '<tr valign=top class="dataLine">';
    		for(var attr in  fields){
    			var td  = '';
    			var fieldName = fields[attr];
    			if(fieldName == 'assetid'){
    				td = '<td nowrap>'+
            		'<a href="/reparo/assets/'+rackid+'/'+assetid+'">'+assetid+'</a></td>';
    			}else if(fieldName == 'rackid'){
    				td = '<td> <a href="/reparo/racks/'+rackid+'">'+rackid+'</a></td>'
    			}else{
    				td = '<td>'+alert[fieldName]+'</td>'
    			}
    			tr+=td;
    		}
    		tr+='</tr>';
    		trs += tr;
    	}
    	$("#sTable").find('tr[class="dataLine"]').each(function(){
    		$(this).remove();
    	});
    	$("#sTable").find('tr:last').after(trs);
    }
</script>
