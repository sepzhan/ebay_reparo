<%@page import="java.util.Map" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.Arrays" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.ipmi.LOMStatus" %>
<%@page import="com.ebay.cloud.reparo.ipmi.RegionStatus" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.multisku.SKUHelper" %>
<%@page import="com.ebay.cloud.reparo.index.SearchIndex" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="com.ebay.cloud.reparo.util.Chart" %>
<%@page import="com.ebay.cloud.reparo.cache.CacheManager" %>

<%@page import="com.ebay.cloud.reparo.ipmi.LOMAutoAlertSetting" %>
<%@page import="com.ebay.cloud.reparo.ipmi.IPMIStatusAccess" %>
<%@page import="com.ebay.cloud.reparo.ipmi.IPMIStatus" %>
<%@page import="java.util.concurrent.*" %>
<%@page import="com.ebay.cloud.reparo.util.LOG" %>


<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<%
String owner = StringUtils.isNotBlank((String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))
       			? (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)
       			: "Default to be ticket owner";

LOMAutoAlertSetting lomAutoAlertSetting = null;
List<LOMAutoAlertSetting> lomAutoAlertSettingList = IPMIStatusAccess.getLomAutoAlertSettings();
if(lomAutoAlertSettingList!=null && lomAutoAlertSettingList.size()>0){
	lomAutoAlertSetting = lomAutoAlertSettingList.get(0);
}else{
	lomAutoAlertSetting = new LOMAutoAlertSetting();
	lomAutoAlertSetting.setInterval_days(1);
	lomAutoAlertSetting.setThreshold(30);
}
List<LOMStatus> lomStatusList = (List<LOMStatus>)CacheManager.getInstance().get("ipmi.lomhistroy");
HashMap<String, ArrayList<LOMStatus>> lomStatusDateMap = new HashMap<String, ArrayList<LOMStatus>>();
List<String> dateList = new ArrayList<String>();
if(lomStatusList==null || lomStatusList.size()==0) {
	lomStatusList = IPMIStatusAccess.getLomStatus();
	
	if(lomStatusList!=null && lomStatusList.size()>0) {
		
		EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
  		      "asset*", 999999, true);
  		
  		final HashMap<String, String> assetRegionMap = new HashMap<String, String>();
  		final HashMap<String, String> assetRackMap = new HashMap<String, String>();
  		final HashMap<String, String> assetStatusMap = new HashMap<String, String>();
  		final HashMap<String, String> assetTypeMap = new HashMap<String, String>();
  		try {
  			if(result!=null && result.getTotalNum()>0) {
  		      for(Entity en : result.getResult()) {
  		      	if(StringUtils.isNotBlank(en.get("assetid"))){
  		      		try {
  		      			assetRackMap.put(en.get("assetid"), en.get("rackid"));
  		          		assetRegionMap.put(en.get("assetid"), StateServerUtil.getDataCenter(en.get("rackid")));
	  		      		assetTypeMap.put(en.get("assetid"), en.get("computetype"));
	  		      		assetStatusMap.put(en.get("assetid"), en.get("healthstatus"));
  		      		}catch(Exception ignore) {}
  		      	}
  		      }
  			}
  		}catch(Exception ignore) {}
  		
  		final Map<String, String> rackSwitchMap = Collections.synchronizedMap(new HashMap<String, String>());
  		result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
  		      "switch*", 999999, true);
  		ExecutorService executorService = PaasContext.newFixedThreadPool(200, 3000);
  		try {
  			if(result!=null && result.getTotalNum()>0) {
			    for(final Entity en : result.getResult()) {
				   	executorService.submit(new Callable<Void>() {
						public Void call() throws Exception {
					      	if(StringUtils.isNotBlank(en.get("rackid")) && StringUtils.isNotBlank(en.get("ip"))){
					      		try {
					      			rackSwitchMap.put(en.get("rackid")+"_"+en.get("ip").substring(0, en.get("ip").indexOf(".", en.get("ip").indexOf(".")+1)), en.get("name"));
					      			
						      		EntityResult subnetResult = StateServer.getInstance().getSubnetFromSwitch(en.get("ip"), StateServer.SOURCE.DEFAULT);
									if (subnetResult != null && subnetResult.getTotalNum() == 1) {
										String v = subnetResult.getResult().get(0).getName();
										if(StringUtils.endsWithIgnoreCase(v, "/24")){
											rackSwitchMap.put(en.get("rackid")+"_"+v.substring(0, v.indexOf(".", v.indexOf(".", v.indexOf(".")+1)+1)), en.get("name"));	
										}	  						
									}
					      		}catch(Exception ignore) {}
					      		
					      	}
					      	return null;
						}
					});
			    }
	  		    executorService.shutdown();
	            try {
	            	executorService.awaitTermination(10, TimeUnit.MINUTES);
	            } catch (Exception ex) {
	            	LOG.ERROR(LOMAutoAlertSetting.class, "lom alerts switch map timed out");
	            }
  			}
  		}catch(Exception ignore) {}
  		
  		for(LOMStatus lomStatus: lomStatusList) {
  			String assetid = lomStatus.getAssetid();
  			String lomip = lomStatus.getLomip();
  			lomStatus.setRegion(assetRegionMap.get(assetid));
  			lomStatus.setRackid(assetRackMap.get(assetid));
  			lomStatus.setHealthstatus(assetStatusMap.get(assetid));
  			lomStatus.setComputetype(assetTypeMap.get(assetid));
			String switchKey = null;
			String switchKey2 = null;
			if(assetid!=null && StringUtils.isNotBlank(lomip) && StringUtils.isNotBlank(assetRackMap.get(assetid))) {
				try {
					switchKey = assetRackMap.get(assetid)+"_"+lomip.substring(0, lomip.indexOf(".", lomip.indexOf(".")+1));
					switchKey2 = assetRackMap.get(assetid)+"_"+lomip.substring(0, lomip.indexOf(".", lomip.indexOf(".", lomip.indexOf(".")+1)+1));
				}catch(Exception ignore) {}
			}
			String switchLabel =  null;
			if(StringUtils.isNotBlank(switchKey2)) {
				switchLabel = rackSwitchMap.get(switchKey2);
			}
			if(StringUtils.isBlank(switchLabel)){
				if(StringUtils.isNotBlank(switchKey)) {
					switchLabel = rackSwitchMap.get(switchKey);
				}
			}
			lomStatus.setSwitchLabel(switchLabel);
			String date = lomStatus.getDate();
			ArrayList<LOMStatus> lomByDateList = lomStatusDateMap.get(date);
			if(lomByDateList==null){
				lomByDateList = new ArrayList<LOMStatus>();
				lomByDateList.add(lomStatus);
				lomStatusDateMap.put(date, lomByDateList);
			}else{
				lomByDateList.add(lomStatus);
			}
  		}
  		
  		dateList = Arrays.asList(lomStatusDateMap.keySet().toArray(new String[0]));
  		Collections.sort(dateList);
  		
  		String latestDate = null;
  		if(dateList!=null && dateList.size()>0){
  			latestDate = dateList.get(dateList.size()-1);
  		}
  		
  		if(StringUtils.isNotBlank(latestDate)){
  			for(LOMStatus lomStatus: lomStatusList) {
  				if(StringUtils.equalsIgnoreCase(lomStatus.getDate(), latestDate)){
  					lomStatus.setLatest(true);
  				}
  			}
  		}
  		

  		if(lomStatusList!=null && lomStatusList.size()>0) {
  			CacheManager.getInstance().set("ipmi.lomhistroy", lomStatusList, 3*3600);
  		}		
	}    
}


String scookie = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE)); 
ArrayList<String> regionList=new ArrayList<String>();
ArrayList<String> rackList=new ArrayList<String>();
SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex("", IndexManager.TYPEAHEAD_INDEX);            
if (sindex != null && sindex.getList() != null) {
	for (Entity entity : sindex.getList()) {
		if (IndexManager.RACK.equals(entity.getType())) {
			String rackid = entity.get(StateConstants.RACKID);
			String region = StateServerUtil.getDataCenter(rackid);
			if(StringUtils.isNotBlank(region) && !regionList.contains(region)){
				regionList.add(region);
			}
			if(StringUtils.isNotBlank(rackid) && !rackList.contains(rackid)){
				rackList.add(rackid);
			}
		}
	}
}
Collections.sort(regionList);
Collections.sort(rackList);


EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
String regionFilterValue= request.getParameter("region");
if(regionFilterValue==null){
	regionFilterValue="all";
}
String seedetailFilterValue= request.getParameter("seedetail");
if(seedetailFilterValue==null){
	seedetailFilterValue="exclude";
}
String computeTypeFilterValue= request.getParameter("computetype");
if(computeTypeFilterValue==null){
	computeTypeFilterValue="all";
}
String baselineDate= request.getParameter("baselinedate");
if(baselineDate==null){
	baselineDate=dateList.get(dateList.size()-2);
}
String targetDate= request.getParameter("targetdate");
if(targetDate==null){
	targetDate=dateList.get(dateList.size()-1);
}
String threshold= request.getParameter("threshold");
if(threshold==null){
	threshold="30";
}
int thresholdNumber = Integer.parseInt(threshold);


String baselineDate2= request.getParameter("baselinedate2");
if(baselineDate2==null){
	baselineDate2=dateList.get(dateList.size()-2);
}
String targetDate2= request.getParameter("targetdate2");
if(targetDate2==null){
	targetDate2=dateList.get(dateList.size()-1);
}
String threshold2= request.getParameter("threshold2");
if(threshold2==null){
	threshold2="30";
}
int thresholdNumber2 = Integer.parseInt(threshold2);



String filterRegion= request.getParameter("filterregion");
if(filterRegion==null){
	filterRegion="none";
}

String filterDate= request.getParameter("filterdate");
if(filterDate==null){
	filterDate="none";
}

String filterType= request.getParameter("filtertype");
if(filterType==null){
	filterType="all";
}

String filterRack= request.getParameter("filterrack");
if(filterRack==null){
	filterRack="none";
}

HashMap<String, RegionStatus> baselineRegionMap = new HashMap<String, RegionStatus>();
HashMap<String, RegionStatus> baselineSwitchMap = new HashMap<String, RegionStatus>();

ArrayList<LOMStatus> baselineLomList = lomStatusDateMap.get(baselineDate);
if(baselineLomList!=null){
	for (LOMStatus lomstatus: baselineLomList){
		try{
			String region = lomstatus.getRegion();
			if(StringUtils.isNotBlank(region)){
				RegionStatus rs = baselineRegionMap.get(region);
				if (rs==null){
					rs = new RegionStatus();
					rs.setRegionName(region);
				}
				rs.setTotoal(rs.getTotoal()+1);
				if(lomstatus.getStatus()>0 && lomstatus.getError_type()<3){
					rs.setUnpingableTotal(rs.getUnpingableTotal()+1);
				}else{
					rs.setPingableTotal(rs.getPingableTotal()+1);
				}
				baselineRegionMap.put(region, rs);
			}
			RegionStatus rs = baselineRegionMap.get("all");
			if (rs==null){
				rs = new RegionStatus();
				rs.setRegionName("all");
			}
			rs.setTotoal(rs.getTotoal()+1);
			if(lomstatus.getStatus()>0 && lomstatus.getError_type()<3){
				rs.setUnpingableTotal(rs.getUnpingableTotal()+1);
			}else{
				rs.setPingableTotal(rs.getPingableTotal()+1);
			}
			baselineRegionMap.put("all", rs);
		}catch(Exception ignore){}
		
		try{
			String switchLabel = lomstatus.getSwitchLabel();
			if(StringUtils.isNotBlank(switchLabel)){
				RegionStatus rs = baselineSwitchMap.get(switchLabel);
				if (rs==null){
					rs = new RegionStatus();
					rs.setRegionName(switchLabel);
				}
				rs.setTotoal(rs.getTotoal()+1);
				if(lomstatus.getStatus()>0 && lomstatus.getError_type()<3){
					rs.setUnpingableTotal(rs.getUnpingableTotal()+1);
				}else{
					rs.setPingableTotal(rs.getPingableTotal()+1);
				}
				baselineSwitchMap.put(switchLabel, rs);
			}
			
		}catch(Exception ignore){}
	}
}

HashMap<String, RegionStatus> targetRegionMap = new HashMap<String, RegionStatus>();
HashMap<String, RegionStatus> targetSwitchMap = new HashMap<String, RegionStatus>();

ArrayList<LOMStatus> targetLomList = lomStatusDateMap.get(targetDate);
if(targetLomList!=null){
	for (LOMStatus lomstatus: targetLomList){
		try{
			String region = lomstatus.getRegion();
			if(StringUtils.isNotBlank(region)){
				RegionStatus rs = targetRegionMap.get(region);
				if (rs==null){
					rs = new RegionStatus();
					rs.setRegionName(region);
				}
				rs.setTotoal(rs.getTotoal()+1);
				if(lomstatus.getStatus()>0 && lomstatus.getError_type()<3){
					rs.setUnpingableTotal(rs.getUnpingableTotal()+1);
				}else{
					rs.setPingableTotal(rs.getPingableTotal()+1);
				}
				targetRegionMap.put(region, rs);
			}
			
			RegionStatus rs = targetRegionMap.get("all");
			if (rs==null){
				rs = new RegionStatus();
				rs.setRegionName("all");
			}
			rs.setTotoal(rs.getTotoal()+1);
			if(lomstatus.getStatus()>0 && lomstatus.getError_type()<3){
				rs.setUnpingableTotal(rs.getUnpingableTotal()+1);
			}else{
				rs.setPingableTotal(rs.getPingableTotal()+1);
			}
			targetRegionMap.put("all", rs);
		}catch(Exception ignore){}
		
		try{
			String switchLabel = lomstatus.getSwitchLabel();
			String rackid = lomstatus.getRackid();
			if(StringUtils.isNotBlank(switchLabel)){
				RegionStatus rs = targetSwitchMap.get(switchLabel);
				if (rs==null){
					rs = new RegionStatus();
					rs.setRegionName(switchLabel);
					rs.setLocation(rackid);
				}
				rs.setTotoal(rs.getTotoal()+1);
				if(lomstatus.getStatus()>0 && lomstatus.getError_type()<3){
					rs.setUnpingableTotal(rs.getUnpingableTotal()+1);
				}else{
					rs.setPingableTotal(rs.getPingableTotal()+1);
				}
				targetSwitchMap.put(switchLabel, rs);
			}
			
		}catch(Exception ignore){}
	}
}
String log = null;
for(String region: targetRegionMap.keySet()){
	RegionStatus baseResionStatus = baselineRegionMap.get(region);
	RegionStatus targetResionStatus = targetRegionMap.get(region);
	if(baseResionStatus!=null){
		float drop = ((float)baseResionStatus.getPingableTotal()/baseResionStatus.getTotoal() - (float)targetResionStatus.getPingableTotal()/targetResionStatus.getTotoal())/((float)baseResionStatus.getPingableTotal()/baseResionStatus.getTotoal());
		targetResionStatus.setDrop(drop);
		if(region.equals("all")){
			//log = baseResionStatus.getPingableTotal() + ", " + baseResionStatus.getTotoal()+ ", "+targetResionStatus.getPingableTotal()+", "+targetResionStatus.getTotoal()+", "+drop;
		}
	}
}

for(String switchLabel: targetSwitchMap.keySet()){
	RegionStatus baseResionStatus = baselineSwitchMap.get(switchLabel);
	RegionStatus targetResionStatus = targetSwitchMap.get(switchLabel);
	if(baseResionStatus!=null){
		float drop = ((float)baseResionStatus.getPingableTotal()/baseResionStatus.getTotoal() - (float)targetResionStatus.getPingableTotal()/targetResionStatus.getTotoal())/((float)baseResionStatus.getPingableTotal()/baseResionStatus.getTotoal());
		targetResionStatus.setDrop(drop);
		if(switchLabel.equals("slb03-ra028")){
			//log = baseResionStatus.getPingableTotal() + ", " + baseResionStatus.getTotoal()+ ", "+targetResionStatus.getPingableTotal()+", "+targetResionStatus.getTotoal()+", "+drop;
		}
	}
}




%>
<script type="text/javascript">	
$(window).on("load",
        function() {
        	var uid = '<%=owner%>';
        	var all = 'brakane,_REPARO_ADMIN,deayers,smbarker,antcampbell,chagray,sgritsevicz,dojuhola,trlu,elumactud,dnatter,tosborn,mraganit,conscott,cthang,julmer,dlepak,ramillard,dapardue,roclifford,jlaguio,stspindler';
        	if(!all.includes(uid)){
        		$('#td_autoalert').hide();
        	}
        	swithAutoAlert(<%=lomAutoAlertSetting.getEnabled()%>);
        	
        }
    );
    
    function refreshContent() {
    	window.location.href = "/dashboard/tools/lomalerts.jsp?region="+$("#region option:selected").val()
    			+"&seedetail="+$("#seedetail option:selected").val()
    			+"&computetype="+$("#computetype option:selected").val()
    			+"&baselinedate="+$("#baselinedate option:selected").val()
    			+"&targetdate="+$("#targetdate option:selected").val()
    			+"&threshold="+$("#threshold option:selected").val()
    			+"&baselinedate2="+$("#baselinedate2 option:selected").val()
    			+"&targetdate2="+$("#targetdate2 option:selected").val()
    			+"&threshold2="+$("#threshold2 option:selected").val()
    			+"&filterregion="+$("#filterregion option:selected").val()
    			+"&filterrack="+$("#filterrack option:selected").val()
    			+"&filtertype="+$("#filtertype option:selected").val()
    			+"&filterdate="+$("#filterdate option:selected").val();    	
    	
    }
    
    
    function swithAutoAlert(value) {
    	if(!value){
	    	$('#autoalertthreshold').prop("disabled", true);
	    	$('#autoalertdays').prop("disabled", true);
    	}else{
    		$('#autoalertthreshold').prop("disabled", false);
	    	$('#autoalertdays').prop("disabled", false);
    	}
    	
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/lomautoalert/flipstatus",
            data: JSON.stringify({'status':value}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
                	
                }else{
                	alert('flip enabled status failed');              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	   

    }
    
    
    function saveIntervalDays(value) {
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/lomautoalert/saveinterval",
            data: JSON.stringify({'value':value}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
                	
                }else{
                	alert('save auto alert interval days failed');              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	   

    }
    
    
    function saveThreshold(value) {
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/lomautoalert/savethreshold",
            data: JSON.stringify({'value':value}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
                	
                }else{
                	alert('save auto alert threshold failed');              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	   

    }
    
    
    function exportTableToCSV($table, filename) {
        var $rows = $table.find('tr:has(td),tr:has(th)'),

            // Temporary delimiter characters unlikely to be typed by keyboard
            // This is to avoid accidentally splitting the actual contents
            tmpColDelim = String.fromCharCode(11), // vertical tab character
            tmpRowDelim = String.fromCharCode(0), // null character

            // actual delimiter characters for CSV format
            colDelim = '","',
            rowDelim = '"\r\n"',

            // Grab text from table into CSV formatted string
            csv = '"' + $rows.map(function (i, row) {
                var $row = $(row), $cols = $row.find('td,th');

                return $cols.map(function (j, col) {
                    var $col = $(col), text = $col.text();

                    return text.replace(/"/g, '""'); // escape double quotes

                }).get().join(tmpColDelim);

            }).get().join(tmpRowDelim)
                .split(tmpRowDelim).join(rowDelim)
                .split(tmpColDelim).join(colDelim) + '"',



            // Data URI
            csvData = 'data:application/csv;charset=utf-8,' + encodeURIComponent(csv);

            console.log(csv);

            if (window.navigator.msSaveBlob) { // IE 10+
                //alert('IE' + csv);
                window.navigator.msSaveOrOpenBlob(new Blob([csv], {type: "text/plain;charset=utf-8;"}), "csvname.csv")
            } 
            else {
                $(this).attr({ 'download': filename, 'href': csvData, 'target': '_blank' }); 
            }
    }
    
</script>


<%="" %>
<br/>
<b>DataCenter Trend&nbsp;</b>
<select id="region" name="region" style="width:100px; margin-top: 9px;" onchange="refreshContent()">
<option value="all" <%if(StringUtils.isBlank(regionFilterValue) || StringUtils.equalsIgnoreCase(regionFilterValue, "all")){%>selected<%}%>>All</option>
<%				
      for (String key : regionList) {       			
      %>
	<option value="<%=key%>" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase(key)){%>selected<%}%>><%=key%></option>

<%} %>

</select> 

<b>SeeDetail&nbsp;</b>
<select id="seedetail" name="seedetail" style="width:100px; margin-top: 9px;" onchange="refreshContent()">
<option value="exclude" <%if(seedetailFilterValue!=null&&seedetailFilterValue.equalsIgnoreCase("exclude")){%>selected<%}%>>Exclude</option>
<option value="include" <%if(seedetailFilterValue!=null&&seedetailFilterValue.equalsIgnoreCase("include")){%>selected<%}%>>Include</option>


</select> 

<b>Compute Type&nbsp;</b>
<select id="computetype" name="computetype" style="width:100px; margin-top: 9px;" onchange="refreshContent()">
<option value="all" <%if(computeTypeFilterValue!=null&&computeTypeFilterValue.equalsIgnoreCase("all")){%>selected<%}%>>All</option>
<option value="warmcache" <%if(computeTypeFilterValue!=null&&computeTypeFilterValue.equalsIgnoreCase("warmcache")){%>selected<%}%>>WarmCache</option>
<option value="production" <%if(computeTypeFilterValue!=null&&computeTypeFilterValue.equalsIgnoreCase("production")){%>selected<%}%>>Production</option>


</select> 

<div class="row-fluid">
     <% Chart.chartLomStatus(scookie, out, 350, lomStatusList, regionFilterValue, seedetailFilterValue, computeTypeFilterValue); %>
</div>


<hr/>
<br/>
<table border=0 >
<tr align="left"><td>
<b>Alerted DCs&nbsp;</b> &nbsp;&nbsp;Baseline
<select id="baselinedate" name="baselinedate" style="width:110px; margin-top: 10px;" onchange="">
<%for (String date : dateList) {%>
	<option value="<%=date%>" <%if(baselineDate!=null&&baselineDate.equalsIgnoreCase(date)){%>selected<%}%>><%=date%></option>
<%} %>
</select>  &nbsp;&nbsp;Target
<select id="targetdate" name="targetdate" style="width:110px; margin-top: 10px;" onchange="">
<%for (String date : dateList) {%>
	<option value="<%=date%>" <%if(targetDate!=null&&targetDate.equalsIgnoreCase(date)){%>selected<%}%>><%=date%></option>
<%} %>
</select> &nbsp;&nbsp;Threshold
<select id=threshold class="span4 selector" name="threshold" style="width:110px; margin-top: 10px;" onchange="">
	<option value="10" <%if(threshold!=null&&threshold.equalsIgnoreCase("10")){%>selected<%}%>>10%</option>
	<option value="20" <%if(threshold!=null&&threshold.equalsIgnoreCase("20")){%>selected<%}%>>20%</option>
	<option value="30" <%if(threshold!=null&&threshold.equalsIgnoreCase("30")){%>selected<%}%>>30%</option>
	<option value="40" <%if(threshold!=null&&threshold.equalsIgnoreCase("40")){%>selected<%}%>>40%</option>
	<option value="50" <%if(threshold!=null&&threshold.equalsIgnoreCase("50")){%>selected<%}%>>50%</option>
	<option value="60" <%if(threshold!=null&&threshold.equalsIgnoreCase("60")){%>selected<%}%>>60%</option>
	<option value="70" <%if(threshold!=null&&threshold.equalsIgnoreCase("70")){%>selected<%}%>>70%</option>
	<option value="80" <%if(threshold!=null&&threshold.equalsIgnoreCase("80")){%>selected<%}%>>80%</option>
	<option value="90" <%if(threshold!=null&&threshold.equalsIgnoreCase("90")){%>selected<%}%>>90%</option>
</select> &nbsp;&nbsp;<input class="btn btn-primary" type="button" onclick="refreshContent();" style="margin-top:0px" value="Refresh"> &nbsp;&nbsp;

&nbsp;&nbsp;</td><td id='td_autoalert'><table border=3 style="border-color: red"><tr><td style="padding: 5px"><input id="enableautoalert" type="checkbox" style="margin-top: -2px" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getEnabled()==1){%>checked<%}%> onchange="swithAutoAlert(this.checked);">&nbsp;Enable Mail Alert &nbsp;&nbsp;Baseline
<select id="autoalertdays" name="autoalertdays" style="width:110px; margin-top: 10px;" onchange="saveIntervalDays(this.value);">
	<option value="1" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getInterval_days()==1){%>selected<%}%>>1 day ago</option>
	<option value="3" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getInterval_days()==3){%>selected<%}%>>3 days ago</option>
	<option value="7" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getInterval_days()==7){%>selected<%}%>>7 days ago</option>
</select> &nbsp;&nbsp;Threshold
<select id=autoalertthreshold class="span4 selector" name="autoalertthreshold" style="width:110px; margin-top: 10px;" onchange="saveThreshold(this.value);">
	<option value="10" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getThreshold()==10){%>selected<%}%>>10%</option>
	<option value="20" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getThreshold()==20){%>selected<%}%>>20%</option>
	<option value="30" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getThreshold()==30){%>selected<%}%>>30%</option>
	<option value="40" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getThreshold()==40){%>selected<%}%>>40%</option>
	<option value="50" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getThreshold()==50){%>selected<%}%>>50%</option>
	<option value="60" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getThreshold()==60){%>selected<%}%>>60%</option>
	<option value="70" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getThreshold()==70){%>selected<%}%>>70%</option>
	<option value="80" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getThreshold()==80){%>selected<%}%>>80%</option>
	<option value="90" <%if(lomAutoAlertSetting!=null && lomAutoAlertSetting.getThreshold()==90){%>selected<%}%>>90%</option>
</select>
</td></tr></table>
</td></tr>
</table>
<br/>
<table id="sTable" class="tablesorter table table-bordered table-condensed">
<thead><tr><th width="10%">DC</th><th width="10%">Drop %</th><th width="10%">Baseline Pingable</th><th width="10%">Baseline Total</th><th width="10%">Baseline %</th><th width="10%">Target Pingable</th><th width="10%">Target Total</th><th width="10%">Target %</th></tr></thead><tbody>
<%for(String region: targetRegionMap.keySet()){
	if(StringUtils.equalsIgnoreCase(region, "all")){
		continue;
	}
	if(targetRegionMap.get(region).getDrop()*100<=thresholdNumber){
		//continue;
	}
%>
	<tr><td><%=region%></td><td <%if( targetRegionMap.get(region).getDrop()*100 > thresholdNumber ){%>bgcolor="red"<%}else{ %>bgcolor="green"<%} %>><%=String.format("%.2f", targetRegionMap.get(region).getDrop()*100)%></td><td><%=baselineRegionMap.get(region).getPingableTotal()%></td><td><%=baselineRegionMap.get(region).getTotoal()%></td><td <%if( (float)baselineRegionMap.get(region).getPingableTotal()/baselineRegionMap.get(region).getTotoal()*100 > 90 ){%>bgcolor="green"<%}else if( (float)baselineRegionMap.get(region).getPingableTotal()/baselineRegionMap.get(region).getTotoal()*100 > 50 &&  (float)baselineRegionMap.get(region).getPingableTotal()/baselineRegionMap.get(region).getTotoal()*100 <= 90){ %>bgcolor="yellow"<%} else {%> bgcolor="red" <%} %>><%=(float)baselineRegionMap.get(region).getPingableTotal()/baselineRegionMap.get(region).getTotoal()*100%></td><td><%=targetRegionMap.get(region).getPingableTotal()%></td><td><%=targetRegionMap.get(region).getTotoal()%></td><td <%if( (float)baselineRegionMap.get(region).getPingableTotal()/baselineRegionMap.get(region).getTotoal()*100 > 90 ){%>bgcolor="green"<%}else if( (float)targetRegionMap.get(region).getPingableTotal()/targetRegionMap.get(region).getTotoal()*100 > 50 &&  (float)targetRegionMap.get(region).getPingableTotal()/targetRegionMap.get(region).getTotoal()*100 <= 90){ %>bgcolor="yellow"<%} else {%> bgcolor="red" <%} %>><%=(float)targetRegionMap.get(region).getPingableTotal()/targetRegionMap.get(region).getTotoal()*100%></td></tr>
<%} %>
</tbody>
</table>
<a href="#" id="export1" style="text-decoration:none;color:#000;background-color:#ddd;border:1px solid #ccc;padding:8px;">Export Table data into Excel</a>
<script type="text/javascript">
$("#sTable").tablesorter();
$("#export1").on('click', function (event) {
    exportTableToCSV.apply(this, [$('#sTable'), 'export.csv']);
});
function opentr(el,i) {
	var div = document.getElementById('target'+i);
	if(div!=null){
		return;
	}
    var currTR = el.parentNode.parentNode;
    var newTR = document.createElement("tr");
    newTR.innerHTML = '<td class="divtd" colspan="17"><div style="width:100%; display:none" id="target'+i+'" class="timeline-tgt"></div></td>';
    currTR.parentNode.insertBefore(newTR, currTR.nextSibling);
}

function refresh(i,region,location,baselinetotal,baselinepingable,threshold){
	var temp = document.getElementById('tr'+i).innerHTML;
	document.getElementById('tr'+i).innerHTML='<td colspan="9">'+region+' Refreshing...</td>';
	$.get("/reparo/racks/lomstatusrefresh?output=json&region="+region, function(data){        		
        if(data.status.statusCode == 200) {
        	//alert(123);
            var entity = data.result.result[0];
            var obj = eval(entity); 
            var targettotal = obj["total"];
            var targettotalpingable = obj["totalpingable"];
            var targettotalunpingable = obj["totalunpingable"];
            var dropbgcolor='green';
            if((((baselinepingable/baselinetotal)-(targettotalpingable/targettotal))/(baselinepingable/baselinetotal)*100)>threshold){
            	dropbgcolor='red';
            }
            var basebgcolor='green';
            if(((baselinepingable/baselinetotal)*100)<=90 && ((baselinepingable/baselinetotal)*100)>50){
            	basebgcolor='yellow';
            }else if(((baselinepingable/baselinetotal)*100)<=50){
            	basebgcolor='red';
            }
            
            var targetbgcolor='green';
            if(((targettotalpingable/targettotal)*100)<=90 && ((targettotalpingable/targettotal)*100)>50){
            	targetbgcolor='yellow';
            }else if(((targettotalpingable/targettotal)*100)<=50){
            	targetbgcolor='red';
            }
            
            var resultHTML = '<td>'+region+'<hr style="margin-top: 0em;margin-bottom: 0em;"/>'+
            	'<img src="/img/<%=PaasContext.getBuildId()%>/refresh.png" onclick="opentr(this,'+i+');refresh('+i+',\''+region+'\',\''+location+'\',\''+baselinetotal+'\',\''+baselinepingable+'\','+threshold+');" /></td>'+
            	'<td>'+location+'</td>'+
            	'<td bgcolor="'+dropbgcolor+'">'+parseFloat(((baselinepingable/baselinetotal)-(targettotalpingable/targettotal))/(baselinepingable/baselinetotal)*100).toFixed(2)+'</td>'+
            	'<td>'+baselinepingable+'</td>'+
            	'<td>'+baselinetotal+'</td>'+
            	'<td bgcolor="'+basebgcolor+'">'+parseFloat((baselinepingable/baselinetotal)*100).toFixed(1)+'</td>'+
            	'<td>'+targettotalpingable+'</td>'+
            	'<td>'+targettotal+'</td>'+
            	'<td bgcolor="'+targetbgcolor+'">'+parseFloat((targettotalpingable/targettotal)*100).toFixed(1)+'</td>';
            document.getElementById('tr'+i).innerHTML=resultHTML;
            
        }else{
        	alert('refresh failed');
        	document.getElementById('tr'+i).innerHTML=temp;
        }
        
	});
	
}
</script>
<br/>
<hr/>
<br/>

<table border=0 >
<tr align="left"><td>
<b>Alerted Switches&nbsp;</b> &nbsp;&nbsp;Baseline
<select id="baselinedate2" name="baselinedate2" style="width:110px; margin-top: 10px;" onchange="">
<%for (String date : dateList) {%>
	<option value="<%=date%>" <%if(baselineDate2!=null&&baselineDate2.equalsIgnoreCase(date)){%>selected<%}%>><%=date%></option>
<%} %>
</select>  &nbsp;&nbsp;Target
<select id="targetdate2" name="targetdate2" style="width:110px; margin-top: 10px;" onchange="">
<%for (String date : dateList) {%>
	<option value="<%=date%>" <%if(targetDate2!=null&&targetDate2.equalsIgnoreCase(date)){%>selected<%}%>><%=date%></option>
<%} %>
</select> &nbsp;&nbsp;Threshold
<select id=threshold2 class="span4 selector" name="threshold2" style="width:110px; margin-top: 10px;" onchange="">
	<option value="10" <%if(threshold2!=null&&threshold2.equalsIgnoreCase("10")){%>selected<%}%>>10%</option>
	<option value="20" <%if(threshold2!=null&&threshold2.equalsIgnoreCase("20")){%>selected<%}%>>20%</option>
	<option value="30" <%if(threshold2!=null&&threshold2.equalsIgnoreCase("30")){%>selected<%}%>>30%</option>
	<option value="40" <%if(threshold2!=null&&threshold2.equalsIgnoreCase("40")){%>selected<%}%>>40%</option>
	<option value="50" <%if(threshold2!=null&&threshold2.equalsIgnoreCase("50")){%>selected<%}%>>50%</option>
	<option value="60" <%if(threshold2!=null&&threshold2.equalsIgnoreCase("60")){%>selected<%}%>>60%</option>
	<option value="70" <%if(threshold2!=null&&threshold2.equalsIgnoreCase("70")){%>selected<%}%>>70%</option>
	<option value="80" <%if(threshold2!=null&&threshold2.equalsIgnoreCase("80")){%>selected<%}%>>80%</option>
	<option value="90" <%if(threshold2!=null&&threshold2.equalsIgnoreCase("90")){%>selected<%}%>>90%</option>
</select> &nbsp;&nbsp;<input class="btn btn-primary" type="button" onclick="refreshContent();" style="margin-top:0px" value="Refresh"> &nbsp;&nbsp;

&nbsp;&nbsp;</td></tr>
</table>
<br/>
<table id="sTable2" class="tablesorter table table-bordered table-condensed">
<thead><tr><th width="10%">LOM Switch</th><th width="10%">Location</th><th width="10%">Drop %</th><th width="10%">Baseline Pingable</th><th width="10%">Baseline Total</th><th width="10%">Baseline %</th><th width="10%">Target Pingable</th><th width="10%">Target Total</th><th width="10%">Target %</th></tr></thead><tbody>
<%
int i=0;
for(String region: targetSwitchMap.keySet()){
	if(StringUtils.equalsIgnoreCase(region, "all") || StringUtils.isBlank(region)){
		continue;
	}
	if(targetSwitchMap.get(region).getDrop()*100<=thresholdNumber2){
		//continue;
	}
	RegionStatus targetRs = targetSwitchMap.get(region);
	RegionStatus baseRs = baselineSwitchMap.get(region);
	if(targetRs==null || baseRs==null){
		continue;
	}
%>
	<tr id="tr<%=i%>"><td><%=region%><hr style="margin-top: 0em;margin-bottom: 0em;"/>
	<img src="/img/<%=PaasContext.getBuildId()%>/refresh.png" onclick="opentr(this,<%=i%>);refresh(<%=i%>,'<%=region%>','<%=targetRs.getLocation()%>','<%=baseRs.getTotoal()%>','<%=baseRs.getPingableTotal()%>',<%=thresholdNumber2%>);" />
	</td><td><%=targetRs.getLocation()%></td><td <%if( targetRs.getDrop()*100 > thresholdNumber2 ){%>bgcolor="red"<%}else{ %>bgcolor="green"<%} %>><%=String.format("%.2f", targetRs.getDrop()*100)%></td><td><%=baseRs.getPingableTotal()%></td><td><%=baseRs.getTotoal()%></td><td <%if( (float)baseRs.getPingableTotal()/baseRs.getTotoal()*100 > 90 ){%>bgcolor="green"<%}else if( (float)baseRs.getPingableTotal()/baseRs.getTotoal()*100 > 50 &&  (float)baseRs.getPingableTotal()/baseRs.getTotoal()*100 <= 90){ %>bgcolor="yellow"<%} else {%> bgcolor="red" <%} %>><%=(float)baseRs.getPingableTotal()/baseRs.getTotoal()*100%></td><td><%=targetRs.getPingableTotal()%></td><td><%=targetRs.getTotoal()%></td><td <%if( (float)targetRs.getPingableTotal()/targetRs.getTotoal()*100 > 90 ){%>bgcolor="green"<%}else if( (float)targetRs.getPingableTotal()/targetRs.getTotoal()*100 > 50 &&  (float)targetRs.getPingableTotal()/targetRs.getTotoal()*100 <= 90){ %>bgcolor="yellow"<%} else {%> bgcolor="red" <%} %>><%=(float)targetRs.getPingableTotal()/targetRs.getTotoal()*100%></td></tr>
<%
i++;
} %>
</tbody>
</table>
<a href="#" id="export2" style="text-decoration:none;color:#000;background-color:#ddd;border:1px solid #ccc;padding:8px;">Export Table data into Excel</a>
<script type="text/javascript">
$("#export2").on('click', function (event) {
    exportTableToCSV.apply(this, [$('#sTable2'), 'export.csv']);
});
</script>


<br/>
<hr/>
<br/>
<table border=0 style="display:none">
<tr ><td>
<b>All Racks&nbsp;</b> &nbsp;&nbsp;Rack
<select id="filterrack" name="filterrack" style="width:200px; margin-top: 10px;" onchange="">
<option value="none" <%if(filterRack==null||filterRack.equalsIgnoreCase("none")){%>selected<%}%>>please select</option>
<%for (String rack : rackList) {%>
	<option value="<%=rack%>" <%if(filterRack!=null&&filterRack.equalsIgnoreCase(rack)){%>selected<%}%>><%=rack%></option>
<%} %>
</select>  &nbsp;&nbsp;Date
<select id="filterdate" name="filterdate" style="width:110px; margin-top: 10px;" onchange="">
<option value="none" <%if(filterDate==null||filterDate.equalsIgnoreCase("none")){%>selected<%}%>>please select</option>
<%for (String date : dateList) {%>
	<option value="<%=date%>" <%if(filterDate!=null&&filterDate.equalsIgnoreCase(date)){%>selected<%}%>><%=date%></option>
<%} %>
</select> &nbsp;&nbsp;Type
<select id=filtertype class="span4 selector" name="filtertype" style="width:110px; margin-top: 10px;" onchange="">
	<option value="all" <%if(filterType==null||filterType.equalsIgnoreCase("all")){%>selected<%}%>>All</option>
	<option value="0" <%if(filterType!=null&&filterType.equalsIgnoreCase("0")){%>selected<%}%>>Pingable</option>
	<option value="1" <%if(filterType!=null&&filterType.equalsIgnoreCase("1")){%>selected<%}%>>UnPingable</option>
</select> &nbsp;&nbsp;<input class="btn btn-primary" type="button" onclick="refreshContent();" style="margin-top:0px" value="Filter">

&nbsp;&nbsp;</td></tr>
</table>
<table id="sTable2" style="display:none" class="tablesorter table table-bordered table-condensed">
<thead>
<tr align="left"><th width="15%">Rack</td><th width="15%">Lom Switch</td><th width="15%">Asset</td><th width="15%">Lom IP</td><th width="15%">Status</td><th width="15%">Date</td></tr>
</thead><tbody>
<%for(LOMStatus lomStatus: lomStatusList){
	if(!StringUtils.equalsIgnoreCase(lomStatus.getRackid(), filterRack)){
		continue;
	}
	if(!StringUtils.equalsIgnoreCase(lomStatus.getDate(), filterDate)){
		continue;
	}
	if(!StringUtils.equalsIgnoreCase("all", filterType) && ((StringUtils.equalsIgnoreCase("0", filterType) && lomStatus.getStatus()>0 && lomStatus.getError_type()<3) || (StringUtils.equalsIgnoreCase("1", filterType) && (lomStatus.getStatus()==0 || lomStatus.getError_type()>=3)) ) ){
		continue;
	}
%>	<tr><td><%=lomStatus.getRackid()%></td><td><%=lomStatus.getSwitchLabel()%></td><td><%=lomStatus.getAssetid()%></td><td><%=lomStatus.getLomip()%></td><td><%=(lomStatus.getError_type()==0 || lomStatus.getError_type()>2)?"Pingable":"UnPingable"%></td><td><%=lomStatus.getDate()%></td></tr>
<%} %>
</tbody>
</table>
<script type="text/javascript">
$("#sTable2").tablesorter();
</script>
<%@include file="../../apifooter.jsp"%>
