<%@page import="java.util.List" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.Set" %>
<%@page import="java.util.HashSet" %>
<%@page import="java.util.HashMap" %>
<%@page import="com.google.gson.JsonParser" %>
<%@page import="com.google.gson.JsonArray" %>
<%@page import="com.google.gson.JsonObject" %>
<%@page import="com.google.gson.JsonElement" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.ArrayList" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>


<script src="/js/<%=PaasContext.getBuildId()%>/reparoapi.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/reparoui.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/reparoutil.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/reparochart.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/reparohb.js" type="text/javascript"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/d3.v3.min.js" type="text/javascript"></script>
<link rel="shortcut icon" href="/img/<%=PaasContext.getBuildId()%>/favicon.ico" type="image/vnd.microsoft.icon" />
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/bootstrap.min.css"/>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/bootstrap-responsive.min.css"/>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/reparo.css"/>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquerysteps.css"/>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/font-awesome-4.5.0/css/font-awesome.min.css"/>
<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/tooltipster.css" />
<link rel="alternative" type="application/rss+xml" href="/reparo/rss/*" title="Reparo Activity Feed" />

<link rel="stylesheet" type="text/css" href="/css/<%=PaasContext.getBuildId()%>/jquery-ui.css"/>
<script src="/js/<%=PaasContext.getBuildId()%>/bootstrap.min.js"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/knob.js"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/nav.js"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/position.js"></script>
<script src="/js/<%=PaasContext.getBuildId()%>/jquery.tooltipster.min.js"></script>

<style type="text/css">
/* Table Head */
.detail thead th {
background-color: rgb(81, 130, 187);
color: #000000;
border-bottom-width: 0;
text-align: center;
font-family:Serif,Monospace;
font-style:normal;
font-weight:bold;
font-size:1.0em;
}
.faulty thead th {
color: #000000;
border-bottom-width: 0;
text-align: left;
font-family:Serif,Monospace;
font-style:normal;
font-weight:bold;
font-size:1.0em;
}
.faulty td{
    font-family:Serif,Monospace;
	font-style:normal;
	font-weight:normal;
	font-size:0.9em;
}
.cp {
font-family:Serif,Monospace;
font-style:normal;
font-weight:bold;
font-size:0.8em;
}

/* Column Style */
.detail td {
color: #000;
}
/* Heading and Column Style */
.detail tr, .detail th {
border-width: 1px;
border-radius: 3px 3px 3px 3px;
border-color: rgb(81, 130, 187);
}

/* Padding and font style */
.detail td {
padding: 5px 15px;
font-size: 12px;
font-family: Verdana;
font-weight: bold;
}
</style>


<%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		Entity metricEntity = null;
		if(null != result){
			metricEntity = result.getSingle();
		}
		List<String> metricItems = new ArrayList<String>();
		String assetid = it.getId();
		Map<String,List<String>> metricMap = new HashMap<String,List<String>>();
		Map<String,JsonArray> faultyMap = new HashMap<String,JsonArray>();
		Map<String,JsonArray> historyFaultyMap = new HashMap<String,JsonArray>();
		Entity previousMetricEntity = null;
		Entity currentMetricEntity = null;
		if(null != metricEntity){
			for(String key : metricEntity.getKeys()){
				if(StringUtils.endsWithIgnoreCase(key, "needalert")){
					String[] typeStrings = key.split("\\.");
					String component = typeStrings[0];
					if(!StringUtils.equalsIgnoreCase(component, "sensor")) continue;
					String item = typeStrings[1];
					List<String> items = null;
					if(metricMap.containsKey(component)){
						items = metricMap.get(component);
					}else{
						items = new ArrayList<String>();
					}
					items.add(item);
					metricMap.put(component, items);
				}else if(StringUtils.endsWithIgnoreCase(key, "faulty")){
					String faultyRecordString = metricEntity.get(key);
					String faultyType = key.split("\\.")[0];
					JsonArray faultyJsonArray = null;
					if(StringUtils.isNotBlank(faultyRecordString)){
						faultyJsonArray = new JsonParser().parse(faultyRecordString).getAsJsonArray();
					}
					if(null != faultyJsonArray){
						faultyMap.put(faultyType, faultyJsonArray);
					}
				}else if(StringUtils.endsWithIgnoreCase(key, "history")){
					String faultyRecordString = metricEntity.get(key);
					String faultyType = key.split("\\.")[0];
					JsonArray faultyJsonArray = null;
					if(StringUtils.isNotBlank(faultyRecordString)){
						faultyJsonArray = new JsonParser().parse(faultyRecordString).getAsJsonArray();
					}
					if(null != faultyJsonArray){
						historyFaultyMap.put(faultyType, faultyJsonArray);
					}
				}
			}
		    previousMetricEntity = metricEntity.getSingleChild("previous");
			currentMetricEntity = metricEntity.getSingleChild("current");
		}
		for(Map.Entry<String,List<String>> entry : metricMap.entrySet()){
			String component = entry.getKey();
			List<String> items = entry.getValue();
			
  %>
<div class="span12 box" style="margin: 4px;">
	<div class="box-header" style="background: #EFEFEF">
		<i class="icon-briefcase"></i><%=component%>
	</div>
	<div class="box-table">
	  
	  <div style="margin-top: 20px;margin-left: 40px;margin-right: 5px;" class="container">
	     <div class="row"> 
	        <ul class="nav nav-tabs nav-stacked tabactive span1">
	             <%
	              for(String item : items){
	             %>
	             <li class="cp"><a href="#<%=item%>_<%=assetid%>" data-toggle="pill"><%=item.toUpperCase()%></a></li>
	             <%} %>
	        </ul>
	        
	        <div class="tab-content span11" style="margin-left: 10px;">
	         <%
	         JsonParser jsonParser = new JsonParser();
	         JsonObject previousJsonObject = null;
	         JsonObject currentJsonObject = null;
	         if(null != previousMetricEntity){
	        	 String componenetDetail = previousMetricEntity.get(component);
	        	 if(StringUtils.isNotBlank(componenetDetail)){
	        		 previousJsonObject = jsonParser.parse(componenetDetail).getAsJsonObject();
	        		 
	        	 }
	         }
	         if(null != currentMetricEntity){
	        	 String componenetDetail = currentMetricEntity.get(component);
	        	 if(StringUtils.isNotBlank(componenetDetail)){
	        		 currentJsonObject = jsonParser.parse(componenetDetail).getAsJsonObject();
	        	 }
	         }
	         for(String item: items) { 
	        	 JsonArray premetricArray = null;
	        	 JsonArray curmetricArray = null;
	        	 Map<String,String> premetricMap = new HashMap<String,String>();
	        	 Map<String,String> alertTimeMap = new HashMap<String,String>();
	        	 Map<String,String> curmetricMap = new HashMap<String,String>();
	        	 Set<String> itemMetrcis = new HashSet<String>();
	        	 if(null != previousJsonObject){
	        		 premetricArray = previousJsonObject.has(item)?previousJsonObject.getAsJsonArray(item):null;
	        		 if(null != premetricArray){
	        			 for(JsonElement element : premetricArray){
	        				 JsonObject ele = element.getAsJsonObject();
	        				 String name  = ele.get("name").getAsString();
	        				 String checkTime = null;
	        				 if(ele.has("checkTime")){
	        					 checkTime = ele.get("checkTime").getAsString();
	        				 }
	        				 String value = ele.get("status").getAsString()+" | "+ele.get("value").getAsString();
	        				 if(StringUtils.isNotBlank(checkTime)){
	        					 checkTime = checkTime.substring(0,checkTime.indexOf("GMT") - 1).trim();
	        					 value += " | "+checkTime;
	        				 }
	        				 if(ele.has("alertTime")){
	        					 String alertTime = ele.get("alertTime").getAsString();
	        					 alertTime = alertTime.substring(0,alertTime.indexOf("GMT") - 1).trim();
	        					 alertTimeMap.put(name,alertTime);
	        				 }
	        				 premetricMap.put(name, value);
	        				 itemMetrcis.add(name);
	        			 }
	        		 }
	        		 
	        	 }
	        	 if(null != currentJsonObject){
	        		 curmetricArray = currentJsonObject.has(item)?currentJsonObject.getAsJsonArray(item):null;
	        		 if(null != curmetricArray){
	        			 for(JsonElement element : curmetricArray){
	        				 JsonObject ele = element.getAsJsonObject();
	        				 String checkTime = null;
	        				 if(ele.has("checkTime")){
	        					 checkTime = ele.get("checkTime").getAsString();
	        				 }
	        				 String value = ele.get("status").getAsString()+" | "+ele.get("value").getAsString();
	        				 if(StringUtils.isNotBlank(checkTime)){
	        					 checkTime = checkTime.substring(0,checkTime.indexOf("GMT") - 1).trim();
	        					 value += " | "+checkTime;
	        				 }
	        				 curmetricMap.put(ele.get("name").getAsString(), value);
	        				 itemMetrcis.add(ele.get("name").getAsString());
	        			 }
	        		 }
	        	 }
	             
	         %>
	            <div class="tab-pane"  id="<%=item%>_<%=assetid%>">
	                   <% if(itemMetrcis.size()>0){
	                	%>
	                	<table class="detail tablesorter table" style="width: 50%">
	                	<thead><tr><th>Sensor Item</th><th>Checked Healthy Status</th><th>Alerted Time</th></tr></thead>
	                	<tbody>
	                	    <% for(String metric : itemMetrcis) { 
	 	                	   String curvalue = curmetricMap.containsKey(metric)?curmetricMap.get(metric):"";
		                	   String prevalue = premetricMap.containsKey(metric)?premetricMap.get(metric):"";
		                	   boolean needhight = false;
		                	   if(StringUtils.isNotBlank(prevalue)){
		                		   if(StringUtils.isNotBlank(curvalue)){
		                			   String tmppstatus = prevalue.split("\\|")[0].trim();
			                		   String tmpcstatus = curvalue.split("\\|")[0].trim();
			                		   if(!StringUtils.equalsIgnoreCase(tmpcstatus, tmppstatus)){
			                			   needhight = true;
			                		   }
		                		   }else{
		                			   needhight = true;
		                		   }
		                		  
		                	   }
		                	   String alertedTime = alertTimeMap.containsKey(metric)?alertTimeMap.get(metric):"";
		                   %>
		                   <% if(needhight) {%>
		                   <tr><td><%=metric%></td> <td><%=prevalue%></td><td><%=alertedTime%></td></tr>
		                   <%} else{ %>
		                    <tr> <td><%=metric%></td> <td><%=prevalue%></td><td></td></tr>
		                   <%} }%>
		                 </tbody>
	                	</table>
	                   
	                      
	                   <%} else{ %>
	                        
	                        <table class="detail tablesorter table"  style="width: 96%">
	                        <thead><tr><th>Sensor Item</th> 
	                         <th>Checked Healthy Status</th>
	                         <th>Current Check Result</th>
	                         <th>Alerted Time</th>
	                         </tr></thead>
	                        <tbody>
	                       <!--  <tr><td>Temp_VR_DIMM_EF</td><td>ok | Presence detected | 2018-05-04 00:49:59</td><td>ok | 30 degrees C | 2018-05-04 00:50:18</td><td>2018-05-04 00:13:56</td></tr> -->
	                        </tbody>
	                        </table>
	                   <%} %>
	                
	                   
	            </div>
	          <%} %>
	        </div>
	     </div>
	  </div>

	  
	</div>
</div>

<%} %>

<% if(!faultyMap.isEmpty()) {
	
%>
<div class="span12 box" style="margin: 4px;">

   <div class="box-header" style="background: #EFEFEF">
	          <i class="icon-filter"></i>Faulty Alerts
   </div>
   <div class="box-table">
       <table class="faulty tablesorter table"  style="width: 100%">
       <thead>
         <tr>
              <th>Faulty Type </th>
	          <th>Faulty Item</th>
	          <th>Faulty Detail</th>
	          <!-- <th>Status</th> -->
	    </tr>
	    </thead>
	    <tbody>
	    <% for(Map.Entry<String,JsonArray> faEntry: faultyMap.entrySet()){ 
    	   
    	   String fType = faEntry.getKey();
    	   JsonArray fArray = faEntry.getValue();
    	   for(JsonElement fElement : fArray){
    		   JsonObject fJsonObject = fElement.getAsJsonObject();
    		   String type = fJsonObject.get("type").getAsString() ;
    	   
       %>
                <tr>
	             <td><%=type%></td>
	             <td> <%if(StringUtils.equalsIgnoreCase(type, "sensor")) {%>  <a href="https://wiki.vip.corp.ebay.com/display/CIE/Sensor+Alerts+Calibration"><%=fJsonObject.get("item").getAsString() %></a><%} else { %> <%=fJsonObject.get("item").getAsString() %> <% }%> </td>
	             <td><%=fJsonObject.get("faultyMessage").getAsString() %></td>
	             <%-- <td><%=fJsonObject.get("status").getAsString() %></td> --%>
	            </tr>
       
            
       <%} }%>
	      
	    </tbody>
       </table>
       
   </div>
</div>


<%}%>

<% if(!historyFaultyMap.isEmpty()){ %>
<div class="span12 box" style="margin: 4px;">
	<div class="box-header" style="background: #EFEFEF">
		<i class="icon-th-list"></i>
		<a data-toggle="collapse" href="#div_historyFaultyMap_collapse_<%=assetid%>" role="button" aria-expanded="true"
		   aria-controls="div_historyFaultyMap_collapse_<%=assetid%>">Faulty Alerts History</a>
	</div>
	<div class="collapse" id="div_historyFaultyMap_collapse_<%=assetid%>">
		<div class="box-table">
			<table class="faulty tablesorter table" style="width: 100%">
				<thead>
				<tr>
					<th>Faulty Item</th>
					<th>Faulty Detail</th>
					<th>CreateTime</th>
					<th>Faulty Type</th>
				</tr>

				</thead>
				<tbody>
				<% for (Map.Entry<String, JsonArray> faEntry : historyFaultyMap.entrySet()) {
					String fType = faEntry.getKey();
					JsonArray fArray = faEntry.getValue();
					for (JsonElement fElement : fArray) {
						JsonObject fJsonObject = fElement.getAsJsonObject();%>
				<tr>
					<td><%=fJsonObject.get("item").getAsString() %>
					</td>
					<td><%=fJsonObject.get("faultyMessage").getAsString() %>
					</td>
					<td><%=fJsonObject.get("createTime").getAsString() %>
					</td>
					<td><%=fJsonObject.get("type").getAsString() %>
					</td>
				</tr>

				<%
						}
					}
				%>
				</tbody>
			</table>
		</div>
	</div>
	<div >
		<span style="font-size:0.8em;">Note:Reparo has frequency collection of asset metrics,here is the table showing the faulty alert records during every checking.</span>&nbsp;&nbsp;
	</div>
</div>
   
<%} %>


<script type="text/javascript">
$(function(){
	$('.nav').each(function(){
		$(this).find("li:first").addClass("active");
	});
	$('.tab-content').each(function(){
		$(this).find('div:first').addClass("active");
	});
    //loadPowerHistory();
});

$(".table").each(function(){
	$(this).tablesorter();
});



</script>

