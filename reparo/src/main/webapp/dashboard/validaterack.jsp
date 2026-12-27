<%@page import="java.util.HashMap" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.List" %>
<%@page import="java.util.ArrayList" %>
<%@page import="com.google.gson.Gson"%>
<%@page import="com.google.common.reflect.TypeToken"%>
<%@page import="java.lang.reflect.Type"%>
<%@page import="com.google.common.base.Splitter"%>
<%@page import="java.util.TreeSet"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="java.util.Arrays" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.JobsResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.converters.ConverterUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobIdUtil" %>
<%@page import="com.ebay.cloud.reparo.jobs.JobConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.v1.common.types.ExecutionStatus" %>
<%@page import="com.ebay.cloud.v1.common.types.JobStatus" %>
<%@page import="com.ebay.cloud.v1.common.types.StatusUpdate" %>
<%@page import="com.ebay.cloud.v1.common.types.TaskStatus" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="net.sf.json.JSONArray" %>
<%@page import="net.sf.json.JSONObject" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="job"/>
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062659,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>

<div class="resultdata">
<% 
JobsResponse it = (JobsResponse)pageContext.findAttribute("it");
JobsResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if ((result != null) && (result.getResult() != null))  {
    JobStatus status = result.getResult().get(0);
    boolean norefresh = status.getExecutionStatus() == ExecutionStatus.COMPLETED ||
        status.getExecutionStatus() == ExecutionStatus.CANCELLED ||
        status.getExecutionStatus() == ExecutionStatus.PAUSED ||
        status.getExecutionStatus() == ExecutionStatus.FAILED;

    String duration = "n/a";
    long ctime = 0;
    String jobctime = "n/a";
    if (status.getCreated() != null) {
        ctime = status.getCreated().toGregorianCalendar().getTime().getTime();
        jobctime = DateUtil.formatLocal(status.getCreated());
    }
    
    long etime = 0;
    String jobetime = "n/a";
    if (status.getEndTime() != null) {
        etime = status.getEndTime().toGregorianCalendar().getTime().getTime();
        jobetime = DateUtil.formatLocal(status.getEndTime());
    }
    
    etime = ConverterUtil.getEndTime(status.getExecutionStatus().value(), etime);
    if (ctime > 0 && etime > 0) {
        duration = (DateUtil.duration(etime - ctime));
    }
    pageContext.setAttribute("jobStatus", status);
    String jobname = JobUtil.getJobName(status.getJobId().getId());
    JSONObject jobResult = null;
    if (status.getResult() != null) {
        jobResult = JSONObject.fromObject(status.getResult());
    }
    JSONObject jobDetails = null;
    if (jobResult != null && jobResult.containsKey(JobConstants.DETAILS)) {
        jobDetails = (JSONObject)jobResult.get(JobConstants.DETAILS);
    }
    JSONObject jobInput = null;
    if (jobResult != null && jobResult.containsKey(JobConstants.INPUT)) {
        jobInput = (JSONObject)jobResult.get(JobConstants.INPUT);
    }
    String rackid = "";
    if (jobResult != null && jobResult.containsKey(JobConstants.ID)) {
        rackid = (String)jobResult.get(JobConstants.ID);
    }
    JSONObject rackLevelDiagnostics = null;
    if (jobResult != null && jobResult.containsKey("rackLevelDiagnostics")) {
        rackLevelDiagnostics = (JSONObject)jobResult.get("rackLevelDiagnostics");
    }
    JSONArray switches = null;
    try {        
        if (jobResult != null && jobResult.containsKey("switches")){
            switches = (JSONArray)jobResult.get("switches");
        }
    } catch (Exception me) {
        //ignore
    }
    JSONArray switchFaults = null;
    try {        
        if (jobResult != null && jobResult.containsKey("switchValidation")){
            switchFaults = (JSONArray)jobResult.get("switchValidation");
        }
    } catch (Exception me) {
        //ignore
    }
    int percent = 0;
    int faultyAssets = 0;
    Map<String, Integer> faultmap = new HashMap<String, Integer>();
    if (status.getTaskStatus().size() > 0) {
        for (TaskStatus taskStatus : status.getTaskStatus()) { 
            if ("FAILED".equals(taskStatus.getExecutionStatus().value())) {
                faultyAssets++;
                String statusMessage = "";
                for (StatusUpdate taskStatusUpdate : taskStatus.getStatusUpdate()) {
                    statusMessage = JobIdUtil.formatStatusMessage(taskStatusUpdate.getStatusMessage());
                }

                if (StringUtils.isBlank(statusMessage)) {
                    continue;
                }
                if (statusMessage.indexOf(':') > 0) {
                    statusMessage = statusMessage.substring(0, statusMessage.indexOf(':'));
                }

                for (String svalue : StringUtils.split(statusMessage, ',')) {
                    Integer i = faultmap.get(svalue.trim());
                    if (i == null) {
                        i = new Integer(1);
                    } else {
                        i++;
                    }
                    faultmap.put(svalue.trim(), i);
                }
            }
        }
        percent = 100 - (int)(((faultyAssets)*100)/status.getTaskStatus().size());
    }
%>
    <span style="float:right">
        <div class="btn-group btn-refresh pull-left">
        <button type="button" class="btn <%=(norefresh ? "" : "btn-info")%>" id="buttonRefresh">Refresh</button>
        <button type="button" class="btn <%=(norefresh ? "btn-info" : "")%>" id="buttonNorefresh">No Refresh</button>
        </div>
    </span>
    <ul class="thumbnails"><li class="span9">
    <div class="thumbnail">
    <h4 style="display:inline"><%=jobname%> <%=rackid%></h4> &nbsp;
    <a title="Describe Job" href="/dashboard/jobdesc.jsp?job=<%=jobname%>"><i class="icon-question-sign"></i></a>
    <br/><table cellpadding="2" cellspacing="0" width="100%">
    <tr valign=top><td width="60%">
    <%@include file="helpers/jobstatus.jsp"%>
    <br/><br/>
    Creator <%= status.getOwner() %><br/>
    Created <%= jobctime %><br/>
    <% if (jobInput != null && jobInput.containsKey("CronPeriod")) { %>
        Cron <%= jobInput.getString("CronPeriod") %><br/>
    <% } %>
    Duration <%=duration %>
    </td>
    
    <% if (jobDetails != null && jobDetails.containsKey("totalTargets")) {
           int totalTargets = jobDetails.getInt("totalTargets");
           int completedTargets = jobDetails.getInt("completedTargets");
           int erroredTargets = jobDetails.getInt("erroredTargets");
    %>
        <td nowrap>
        <span class="badge badge-info"><%= totalTargets %></span> Targets<br/><br/>
            <span class="badge badge-success"><%= completedTargets %></span> Completed<br/><br/>
            <span class="badge badge-important"><%= erroredTargets %></span> Errored<br/><br/>
        </td>
    <% } %>
    </tr></table>
    </li></ul>

    <% 	// Status Updates of Job
        int numStatus = status.getStatusUpdate().size();
        if (numStatus > 0 ) { 
    %>
            <b>Job Status</b><br/>
            <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed">
            <thead><tr><th>Created</th><th>Status</th><th>Message</th></tr></thead>
            <tbody>
            <%	for (StatusUpdate statusUpdate : status.getStatusUpdate()) { 
                numStatus--;
                long statusCreatedTime = 0;
                if (statusUpdate.getCreated() != null) {
                    statusCreatedTime = statusUpdate.getCreated().toGregorianCalendar().getTime().getTime();
                }
        %>
                <tr valign=top"><td nowrap><%= DateUtil.formatLocal(statusUpdate.getCreated()) %></td>
                <td><%
                    // Show previous stages as "DONE" if there is a subsequent stage
                    String statusUpdateExecStatus = (numStatus > 0) ? 
                        "DONE" : statusUpdate.getExecutionStatus().value();
                    pageContext.setAttribute("jobStatus", null);
                    pageContext.setAttribute("statusUpdate", statusUpdateExecStatus);
                %><%@include file="helpers/jobstatus.jsp"%></td>
                <td style="max-width:400px;word-wrap:break-word">
                    <%=JobIdUtil.formatStatusMessage(statusUpdate.getStatusMessage())%>
                </td></tr>
            <% } %>
            </tbody></table>
        <% } %>

    <% if (switchFaults != null && switchFaults.size() > 0) { %>
        <h3>Switches <font color="#990000">are faulty!</font></h3>
        <% for (int i=0; i < switchFaults.size(); i++) {
            JSONObject swtch = switchFaults.getJSONObject(i);
            if (!swtch.containsKey("faultCode") || !swtch.containsKey("fault")) {
                continue;
            }
        %>
            <span class="alert alert-error">
            <%=swtch.getString("faultCode")%>: <%=swtch.getString("fault")%>
            </span>
            <br/><br/>
        <% } %>

    <% } %>

    <% if (switches != null && switches.size() > 0) {%>
        <div class="box-header" style="background: #EFEFEF">
        <i class="icon-th"></i> Switches
        </div>
        <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
        <thead><tr>
            <th>Asset</th>
            <th>IP</th>
            <th>Name</th>
            <th>Bubble</th>
            <th>BridgeGroup</th>
            <th>Vlan-Subnet</th>
            <th>DHCP Scope</th>
            <th>IPs with no Reverse DNS Record</th>
            <th>Reverse DNS Zone</th>
            <th>Validation</th>
            <th>Fault</th>
        </tr></thead><tbody>
        <% for (int i=0; i < switches.size(); i++) {
            JSONObject swtch = switches.getJSONObject(i);
        %>
            <tr valign=top>
                <td><%=swtch.getString("asset")%></td>
                <td><%=swtch.getString("ip")%></td>
                <td><%=swtch.getString("name")%></td>
                <td><%=swtch.getString("bubble")%></td>
                <td><%=swtch.getString("bridgegroup")%></td>
                <td>
                <table width="100%"><thead>
                <th>vlan</th><th>Subnet(s)</th>
                </thead><tbody>
                
                <% String vlanSubnetMapString = swtch.getString("vlan");
                	if (StringUtils.isBlank(vlanSubnetMapString) || "missing".equals(vlanSubnetMapString)) { %>
                		<td>missing</td>
                		<td>missing</td>
                	<% } else if (vlanSubnetMapString != null ) {
                		Type type = new TypeToken<Map<String, List<String>>>(){}.getType();
                		Gson gson=new Gson(); 
                		Map<String, List<String>> vlanSubnetmap = gson.fromJson(vlanSubnetMapString,type);
                		for (String vlan : vlanSubnetmap.keySet()) {%>
                			<tr valign=top>
                			<td><%= vlan%></td>
                			<td>
                				<% if (vlanSubnetmap.get(vlan).size() == 0) { %> 
                						<b><font color="red">Subnet not found</font></b>  
                					<% } else { %>
                						<%=vlanSubnetmap.get(vlan)%> 
                					<% }%>
                			</td>
                			</tr>
                		<% }
                	} %>
                
                </tbody></table>
                </td>
                <td><% if (swtch.getString("dhcpscope") != null && swtch.getString("dhcpscope").contains("not_found")) { %>
                			<b><font color="red"><%=swtch.getString("dhcpscope")%></font></b>
                		<% } else { %>
                			<%=swtch.getString("dhcpscope")%>
                		<% } %>		
                </td>
                <td>
                 <% if (StringUtils.isBlank(swtch.getString("ipswithnoreverseentry"))) { %>
                 	<button class="btn btn-mini btn-success disabled">
                        <i class="icon-thumbs-up icon-white"></i>
                    </button>
                    No such IPs.
                <% } else if (swtch.getString("ipswithnoreverseentry").equalsIgnoreCase("N/A")) { %>
                		<%=swtch.getString("ipswithnoreverseentry")%>
                <% } else {%>
                		 <span style="display: none">faulty</span>
                    	<button class="btn btn-mini btn-danger disabled">
                        	<i class="icon-thumbs-down icon-white"></i>
                    	</button>
                    	<% String iplist = swtch.getString("ipswithnoreverseentry").replaceAll("\"", "");
                    	String[] totalips = (iplist.substring(1, iplist.length()-1)).split(","); 
                    	String listfinal = (iplist.substring(1, iplist.length()-1));
                    	%>
                    	<input type="hidden" name="hiddenlist<%=i%>" id="hiddenlist<%=i%>" value=<%=listfinal%>>
                    	<a href="#ip-popup" onClick="opendialog('<%=i%>')"><%=totalips.length%></a>
                <% } %>	
                </td>
                <td>
                <% if (swtch.getString("reversezone") == null) { %>
                    	<button class="btn btn-mini btn-danger disabled">
                        <i class="icon-thumbs-down icon-white"></i>
                    </button>
                <% } else if (swtch.getString("reversezone") != null && swtch.getString("reversezone").contains("false")) { %>
               			<b><font color="red"><%=swtch.getString("reversezone")%></font></b>                    
                <% } else {%>
                		<%=swtch.getString("reversezone")%>
                <% } %>
                </td>                
                <td><%=swtch.get("validationMessage")%></td>
                <td>
                <% if (!StringUtils.isBlank(swtch.getString(StateConstants.FAULTCODE))) { %>
                    <span style="display: none">faulty</span>
                    <button class="btn btn-mini btn-danger disabled">
                        <i class="icon-thumbs-down icon-white"></i>
                    </button> <%=swtch.getString(StateConstants.FAULTCODE)%>
                <% } else { %>
                    <button class="btn btn-mini btn-success disabled">
                        <i class="icon-thumbs-up icon-white"></i>
                    </button> 
                <% } %>
                </td>
            </tr>
        <% } %>
        </tbody></table>
    <% } %>

    <% if (status.getExecutionStatus() == ExecutionStatus.COMPLETED) { %>
        <% if (rackLevelDiagnostics != null && 
            rackLevelDiagnostics.containsKey("faultCode") &&
            rackLevelDiagnostics.containsKey("fault")) { %>
            <h3>Rack <font color="#990000"> has rack-level faults!</font></h3>
            <span class="alert alert-error">
            <%=rackLevelDiagnostics.getString("faultCode")%>: <%=rackLevelDiagnostics.getString("fault")%>
            </span>
            <br/><br/>
        <% } %>

        <% if (percent >= PaasContext.getIntProperty("diagnostics.validaterack.min", 95)) { %>
            <h3>Rack <font color="#006600">is good!</font> (<%=percent%>% assets healthy)</h3>
        <% } else if (percent < PaasContext.getIntProperty("diagnostics.validaterack.min", 95)) { %>
            <h3>Rack <font color="#990000">is Rubbish!</font> (<%=percent%>% assets healthy)</h3>
        <% } %>

        <% 
        if ((faultmap != null) && (faultmap.size() > 0)) {
            TreeSet<String> sorted = new TreeSet(faultmap.keySet());
        %>
            <table class="table table-condensed table-nonfluid"><tbody><tr valign=top>
            <td style="text-align: center"><small><b>Faulty Assets</b></small><br />
            <div class="btn btn-small btn-danger"
                onclick="$.uiTableFilter($('#tTable'), 'Failed', ['Status']);">
                <h4><%=faultyAssets%></h4>
            </div>
            </td>
            <% for (String key : sorted) { %>
                <td style="text-align: center"><small><b><%=key%></b></small><br/>
                <div class="btn btn-small"
                    onclick="$.uiTableFilter($('#tTable'), '<%=key%>', ['Fault']);">
                    <h4><%=faultmap.get(key)%></h4>
                </div>
                </td>
            <% } %>
            </tbody></table>
        <% } %>
    <% } %>

    <!--  Task=ASSET Status Updates -->
    <% if (status.getTaskStatus().size() > 0) {%>
            <div class="resultdata">
                <table id="tTable" class="tablesorter table table-bordered table-striped table-condensed">
                <thead><tr>
                <th>Asset</th>
                <th>Status</th>
                <th>Serial/Tag</th>
                <th>Network Details</th>
                <th>Fault</th>
                </tr></thead>
                <tbody>
                    <%	for (TaskStatus taskStatus : status.getTaskStatus()) { 
                        JSONObject taskResult = JSONObject.fromObject(taskStatus.getResult());
                        String taskExecStatus = taskStatus.getExecutionStatus().value();
                        String statusMessage = "";
                        if ("SCHEDULED".equals(taskExecStatus)) {
                            statusMessage = "Validation running...";
                        } else if (!"COMPLETED".equals(taskExecStatus)) {
                            for (StatusUpdate taskStatusUpdate : taskStatus.getStatusUpdate()) {
                                statusMessage = JobIdUtil.formatStatusMessage(taskStatusUpdate.getStatusMessage());
                            }
                        } else {
                            taskExecStatus = "HEALTHY";
                        }
                        JSONArray interfaces = new JSONArray();
                        try {        
                            if (taskResult.containsKey("monitored-interfaces")){
                                String intfString  = taskResult.getString("monitored-interfaces");
                                if (StringUtils.isNotBlank(intfString)){
                                    interfaces = JSONArray.fromObject(intfString);
                                }
                            }
                        } catch (Exception me) {
                            //ignore
                        }
                    %>
                        <tr valign=top>
                        <td nowrap style="width:200px;"><script type="text/javascript">
                            document.write(writeSaveBox("asset:<%=taskStatus.getTaskId()%>"));
                        </script> <a onClick="$('body').addClass('loading');"
                            href="/reparo/assets/<%=ServletUtils.urlEncode(rackid)%>/<%=ServletUtils.urlEncode(taskStatus.getTaskId())%>"><%=taskStatus.getTaskId()%></a>
                            &nbsp; <span style="background: #faa732"><a title="Run Diagnostics" onClick="$('body').addClass('loading');"
                                href="/reparo/diagnostics/<%=ServletUtils.urlEncode(rackid)%>/<%=ServletUtils.urlEncode(taskStatus.getTaskId())%>"><i class="icon-eye-open"></i></a></span>
                            &nbsp; <a type="button" class="btn btn-mini btn-danger" href="/reparo/remediate/pxeboot/<%=ServletUtils.urlEncode(rackid)%>/<%=ServletUtils.urlEncode(taskStatus.getTaskId())%>"><small>PXE</small></a>
                        </td>
                        <td>
                        <%
                            pageContext.setAttribute("jobStatus", null);
                            pageContext.setAttribute("statusUpdate", taskExecStatus);
                             %><%@include file="helpers/jobstatus.jsp"%>
                        </td>
                        <td>
                            <%=(taskResult.containsKey(StateConstants.SERIAL) ? taskResult.get(StateConstants.SERIAL) : "MISSING")%><br/>
                            <%=(taskResult.containsKey(StateConstants.TAG) ? taskResult.get(StateConstants.TAG) : "MISSING")%>
                        </td>
                        <td><small>
                        <% if (interfaces != null && interfaces.size() > 0) { %>
                            <table width="100%"><thead>
                            <th>Interface</th><th>IP</th><th>Port</th><th>Vlan</th>
                            </thead><tbody>
                            <% for (int i=0; i < interfaces.size(); i++) {
                                    JSONObject assetinterface = interfaces.getJSONObject(i);
                                    String mac = "N/A";
                                    if (assetinterface.containsKey(StateConstants.MAC)) {
                                        mac = "LOM: "+assetinterface.getString(StateConstants.MAC);
                                    } else if (assetinterface.containsKey(StateConstants.ETHMAC)) {
                                        mac = assetinterface.getString(StateConstants.ETHMAC);
                                    }
                            %>
                                <tr valign=top>
                                <td><%= mac%></td>
                                <td><%= assetinterface.containsKey("ip")  ?  assetinterface.getString("ip") : "N/A"%></td>
                                <td><%= assetinterface.containsKey("port")  ?  assetinterface.getString("port"): "N/A"%></td>
                                <td><%= assetinterface.containsKey("vlan")  ?  assetinterface.getString("vlan"): "N/A"%></td>
                                </tr>
                            <% } %>
                            </tbody></table>
                        <% } %>
                        </small></td>
                        <td><%=statusMessage.replaceFirst(":", "<br/>")%></td>
                        </tr>
                <% } %>
                </tbody></table>
             </div>
    <% } %> 
    <script type="text/javascript">

    // Code to blink the current window title as Paused
    var w = window,d = document,origTitle = document.title;
    (function($) {
    <% if (!norefresh) { %>
        refreshTimeout = setTimeout(function() { window.location.reload(); },30000);
    <% } %>

    $('div.btn-refresh button').click(function(){
        if ($(this).attr('id') == 'buttonRefresh') {
            $('#buttonRefresh').addClass('btn-info');
            $('#buttonRefresh').removeClass('disabled loading');
            $('#buttonNorefresh').removeClass('btn-info disabled loading');
            window.location.reload();
            if (refreshTimeout == null) {
                refreshTimeout = setTimeout(function() { window.location.reload(); }, 30000);
            }
        } else {
            $('#buttonNorefresh').addClass('btn-info');
            $('#buttonNorefresh').removeClass('disabled loading');
            $('#buttonRefresh').removeClass('btn-info disabled loading');
            if (refreshTimeout != null) {
                clearTimeout(refreshTimeout);
                refreshTimeout = null;
            }
        }
    });
    })(jQuery);
    </script>
<% } %>
</div>
 <div class="modal fade hide" id="ip-popup">
    <div class="modal-header">
    <a class="close" data-dismiss="modal">&times;</a>
    <h3>List of IPs with no Revserse DNS Record.</h3>
    </div>
    <div class="modal-body">    
   		<textarea style="width: 500px; height: 350px;" id="sample" name="sample" value="" ></textarea>
    </div>
    <div class="modal-footer">
    <a href="#" class="btn" data-dismiss="modal">OK</a>
    </div>
    </form>
</div>

<script type="text/javascript">
    $("#tTable").tablesorter({
        sortList : [[ 0, 0 ]]
    });
    
    function opendialog(i) {
    	var inter = "hiddenlist"+i;
    	$(".modal-body #sample").val($("#"+inter).val());
    	$("#ip-popup").modal('show');
    }
</script>
<%@include file="../apifooter.jsp"%>
