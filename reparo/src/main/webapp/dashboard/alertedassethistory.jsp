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
<%@page import="java.util.Calendar" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.db.DBAccess" %>
<%@page import="com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList" %>
<%@page import="java.util.Date" %>


<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="metrics" />
</jsp:include>

<script type="text/javascript">
$(document).ready(function() {
	try {
		$("#sTable").tablesorter({sortList: [[8,1]]});
	} catch(e) {
	   	console.log(e)
	}
});
function validateForm() {
	/* if($('#alerttype').val() == '') {
		alert('Please enter user id');
		return false;
	} */
	
	return true;
}
function recheckContent() {
	window.location.href = "/reparo/v2/heatmap/alertedhistory?recheck=true&alerttype="+$("#alerttype option:selected").val()+"&date="+$("#date option:selected").val();    	
}
</script>


<%

		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		List<Entity> alertsEntity = null;
		if(null != result){
			alertsEntity = result.getResult();
		}
		String header = request.getParameter("type");
		if(StringUtils.isBlank(header)){
			header = "alertedAsset";
		}
		String typeFilterValue = null;
		String dateFilterValue = null;
		String basedateFilterValue = null;
		String filterString = it.getFilter();
		String[] filters = new String[]{};
		if(filterString!=null && filterString.length()>0 && !filterString.equalsIgnoreCase("none")){
			filters = filterString.split(",");
		}
		for (String filter: filters){
			String key = filter.substring(0, filter.indexOf(":="));
			if(key.equalsIgnoreCase("type")){
				typeFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
			}else if(key.equalsIgnoreCase("date")){
				dateFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
			}else if(key.equalsIgnoreCase("baselinedate")){
				basedateFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
			}
		}

%>
<br/>
<b><font size='3'>Sensor Alert History</font></b><br/><br/>
<form method="GET" action="/reparo/v2/heatmap/alertedhistory" onsubmit="return validateForm();">   
Type&nbsp;<select id="alerttype" name="alerttype" style="width:120px; margin-top: 2px;margin-bottom: 8px;">
<option value="PSU">PSU</option>
</select>&nbsp;&nbsp;&nbsp;
Date&nbsp;<select id="date" name="date" style="width:120px; margin-top: 2px;margin-bottom: 8px;">
<%
Date dateDB = null; 
String sql = "SELECT max(createTime) as create_date FROM reparo_orch.reparo_asset_alert_event;";    		
List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql);
for (PSUBlackList tr : list){
	dateDB = tr.getCreate_date();		    		
}
Calendar calendar = Calendar.getInstance();
if(dateDB!=null){
	calendar.setTime(dateDB);
}
boolean isTop = false;
String date = DateUtil.formatLocal(calendar.getTime()).substring(0,10);
if(StringUtils.equalsIgnoreCase(date, dateFilterValue) || StringUtils.isBlank(dateFilterValue)){
	isTop = true;
}
for(int i=0;i<30;i++) {	
	if(i>0){
		calendar.add(Calendar.DAY_OF_MONTH, -1);
	}	
	date = DateUtil.formatLocal(calendar.getTime()).substring(0,10);		
%>
	<option value="<%=date%>" <%if(StringUtils.equalsIgnoreCase(date, dateFilterValue)){%>selected<%}%>><%=date%></option>
<%} %>
</select>&nbsp;&nbsp;&nbsp;
<input type="submit" value="Query" class="btn btn-primary" style="position:relative;top:-3px;width:180px">
</form>

<% if(alertsEntity!=null){ %>
Total size: <%=alertsEntity.size() %> &nbsp;&nbsp;&nbsp;<input class="btn btn btn-small" type="button" onclick="recheckContent()" value="ReCheck" <%=isTop?"":"style='display: none;'"%>">
<br/>
<br/>
<div class="box-table">
			<table id="sTable" class="tablesorter table table-striped" style="width: 100%">
				<thead>
				<tr>
					<th width="10%">Asset</th>
					<th width="10%">Rack</th>
					<th width="10%">Type</th>
					<th width="10%">SKU</th>
					<th width="10%">MFG</th>
					<th width="10%">DC</th>
					<th width="10%">Alert Date</th>
					<th width="10%">Ticket</th>
					<th width="10%">Check Date</th>
					<th width="10%">LastOk Date</th>
					<th width="10%">Blacklisted</th>
					<th width="10%">Region</th>
					<th width="10%">HealthStatus</th>					
				</tr>

				</thead>
				<tbody>
				<% for (Entity alert : alertsEntity) { %>					
				<tr>
					<td width="10%"><%=alert.getName()%></td>
					<td width="10%"><%=alert.get("rackId")%></td>
					<td width="10%"><%=alert.get("subType")%></td>
					<td width="10%"><%=alert.get("sku")%></td>
					<td width="10%"><%=alert.get("mfg")%></td>
					<td width="10%"><%=alert.get("dc")%></td>
					<td width="10%"><%=alert.get("alertTime")==null?"":alert.get("alertTime").substring(0,19)%></td>
					<td width="10%"><%=alert.get("ticket")%></td>
					<td width="10%"><%=alert.get("checkTime")==null?"":alert.get("checkTime").substring(0,19)%></td>
					<td width="10%"><%=alert.get("lastOkDate")==null?"":alert.get("lastOkDate").substring(0,19)%></td>
					<td width="10%"><%=alert.get("blackListed")%></td>
					<td width="10%"><%=alert.get("region")%></td>
					<td width="10%"><%=alert.get("healthStatus")%></td>
					
				</tr>

				<%
				}
				%>
				</tbody>
			</table>
		</div>
   
<%} else {%>
	no records found
<%} %>

<%@include file="../../apifooter.jsp"%>



