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
<%@page import="com.ebay.cloud.reparo.db.DBAccess" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@page import="java.util.Date" %>
<%@page import="com.ebay.cloud.reparo.ipmi.LOMAutoAlertSetting" %>
<%@page import="com.ebay.cloud.reparo.ipmi.IPMIStatusAccess" %>
<%@page import="com.ebay.cloud.reparo.ipmi.IPMIStatus" %>
<%@page import="com.ebay.cloud.reparo.snow.service.TraceAndSnowService" %>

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


HashMap<String, String> assetSKUMap = new HashMap<String, String>();
HashMap<String, String> assetTicketMap = new HashMap<String, String>();
HashMap<String, String> assetRackMap = new HashMap<String, String>();
HashMap<String, String> assetStatusMap = new HashMap<String, String>();
HashMap<String, String> assetTypeMap = new HashMap<String, String>();
HashMap<String, String> skuRatioMap = new HashMap<String, String>();
HashMap<String, String> rackSwitchMap = new HashMap<String, String>();
try{
	assetSKUMap = (HashMap)CacheManager.getInstance().get("assetSKUMap");
	assetTicketMap = (HashMap)CacheManager.getInstance().get("assetTicketMap");
	assetRackMap = (HashMap)CacheManager.getInstance().get("assetRackMap");
	assetStatusMap = (HashMap)CacheManager.getInstance().get("assetStatusMap");
	assetTypeMap = (HashMap)CacheManager.getInstance().get("assetTypeMap");
	rackSwitchMap = (HashMap)CacheManager.getInstance().get("rackSwitchMap");
}catch(Exception ignore){}

if(assetSKUMap==null || assetTicketMap==null || assetRackMap==null || assetStatusMap==null || assetTypeMap==null || rackSwitchMap==null ||
assetSKUMap.size()==0 || assetTicketMap.size()==0 || assetRackMap.size()==0 || assetStatusMap.size()==0 || assetTypeMap.size()==0 || rackSwitchMap.size()==0){
	assetSKUMap = new HashMap<String, String>();
	assetTicketMap = new HashMap<String, String>();
	assetRackMap = new HashMap<String, String>();
	assetStatusMap = new HashMap<String, String>();
	assetTypeMap = new HashMap<String, String>();	
	rackSwitchMap = new HashMap<String, String>();
	try {
		EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
			      "asset*", 999999, true);
		if(result!=null && result.getTotalNum()>0) {
	      for(Entity en : result.getResult()) {
	      	if(StringUtils.isNotBlank(en.get("assetid"))){
	      		try {
	      			if(en.contains(StateConstants.TICKET) && StringUtils.isNotBlank(StateConstants.TICKET)){
	      				assetTicketMap.put(en.get("assetid"), en.get(StateConstants.TICKET));	
	      			}      			
	      			assetRackMap.put(en.get("assetid"), en.get("rackid"));
	      			assetSKUMap.put(en.get("assetid"), en.get("sku"));
		      		assetTypeMap.put(en.get("assetid"), en.get("computetype"));
		      		assetStatusMap.put(en.get("assetid"), en.get("healthstatus"));
	      		}catch(Exception ignore) {}
	      	}
	      }
		}
	}catch(Exception ignore) {}
	
	EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
	      "switch*", 999999, true);
	try {
		if(result!=null && result.getTotalNum()>0) {
	      for(Entity en : result.getResult()) {
	      	if(StringUtils.isNotBlank(en.get("rackid")) && StringUtils.isNotBlank(en.get("ip"))){
	      		try {
	      			rackSwitchMap.put(en.get("rackid")+"_"+en.get("ip").substring(0, en.get("ip").indexOf(".", en.get("ip").indexOf(".")+1)), en.get("name"));
	      		}catch(Exception ignore) {}
	      	}
	      }
		}
	}catch(Exception ignore) {}
	
	try{
		if(assetSKUMap!=null && assetSKUMap.size()>0){
			CacheManager.getInstance().set("assetSKUMap", assetSKUMap, 3600*2);	
		}
		if(assetTicketMap!=null && assetTicketMap.size()>0){
			CacheManager.getInstance().set("assetTicketMap", assetTicketMap, 3600*2);	
		}
		if(assetRackMap!=null && assetRackMap.size()>0){
			CacheManager.getInstance().set("assetRackMap", assetRackMap, 3600*2);	
		}
		if(assetStatusMap!=null && assetStatusMap.size()>0){
			CacheManager.getInstance().set("assetStatusMap", assetStatusMap, 3600*2);	
		}
		if(assetTypeMap!=null && assetTypeMap.size()>0){
			CacheManager.getInstance().set("assetTypeMap", assetTypeMap, 3600*2);	
		}
		if(rackSwitchMap!=null && rackSwitchMap.size()>0){
			CacheManager.getInstance().set("rackSwitchMap", rackSwitchMap, 3600*2);	
		}
	}catch(Exception ignore){}
	
	
}



String typeFilterValue= request.getParameter("type");
String dateFilterValue= request.getParameter("date");

if(StringUtils.isBlank(typeFilterValue)){
	typeFilterValue="Server";
}

List<LOMStatus> dateList = null;
try {
	String sql = "select distinct date from reparo_lom_status_history order by date desc";
	dateList = DBAccess.queryNewDB(LOMStatus.class,sql);	
} catch (Exception ignore) {}


if(StringUtils.isBlank(dateFilterValue)){
	if(dateList!=null && dateList.size()>0){
		dateFilterValue = dateList.get(0).getDate();
	}else{
		SimpleDateFormat dateFormat = new SimpleDateFormat("YYYY-MM-DD");
		dateFilterValue = dateFormat.format(new Date()).toString();
	}
}

int total = 0;
String assetids = "";

List<LOMStatus> lomStatusList = IPMIStatusAccess.getLatestUnpingableLomStatus(dateFilterValue, true);

for(LOMStatus lomStatus: lomStatusList){
	String assetid = lomStatus.getAssetid();
	String lomip = lomStatus.getLomip();
	if(StringUtils.isNotBlank(assetid)){
		assetids+=("'"+assetid+"',");
	}
	String type = assetTypeMap.get(assetid);
	String status = assetStatusMap.get(assetid);
	if(StringUtils.equalsIgnoreCase(status, "seedetail")){
		continue;
	}
	if(StringUtils.equalsIgnoreCase(typeFilterValue, "Server")){
		if(StringUtils.equalsIgnoreCase(type, "Warm Cache") || StringUtils.isBlank(type)){
			continue;
		}
	}else{
		if(!StringUtils.equalsIgnoreCase(type, "Warm Cache") && StringUtils.isNotBlank(type)){
			continue;
		}
	}
	total++;
}
if(StringUtils.isNotBlank(assetids)){
	assetids=assetids.substring(0, assetids.length()-1);
}
final HashMap<String, String> lomPingDateMap = new HashMap<String, String>();
try {
	String sql = "select assetid, max(date) as date from reparo_lom_status_history where assetid in ("+assetids+") and (status=0 or error_type=3) group by assetid;";
	List<LOMStatus> pingableList = DBAccess.queryNewDB(LOMStatus.class,sql);
	if(pingableList!=null && pingableList.size()>0){
		for(LOMStatus ls: pingableList){
			lomPingDateMap.put(ls.getAssetid(), ls.getDate());
		}
	}
} catch (Exception ignore) {}


%>

<br/>
<table border=0>
<tr align="left"><td>
<b>Offline LOMs&nbsp;</b>
<select id="type" name="type" style="width:150px; margin-top: 9px;" onchange="refreshContent()">
<option value="WarmCache" <%if(typeFilterValue!=null&&typeFilterValue.equalsIgnoreCase("WarmCache")){%>selected<%}%>>WarmCache</option>
<option value="Server" <%if(typeFilterValue!=null&&typeFilterValue.equalsIgnoreCase("Server")){%>selected<%}%>>Server</option>
</select>
<select id="date" name="date" style="width:150px; margin-top: 9px;" onchange="refreshContent()">
<%for (LOMStatus date: dateList){ %>
	<option value="<%=date.getDate() %>" <%if(dateFilterValue!=null&&dateFilterValue.equalsIgnoreCase(date.getDate())){%>selected<%}%>><%=date.getDate() %></option>
<%} %>
</select> 
</td></tr>
<tr><td>Total: <%=total%> &nbsp;&nbsp;&nbsp;&nbsp; 
<select id="rechecktype" name="rechecktype" style="width:100px; margin-top: 9px;">
<option value="ping" selected>Ping</option>
<option value="exist">Exist</option>
<option value="match">Match</option>
<option value="all">All</option>
</select>
<input class="btn btn btn-small" type="button" onclick="recheckContent()" value="ReCheck">
</td></tr>
</table>
<br/>
<table id="sTable2" class="tablesorter table table-bordered table-striped table-condensed">
<thead><tr><th>Asset</th><th>Check Date</th><th>Type</th><th>Pending On</th><th>Last Online Date</th><th>LOM IP</th><th>LOM Switch</th><th>Location</th><th>Region</th><th>AZ</th><th>Status</th><th>Ticket</th><th>SKU</th><th>SKU Online Ratio</th></tr></thead><tbody>
<%
int i=0;
for(LOMStatus lomStatus: lomStatusList){
	String assetid = lomStatus.getAssetid();
	String type = assetTypeMap.get(assetid);
	String status = assetStatusMap.get(assetid);
	if(StringUtils.equalsIgnoreCase(status, "seedetail")){
		continue;
	}
	if(StringUtils.equalsIgnoreCase(typeFilterValue, "Server")){
		if(StringUtils.equalsIgnoreCase(type, "Warm Cache") || StringUtils.isBlank(type) ){
			continue;
		}
	}else{
		if(!StringUtils.equalsIgnoreCase(type, "Warm Cache") && StringUtils.isNotBlank(type)){
			continue;
		}
	}
	String pendingon = lomStatus.getType();	
	if(StringUtils.isBlank(pendingon)){
		pendingon = "None";
	}
	String checkDate = lomStatus.getDate();
	int alertType = lomStatus.getError_type();
	String aType = "Unknown";
	if(alertType==1){
		aType = "Exist";
	}else if(alertType==2){
		aType = "Ping";
	}else if(alertType==4){
		aType = "Match";
	}
	String lomip = lomStatus.getLomip();
	
	String pingDate = lomPingDateMap.get(assetid);
	if(StringUtils.isBlank(assetid)){
		pingDate = "N/A"; 
	}
	if(StringUtils.isBlank(pingDate)){
		pingDate = ">30 days";
	}
	String rackid = assetRackMap.get(assetid);
	String region = StateServerUtil.getDataCenter(rackid);
	String az = lomStatus.getAz();
	String sku = assetSKUMap.get(assetid);
	String ratio = skuRatioMap.get(sku);
	if(StringUtils.isBlank(ratio)){
		int totalcount = 0;
		int unpingablecount = 0;
		for(String key: assetSKUMap.keySet()){
			if(StringUtils.equalsIgnoreCase(assetSKUMap.get(key), sku)){
				totalcount ++;
			}
		}	
		for(LOMStatus lomStatus2: lomStatusList){	
			if(StringUtils.equalsIgnoreCase(assetSKUMap.get(lomStatus2.getAssetid()), sku)){
				unpingablecount ++;
			}
		}		
		if(totalcount>0){
			ratio = String.format("%.02f", ((float)(totalcount-unpingablecount))*100/totalcount)+"%";			
		}else{
			ratio = "n/a";			
		}
		skuRatioMap.put(sku, ratio);
	}
	String switchKey = null;
	if(assetid!=null && StringUtils.isNotBlank(lomip) && StringUtils.isNotBlank(rackid)) {
		try {
			switchKey = rackid+"_"+lomip.substring(0, lomip.indexOf(".", lomip.indexOf(".")+1));
		}catch(Exception ignore) {}
	}
	String switchLabel =  null;
	if(StringUtils.isNotBlank(switchKey)) {
		switchLabel = rackSwitchMap.get(switchKey);
	}
	String ticket = "";
	if(assetid!=null){
		ticket = assetTicketMap.get(assetid);
		if(StringUtils.isBlank(ticket)){
			ticket = "none";
		}else{
			String tid = TraceAndSnowService.getService().getScTaskTicketNumber(ticket);
			if(StringUtils.isNotBlank(tid)){
				ticket = tid; 
			}
		}
	}
%>
	<tr id="tr<%=i%>"><td><%=assetid%></td><td><%=checkDate%></td><td><%=aType%></td><td><%=pendingon%></td><td><%=pingDate%></td><td><%=lomip%></td><td><%=switchLabel%></td><td><%=rackid%></td><td><%=region%></td><td><%=az%></td><td><%=status%></td><td><%=ticket%></td><td><%=sku%></td><td><%=ratio%></td></tr>
<%
i++;
} %>
</tbody>
</table>
<a href="#" id="export2" style="text-decoration:none;color:#000;background-color:#ddd;border:1px solid #ccc;padding:8px;">Download Excel</a>
<script type="text/javascript">
function refreshContent() {
	window.location.href = "/reparo/tools/unpingableloms?type="+$("#type option:selected").val()+"&date="+$("#date option:selected").val();    	
}

function recheckContent() {
	window.location.href = "/reparo/tools/unpingableloms?recheck=true&type="+$("#type option:selected").val()+"&rechecktype="+$("#rechecktype option:selected").val()+"&date="+$("#date option:selected").val();    	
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

$("#export2").on('click', function (event) {
    exportTableToCSV.apply(this, [$('#sTable2'), 'export.csv']);
});
</script>


<br/>

<script type="text/javascript">
$("#sTable2").tablesorter();
</script>
<%@include file="../../apifooter.jsp"%>
