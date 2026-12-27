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
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="metrics" />
</jsp:include>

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

<div id="div_power_history"  class="span12 box" style="margin:4px; visibility: hidden; height:0px !important">
	<div class="box-header" style="background: #EFEFEF">
		<a  data-toggle="collapse" href="#div_power_diagram_collapse" role="button" aria-expanded="false"
		   aria-controls="div_power_diagram_collapse">Power</a>
	</div>
	<div class="collapse in" id="div_power_diagram_collapse">
		<div class="box-table">
			<div id='div_power_history_chart' style='min-width: 400px; height: 200px; margin: 0 auto'></div>
		</div>
	</div>
</div>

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
	             <li class="cp"><a href="#<%=item%>" data-toggle="pill"><%=item.toUpperCase()%></a></li>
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
	            <div class="tab-pane"  id="<%=item%>">
	                   <% if(itemMetrcis.size()>0){
	                	%>
	                	<table class="detail tablesorter table" style="width: 96%">
	                	<thead><tr><th>Sensor Item</th><th>Checked Healthy Status</th><th>Current Check Status</th><th>Alerted Time</th></tr></thead>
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
		                   <tr><td><%=metric%></td> <td><%=prevalue%></td><td><%=curvalue%></td><td><%=alertedTime%></td></tr>
		                   <%} else{ %>
		                    <tr> <td><%=metric%></td> <td><%=prevalue%></td><td><%=curvalue%></td><td></td></tr>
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
		<a data-toggle="collapse" href="#div_historyFaultyMap_collapse" role="button" aria-expanded="false"
		   aria-controls="div_historyFaultyMap_collapse">Faulty Alerts History</a>
	</div>
	<div class="collapse" id="div_historyFaultyMap_collapse">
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
	<div class="box-footer ">
		<span style="font-size:0.8em;">Note:Reparo has frequency collection of asset metrics,here is the table showing the faulty alert records during every checking.</span>&nbsp;&nbsp;
	</div>
</div>
   
<%} %>

<%@include file="../../apifooter.jsp"%>

<script type="text/javascript">
$(function(){
	$('.nav').each(function(){
		$(this).find("li:first").addClass("active");
	});
	$('.tab-content').each(function(){
		$(this).find('div:first').addClass("active");
	});
    loadPowerHistory();
});

$(".table").each(function(){
	$(this).tablesorter();
});

function loadPowerHistory(){
    $.ajax({
		url:"/reparo/v2/utilization/power/search/history?output=json",
        data:'["<%=assetid%>"]',
        contentType:"application/json",
        type: 'POST',
        dataType : 'JSON',
        cache : false,
		success:function(data){
			if(data.hasOwnProperty('<%=assetid%>')){
                generatePowerChart(data)
			}
		},
		error:function(){

		}

	})
}

function generatePowerChart(data){
		var yAxisTitle = '';
		var powerSerie = [];
		var maxValue=10;
		var minValue =10000;
		var powerHistory = data.<%=assetid%>;
		if(powerHistory.length>0){
		    for(var i =powerHistory.length-1; i>=0; i--){
				if(powerHistory[i].status=='OK'){
                    powerSerie.push([powerHistory[i].createDate,parseFloat(powerHistory[i].value)]);
                    if(yAxisTitle.length==0&&(powerHistory[i].Comments&&powerHistory[i].Comments!='')){
                        yAxisTitle = powerHistory[i].Comments;
					}
					if(parseFloat(powerHistory[i].value)>maxValue){
                        maxValue = parseFloat(powerHistory[i].value)+10;
					}
					if(parseFloat(powerHistory[i].value)<minValue){
                        minValue = parseFloat(powerHistory[i].value) -10;
					}

                }else{
                    powerSerie.push([powerHistory[i].createDate,0]);
                }
			}
			if(minValue<0||minValue==10000){
                minValue=0;
			}
			if(yAxisTitle.length==0){
		        yAxisTitle='Asset Power';
			}
			$('#div_power_history_chart').highcharts({
				title:{text:''},
				chart:{zoomType: 'xy',type: 'spline'},
				legend:{layout: 'vertical',align: 'left',x: 120,verticalAlign: 'top',y: 100,floating: true,backgroundColor: '#FFFFFF'},
				xAxis:{
                    type:'datetime',
					labels:{
                        overflow: 'justify'
					},
					title:{
                        text:''
					},
                    dateTimeLabelFormats:{
                        hour: '%H:%M',
                        day: '%e. %b'
					},
				},
				tooltip:{
				    valueSuffix: 'watts'
				},
				yAxis:{
				  title:{
				      text: 'Asset Power Measurement'
				  },
					min:minValue,
					max:maxValue
				},
                plotOptions: {
                    spline: {
                        dataLabels: {
                            enabled: true
                        },
                        enableMouseTracking: true,
                        states: {
                            hover: {
                                lineWidth: 5
                            }
                        }
                    },
                },
				series:[{
				    name:yAxisTitle,
					data:powerSerie,
                    zones:[{
                        value: 10,
                        color: '#FE2E2E'
                    },{
                        value: 80,
                        color: '#FAAC58'
                    }, {
                        color: '#7cb5ec'
                    }]
				}]
			});
			$('#div_power_history').css("visibility","")
			$('#div_power_history').css("height","240px");
		}
}

</script>

