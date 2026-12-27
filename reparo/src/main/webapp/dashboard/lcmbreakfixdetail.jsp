<%@page import="net.sf.json.JSONObject" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.converters.ConverterUtil" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobIdUtil" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.v1.common.types.JobStatus" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@page import="java.util.Date" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="com.ebay.cloud.reparo.snow.SnowClient" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="jobs" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062656,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<%
SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
String datetime = formatter.format(new Date());
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());

if (it == null || it.getResult()==null ||it.getResult().getTotalNum()==0) {
%>
    <b>entity not found.</b>
<% 
} else {
	
	String indextime = "";
	List<Entity> results = it.getResult().getResult();
	if (results!=null && results.size()>0){
		indextime = results.get(0).get("index_time");
		if (indextime==null){
			indextime = "";
		}
	}
			
	int count = it.getResult().getTotalNum();
	int countDispatch = 0;
	int countDispatch_disk=0;
	int countDispatch_memory=0;
	int countDispatch_cpu=0;
	int countDispatch_gpu=0;
	int countDispatch_power=0;
	int countDispatch_sku=0;
	int countDispatch_raid=0;
	int countDispatch_lom=0;
	int countDispatch_hardware=0;
	int countTT = 0;
	int countTT_lom = 0;
	int countTT_pxeboot = 0;
	int countTT_bootorder = 0;
	int countFH = 0;
	int countFH_lom = 0;
	int countFH_pxeboot = 0;
	int countFH_bootorder = 0;
	int countVendor = 0;
	int countVendor_disk=0;
	int countVendor_memory=0;
	int countVendor_cpu=0;
	int countVendor_gpu=0;
	int countVendor_power=0;
	int countVendor_sku=0;
	int countVendor_hardware=0;
	int countVendor_firmware=0;
	int countVendor_raid=0;
	int countVendor_lom=0;

	
	int countPendingTickets=0;
	int countPendingTickets_network=0;
	int countPendingTickets_sites=0;
	int countPendingTickets_infra=0;
	int countPendingTickets_ccc=0;
	int countPendingTickets_tess=0;
	int countPendingTickets_clcm=0;
	int countPendingTickets_hwsupp=0;
	int countPendingTickets_other=0;
	int countResolution=0;
	int countResolution_cassini=0;
	int countResolution_hadoop=0;
	int countResolution_warmcache=0;
	int countResolution_tess=0;
	int countResolution_other=0;
	
	if (results!=null && results.size()>0){
		for (Entity e : results){
			String pendingStatus = e.get("pending_status");
			String id = pendingStatus;
			if(StringUtils.contains(id, "(")){
				id = id.substring(0, id.indexOf("("));
			}
			String message = e.get("message");
			String computeType = e.get("compute_type");
			if(StringUtils.containsIgnoreCase(pendingStatus, "DISPATCH")){
				countDispatch++;
				if(message!=null && message.contains("CPU{")){
					countDispatch_cpu++;
				}else if(message!=null && message.contains("GPU{")){
					countDispatch_gpu++;
				}else if(message!=null && message.contains("MEMORY{")){
					countDispatch_memory++;
				}else if(message!=null && message.contains("RAID{")){
					countDispatch_raid++;
				}else if(message!=null && message.contains("LOM{")){
					countDispatch_lom++;
				}else if(message!=null && message.contains("DISK{")){
					countDispatch_disk++;
				}else if(message!=null && message.contains("POWER{")){
					countDispatch_power++;
				}else if(message!=null && message.contains("SKU{")){
					countDispatch_sku++;
				}else if(message!=null && message.contains("HARDWARE{")){
					countDispatch_hardware++;
				}
			}else if(StringUtils.containsIgnoreCase(pendingStatus, "TROUBLESHOOTING")){
				countTT++;
				if(message!=null && message.contains("LOM{")){
					countTT_lom++;
				}else if(message!=null && message.contains("PXEBOOT{")){
					countTT_pxeboot++;
				}else if(message!=null && message.contains("BOOTORDER{")){
					countTT_bootorder++;
				}
			}else if("FAILED HEALTHY".equalsIgnoreCase(pendingStatus)){
				countFH++;
				if(message!=null && message.contains("LOM{")){
					countFH_lom++;
				}else if(message!=null && message.contains("PXEBOOT{")){
					countFH_pxeboot++;
				}else if(message!=null && message.contains("BOOTORDER{")){
					countFH_bootorder++;
				}
			}else if(pendingStatus!=null && (pendingStatus.toUpperCase().startsWith("HYVE_LSI_OVERTEMP") || pendingStatus.toUpperCase().startsWith("VENDOR")||pendingStatus.toUpperCase().startsWith("L1")||pendingStatus.toUpperCase().startsWith("HWSUPP-"))){
				countVendor++;
				if(message!=null && message.contains("CPU{")){
					countVendor_cpu++;
				}else if(message!=null && message.contains("GPU{")){
					countVendor_gpu++;
				}else if(message!=null && message.contains("LOM{")){
					countVendor_lom++;
				}else if(message!=null && message.contains("RAID{")){
					countVendor_raid++;
				}else if(message!=null && message.contains("MEMORY{")){
					countVendor_memory++;
				}else if(message!=null && message.contains("DISK{")){
					countVendor_disk++;
				}else if(message!=null && message.contains("POWER{")){
					countVendor_power++;
				}else if(message!=null && message.contains("SKU{")){
					countVendor_sku++;
				}else if(message!=null && message.contains("HARDWARE{")){
					countVendor_hardware++;
				}else if(pendingStatus!=null && pendingStatus.toUpperCase().startsWith("HYVE_LSI_OVERTEMP")){
					countVendor_firmware++;
				}
			}else if(pendingStatus!=null && (SnowClient.isSnowSCTicket(id) || pendingStatus.startsWith("INFRAOPS-") || pendingStatus.startsWith("HWSUPP-") || pendingStatus.startsWith("CCC-")
					|| pendingStatus.startsWith("TESS-")||pendingStatus.startsWith("SHWE-")|| pendingStatus.startsWith("ILCM-")||pendingStatus.startsWith("CLCM-")
					||pendingStatus.startsWith("COMP-")||pendingStatus.startsWith("CLDINFRA-")||pendingStatus.startsWith("HADP-")||pendingStatus.startsWith("APDSUPPORT-"))){
				
				countPendingTickets++;
				if(SnowClient.isSnowSCTicket(id)){
					if(StringUtils.containsIgnoreCase(pendingStatus, "Network")){
						countPendingTickets_network++;
					}else if(StringUtils.containsIgnoreCase(pendingStatus, "Data Center")){
						countPendingTickets_sites++;
					}else{
						countPendingTickets_other++;
					}
				}else if(pendingStatus.startsWith("INFRAOPS-") || pendingStatus.startsWith("CLDINFRA-") ){
					countPendingTickets_infra++;
				}else if(pendingStatus.startsWith("HWSUPP-")){
					countPendingTickets_hwsupp++;
				}else if(pendingStatus.startsWith("TESS-")){
					countPendingTickets_tess++;
				}else if(pendingStatus.startsWith("CCC-")){
					countPendingTickets_ccc++;
				}else if(pendingStatus.startsWith("CLCM-")){
					countPendingTickets_clcm++;
				}else{
					countPendingTickets_other++;
				}
			}else if("RESOLUTION".equalsIgnoreCase(pendingStatus)){
				countResolution++;
				if(StringUtils.containsIgnoreCase(computeType, "cassini")){
					countResolution_cassini++;
				}else if(StringUtils.containsIgnoreCase(computeType, "hadoop")){
					countResolution_hadoop++;
				}else if(StringUtils.containsIgnoreCase(computeType, "Warm Cache")){
					countResolution_warmcache++;
				}else if(StringUtils.containsIgnoreCase(computeType, "tess")){
					countResolution_tess++;
				}else{
					countResolution_other++;
				}
			}
		}
	}
	
%>
<br/>
Latest Opening Breakfix Number:&nbsp;&nbsp;<b><font color="black"><%=count%></font></b> &nbsp;&nbsp;-&nbsp;&nbsp;<%=datetime%> <br/>
DISPATCH Number:&nbsp;&nbsp;<b><font color="black"><%=countDispatch%>(CPU: <%=countDispatch_cpu%>, GPU: <%=countDispatch_gpu%>, MEMORY: <%=countDispatch_memory%>, DISK: <%=countDispatch_disk%>, POWER:<%=countDispatch_power%>, LOM:<%=countDispatch_lom%>, RAID:<%=countDispatch_raid%>, SKU:<%=countDispatch_sku%>, CRASH:<%=countDispatch_hardware%>)</font></b><br/>
VENDOR Number:&nbsp;&nbsp;<b><font color="black"><%=countVendor%>(CPU: <%=countVendor_cpu%>, GPU: <%=countVendor_gpu%>, MEMORY: <%=countVendor_memory%>, DISK: <%=countVendor_disk%>, POWER:<%=countVendor_power%>, LOM:<%=countVendor_lom%>, RAID:<%=countVendor_raid%>, SKU:<%=countVendor_sku%>, CRASH:<%=countVendor_hardware%>, FIRMWARE:<%=countVendor_firmware%>)</font></b><br/>
TROUBLESHOOTING Number:&nbsp;&nbsp;<b><font color="black"><%=countTT%>(LOM:<%=countTT_lom%>, PXEBOOT:<%=countTT_pxeboot%>, BOOTORDER:<%=countTT_bootorder%>)</font></b><br/>
FAILED HEALTHY Number:&nbsp;&nbsp;<b><font color="black"><%=countFH%>(LOM:<%=countFH_lom%>, PXEBOOT:<%=countFH_pxeboot%>, BOOTORDER:<%=countFH_bootorder%>)</font></b><br/>
Pending Tickets Number:&nbsp;&nbsp;<b><font color="black"><%=countPendingTickets%>(SITES:<%=countPendingTickets_sites%>, NETWK:<%=countPendingTickets_network%>, INFRAOPS:<%=countPendingTickets_infra%>, TESS:<%=countPendingTickets_tess%>, CCC:<%=countPendingTickets_ccc%>, CLCM:<%=countPendingTickets_clcm%>, OTHER:<%=countPendingTickets_other%>)</font></b><br/>
RESOLUTION Number:&nbsp;&nbsp;<b><font color="black"><%=countResolution%>(CASSINI:<%=countResolution_cassini%>, HADOOP:<%=countResolution_hadoop%>, TESS:<%=countResolution_tess%>, WARMCACHE:<%=countResolution_warmcache%>, OTHER:<%=countResolution_other%>)</font></b><br/>

<br/>
  
  
  

  
<table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Open Days</b></td>
<%
        Map<String, Integer> open_days = result.getMap("open_days", true, false);
        if (open_days != null) {
            TreeSet<String> sorted = new TreeSet(open_days.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer c = open_days.get(key);
                num++;
                if (num > 15) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><small><b><%=key%></b></small><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '<%=key%>', ['Open Days']);" ><h4><%=c%></h4></div></td>
<%
            }
        }
%>
</tr></table>
  
  


<div class="resultdata">
    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>Asset Id</th><th>SKU</th><th>Rack</th><th>Compute Type</th><th>Ticket Id</th><th>Open Days</th><th>Pending Status</th><th>Error Message</th><th>Resolution</th><th>Create Time</th></tr></thead>
    <tbody>
    <% 
    //EntityResult result = it.getResult();
    if (results!=null && results.size()>0){
		for (Entity e : results){
			String sku = e.get("sku");
			String assetId = e.get("asset_id");
			String computeType = e.get("compute_type");
			String ticketId = e.get("ticket_id");
			String ticketOwner = e.get("ticket_owner");
			String ticketStatus = e.get("open_days");
			String pendingStatus = e.get("pending_status");
			String id = pendingStatus;
			if(StringUtils.contains(id, "(")){
				id = id.substring(0, id.indexOf("("));
			}
			//String pendingDays = e.get("pending_days");
			String message = e.get("message");
			String resolution = e.get("resolution");
			String rackId = e.get("rack_id");
			String createTime = e.get("create_timestamp");
			
    %>
    		
            <tr valign=top>
            <td><a href="/reparo/assets/<%=ServletUtils.urlEncode(rackId)%>/<%=assetId%>"><%=assetId%></a></td>
            <td><%=sku!=null?sku:""%></td>
            <td><%=rackId%></td>
            <td><%=computeType%></td>
            <td><a href="<%=(ticketId.startsWith("SCTASK") ? (PaasContext.getProperty("snow.portal.uri") + ticketId) : (PaasContext.getProperty("snow.transid.uri") + ticketId))%>"><%=ticketId%></a></td>              
            <td><%=ticketStatus%></td>
            <%if(pendingStatus!=null && (pendingStatus.startsWith("NETWK")||pendingStatus.startsWith("RESTR")||pendingStatus.startsWith("SASRV")||pendingStatus.startsWith("CHNGE")||pendingStatus.startsWith("SITES"))){ %>
            	<td><a href="https://trace.vip.ebay.com/tracenew/static/console.trace?eid=<%=pendingStatus%>"><%=pendingStatus%></a></td>
            <%}else if(pendingStatus!=null && (pendingStatus.startsWith("INFRAOPS-") || pendingStatus.startsWith("HWSUPP-") || pendingStatus.startsWith("CCC-")|| pendingStatus.startsWith("TESS-")||pendingStatus.startsWith("SHWE-")|| pendingStatus.startsWith("ILCM-")||pendingStatus.startsWith("CLCM-")||pendingStatus.startsWith("COMP-")||pendingStatus.startsWith("CLDINFRA-")||pendingStatus.startsWith("HADP-")||pendingStatus.startsWith("APDSUPPORT-"))){ %>
            	<td><a href="https://jirap.corp.ebay.com/browse/<%=pendingStatus%>"><%=pendingStatus%></a></td>
            <%}else if(id!=null && id.startsWith("SCTASK")){ %>
        		<td><a href="<%=(PaasContext.getProperty("snow.portal.uri") + id)%>"><%=pendingStatus%></a></td>
       		<%}else if(SnowClient.isSnowSCTicket(id)){ %>
    			<td><a href="<%=(PaasContext.getProperty("snow.transid.uri") + id)%>"><%=pendingStatus%></a></td>
   			<%}else{%>
            	<td><%=pendingStatus%></td>
            <%}%>                        
            <td><%=message%></td>
            <td><%=resolution%></td>           
            <td><%=createTime%></td>
        
    <% } %>
    </tbody></table>
    
<% } %>
</div>
<% } %>

<script type="text/javascript">
$("#dTable").tablesorter({sortList: [[5,1]],headers: {9: { sorter:'shortDate' }}});
</script>
<%@include file="../apifooter.jsp"%>
