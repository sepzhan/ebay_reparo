<%@page import="com.ebay.cloud.reparo.rebootservice.RebootSelfServiceManager"%>
<%@page import="java.util.Map"%>
<%@page import="java.util.TreeSet"%>
<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse"%>
<%@page import="com.ebay.cloud.reparo.config.PaasContext"%>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants"%>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer"%>
<%@page import="com.ebay.cloud.reparo.util.DateUtil"%>
<%@include file="../header.jsp"%>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>
<jsp:include page="navbar.jsp">
	<jsp:param name="header" value="servers" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062658,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
    $("[rel=tooltip]").tooltipster({contentAsHTML: true});
//]]>
</script>
<!-- Modal -->
<div class="modal fade" id="scheduleDialog" role="dialog" style="top:-100%">
    <div class="modal-dialog">
        <!-- Modal content-->
        <div class="modal-content">
            <div class="modal-header">
                <button type="button" class="close" data-dismiss="modal">&times;</button>
                <h4 class="modal-title">Schedule Hypervisor(s) Reboot</h4>
            </div>
            <div class="modal-body">
                <form role="form">
                    <div class="form-group">
                        <div class="box-header" style="background: #EFEFEF">
                        	<i class="icon-th"></i>Schedule for Selected Hypervisor(s) Below
                        </div>
                        <div class="box-table">
                            <div class="content-inner">
                                <table id="scheduleTable"
                                    class="tablesorter table table-bordered table-striped table-condensed">
                                    <thead>
                                        <th>Hypervisor</th>
                                        <th>Scheduled Time</th>
                                    </thead>
                                    <tbody id="scheduleTableBody">
                                    </tbody>
                                </table>
                            </div>
                        </div>
                        <input id="dialog_selected_servers" type="hidden"/>
                    </div>
                    <br/>
                    <div id="scheduled_time_error" class="alert alert-error">
                    </div>
                    <div class="alert alert-info">
                    Set the time to reboot the selected hypervisor. Set an empty value to cancel the schedule.
                    </div>
                    <div>
                        <img src="/img/load.gif" id="loading-indicator" style="display:none; position:relative; left:210px" />
                    </div>
                </form>
            </div>
            <div class="modal-footer">
                <button type="button" class="btn btn-default" onclick="onSaveSchedule()">Save</button>
                <button type="button" class="btn btn-default" onclick="onCancelSchedule()">Cancel Schedule</button>
                <button type="button" class="btn btn-default" data-dismiss="modal">Cancel</button>
            </div>
        </div>
    </div>
</div>
<div class="modal fade" id="uploadDialog" role="dialog" style="top:-100%">
    <div class="modal-dialog">
        <!-- Modal content-->
        <div class="modal-content">
            <div class="modal-header">
                <button type="button" class="close" data-dismiss="modal">&times;</button>
                <h4 class="modal-title">Bulk Schedule Upload</h4>
            </div>
            <div class="modal-body">
                <form role="form" id="uploadForm" method="POST" action="/reparo/remediate/bulk_schedule_reboot" enctype="multipart/form-data">
                    <div class="form-group">
                        <div style="position:relative;">
                            <a class='btn btn-primary' href='javascript:;'>
                                Choose File
                                <input type="file" style='position:absolute;z-index:2;top:0;left:0;filter: alpha(opacity=0);-ms-filter:"progid:DXImageTransform.Microsoft.Alpha(Opacity=0)";opacity:0;background-color:transparent;color:transparent;' name="file" id="file" size="40"  onchange='$("#upload-file-info").html($(this).val());'>
                            </a>
                            &nbsp;
                            <span class='label label-info' id="upload-file-info"></span>
                        </div>
                    </div>
                    <br/>
                    <div id="upload_error" class="alert alert-error">
                    </div>
                    <div class="alert alert-info">
                    Upload a csv file like below:<br/>
                    fqdn_1,scheduled_time_1<br/>
                    fqdn_2,scheduled_time_2
                    </div>
                    <div>
                        <img src="/img/load.gif" id="upload-loading-indicator" style="display:none; position:relative; left:210px" />
                    </div>
                </form>
            </div>
            <div class="modal-footer">
                <button type="button" class="btn btn-default" onclick="onUploadSchedule()">Upload</button>
                <button type="button" class="btn btn-default" data-dismiss="modal">Cancel</button>
            </div>
        </div>
    </div>
</div>
<div class="resultdata">
	<% if (result == null) { %>
	<b>No servers found/indexed.</b>
	<% } else { %>

	<span style="float: right; font-size: .8em"> Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
	</span>

	<% if (result.getResult().size() > 0) {
			int rebootableCount = 0;
			int relatedHVCount = 0;
			int recentRebooted = 0;
			int recentRebootedByCurrentUser = 0;
			for (Entity hv: result.getResult()){
				try{
					boolean canBoot = Boolean.parseBoolean(hv.get("rebootPermission"));
					boolean isScheduleEnabled = !"false".equals(hv.get("scheduled_enabled"));
					canBoot = canBoot && isScheduleEnabled;
					int recentSuccessfulReboots = 0;
					if(canBoot)
						rebootableCount ++;
					boolean ownVMs = Boolean.parseBoolean(hv.get("ownVMs"));
					if(ownVMs)
						relatedHVCount ++;
					try{
						recentSuccessfulReboots = Integer.parseInt(hv.get("scheduled_job_count_succeeded"));
					}catch(Exception e){
						//nothing
					}
					
					if(recentSuccessfulReboots > 0){
						recentRebooted ++;
						if(canBoot)
							recentRebootedByCurrentUser ++;
					}
				}catch(Exception e){
					//do nothing
				}

			}

	%>
	<div class="span11" style="margin: 4px">

		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-th"></i> Hypervisors (Rebootable/Related):
			<%=rebootableCount %>  / 
			<%=relatedHVCount %>   | Rebooted (Rebootable/Related): <%=recentRebootedByCurrentUser %> / <%=recentRebooted %> 
			
			<a id="showrebootable"
								class="btn btn-mini btn-danger" rel="popover" data-next-status = "show"
								data-content="Toggle to show/hide HVs that cannot be operated">Show All</a>
			<a id="bulkschedule"
			                    class="btn btn-mini btn-warning" rel="popover" data-content="Upload a file to bulk schedule reboot" <%="true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))? "" : "disabled" %>>Bulk Schedule</a>
		</div>

		<div class="box-table">
			<div class="content-inner">
				<table id="sTable"
					class="tablesorter table table-bordered table-striped table-condensed">
					<thead>
						<tr>
							<td nowrap><input type="checkbox" name="multiselecttargets"
								id="select-all"> &nbsp;&nbsp; <a id="rebootselected"
								class="btn btn-mini btn-danger" rel="popover"
								data-batchmax ="<%= RebootSelfServiceManager.getInstance().getBatchMax() %>"
								data-content="reboot all selected machines">Reboot Selected</a>
							</td>
							<%
							boolean scheduleAllowed = "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN));
							if(scheduleAllowed) {
							%>
							<td>
							    <a id="scheduleselected" class="btn btn-mini btn-warning <%=scheduleAllowed? "" : "disabled" %>" rel="popover" data-batchmax ="<%= RebootSelfServiceManager.getInstance().getBatchMax() %>"
							    data-content="schedule to reboot all selected machines">Schedule Selected</a>
							</td>
							<%
							}
							%>
							<th>Name</th>
							<th>VM Count</th>
							<th>Tenant Count</th>
							<th>COS</th>
							<th>HealthStatus</th>
							<th>Status</th>
							<th>Mfg</th>
							<!--<th>Admin Notes</th>-->
                            <th>Job Status</th>
							<th>Scheduled Time</th>
						</tr>
					</thead>
					<tbody>
	<% for (Entity search : result.getResult()) {

        int tenantcount = 0;
        boolean canBoot = false;
        boolean hvRelated = false;
        try{
			hvRelated = Boolean.parseBoolean(search.get("ownVMs"));
			canBoot = Boolean.parseBoolean(search.get("rebootPermission"));
			tenantcount = Integer.parseInt(StringUtils.defaultString(search.get("tenantcount"),"-1"));
		} catch(Exception e){
			tenantcount = -1;
        }

        if(! hvRelated)
			continue;

        boolean canSchedule = canBoot && ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)));
        boolean isScheduleEnabled = !"false".equals(search.get("scheduled_enabled"));
        canBoot = canBoot && isScheduleEnabled;
        canSchedule = canSchedule && isScheduleEnabled;

        String disabled = canBoot ? "" : "disabled";
        String scheduleDisabled = canSchedule ? "" : "disabled";

		String btnDescrption = canBoot ? "restart this machine" : "this machine cannot be restarted since you are not the only user";
		String confirmStr = canBoot ? "selfRebootLink(this)" : "javascript: void(0)";
		String scheduleStr = canBoot ? "scheduleLink(this)" : "javascript: void(0)";
		String scheduleDescription = canBoot ? "schedule a time to restart this machine" : "this machine cannot be restarted since you are not the only user";
        %>
        <tr valign=top data-type="hvrow" data-rebootable="<%=canBoot %>" <%=canBoot ? "": " hidden" %>>
							<td nowrap><input <%= disabled %> type="checkbox" name="targets"
								value="<%= search.getName()%>"> &nbsp;&nbsp; <a
								class="btn btn-mini btn-danger <%=disabled %>" rel="popover"
								data-hvname ="<%= search.getName()%>"
								data-content="<%=btnDescrption %>" onclick= "<%=confirmStr %>"
								>Reboot</a></td>
							<%
							if(scheduleAllowed) {
							%>
							<td>
							    <a class="btn btn-mini btn-warning <%=scheduleDisabled%>" rel="popover" data-content="<%=scheduleDescription%>" onclick="<%=scheduleStr%>">Schedule</a>
							</td>
							<%
							}
							%>
							<td nowrap><a href="#server-<%=search.getName().trim()%>"><%=search.getName()%></a>
								<% if ("Maintenance".equalsIgnoreCase(search.get(StateConstants.HEALTHSTATUS))) { %>
								<i class="icon-thumbs-down"></i> <% } %></td>
							<td><%=search.get("vmcount")%></td>
							<td><%=StringUtils.defaultString(search.get("tenantcount"),"unknown") %>
							</td>

							<td><%=search.get(StateConstants.CLASS_OF_SERVICE)%></td>

							<td><%=StringUtils.defaultString(search.get(StateConstants.HEALTHSTATUS))%></td>

							<td>
								<% if ("NORMAL".equals(search.get(StateConstants.ADMINSTATUS))) { %>
								<span class="alert-success">NORMAL</span> <% } else if (search.contains(StateConstants.ADMINSTATUS)) { %>
								<span class="alert-error"><%=search.get(StateConstants.ADMINSTATUS)%></span>
								<% } %>
							</td>
							<td><%=search.get(StateConstants.MANUFACTURER)%></td>
							<!--<td><%=search.get(StateConstants.ADMIN_NOTES) == null? "N/A" : search.get(StateConstants.ADMINNOTES) %></td>-->
							<td id='<%=search.getName()%>_job_id'>
							<%
							String job_id = search.get("scheduled_job_id");
							if(job_id == null || "".equals(job_id.trim())) {
								String count = search.get("scheduled_job_count");
								String count_succeeded = search.get("scheduled_job_count_succeeded");
								String count_failed = search.get("scheduled_job_count_failed");
								String last_result = search.get("scheduled_job_last_result");
								
								if(count == null)
									count = "0";
								if(count_succeeded == null)
									count_succeeded = "0";
								if(count_failed == null)
									count_failed = "0";
								if(last_result == null)
									last_result = "unknown";
								
								String hint = "";
								if (!"0".equals(count))
									hint = String.format("%s ok/%s failed/last reboot: %s", 
											count_succeeded, count_failed,last_result);
								
							%>
							<a href="/reparo/jobs/<%=search.get(StateConstants.ASSETID)%>" rel="popover"
								data-content="<%= hint %>">
								<%= count %> reboots</a>
							<%	if(!"0".equals(count) && "0".equals(count_succeeded)){ %>
								<i class="icon-thumbs-down"></i>
							<%
								}
								
							}
							else {
							%>
							<a href="/reparo/jobs/details/<%=job_id%>"><%= search.get("scheduled_job_status")%></a>
							<%
							}
							%>
                            </td>
							<td id='<%=search.getName()%>_scheduled_time'><%=StringUtils.defaultString(search.get("scheduled_time"))%></td>
						</tr>
						<% } %>
					</tbody>
				</table>
			</div>
		</div>
	</div>
	<div id="serverdetails">
	<% for (Entity search : result.getResult()) {

        boolean canBoot = false;
        boolean hvRelated = false;
        try{
			hvRelated = Boolean.parseBoolean(search.get("ownVMs"));
			canBoot = Boolean.parseBoolean(search.get("rebootPermission"));
		} catch(Exception e){
        }

        if(! hvRelated)
		continue;

        pageContext.setAttribute("entity", search);
		String disabled = canBoot ? "" : "disabled";
		String btnDescrption = canBoot ? "restart this machine" : "this machine cannot be restarted by current user";
		String confirmStr = canBoot ? "selfRebootLink(this)" : "javascript: void(0)";
        %>

	<div id="server-<%=search.getName().trim() %>" class="span11"
		data-type="hv-detail" data-rebootable="<%=canBoot %>"
		<%=canBoot ? "": " hidden " %>
		style="margin: 4px">

		<div class="box-header" style="background: #EFEFEF; text-align: left">
			<i class="icon-certificate"></i> <a
				onClick="$('body').addClass('loading');"
				href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a>
			<% if ("Maintenance".equalsIgnoreCase(search.get(StateConstants.HEALTHSTATUS))) { %>
			<i class="icon-thumbs-down"></i>
			<% } %>
			&nbsp;&nbsp; <a class="btn btn-mini btn-danger <%=disabled%>"
				rel="popover" data-content="<%=btnDescrption %>"
				data-hvname="<%= search.getName()%>"
				onclick="<%=confirmStr %>">Reboot</a>
			&nbsp;&nbsp; <i class="icon-chevron-up"
				onClick="$('html,body').scrollTop(0);"></i>
		</div>
		<div class="box-table" id="">
			<div class="content-inner">
				<table
					class="tablesorter table table-bordered table-striped table-condensed">
					<thead>
						<tr>

							<th>Tenant</th>
							<th>FQDN</th>
							<th>IP</th>
							<th>UUID</th>
							<th>Owner</th>

						</tr>
					</thead>
					<tbody>
			<%
			List<Entity> vms = search.getChildren("vm");
			if(vms != null){
				for (Entity vm : vms) {
			%>
						<tr valign=top>
							<td><div rel="popover" title="Tenant Id"
									data-content="<%=vm.get(StateConstants.C3_TENANT) %>">
									<%="Undecided".equals(vm.get("tenantName")) ? ("ID: " + vm.get(StateConstants.C3_TENANT)) : vm.get("tenantName") %>
								</div></td>
							<td><%=vm.get(StateConstants.HOSTNAME)%></td>
							<td><%=vm.get(StateConstants.IP) %></td>
							<td><%=vm.get(StateConstants.UUID)%></td>
			<%
					String ownerDL = vm.get("ownerDL");
					String ownerLink;
					if("Undecided".equals(ownerDL))
						ownerLink = ownerDL;
					else{
						ownerLink = String.format("<a href=\"emailto:%s@ebay.com\" >%s</a>", ownerDL, ownerDL);
					}
	        %>
							<td><%= ownerLink %></td>
						</tr>
			<% }
			 }%>
					</tbody>
				</table>
			</div>
		</div>
	</div>

	<% } %>
	</div>
	<script type="text/javascript">


	function post(path, params, method) {
	    method = method || "post"; // Set method to post by default if not specified.

	    // The rest of this code assumes you are not using a library.
	    // It can be made less wordy if you use one.
	    var form = document.createElement("form");
	    form.setAttribute("method", method);
	    form.setAttribute("action", path);

	    for(var key in params) {
	        if(params.hasOwnProperty(key)) {
	            var hiddenField = document.createElement("input");
	            hiddenField.setAttribute("type", "hidden");
	            hiddenField.setAttribute("name", key);
	            hiddenField.setAttribute("value", params[key]);

	            form.appendChild(hiddenField);
	         }
	    }

	    document.body.appendChild(form);
	    form.submit();
	}

	function onUploadSchedule() {
	    var file = $('#upload-file-info').text();
	    if(!file) {
	        $('#upload_error').text("No file is chosen");
	        $('#upload_error').show();
	        return;
	    }
	    else {
	        var m_data = new FormData();
	        m_data.append('file', $('input[name=file]')[0].files[0]);
	        $.ajax({
	            url: '/reparo/remediate/bulk_schedule_reboot?validate=true&output=json',
	            data: m_data,
	            processData: false,
	            contentType: false,
	            type: 'POST',
	            dataType: 'JSON',
	            beforeSend: function() {
	                $('#upload-loading-indicator').show();
	            },
	            complete: function() {
	                $('#upload-loading-indicator').hide();
	            },
	            success: function(data) {
	                var status = data.status;
	                if ("OK" == status.status) {
	                    $('#upload_error').hide();
                        document.getElementById("uploadForm").submit();
	                }
	                else {
	                    var message = status.message;
	                    $('#upload_error').text(message);
                        $('#upload_error').show();
	                }
	            }
	        });
	    }
	}
	
	function validateScheduledTime(time) {
	    if(time == "") {
	        return true;
	    }
	    var re = /[0-9]{4}-(0[1-9]|1[0-2])-(0[1-9]|[1-2][0-9]|3[0-1]) (2[0-3]|[01][0-9]):[0-5][0-9]:[0-5][0-9]/;
	    return re.exec(time);
	}

	function doSaveSchedule(selected_servers, timeList) {
		$("#scheduled_time_error").hide();

        $.post("/reparo/remediate/schedule_reboot_hv?output=json", {hvnames: selected_servers.join(","), time: timeList.join(",")}, function(data) {
            var status = data.status;
            if ("OK" == status.status) {
                var ret = data.result.metadata.job_id;
                var job_id_list = [];
                if (ret) {
                    job_id_list = ret.split(";");
                }
                ret = data.result.metadata.job_status;
                var job_status_list = [];
                if (ret) {
                    job_status_list = ret.split(";");
                }
                var selected_servers = $("#dialog_selected_servers").val().split(",");
                for(i = 0; i < selected_servers.length; i++) {
                    var hvname = selected_servers[i];
                    var job_id = job_id_list[i];
                    var job_status = job_status_list[i];
                    var time = timeList[i];
                    if(job_id) {
                        document.getElementById(hvname + "_job_id").innerHTML = '<a href="/reparo/jobs/details/' + job_id + '">' + job_status + '</a>';
                    }
                    else {
                    	if(job_status)
                    		document.getElementById(hvname + "_job_id").innerText = job_status;
                    	else
                        	document.getElementById(hvname + "_job_id").innerText = "";
                    }
                    document.getElementById(hvname + "_scheduled_time").innerText = time;
                }
                $('#scheduleDialog').modal("toggle");
            }
            else {
                var message = status.message;
                $('#scheduled_time_error').text(status.status + " : " + message);
                $('#scheduled_time_error').show();
            }
        }, "json");
	}

	function onCancelSchedule() {
        var selected_servers = $("#dialog_selected_servers").val().split(",");
        var timeList = [];
        for(i = 0; i < selected_servers.length; i++) {
            timeList.push("");
        }
	    doSaveSchedule(selected_servers, timeList);
	}

	function onSaveSchedule() {
		$("#scheduled_time_error").hide();
		var timeList = [];
        var selected_servers = $("#dialog_selected_servers").val().split(",");
        for(i = 0; i < selected_servers.length; i++) {
            var server = selected_servers[i];
            var text = document.getElementById(server + "_dialog_scheduled_time").value;
            if(!validateScheduledTime(text)) {
               $('#scheduled_time_error').text("ERROR : Wrong format for next reboot HV time.");
               $('#scheduled_time_error').show();
               return;
            }
            if(text != ""){
            	var t = Date.parse(text);
	            if(isNaN(t)) {
	                $('#scheduled_time_error').text("ERROR : Wrong format for next reboot HV time.");
	                $('#scheduled_time_error').show();
	                return;
	            }
	            
	            if(t < Date.now()){
	            	$('#scheduled_time_error').text("ERROR : The scheduled time is in the past: " + text);
	                $('#scheduled_time_error').show();
	                return;
	            }
            }
            timeList.push(text);
        }

        doSaveSchedule(selected_servers, timeList);
	}

	function selfReboot(servers){
		post("/reparo/remediate/selfreboot", {fqdns:servers});
	}

    function scheduleLink(element) {
		var hvname = element.parentElement.previousElementSibling.firstElementChild.nextElementSibling.getAttribute('data-hvname');
		selfSchedule([hvname]);
    }

    function selfSchedule(servers) {
        $("#scheduleTableBody").empty();
        for(i = 0; i < servers.length; i++) {
            var hvname = servers[i];
            var original = document.getElementById(hvname + "_scheduled_time").innerText;
            $("#scheduleTableBody").append("<tr align='top'><td>" + hvname + '</td><td><input type="text" class="form-control" id="' + hvname + '_dialog_scheduled_time" placeholder="yyyy-MM-dd HH:mm:ss" value="' + original + '"/></td></tr>');
        }
		$("#scheduled_time_error").hide();
		$("#dialog_selected_servers").val(servers.join(","));
		$("#scheduleDialog").css("top", "10%");
        $("#scheduleDialog").modal();
    }

	function selfRebootLink(element){
		var hvname = element.getAttribute('data-hvname');
		if(confirm('Are you sure you want to reboot the server {0}?'.format(hvname))){
			selfReboot(hvname);
		}
	}

	function setRebootableHVVisibility(status) {
		   var selected = [];
		   
		   if (status == null)
			   status = $('#showrebootable').attr('data-next-status');
		   if ( status == "show"){
			   $('#showrebootable').removeClass("btn-danger").addClass("btn-normal")
			   .html("Show Only Rebootable")
			   .attr('data-next-status','hidden');

			   $("#sTable").find("tr[data-type='hvrow'][data-rebootable='false']").show();

			   $("#serverdetails").find("div[data-type='hv-detail'][data-rebootable='false']").show();
			   
		   }
		   
		   else{
			   $('#showrebootable').removeClass("btn-normal").addClass("btn-danger")
			   .html("Show All")
			   .attr('data-next-status','show');

			   $("#sTable").find("tr[data-type='hvrow'][data-rebootable='false']").hide();

			   $("#serverdetails").find("div[data-type='hv-detail'][data-rebootable='false']").hide();
		   }

	}

	$(document).ready(function(event){
	    $(document).ajaxSend(function(event, request, settings) {
            $('#loading-indicator').show();
        });

        $(document).ajaxComplete(function(event, request, settings) {
            $('#loading-indicator').hide();
        });

		$("#sTable").tablesorter();

		$('#bulkschedule').click(function(event) {
		    $('#upload_error').hide();
		    $("#uploadDialog").css("top", "10%");
		    $('#uploadDialog').modal();
		});

		$('#select-all').click(function(event) {
	        if (this.checked) {
	           // Iterate each checkbox
	           $("#sTable tr:visible").find("input[name='targets']:not(:disabled)").each(function(){
	               this.checked = true;
	           });
	        } else {
				$("#sTable tr:visible").find("input[name='targets']:not(:disabled)").each(function(){
		               this.checked = false;
		        });
	        }
	    });

		$('#rebootselected').click(function(event) {
            var selected = [];
			$("#sTable tr:visible").find("input[name='targets']:not(:disabled)").each(function(){
				if(this.checked == true){
					selected.push(this.value);
				}
			});

			if(selected.length <=0){
				return false;
			}
			var maxbatch = parseInt(this.getAttribute("data-batchmax")) || 5;
			if(selected.length >maxbatch){
				alert("You can reboot {0} servers at most by batch.".format(maxbatch));
				return false;
			}
			if(confirm('Are you sure you want to reboot the selected {0} servers ?'.format(selected.length))){
				selfReboot(selected.join(","));
			}
		});

		$('#scheduleselected').click(function(event) {
            var selected = [];
            $("#sTable tr:visible").find("input[name='targets']:not(:disabled)").each(function(){
                if(this.checked == true){
                    selected.push(this.value);
                }
            });

            if(selected.length <=0){
                return false;
            }
            var rebootSelected = document.getElementById("rebootselected");
            var maxbatch = parseInt(rebootSelected.getAttribute("data-batchmax")) || 5;
            if(selected.length >maxbatch){
                alert("You can reboot {0} servers at most by batch.".format(maxbatch));
                return false;
            }
            selfSchedule(selected);
        });


		$('#showrebootable').click(function(event){
			setRebootableHVVisibility(null);
		});
		setRebootableHVVisibility("hidden");
	});
    </script>
	<% } %>
	<% } %>
</div>
<%@include file="../apifooter.jsp"%>
