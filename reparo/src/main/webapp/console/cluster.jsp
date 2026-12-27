<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.List" %>
<%@page import="org.apache.http.NameValuePair" %>
<%@page import="org.apache.http.client.entity.UrlEncodedFormEntity" %>
<%@page import="org.apache.http.message.BasicNameValuePair" %>
<%@page import="com.ebay.cloud.reparo.peers.PeersManager" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil.OpType" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="net.sf.json.JSONSerializer" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Cluster Management</h2>
<h5>Service ID: <%=StringUtils.defaultIfBlank(PaasContext.getServiceId(), "N/A") %></h5>
<%
List<String> peers = PeersManager.getInstance().getDeployedPeers();
List<String> activePeers = PeersManager.getInstance().getActivePeers();
try {
	for (String peer : activePeers) { 
	    if (!peers.contains(peer)){
	    	peers.add(peer);
	    }
	}
}catch(Exception ignore){}
Integer inactiveCount = peers.size() - activePeers.size();
%>


<div class="span11" style="margin:4px">
    <div class="box-header" style="background:#EFEFEF">
        <i class="icon-th"></i> Clusters
    </div>
	<div class="box-table" style="margin-top:0px;margin-bottom:25px">
		<div class="content-inner cluster-div">
			<table class="tablesorter table table-striped table-condensed">
				<thead>
					<tr>
						<th style="width:20%">Cluster Name</th>
						<th style="width:15%">Default</th>
						<th style="width:15%">Dedicated</th>
						<th style="width:15%">Enabled</th>
						<th style="width:20%">Last Update</th>
						<th>
						</th>
					</tr>
				</thead>
				<tbody>
					<tr><td colspan='10'><a data-toggle="tooltip" id = "load_clusters"><i class="icon-refresh" style="margin-right: 10px;"></i><span>Loading ...</span></a></td></tr>
				</tbody>
			</table>
		</div>
		
		<table class="tablesorter table table-striped table-condensed cluster-div-table-src hidden">
			<thead>
				<tr>
					<th style="width:20%">Cluster Name</th>
					<th style="width:15%">Default</th>
					<th style="width:15%">Dedicated</th>
					<th style="width:15%">Enabled</th>
					<th style="width:20%">Last Update</th>
					<th>
					</th>
				</tr>
			</thead>
			<tbody>
				<tr><td colspan='10'><a data-toggle="tooltip" id = "load_clusters"><i class="icon-refresh" style="margin-right: 10px;"></i><span>Loading ...</span></a></td></tr>
			</tbody>
		</table>
	</div>
</div>

<div class="span11" style="margin:4px">
    <div class="box-header" style="background:#EFEFEF">
        <i class="icon-th"></i> Instances
    </div>
	<div class="box-table" style="margin-top:0px;margin-bottom:25px">
		<div class="content-inner cluster-instance-div">
			<table class="tablesorter table table-striped table-condensed">
				<thead>
					<tr>
						<th style="width:20%">Cluster Name</th>
						<th style="width:30%">Instance Name</th>				
						<th style="width:15%">Active</th>
						<th style="width:20%">Last Update</th>
						<th></th>
					</tr>
				</thead>
				<tbody>
					<tr><td colspan='10'><a data-toggle="tooltip" id = "load_instances"><i class="icon-refresh" style="margin-right: 10px;"></i><span>Loading ...</span></a></td></tr>
				</tbody>
			</table>
		</div>
		<table class="tablesorter table table-striped table-condensed cluster-instance-div-table-src hidden">
			<thead>
				<tr>
					<th style="width:20%">Cluster Name</th>
					<th style="width:30%">Instance Name</th>				
					<th style="width:15%">Active</th>
					<th style="width:20%">Last Update</th>
					<th></th>
				</tr>
			</thead>
			<tbody>
				<tr><td colspan='10'><a data-toggle="tooltip" id = "load_instances"><i class="icon-refresh" style="margin-right: 10px;"></i><span>Loading ...</span></a></td></tr>
			</tbody>
		</table>
	</div>
</div>

<!-- 
<table class="table table-condensed table-nonfluid">
	<tbody>
		<tr>
			<td style="text-align: center"><b>Peer Counts</b><br />
				<div class="btn btn-small">
					<h4><%=peers.size()%></h4>
				</div></td>

			<td style="text-align: center"><b>Active</b><br />
				<div class="btn btn-success btn-small">
					<h4><%=activePeers.size()%></h4>
				</div></td>

			<td style="text-align: center"><b>Inactive</b><br />
				<div class="btn btn-warning btn-small">
					<h4><%=inactiveCount%></h4>
				</div></td>
		</tr>
	</tbody>
</table>
 -->
 
<table border=0 cellpadding=2 cellspacing=2>
<tr><td><b>Peer</b></td><td><b>Health</b></td><td><b>Status</b></td></tr>
<% 
	
	for (String peer : peers) { %>
    <tr valign=top><td nowrap><a href="#"><%=peer%></a></td>
    <% 
    try {
        if (!activePeers.contains(peer)){
            out.write("<td>Instance Down</td>");
            continue;
        }
        String result = NetworkUtil.perform("http://" + peer + ":8080/reparo/admin/ValidateInternals",
            null, NetworkUtil.OpType.GET, null, null, null, null,null,
            NetworkUtil.CHECK_TIMEOUT, true);

        if (result != null) {
            JSONObject json = (JSONObject)JSONSerializer.toJSON(result);
            JSONObject r = json.getJSONObject("result");
            out.write("<td>" + r.getString("healthstatus") + "</td><td>");
            if (r.containsKey("environment")) { 
                out.write("Environment: " + r.getString("environment"));
                out.write(" &nbsp; &nbsp;");
            }
            if (r.containsKey("app")) { 
                out.write("App: " + r.getString("app"));
                out.write(" &nbsp; &nbsp;");
            }
            if (r.containsKey("buildid")) { 
                out.write("Build Id: " + r.getString("buildid"));
                out.write("<br/><hr/>");
            }
            JSONObject systemStatusJson = r.getJSONObject("systemstatus");
            if(systemStatusJson != null && systemStatusJson.has("threadcount")) {
            	try {
            		systemStatusJson.put("threadcount", "<a href='/reparo/v2/cluster/jobs/threads/"+peer+"'>"+systemStatusJson.get("threadcount")+"</a>");
            	} catch(Exception e) {
            		// Ignore
            	}
            }
            out.write("System Status: {" );
            %>
            "cpu usage": <%= systemStatusJson.get("cpu usage") %>, 
            "threadcount": <%= systemStatusJson.get("threadcount") %>, 
            "memory mb": <%= systemStatusJson.get("memory mb") %>
            <%
            out.write("} <br/><hr/>");
            String hjson = r.getJSONObject("health").toString();
            if (hjson != null) {
                hjson = hjson.replaceAll(",",", ");
            }
            out.write("Health: ");
            out.write(hjson);
            out.write("<br/><br/></td>");
        } else {
            out.write("<td>No response from server</td>");
        }
    } catch (Exception e) {
        out.write("<td colspan=2>Failure retrieving status: " + e.getMessage() + "</td>");
    }
    %>
    </tr>
<% } %>
</table>
</div>
<%@include file="footer.jsp"%>

<div id="addClusterModal" class="modal hide fade"
	tabindex="-1" role="dialog" aria-labelledby="myModalLabel"
	aria-hidden="true">
	<div class="modal-header">
		<button type="button" class="close" data-dismiss="modal"
			aria-hidden="true">&times;</button>
		<h3 id="addClusterModalLabel">Add Cluster</h3>
	</div>
	<div class="modal-body">
		<form id="addClusterForm" name="addClusterForm"
			class="form-horizontal" method="post">
			<div class="control-group">
				<label class="control-label" for="addClusterModalClusterName">Cluster Name</label>
				<div class="controls">
					<input type="text" id="addClusterModalClusterName" name="addClusterModalClusterName"
						class="span3 addClusterModalClusterName" placeholder="Cluster Name">
				</div>
			</div>
			<div id="add-cluster-div-msg" class="add-cluster-div-msg"></div>
		</form>
	</div>
	<div class="modal-footer">
		<button class="btn" data-dismiss="modal">Cancel</button>
		<button class="btn btn-primary" onclick="addCluster()">Add</button>
	</div>
</div>

<div id="moveClusterModal" class="modal hide fade"
	tabindex="-1" role="dialog" aria-labelledby="myModalLabel"
	aria-hidden="true">
	<div class="modal-header">
		<button type="button" class="close" data-dismiss="modal"
			aria-hidden="true">&times;</button>
		<h3 id="moveClusterModalLabel">Move Cluster</h3>
	</div>
	<div class="modal-body">
		<form id="moveClusterForm" name="moveClusterForm"
			class="form-horizontal" method="post">
			<div class="control-group">
				<label class="control-label" for="moveClusterModalClusterInstanceId">Instance Id</label>
				<div class="controls">
					<input type="text" id="moveClusterModalClusterInstanceId" name="moveClusterModalClusterInstanceId"
						class="span3 moveClusterModalClusterInstanceId" placeholder="Instance Id" disabled>
				</div>
			</div>
			<div class="control-group">
				<label class="control-label" for="moveClusterModalClusterSelector">Select Cluster Name</label>
				<div class="controls">
					<select id="moveClusterModalClusterSelector" name="moveClusterModalClusterSelector"
						class="form-control moveClusterModalClusterSelector">
						<!-- <option value="N/A">Select one target cluster</option> -->
					</select>
				</div>
			</div>
			<div id="move-cluster-div-msg" class="move-cluster-div-msg"></div>
		</form>
	</div>
	<div class="modal-footer">
		<button class="btn" data-dismiss="modal">Cancel</button>
		<button class="btn btn-primary" onclick="moveCluster()">Change</button>
	</div>
</div>

<form id="actionForm" name="actionForm"></form>

<script type="text/javascript">
	$(document).ready(function() {
		try {
			loadClusters();
			loadClusterInstances();
		} catch (e) {
			console.log(e)
		}

		// $('#showProjectMetadataModal').addClass("span12");
		
		try {
			$("#moveClusterModalClusterSelector").change(function() {
				console.log($(".moveClusterModalClusterSelector").val());
			});
		} catch(e) {
			console.log(e)
		}
	});
	
	function loadClusters() {
		$.ajax({
			url : '/reparo/v2/cluster',
			processData : false,
			contentType : false,
			type : 'GET',
			dataType : 'JSON',
			cache : false,
			beforeSend:function(){
				// $(".cluster-div-table").find("tbody").html("<i class='icon-refresh' style='margin-right: 10px;'></i><span>Loading ...</span>");
		    	// $('body').addClass('loading');
		    	var tb = $(".cluster-div-table-src").clone();
		    	tb.removeClass("cluster-div-table-src");
		    	tb.removeClass("hidden");
		    	tb.addClass("cluster-div-table");
		    	$(".cluster-div").html(tb);
		    },
			success : function(data) {
				try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
						var result = data.result.result;
						// console.log(result)

						$(".cluster-div-table tbody").html("");
						$("#moveClusterModalClusterSelector").empty();
						for (var i = 0; i < result.length; i++) {
							// console.log(result[i]);
							var clusterDetail= result[i];
							var clusterName = clusterDetail['clusterName'];
							if (typeof clusterName === 'object' && clusterName !== null) {
								  clusterName = JSON.stringify(clusterName);
								  if(clusterName==='{}'){
									  clusterName = 'null';
								  }
							}
							//alert(clusterName);
							var enabled = clusterDetail['enabled'];
							var defaultCluster = clusterDetail['defaultCluster'];
							var dedicated = clusterDetail['dedicated'];
							var created = clusterDetail['created'];
							var lastUpdated = clusterDetail['lastUpdated'];

							var enabledValue = "<span class='label label-success'>Enabled</span>";
							if (enabled != 'true') {
								enabledValue = "<span class='label label-warning'>Disabled</span>";
						 	}
							
							// defaultCluster = 'false';
							
							defaultClusterValue = "<span class='label label-success'>True</span>"
							if (defaultCluster != 'true') {
								// defaultClusterValue = "<span class='label label-success'>False</span>";
								defaultClusterValue = '';
						 	}

							var itemAdd = "<li><a data-toggle='modal' href='#addClusterModal' onclick='preAddCluster()' role='menuitem' tabindex='-1'>Add</a></li>";
							var itemDelete = "<li><a href='javascript:{}' onclick=\"if(confirm('Are you sure you want to delete the cluster?')) {deleteCluster('"+clusterName+"')}\">Delete</a></li>";
							var itemDisable = "<li><a href='javascript:{}' onclick=\"if(confirm('Are you sure you want to diable the cluster?')) {disableCluster('"+clusterName+"')}\">Disable</a></li>";
							var itemEnable = "<li><a href='javascript:{}' onclick=\"if(confirm('Are you sure you want to enable the cluster?')) {enableCluster('"+clusterName+"')}\">Enable</a></li>";
							var itemMarkDedicatedCluster = "<li><a href='javascript:{}' onclick=\"if(confirm('Are you sure you want to mark the cluster as dedicated?')) {markDedicatedCluster('"+clusterName+"', true)}\">Mark as dedicated</a></li>";
							var itemMarkUnDedicatedCluster = "<li><a href='javascript:{}' onclick=\"if(confirm('Are you sure you want to mark the cluster as un-dedicated??')) {markDedicatedCluster('"+clusterName+"', false)}\">Mark as un-dedicated</a></li>";
							// markDedicatedCluster
							var itemEnableDisable = itemDisable;
							if (enabled != 'true') {
								itemEnableDisable = itemEnable;
							}
							var itemMarkDedicatedOrUndedicatedCluster = itemMarkUnDedicatedCluster;
							if (dedicated != 'true') {
								itemMarkDedicatedOrUndedicatedCluster = itemMarkDedicatedCluster;
							}
							if (defaultCluster == 'true') {
								itemDelete = "<li><a class='disabled');\">Delete</a></li>";
								itemEnableDisable = "<li><a class='disabled'>Disable</a></li>";
								if (enabled != 'true') {
									itemEnableDisable = "<li><a class='disabled'>Enable</a></li>";
								}
								itemMarkDedicatedOrUndedicatedCluster = "<li><a class='disabled');\">Mark as dedicated</a></li>";
						 	}

							var options = "<ul class='nav nav-list'>"
						        +"<li class='dropdown' id='i"+clusterName+"'>"
						        +"<a class='btn dropdown-toggle' data-toggle='dropdown' href='#i-"+clusterName+"'>"
						        +"<i class='icon-cog'></i> <b class='caret'></b></a>"
						        +"<ul class='dropdown-menu pull-right'>"
						            +itemAdd
						            +"<li role='presentation' class='divider'></li>"
						            +itemDelete+itemEnableDisable+itemMarkDedicatedOrUndedicatedCluster
						        +"</ul></li>"
						    +"</ul>";

							var tr = "<tr valign=top><td>" + clusterName + "</td><td>"
									+ defaultClusterValue + "</td><td>"
									+ dedicated + "</td><td>"
									+ enabledValue + "</td><td>"
									+ lastUpdated  + "</td><td>"
									+ "<div class='navcog'>" + options + "</div></td><td>"
									+ "</tr>";
							$(".cluster-div-table").find("tbody").append(tr);
							
							$("#moveClusterModalClusterSelector").append("<option value='"+clusterName+"'>"+clusterName+"</option>");
						}
						
						try {
							$(".cluster-div-table").tablesorter({sortList: [[0,0]]});
						} catch (e) {
							console.log(e)
						}
					} else {
						console.log(status);
						var tr = "<td colspan='10'><a><i class='icon-info-sign' style='margin-right: 10px;'></i><span>Retrieve tenant information failed due to the unstable of dependent services, refresh this page to reload.</span></a></td>"
						$(".cluster-div-table").find("tbody").html(tr);
					}
				} catch (e) {
					$(".cluster-div-table").find("tbody").html(e);
					console.log(e)
				}
			},
			complete: function(XMLHttpRequest, textStatus){
		    	// console.log(textStatus);
		    	// console.log(XMLHttpRequest.responseText);
		    	// $('body').removeClass('loading');
		    },
			error : function(err) {
				$(".cluster-div-table").find("tbody").html(err);
				console.log(err)
			}
		});
	}

	function loadClusterInstances() {
		$.ajax({
			url : '/reparo/v2/cluster/instance',
			processData : false,
			contentType : false,
			type : 'GET',
			dataType : 'JSON',
			cache : false,// 
			beforeSend:function(){
				// $(".cluster-div-table").find("tbody").html("<i class='icon-refresh' style='margin-right: 10px;'></i><span>Loading ...</span>");
		    	// $('body').addClass('loading');
		    	var tb = $(".cluster-instance-div-table-src").clone();
		    	tb.removeClass("cluster-instance-div-table-src");
		    	tb.removeClass("hidden");
		    	tb.addClass("cluster-instance-div-table");
		    	$(".cluster-instance-div").html(tb);
				
		    },
			success : function(data) {
				try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
						
						// $(".c3-tenants-div").removeClass("hidden");
						// $(".c3-tenants-div").show();
						// $("#cluster-instance-div-table").find("tbody").html("Loading ...");
						
						var result = data.result.result;
						// console.log(result)

						$(".cluster-instance-div-table").find("tbody").html("");
						for (var i = 0; i < result.length; i++) {
							// console.log(result[i]);
							var instanceDetail = result[i];
							var instanceId = instanceDetail['instanceId'];
							var clusterName = instanceDetail['clusterName'];
							var currentClusterName = instanceDetail['currentClusterName'];
							var active = instanceDetail['active'];
							var created = instanceDetail['created'];
							var lastUpdated = instanceDetail['lastUpdated'];
							
							var itemChangeCluster = "<li><a href='#moveClusterModal' onclick=\"prepareMoveCluster('"+instanceId+"','"+clusterName+"')\" data-toggle='modal' role='menuitem' tabindex='-1'>Change Cluster</a></li>";
							var options = "<ul class='nav nav-list'>"
						        +"<li class='dropdown' id='i"+instanceId+"'>"
						        +"<a class='btn dropdown-toggle' data-toggle='dropdown' href='#i-"+instanceId+"'>"
						        +"<i class='icon-cog'></i> <b class='caret'></b></a>"
						        +"<ul class='dropdown-menu pull-right'>"
						            +itemChangeCluster
						        +"</ul></li>"
						    +"</ul>";

							if (active == 'true') {
								active = "<span class='label label-success'>Up</span>";
						 	} else {
						 		active = "<span class='label label-warning'>Down</span>";
						 	}
							
							var clusterNameView = currentClusterName;
							if(clusterName != currentClusterName) {
								var help = "<i class='icon-question-sign' title='Restart this instance to take effect'></i>";
								clusterNameView += " <br/><span class='label'>target: " + clusterName +"</span>" + help;
							}
							var tr = "<tr valign=top><td>" + clusterNameView + "</td><td>"
									+ instanceId + "</td><td>"
									+ active + "</td><td>"
									+ lastUpdated
									+ "</td><td><div class=\"navcog\">"+options
									+ "</div></td></tr>";
							$(".cluster-instance-div-table").find("tbody").append(tr);
						}

						try {
							$(".cluster-instance-div-table").tablesorter({sortList: [[0,0]]});
						} catch (e) {
							console.log(e)
						}
					} else {
						console.log(status);
						var tr = "<td colspan='10'><a><i class='icon-info-sign' style='margin-right: 10px;'></i><span>Retrieve tenant information failed due to the unstable of dependent services, refresh this page to reload.</span></a></td>"
						$(".cluster-instance-div-table").find("tbody").html(tr);
					}
				} catch (e) {
					$(".cluster-instance-div-table").find("tbody").html(e);
					console.log(e)
				}
			},
			error : function(err) {
				$(".cluster-instance-div-table").find("tbody").html(err);
				console.log(err)
			}
		});
	}

	function prepareMoveCluster(instanceId, clusterName) {
		$("#move-cluster-div-msg").html("");
		console.log("Moving the cluster of " + instanceId + ", origin cluster is " + clusterName);
		// var length = $("#moveClusterModalClusterSelector option").length;
		$("#moveClusterModalClusterSelector option").each(function() {
    		$(this).attr("disabled", false);
		});
		
		$("#moveClusterModalClusterSelector").val(clusterName);
		$("#moveClusterModalClusterInstanceId").val(instanceId);
		
		$("#moveClusterModalClusterSelector option[value="+clusterName+"]").each(function() {
    		$(this).attr("disabled", true);
		});
	}

	function moveCluster() {
		var instanceId = $("#moveClusterModalClusterInstanceId").val();
		var clusterName = $("#moveClusterModalClusterSelector").val();
		console.log("Moving the cluster of " + instanceId + ", target cluster is " + clusterName);

/* 		$("#actionForm").attr(
				'action',
				"/reparo/v2/cluster/instances/"+instanceId+"/"+clusterName);
		$("#actionForm").attr('method', "post");
		$("#actionForm").submit(); */
		
		$.ajax({
		    type:"POST",
		    url:"/reparo/v2/cluster/instance/"+instanceId+"/"+clusterName,
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	$('body').addClass('loading');
		    	$('#moveClusterModal').modal('hide');
		    },
		    success:function(data){
		    	try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0 && data.result.result[0].updateResult == 'true') {					
						var result = data.result.result;
						handleSuccess("Cluster has been changed successfully. Please restart instance to take effect: " + instanceId);
						loadClusterInstances();
					} else {
						handleError("Failed to change cluster: " + data.status.message);
					}
		    	} catch (e) {
		    		handleError(e);
				}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	// console.log(textStatus);
		    	// console.log(XMLHttpRequest.responseText);
		    	$('body').removeClass('loading');
		    },
		    error: function(){
		    	$('body').removeClass('loading');
		    	handleError("Failed to change cluster, please retry later");
		    }
		 });
	}
	
	function preAddCluster() {
		$("#add-cluster-div-msg").html("");
	}

	function addCluster() {
		var clusterName = $("#addClusterModalClusterName").val();
		$.ajax({
		    type:"POST",
		    url:"/reparo/v2/cluster/"+clusterName,
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	// $("#add-cluster-div-msg").html("<i class='icon-refresh' style='margin-right: 10px;'></i>");
		    	$('body').addClass('loading');
		    	$('#addClusterModal').modal('hide');
		    },
		    success:function(data){
		    	try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {					
						var result = data.result.result;
						handleSuccess("Cluster has been created successfully: " + result[0].clusterName);
						loadClusters();
					} else {
						handleError("Failed to create cluster: " + data.status.message);
					}
		    	} catch (e) {
		    		handleError(e);
					// console.log(e)
				}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	// console.log(textStatus);
		    	// console.log(XMLHttpRequest.responseText);
		    	$('body').removeClass('loading');
		    },
		    error: function(){
		    	$('body').removeClass('loading');
		    	handleError("Failed to create cluster, please retry later");
		    }
		 });
	}

	function deleteCluster(clusterName) {
		$.ajax({
		    type:"POST",
		    url:"/reparo/v2/cluster/"+clusterName+"/delete",
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	$('body').addClass('loading');
		    },
		    success:function(data){
		    	try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0 && data.result.result[0].affected >= 1) {					
						handleSuccess("delete cluster successfully: " + clusterName);
						loadClusters();
						loadClusterInstances();
					} else {
						handleError("Failed to delete cluster: " + data.status.message);
					}
		    	} catch (e) {
		    		handleError(e);
				}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	// console.log(textStatus);
		    	// console.log(XMLHttpRequest.responseText);
		    	$('body').removeClass('loading');
		    },
		    error: function(){
		    	$('body').removeClass('loading');
		    	handleError("Failed to delete cluster, please retry later");
		    }
		 });
	}

	function disableCluster(clusterName) {
		performOperationToCluster(clusterName, 'disable', false);
	}
	
	function enableCluster(clusterName) {
		performOperationToCluster(clusterName, 'enable', true);
	}
	
	function markDedicatedCluster(clusterName, dedicated) {
		performOperationToCluster(clusterName, 'dedicated', dedicated);
	}

	function performOperationToCluster(clusterName, action, value) {
		var url = "/reparo/v2/cluster/"+clusterName+"/enable?enabled=" + value;
		if(action == 'dedicated') {
			if(value == true) {
				action = "mark as dedicated";
			} else {
				action = "mark as un-dedicated";
			}
			url = "/reparo/v2/cluster/"+clusterName+"/dedicated?dedicated=" + value;
		}
		$.ajax({
		    type:"POST",
		    url:url,
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	$('body').addClass('loading');
		    },
		    success:function(data){
		    	try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {					
						handleSuccess(action + " successfully: " + clusterName);
						loadClusters();
						loadClusterInstances();
					} else {
						handleError("Failed to "+action+" cluster: " + data.status.message);
					}
		    	} catch (e) {
		    		handleError(e);
				}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	// console.log(textStatus);
		    	// console.log(XMLHttpRequest.responseText);
		    	$('body').removeClass('loading');
		    },
		    error: function(){
		    	$('body').removeClass('loading');
		    	handleError("Failed to "+action+" cluster, please retry later");
		    }
		 });
	}
</script>