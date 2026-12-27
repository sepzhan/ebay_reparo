<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.List" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.helpers.ServiceHealth" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.util.LOG" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="hypervisorcpuusage" />
</jsp:include>

<div class="resultdata">	
<div class="container">
	<div class="row">
		<div class="span12">
			<div class="content-box" style="height: 270px">
					<div class="content-box-header">
						Hypervisor CPU Usage
						<div style="margin-left:auto;margin-right:auto;width:600px;margin-top:30px;">
						<table class="table table-condensed table-nonfluid"><tbody><tr>
								
							 	<td class="customSlider" style= "width:500px !important;" id="slider"></td>
						</tr></table>
						<p>
						  <label for="cpuusage">CPU Usage range:</label>
						  <input type="text" id="cpuusage" readonly style="border:0; color:#f6931f; font-weight:bold;text-align:center;">
						</p>
					</div>
					<div style="margin-top:20px;">
						<a href="#" class="btn btn-primary" onClick="cpuUsageReport()">Build Hypervisor Report</a>
						<a href="#" class="btn btn-primary" onClick="appDistribution()">Download App-DC Distribution</a>
					</div>
			</div>
		</div>
	</div>
</div>
</div>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null ? null : it.getResult()));
String filter = it.getFilter();
String lowerlimit = null;
String upperlimit = null;
if (StringUtils.isNotBlank(filter) && !"*".equalsIgnoreCase(filter)) {
    String[] limits = filter.split("-");
    lowerlimit = limits[0];
    upperlimit = limits[1];
}
int size = 0;

if (result == null || result.getResult() == null) {
%>
   No data available
<% } else if (result != null && result.getTotalNum() == 0) { %> 
    <div class="selectFilter">
        <p class="info"> Select a Range from above slider to display the results</p>
    </div>
<% } else { %>
	<table class="table table-condensed" cellpadding="0">
	<tbody>
		<tr>
			<td>
				<form id="br-form" method="POST" class="form-inline">
					<input type=hidden name="input" id="input" value="Success" />
					<input type=hidden name="maxjobs" id="maxjobs" value="20" /> 
					<a href="#" class="btn btn-primary" onClick="rebalanceSelected()">Rebalance Selected</a> &nbsp;
					<a href="#" class="btn btn-primary" onClick="rebalanceAll()">Rebalance all by range</a>
				</form>
			</td>
			<td><b>Total hot hypervisors in the range: </b>
				<div class="btn btn-danger btn-small">
					<h5><%=result.getTotalNum()%></h5>
				</div>
			</td>
			<td style="text-align:right;">
				<form class="form-inline">
					<input type="text" class="input-small" placeholder="Filter App" name="filterapp" id="filterapp" style="width:200px;"
					/>
					<a href="#" class="btn" onClick="filterapp()">Filter</a>
				</form>
			</td>
		</tr>
	</tbody>
	</table>
	   
	<table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>
    <tr><th data-sorter="false"><input type="checkbox" name="multiselecttargets" id="select-all"></th><th>Hypervisor</th><th>Asset</th><th>CPU Usage (%)</th><th>VM IP</th><th>Datacenter</th><th>App Name</th><th>Arch</th><th>Action</th></tr></thead><tbody>
    <% 
    for (Entity e : result.getResult()) { 
        String cpuusage = e.contains(StateConstants.CPUUSAGEPERCENTAGE) ? e.get(StateConstants.CPUUSAGEPERCENTAGE) : "";
        String appname = e.contains(StateConstants.APPSERVICE_ID)?e.get(StateConstants.APPSERVICE_ID):"";
        if (appname == null) {
        	LOG.ERROR(this, "Appname is null"+e.get("hotVM"));
        	continue;
        }
        String vmip = e.contains("hotVM")?e.get("hotVM"):"";
        String vmcpu = e.contains("vmCPU")?e.get("vmCPU"):"";
        String dcString = null;
        if (e.contains(StateConstants.HOSTNAME)) {
        	dcString = e.get(StateConstants.HOSTNAME);
        } else if (e.contains(StateConstants.FQDN)) {
        	dcString = e.get(StateConstants.FQDN);
        } else if (e.contains(StateConstants.LABEL)) {
        	dcString = e.get(StateConstants.LABEL);
        } 
        String datacenter = StateServerUtil.getFQDNTLA(dcString);
        String arch = e.contains(StateConstants.ARCHITECTURE)?e.get(StateConstants.ARCHITECTURE):"";
        float cpupercent = 0;
        if (StringUtils.isBlank(cpuusage)) {
            continue;
        }
        try {
            cpupercent = Float.parseFloat(cpuusage) * 100;
        } catch (Exception ex) {
            
        }
    %>
        <tr valign=top>
        <% if ("r1".equalsIgnoreCase(arch)) { %>
        <td><input type="checkbox" name="targets" value="<%=e.getName()%>"></td>
        <%} else {%>
        	<td><input type="checkbox" disabled name="targets" value="<%=e.getName()%>"></td>
        <%} %>
        <td nowrap><a href="/reparo/servers/<%=e.getName()%>?rackid=<%=e.get(StateConstants.RACKID)%>&assetid=<%=e.get(StateConstants.ASSETID)%>"><%=e.getName()%></a>
        </td>
        <td>
        	<% if (e.contains(StateConstants.ASSETID)) { %>
        		<a onClick="$('body').addClass('loading');" href="/reparo/assets/<%=e.get(StateConstants.RACKID)%>/<%=e.get(StateConstants.ASSETID)%>"><%=e.get(StateConstants.ASSETID)%></a>
        	 <% } %>
        </td>
        <td><%=cpupercent%></td>
        <td><%=vmip==null?"N/A":vmip%></td>
        <td><%=datacenter%></td>
        <td><%=appname==null?"N/A":appname%></td>
        <td><%=arch==null?"N/A":arch%></td>
        <% if ("r1".equalsIgnoreCase(arch)) { %>
        <td><a href="#" class="btn" onClick="rebalance('<%=e.getName()%>')">Rebalance</a></td>
        <%} else {%>
        	<td><a href="#" class="btn" disabled onClick="rebalance('<%=e.getName()%>')">Rebalance</a></td>
        <%} %>
        </tr>
    <% } %>
    </tbody></table>
<% } %>
</div>

<script>
$(function() {
	var lowerlimit = '<%=lowerlimit%>';
	var upperlimit = '<%=upperlimit%>';
	$( "#slider" ).slider({
             orientation: "horizontal",
             range: true,
             min:0,
             max: 100,
             values: [ 45, 100 ],
             slide: function (evt, ui) {
            	 if(ui.value < 0){
                	 return false;
                 }
            	 $( "#cpuusage" ).val( "" + ui.values[ 0 ] + "-" + ui.values[ 1 ] );             	 
          	}
        });
	if (lowerlimit != null && lowerlimit !="null" && lowerlimit != undefined) {
		$( "#cpuusage" ).val( "" + lowerlimit +
			      "-" + upperlimit);
		$( "#slider" ).slider({ values: [ lowerlimit, upperlimit ] });	
	} else {
		$( "#cpuusage" ).val( "" + $( "#slider" ).slider( "values", 0 ) +
			      "-" + $( "#slider" ).slider( "values", 1 ) );
		$( "#slider" ).slider("value", "45" );	
	}
	
});

function cpuUsageReport() {
	$('body').addClass('loading');
	var range = $("#cpuusage").val();
	window.location.href = "/reparo/servers/hypervisorcpuusage/" + range;
}

function rebalance(val) {
	if (confirm("Are you sure you want to rebalance "+val+ "?")) {
		$('input[name=input]').val(val);
	 	var url="/reparo/servers/rebalance";
	 	 $("#br-form").attr("action", url); 
	     $("#br-form").attr("type", "POST");
	     $("#br-form").submit();
	}
}

function rebalanceAll() {
	var range = $("#cpuusage").val();
	if (confirm("Do you wish to rebalance all hypervisors in the range "+range+" ?")) {
		maxjobsPrompt();
		$('input[name=input]').val(range);
	 	var url="/reparo/servers/rebalance";
	 	 $("#br-form").attr("action", url); 
	     $("#br-form").attr("type", "POST");
	     $("#br-form").submit();
	}
}


function rebalanceSelected() {
	
	var checkedVals = $('input[name=targets]:checked').map(function() {
	    return this.value;
	}).get();
	if (checkedVals == "") {
		alert('Please select atleast one hypervisor to rebalance');
		return false;
	}
	if (confirm("Are you sure you want to rebalance all the selected RAPTOR r1 hypervisors?")) {
		
		maxjobsPrompt();
		$('input[name=input]').val(checkedVals.join(","));
	 	var url="/reparo/servers/rebalance";
	 	 $("#br-form").attr("action", url); 
	     $("#br-form").attr("type", "POST");
	     $("#br-form").submit();
		
	}
}

function maxjobsPrompt() {
    var mxjobs = prompt("Maximum hypervisors affected are 20. Change if you wish to override.","20");
    if (mxjobs != null) {
    	$('input[name=maxjobs]').val(mxjobs);
    }
}

function appDistribution() {
	var range = $("#cpuusage").val();
	if (confirm("Do you want app distribution for hot hypervisors in this range "+range+" ?")) {
		var url = "/reparo/servers/appsonhothvdistribution/"+range;
		window.location.href = url;
	}
}


$("#sTable").tablesorter( {headers: { 0: { sorter: false}}}, {sortList: [[0,0]]});
$('#select-all').click(function(event) { 
    if (this.checked) {
       // Iterate each checkbox
       $("#sTable tr:visible").find("input[name='targets']:not(:disabled)").each(function(){
    	   this.checked = true;  
       });	
       this.checked = true;
    } else {
       	$("#sTable tr:visible").find("input[name='targets']:not(:disabled)").each(function(){
               this.checked = false;
        });
    }
});

function filterapp() {
	var filter = $("#filterapp").val();
	if (filter.length > 0) {
		$.uiTableFilter($('#sTable'), filter.trim(), ['App Name']);
	}
}
</script>

<%@include file="../../apifooter.jsp"%>
