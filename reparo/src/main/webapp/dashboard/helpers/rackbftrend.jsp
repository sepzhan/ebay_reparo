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
<%@page import="com.ebay.cloud.reparo.util.Chart" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList" %>
<%@page import="com.ebay.cloud.reparo.db.DBAccess" %>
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
	String scookie = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE));
	EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
	EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
	Entity metricEntity = null;
	if(null != result){
		metricEntity = result.getSingle();
	}
	List<String> metricItems = new ArrayList<String>();	
	String rackid = it.getId();	
	String rackid1= rackid.replaceAll(":", "").replaceAll("-", "");
		
 %>

<div class="content-box map-box" style="height:240px !important">
	<div class="content-box-header">
			<font color='#00A6E0'>Hardware Breakfix Trend</font>
	</div>
	<div class="row-fluid">
	                <% Chart.chartBfTrend(scookie, rackid, out, 200); %>
	</div>
</div>


<%
String totalAssets = "0";
String inuse = "0";
String seedetail = "0";
String maintain = "0";
String warmcache = "0";
String other = "0";
String totalFaults = "0";
String cpuFaults = "0";
String memFaults = "0";
String diskFaults = "0";
String mbFaults = "0";
String otherFaults = "0";

EntityResult assets = StateServer.getInstance().assets(rackid.trim(), 
        true, StateServer.SOURCE.DEFAULT);
if(assets!=null){
	totalAssets = assets.getTotalNum()+"";
	int totalInUse = 0;
	int totalSeedetail = 0;
	int totalMaintain = 0;
	int totalWarmcache = 0;
	int totalOther = 0;
	for (Entity asset : assets.getResult()) {
		String health = asset.get("healthstatus");
		if(StringUtils.equalsIgnoreCase(health, "seedetail")){
			totalSeedetail++;
		}else if(StringUtils.equalsIgnoreCase(health, "maintenance")){
			totalMaintain++;
		}else if(StringUtils.equalsIgnoreCase(health, "healthy")){
			String state = asset.get("state");
			if(StringUtils.equalsIgnoreCase(state, "used")){
				totalInUse++;
			}else{
				totalWarmcache++;
			}					
		}else{
			totalOther++;
		}
	}
	inuse = totalInUse+"";
	seedetail = totalSeedetail+"";
	maintain = totalMaintain+"";
	warmcache = totalWarmcache+"";
	other = totalOther+"";
}
int totalDisk = 0;
int totalMem = 0;
int totalMB = 0;
int totalCpu = 0;
int totalOther = 0;
String sql = "SELECT fp_part_type as type FROM reparodb2.reparo_breakfix_replacement_history where rack_id=?";
List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql, rackid);
for (PSUBlackList tr : list) {
	String type = tr.getType();
	if(StringUtils.equalsIgnoreCase(type, "Disk")){
		totalDisk++;
	}else if(StringUtils.equalsIgnoreCase(type, "Memory")){
		totalMem++;
	}else if(StringUtils.equalsIgnoreCase(type, "Cpu")){
		totalCpu++;
	}else if(StringUtils.equalsIgnoreCase(type, "Motherboard")){
		totalMB++;
	}else{
		totalOther++;
	}	
}
totalFaults = list.size()+"";
cpuFaults = totalCpu+"";
memFaults = totalMem+"";
diskFaults = totalDisk+"";
mbFaults = totalMB+"";
otherFaults = totalOther+"";

%>


<div class="content-box" style="height:440px !important">
		<div class="content-box-header">
			<font color='#00A6E0'>Health Overview</font>
		</div>
		<div class="row-fluid">
			<div class="container-fluid content-box-main">
				<div class="span6 box">
					<div class="box-header">
						<i class="icon-align-justify"></i>
						Usage Distribution
					</div>
					<div class="box-content">
						<div class="content-inner">
							<div class="adoption">
								
								<div class="left" style="width:100%;border-right:none;box-shadow:none;"><div><%= totalAssets %></div>
									<p>Assets</p>
								</div>
								
							</div>
							<div id="cloudmgrchart_<%=rackid1%>" style="height:220px;"></div>
		                </div>
		            </div>
				</div>
				<div class="span6 box">
					<div class="box-header">
						<i class="icon-list"></i>
						Fault Distribution
					</div>
					<div class="box-content">
						<div class="content-inner">
							<div class="adoption">
								
								<div class="left" style="width:100%;border-right:none;box-shadow:none;"><div><%= totalFaults %></div>
									<p>Faults</p>
								</div>
								
							</div>
							<div id="consolechart_<%=rackid1%>" style="height:220px;"></div>
		                </div>
		            </div>
				</div>
			</div>
		</div>
</div>



<script>
$(function() {
    REPAROCHART.generateRackHealthStatus('cloudmgrchart_<%=rackid1%>', <%=inuse%>, <%=seedetail%>, <%=maintain%>, <%=warmcache%>, <%=other%>);
    REPAROCHART.generateRackFaultDistribution('consolechart_<%=rackid1%>', <%=cpuFaults%>, <%=memFaults%>, <%=diskFaults%>, <%=mbFaults%>, <%=otherFaults%>);

	$(".dialMaintenance").knob({
		readOnly: true,
		min:0,
		max:10
	});
	
	$(".dialTicketed").knob({
		readOnly: true
	});

	$( ".animated" ).each(function() {
		var dis = this;
		$({value: 0}).animate({value: $(dis).attr("value")}, {
		    duration: 1000,
		    easing:'swing',
		    step: function() 
		    {
		    	var num = new Number(this.value);
		    	var n=num.toPrecision(2);
		        $(dis).val(n).trigger('change');
		    }
		});
	});
});
</script>



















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

