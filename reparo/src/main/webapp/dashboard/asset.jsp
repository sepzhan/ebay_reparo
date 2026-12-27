<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.ipmi.BMC" %>
<%@page import="com.ebay.cloud.reparo.iaas.IaasManager" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.util.NetworkUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="java.util.Collections" %>
<%@page import="net.sf.json.JSONObject" %>	
<%@page import="net.sf.json.JSONArray" %>
<%@page import="java.util.List" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.HashMap" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="org.apache.commons.lang.StringEscapeUtils" %>
<%@page import="com.ebay.cloud.reparo.index.BuildTickets" %>
<%@page import="com.ebay.cloud.reparo.index.TicketIndex" %>
<%@page import="com.ebay.cloud.reparo.snow.SnowTools" %>
<%@ page import="com.fasterxml.jackson.databind.ObjectMapper" %>

<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="racks" />
</jsp:include>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
String successMsg = it.getStatus().getMessage();
String all = "brakane,_REPARO_ADMIN,deayers,smbarker,antcampbell,chagray,sgritsevicz,dojuhola,trlu,elumactud,dnatter,tosborn,mraganit,conscott,cthang,julmer,dlepak,ramillard,dapardue,roclifford,jlaguio,stspindler,smichaelsen";
%>
<script type="text/javascript">

function load (){
	var assetid = $("#assetNameForSpc").val();
	var rackid = $("#rackNameForSpc").val();
	$.ajax({
		url : '/reparo/assets/assetspcstatus/'+rackid+'/'+assetid,
		processData : false,
		contentType : false,
		type : 'GET',
		dataType : 'JSON',
		cache : false,
		success : function(data) {
			try {
				var status = data.status;
				if ("OK" == status.status
						&& data.result.totalNum > 0) {
					
					var assetResult = data.result.result[0];
					var spcStatusResult = assetResult.spc_status;
					
					for(var key in spcStatusResult){
						var value = spcStatusResult[key];
						var tip = "";
						if(value == "true"){
							tip = "bmc command request through this spc is workable"
						}else{
							tip = "bmc test through this spc is not ok, further bmc command request will not work"
						}
						
						key = key.split('.').join('-');
					
						$('#spc-'+key).html(value);
						$('#spc-'+key).attr("title",tip);
						
					}
					
				}else{
					$("#spcStatusTable").find("tr[class=item]").each(function(){
						$(this).find("td[class=value] a").html("load status failed");
					});
				}
			} catch (e) {
				$("#spcStatusTable").find("tr[class=item]").each(function(){
					$(this).find("td[class=value] a").html(e);
				});
			}
			
		},
		error : function(err) {
			$("#spcStatusTable").find("tr[class=item]").each(function(){
				$(this).find("td[class=value] a").html(err);
			});
		}
	});
}

function loadInMiniOS(){
	
	var assetid = $("#assetNameForSpc").val();
    var rackid = $("#rackNameForSpc").val();
    $.ajax({
        url : '/reparo/assets/assetinminios/'+rackid+'/'+assetid,
        processData : false,
        contentType : false,
        type : 'GET',
        dataType : 'JSON',
        cache : false,
        success : function(data) {
            try {
                var status = data.status;
                if ("OK" == status.status) {
                	   if("true" == data.result.metadata.isInMiniOS){
                		   $("#miniosstatus").html(data.result.metadata.isInMiniOS);
                		   $("#miniosip").html(data.result.metadata.miniOSIP);
                	   } else {
                		   $("#miniOsStatusTable").find("tr[class=item]").each(function(){
                               $(this).find("td[class=value] a").html("Unknown");                               
                           }); 
                	   }
                }else{
                    $("#miniOsStatusTable").find("tr[class=item]").each(function(){
                        $(this).find("td[class=value] a").html("load status failed");
                    });
                }
            } catch (e) {
                $("#miniOsStatusTable").find("tr[class=item]").each(function(){
                    $(this).find("td[class=value] a").html(e);
                });
            }
            
        },
        error : function(err) {
            $("#miniOsStatusTable").find("tr[class=item]").each(function(){
                $(this).find("td[class=value] a").html(err);
            });
        }
    });
}

function loadWarrantyEndDay(){
    
    var assetid = $("#assetNameForSpc").val();
    $.ajax({
        url : '/reparo/assets/assetwarrantydate/'+assetid,
        processData : false,
        contentType : false,
        type : 'GET',
        dataType : 'JSON',
        cache : false,
        success : function(data) {
            try {
                if(data.result.metadata.oow == "true"){
                	  $("#warrantydate").html("<font color=\"red\">" + data.result.metadata.date + "</font>");
                	  $(".tf_warning").removeClass("hidden");
					  $(".tf_warning").show();
                } else{
                	  if(data.result.metadata.date){
                		  $("#warrantydate").html("<font color=\"black\">" + data.result.metadata.date + "</font>");
                	  } else {
                		  $("#warrantydate").html("<font color=\"black\">(Empty field in SNOW)</font>");
                	  }
                }

            } catch (e) {
                	$("#warrantydate").html("Error");
            }
            
        },
        error : function(err) {
            $("#warrantydate").html("Unknown");
        }
    });
}

function loadCloudNative(){
    var fqdn = $("#fqdnForCloudNativeCheck").val();
    if(!fqdn||fqdn.length===0||fqdn=="null"){
        $("#isCloudNative").html('false');
    }else{
        $.ajax({
            url: '/reparo/assets/cloudNativeInPhantom/'+fqdn,
            processData : false,
            contentType : 'application/json',
            type: 'GET',
            dataType : 'JSON',
            cache : false,
            success : function(data){
                try{
                    var status = data.status;
                    if("OK"==status.status){
                        var result = data.result.result;
                        if(result.length>0){
                            var isCloudNative = result[0].cloudnative;
                            if(isCloudNative&&isCloudNative.length>0){
                                $('#isCloudNative').html(isCloudNative);
                            }else{
                                $('#isCloudNative').html('false');
                            }

                        }else{
                            $('#isCloudNative').html('check cloud native from phantom failed');
                        }
                    }else{
                        $('#isCloudNative').html('check cloud native from phantom failed');
                    }
                }
                catch(e){
                    $('#isCloudNative').html(e);
                }
            },
            error : function(err){
                $('#isCloudNative').html(err);
            }

        });
    }
}

function loadIronicNode() {
	var managedByIronic = $("#managedByIronic").val();
	if(managedByIronic == "true") {
		$(".ironic-vrf-node").removeClass("hidden");
		$(".ironic-vrf-node").show();
		$("#ironic-vrf-node-table").find("tbody").html("Loading ...");
		var assetid = $("#assetNameForSpc").val();
		$.ajax({
			url : '/reparo/remediate/ironic/vrf/'+assetid,
			processData : false,
			contentType : false,
			type : 'GET',
			dataType : 'JSON',
			cache : false,
			success : function(data) {
				try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
						
						var result = data.result.result[0];
						// console.log(result)
						var region = result.region;
						var vlanMode = "";
						if(result.hostbinding != null) {
							vlanMode = result.hostbinding.vlanMode;
						}
						var networks = "";
						if(result.hostbinding != null) {
							networks = result.networks;
						}
						var vrf = "";
						if(result.vrf != null) {
							vrf = result.vrf;
						}
						
						var enableProdOption = "<li><a id=\"ttvrfepn\" rel=\"popover\" data-trigger=\"hover\" onclick=\"return confirm('You have verified the node server is NOT IN USE on this asset?');\" href=\"/reparo/remediate/ironic/vrf/"+assetid+"/flippingnetwork\">(VRF) Enable Provisioning Network</a></li>";
						var disableProdOption = "<li><a id=\"ttvrfdpn\" rel=\"popover\" data-trigger=\"hover\" onclick=\"return confirm('You have verified the node server is NOT IN USE on this asset?');\" href=\"/reparo/remediate/ironic/vrf/"+assetid+"/rollbacknetwork\">(VRF) Disable Provisioning Network</a></li>";
						var switchVPCOption = "<li><a id=\"ttvrfdpn\" rel=\"popover\" data-trigger=\"hover\" href=\"#switchvpcnetwork-"+assetid+"\" data-toggle=\"modal\">(VRF) Switch to VPC Network</a></li>";
						if(vrf == "false") {
							enableProdOption = "<li class=\"disabled\">(VRF) Enable Provisioning Network</li>";
							disableProdOption = "<li class=\"disabled\">(VRF) Disable Provisioning Network</li>";
							switchVPCOption = "<li class=\"disabled\">(VRF) Switch to VPC Network</li>";
						}

						if(vlanMode == "trunk") {
							enableProdOption = "<li class=\"disabled\">(VRF) Enable Provisioning Network</li>";
						} else if(vlanMode == "access") {
							disableProdOption = "<li class=\"disabled\">(VRF) Disable Provisioning Network</li>";
							switchVPCOption = "<li class=\"disabled\">(VRF) Switch to VPC Network</li>";
						}

						var options = "<div style=\"float: right; padding-right: 10px;\">"+
										"<ul class=\"nav nav-pills\" style=\"margin: 0 0 0 0\">"+
											"<li class=\"dropdown\">"+
												"<a class=\"btn dropdown-toggle\" id=\"drop4\" role=\"button\" data-toggle=\"dropdown\" href=\"#\"><i class=\"icon-cog\"></i> <b class=\"caret\"></b> </a>"+
												"<ul id=\"menu1\" class=\"dropdown-menu pull-right\" role=\"menu\" aria-labelledby=\"drop4\">"+
													enableProdOption +
													disableProdOption +
													switchVPCOption +
												"</ul></li>"+
										"</ul>"+
									  "</div>"
						info = "<tr class=\"item\"><td>AZ:&nbsp;"+region+"</td><td>VlanMode:&nbsp;" + vlanMode + "</td><td>Networks:&nbsp;"+ networks + "</td><td>VRF:&nbsp;"+ vrf + "</td><td>"+ options +"</td></tr>";
						$("#ironic-vrf-node-table").find("tbody").html("");
						$("#ironic-vrf-node-table").find("tbody").append(info);
					}else{
						//console.log(status);
						$("#ironic-vrf-node-table").find("tbody").html("<a><i class='icon-info-sign' style='margin-right: 10px;'></i><span>No network information found, refresh this page will help</span></a>");
					}
				} catch (e) {
					$("#ironic-vrf-node-table").find("tbody").html(e);
					console.log(e)
				}
			},
			error : function(err) {
				$("#ironic-vrf-node-table").find("tbody").html("<font color='red'>Not Ironic node, operation abandon</font>");				
			}
		});
	}
}

function loadTenants() {
	var hasNodeServer =  $("#hasNodeServer").val();
	if("true" != hasNodeServer) {
		return;
	}
	var hasTenants =  $("#hasTenants").val();
	if("true" != hasTenants) {
		return;
	}
	var assetid = $("#assetNameForSpc").val();
	var rackid = $("#rackNameForSpc").val();
	var fqdn = $("#nodeServerFqdnForTenants").val();
	var isCoreUserForTenants = $("#isCoreUserForTenants").val();
	$.ajax({
		url : '/reparo/assets/'+rackid+'/'+assetid+'/tenants/'+fqdn,
		processData : false,
		contentType : false,
		type : 'GET',
		dataType : 'JSON',
		cache : false,
		success : function(data) {
			try {
				var status = data.status;
				if ("OK" == status.status
						&& data.result.totalNum > 0) {
					
					// $(".c3-tenants-div").removeClass("hidden");
					// $(".c3-tenants-div").show();
					// $("#c3-tenants-div-table").find("tbody").html("Loading ...");
					
					var result = data.result.result;
					// console.log(result)

					$("#c3-tenants-div-table").find("tbody").html("");
					for (var i = 0; i < result.length; i++) {
							// console.log(result[i]);
							var tenant = result[i];
							var id = tenant['id'];
							var ipaddress = tenant['ipaddress'];
							var name = tenant['_name'];
							var project_cos = '';
							var user_name = '';
							try {
								var metadata = tenant['_children']['metadata_0'];
								project_cos = metadata['project_cos'];
								user_name = metadata['user_name'];
							} catch (e) {
							}
							var memory = tenant['memory'];
							var disk = tenant['disk'];
							var vcpu = tenant['vcpu'];
							var status = tenant['status'];
							var updated = tenant['updated'].split(' ')[0];
							
							var region = tenant['region'];
							var zone = tenant['zone'];
							var optionItem = '';
							if(isCoreUserForTenants == "true") {
								optionItem = "<li><a href='/reparo/nova/rebootkvm/"+region+"/"+zone+"/"+id+"?ip="+ipaddress+"'>Reboot VM (hard)</a></li>";
							}
							var options = "<ul class='nav nav-list'>"
							        +"<li class='dropdown' id='i"+name+"'>"
							        +"<a class='btn dropdown-toggle' data-toggle='dropdown' href='#i-"+name+"'>"
							        +"<i class='icon-cog'></i> <b class='caret'></b></a>"
							        +"<ul class='dropdown-menu pull-right'>"
							            +"<li><a target='_blank' href='https://c3.corp.ebay.com/project/instances/"+id+"'>Horizon Dashboard</a></li>"
							            + optionItem
							        +"</ul></li>"
							    +"</ul>";
							
							var tr = "<tr valign=top><td>" + ipaddress
									+ "</td><td>" + name + "</td><td>"
									+ project_cos + "</td><td>"
									+ user_name + "</td><td>" + memory
									+ "</td><td>" + disk + "</td><td>"
									+ vcpu + "</td><td>" + status
									+ "</td><td>" + updated
									+ "</td><td><div class=\"navcog\">"+options
									+ "</div></td></tr>";
							$("#c3-tenants-div-table").find("tbody").append(tr);
						}
					} else {
						console.log(status);
						var tr = "<td colspan='10'><a><i class='icon-info-sign' style='margin-right: 10px;'></i><span>Retrieve tenant information failed due to the unstable of dependent services, refresh this page to reload.</span></a></td>"
						$("#c3-tenants-div-table").find("tbody").html(tr);
					}
				} catch (e) {
					$("#c3-tenants-div-table").find("tbody").html(e);
					console.log(e)
				}
			},
			error : function(err) {
				$("#c3-tenants-div-table").find("tbody").html(err);
				console.log(err)
			}
		});

	}
	
	function loadVMs() {
		var hasNodeServer =  $("#hasNodeServer").val();
		if("true" != hasNodeServer) {
			return;
		}
		var hasVMs =  $("#hasVMs").val();
		if("true" != hasVMs) {
			return;
		}
		var hasVMsCount =  $("#hasVMsCount").val();
		console.log(hasVMsCount);
		if(hasVMsCount =="null" || hasVMsCount <= 0) {
			var tr = "<td colspan=8><a><i class='icon-info-sign' style='margin-right: 10px;'></i><span>No virtual machine found</span></a></td>";
			$("#vms-div-table").find("tbody").html(tr);
			return;
		}
		var assetid = $("#assetNameForSpc").val();
		var rackid = $("#rackNameForSpc").val();
		var fqdn = $("#nodeServerFqdnForTenants").val();
		var ip = $("#nodeServerNameForTenants").val();
		var isKnownHypervisor = $("#isKnownHypervisor").val();
		var cmsRestUriForTenants = $("#cmsRestUriForTenants").val();
		var odbRestUriForTenants = $("#odbRestUriForTenants").val();
		var isCoreUserForTenants = $("#isCoreUserForTenants").val();
		var isAdminUserForTenants = $("#isAdminUserForTenants").val();
		var isSuperUserForTenants = $("#isSuperUserForTenants").val();
		var managedByTess = $("#managedByTess").val();
		

		$.ajax({
			url : '/reparo/assets/'+rackid+'/'+assetid+'/vms/'+ip,
			processData : false,
			contentType : false,
			type : 'GET',
			dataType : 'JSON',
			cache : false,
			success : function(data) {
				try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
							var result = data.result.result;
							// console.log(data.result)
							
							try{
								$(".customers_affected_span").html(data.result.metadata.customersAffected);
								$(".services_affected_span").html(data.result.metadata.servicesAffected);
							} catch(e) {
							}

							$("#vms-div-table").find("tbody").html("");

							for (var i = 0; i < result.length; i++) {
								// console.log(result[i]);
								
								var vm = result[i];
								var name = vm['_name'];
								var fqdn = vm['fqdn'];
								
								var managedby = vm['managedby'];
								
								var wsmlocked = vm['wsmlocked'];
								var osprofile = vm['osprofile'];
								var instanceId = vm['instanceId'];
								// console.log("instanceId: "+instanceId);
								var appService = vm['appService'];
								var assetstatus = vm['assetstatus'];
								var architecture = vm['architecture'];
								var resowner = vm['resourceOwner'];
								var adminstatus = vm['adminstatus'];
								var pingstatus = vm['pingstatus'];
								var notify = vm['notify'];
								var tesscluster = vm['tesscluster'];
								var tesspodname = vm['tesspodname'];
								var tessnamespace = vm['tessnamespace'];
								var containerpdlc = vm['containerpdlc'];
								var managedByTess2 = managedByTess;
								if(instanceId != undefined && "true" == containerpdlc){
									managedByTess2 = "true";
								}
								
								var tr = "<tr valign=top>";
								
								// selector
								if(isKnownHypervisor == "true") {
									tr += "<td><input type='checkbox' name='targets' value='"+fqdn+"'></td>";
								}
								
								// name
								var rowspan = "";
								if(notify != undefined && notify.length > 0) {
									rowspan = "rowspan=2";
								}
								tr += "<td "+rowspan+"><a href='/reparo/servers/"+name+"?assetid="+assetid+"&rackid="+rackid+"'>"+name+"</a></td>";
								
								// fqdn
								tr += "<td>" + fqdn;
								if(wsmlocked == "true") {
									tr += "<span class='label label-warning'>Code Rolling</span>";
								}
								tr += "</td>";
								
								// options
								tr += "<td>";
								if(isKnownHypervisor == "true") {
									tr += "<div class='navcog'>";
									
									
									tr += "<ul class='nav nav-list'>";
							        tr += "<li class='dropdown' id='i"+name+"'>";
							        
							        tr += "<a class='btn dropdown-toggle' data-toggle='dropdown' href='#i-"+name+"'>";
							        tr += "<i class='icon-cog'></i> <b class='caret'></b></a>";
							        tr += "<ul class='dropdown-menu pull-right'>";
							        tr += "<li><a target=_blank href='"+cmsRestUriForTenants+"/search?query="+name+"'>CMS Browser</a></li>";
							        tr += "<li><a target=_blank href='/reparo/jobs/"+instanceId+"'>Jobs</a></li>";
							        if(("true" == isCoreUserForTenants && !("true" == pingstatus)) || "true" == isAdminUserForTenants) {
							        	if(!(managedByTess2 == "true")) {
								        	if(instanceId != undefined && "PaaS" == managedby) {
								        		tr += "<li><a onclick=\"return confirm('Are you sure you want to delete this instance? This action will delete the vm.');\" href='/reparo/serviceInstances/deletevm/"+rackid+"/"+assetid+"/"+fqdn+"'>Flexup and Flexdown VM</a></li>";
								        	} else {
								        		tr += "<li><a onclick=\"return confirm('Are you sure you want to delete this instance? This action will delete the vm.');\" href='/reparo/serviceInstances/deletevm/"+rackid+"/"+assetid+"/"+fqdn+"'>Delete VM</a></li>";
								        	}
								        	
								        	if("true" == isSuperUserForTenants && !("true" == pingstatus)) {
								        		tr += "<li><a onclick=\"return confirm('Are you sure you want to delete this instance? This action will delete the vm.');\" href='/reparo/serviceInstances/forcedeletevm/"+fqdn+"'>Force Delete VM</a></li>";
								        	}
							        	}
							        }
					
							        if("true" == isCoreUserForTenants) {
							        	if(instanceId != undefined) {
							        		if("PaaS" == managedby) {
							        			tr += "<li><a onclick=\"return confirm('Are you sure you want to flexdown this instance? This action will decommission the instance.');\" href='/reparo/serviceInstances/flexdown/"+instanceId+"'>Flexdown VM/Service</a></li>";
							        		}
							        		
							        		if(!("BRCHECK" == adminstatus)) {
							        			tr += "<li><a href='/reparo/serviceInstances/adminstatus/"+instanceId+"?action=BRCHECK'>Move to BRCHECK</a></li>";
							        		}
							        		if(!("NORMAL" == adminstatus)) {
							        			tr += "<li><a href='/reparo/serviceInstances/adminstatus/"+instanceId+"?action=NORMAL'>Move to NORMAL</a></li>";
							        		}
							        		if(!("SACHECK" == adminstatus)) {
							        			tr += "<li><a href='/reparo/serviceInstances/adminstatus/"+instanceId+"?action=SACHECK'>Move to SACHECK</a></li>";
							        		}
							        	} else {
							        		if(!("BRCHECK" == adminstatus)) {
							        			tr += "<li><a href='/reparo/servers/adminstatus/"+name+"?rackid="+rackid+"&assetid="+assetid+"&action=BRCHECK'>Move to BRCHECK</a></li>";
							        		}
							        		if(!("NORMAL" == adminstatus)) {
							        			tr += "<li><a href='/reparo/servers/adminstatus/"+name+"?rackid="+rackid+"&assetid="+assetid+"&action=NORMAL'>Move to NORMAL</a></li>";
							        		}
							        		if(!("SACHECK" == adminstatus)) {
							        			tr += "<li><a href='/reparo/servers/adminstatus/"+name+"?rackid="+rackid+"&assetid="+assetid+"&action=SACHECK'>Move to SACHECK</a></li>";
							        		}
							        	}
							        }
							        
							        if("true" == isSuperUserForTenants) {
							        	if(!(managedByTess2 == "true")) {
							        		tr += "<li><a onclick=\"return confirm('Are you sure you want to patch the vm?');\" href='/reparo/servers/patch/"+fqdn+"'>Patch VM </a></li>";
							        	}
							        }
							        
							        if("true" == isCoreUserForTenants) {
							        	if(!(managedByTess2 == "true")) {
								        	tr += "<li><a onclick=\"return confirm('Are you sure you want to reboot the vm?');\" href='/reparo/serviceInstances/reboot/"+fqdn+"?type=vm'>Reboot VM (soft)</a></li>";
								        	tr += "<li><a href='/reparo/servers/reimageview/"+name+"?rackid="+rackid+"&assetid="+assetid+"'>Reimage VM</a></li>";
								        	tr += "<li><a onclick=\"return confirm('Are you sure you want to reset the vm?');\" href='/reparo/serviceInstances/instanceoperation/"+fqdn+"?type=vm&action=reset'>Reset VM (hard)</a></li>";
							        	}else if(instanceId != undefined && "_paas_cms" == resowner && "r1" == architecture) { //NSE-7854 use tess operation instead for IaaS retirement
							        		tr += "<li><a onclick=\"return confirm('Are you sure you want to reboot the vm?');\" href='/reparo/serviceInstances/reboottessvm/"+instanceId+"'>Reboot Tess Pod</a></li>";
							        	}else if(instanceId != undefined && "true" == containerpdlc) { //NSE-7854 use tess operation instead for IaaS retirement
							        		tr += "<li><a onclick=\"return confirm('Are you sure you want to reboot the vm?');\" href='/reparo/serviceInstances/reboottesspdlcvm/"+instanceId+"'>Reboot Tess Container</a></li>";
							        	}
							        	if(instanceId != undefined && "PaaS" == managedby) {
							        		tr += "<li><a onclick=\"return confirm('Are you sure you want to restart the service on the vm?');\" href='/reparo/serviceInstances/instanceoperation/"+fqdn+"?type=instance&action=restartservice'>Restart Service</a></li>";
							        	}
							        	
							        }
							        
							        if("true" == isAdminUserForTenants) {
							        	if(!(managedByTess2 == "true")) {
								        	tr += "<li><a onclick=\"return confirm('Are you sure you want to start the vm?');\" href='/reparo/serviceInstances/instanceoperation/"+fqdn+"?type=vm&action=start'>Start VM</a></li>";
								        	tr += "<li><a onclick=\"return confirm('Are you sure you want to stop the vm?');\" href='/reparo/serviceInstances/instanceoperation/"+fqdn+"?type=vm&action=stop'>Stop VM</a></li>";
							        	}/*else if(managedByTess2 == "true"){ //NSE-7854 use tess operation instead for IaaS retirement
							        		tr += "<li><a onclick=\"return confirm('Are you sure you want to start the pod?');\" href='/reparo/serviceInstances/podoperation/"+fqdn+"?type=pod&action=start'>Start Tess Pod</a></li>";
								        	tr += "<li><a onclick=\"return confirm('Are you sure you want to stop the pod?');\" href='/reparo/serviceInstances/podoperation/"+fqdn+"?type=pod&action=stop'>Stop Tess Pod</a></li>";
							        	}*/
							        }
							        
							        tr += "<li><a target=_blank href='https://"+fqdn+":12020/health'>View System Health</a></li>";
							        tr += "<li><a target=_blank href='http://"+fqdn+":8080/admin/v3console/ValidateInternals'>View Validate Internals</a></li>";
							        tr += "</ul>";
							        tr += "</li>";
							        tr += "</ul>";
							    	tr += "</div>";
									
								}
								tr += "</td>";
								
								// osprofile
								tr += "<td>"+ osprofile +"</td>";
								
								// App
								tr += "<td>";
								if(instanceId != undefined) {
									tr += "<a href='/reparo/serviceInstances/details/"+instanceId+"'>"+appService+"</a>";
								} else {
									if ("live" == assetstatus) {
										tr += "<span class='label label-success'>live</span>";
									} else {
										tr += "<span class='label label-warning'>"+assetstatus+"</span>";
									}
								}
								tr += "</td>";
								
								// architecture
								// tr += "<td>"+ architecture +"</td>";
								tr += "<td>";
								if(architecture != undefined) {
									tr += architecture;
								} else {
									tr += "";
								}
								tr += "</td>";
								
								// adminstatus
								tr += "<td>";
								if ("NORMAL" == adminstatus) {
									tr += "<span class='alert-success'>NORMAL</span>";
								} else {
									tr += "<span class='alert-error'>"+adminstatus+"</span>";
								}
								tr += "</td>";
								
								
								// pingstatus
								tr += "<td>";
								if ("true" == pingstatus) {
									tr += "<span class='alert-success'>up</span>";
								} else {
									tr += "<span class='alert-error'>down</span>";
								}
								tr += "</td>";
								tr += "</tr>";
								$("#vms-div-table").find("tbody").append(tr);
								if(notify != undefined && notify.length > 0) {
									var trNotify = "<tr validn=top><td colspan=7><small>"+notify+"</small></td></tr>";
									$("#vms-div-table").find("tbody").append(trNotify);
								}
							}
						} else {
							console.log(status);
							var tr = "<td colspan=8><a><i class='icon-info-sign' style='margin-right: 10px;'></i><span>Retrieve virtual machines failed due to the unstable of dependent services, refresh this page to reload.</span></a></td>";
							$("#vms-div-table").find("tbody").html(tr);
						}
					} catch (e) {
						console.log(e)
						$("#vms-div-table").find("tbody").html(e);
					}
				},
			error : function(err) {
				console.log(err)
				$("#vms-div-table").find("tbody").html(err);
			}
		});
	}

	function loadSherlockHealth() {
		var assetid = $("#assetNameForSpc").val();
		var rackid = $("#rackNameForSpc").val();
		var hasNodeServer =  $("#hasNodeServer").val();
		if("true" != hasNodeServer) {
			return;
		}
		var sherlockHealthCheck = $("#sherlockHealthCheck").val();
		if("true" != sherlockHealthCheck) {
			return;
		}

		var serverType = $("#sherlockHealthCheckServerType").val();
		var name = $("#sherlockHealthCheckServerName").val();
		var fqdn = $("#sherlockHealthCheckFqdn").val();
		var appServiceId = $("#sherlockHealthCheckAppService").val();

		$.ajax({
			url : '/reparo/assets/'+rackid+'/'+assetid+'/sherlockhealth?serverType='+serverType+"&name="+name+"&fqdn="+fqdn+"&appServiceId="+appServiceId,
			processData : false,
			contentType : false,
			type : 'GET',
			dataType : 'JSON',
			cache : false,
			success : function(data) {
				try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
							var result = data.result.result;
							// console.log(result)
							for (var i = 0; i < result.length; i++) {
								// console.log(result[i]);
								var sherlock = result[i];
								var cpustatus = sherlock['cpustatus'];
								var avgcpustatus = sherlock['avgcpustatus'];
								var memorystatus = sherlock['memorystatus'];
								var avgmemorystatus = sherlock['avgmemorystatus'];
								var diskstatus = sherlock['diskstatus'];
								var avgdiskstatus = sherlock['avgdiskstatus'];

								if(cpustatus != undefined && memorystatus != undefined && diskstatus != undefined) {
									$(".cpureport").removeClass("hidden");
									$(".cpureport").show();
									$(".memoryreport").removeClass("hidden");
									$(".memoryreport").show();
									$(".diskreport").removeClass("hidden");
									$(".diskreport").show();

									REPAROUTIL.createChart("cpureport", cpustatus, 'CPU Usage % (Last 2hrs)', 'CPU Usage', avgcpustatus);
								    REPAROUTIL.createChart("memoryreport", memorystatus, 'Memory Usage (Last 2hrs)', 'Memory Usage', avgmemorystatus);
								    REPAROUTIL.createChart("diskreport",diskstatus,'Disk Used % (Last 2hrs)', 'Disk Used', avgdiskstatus);
								}
								break;
							}
						} else {
							// console.log(status)
						}
					} catch (e) {
						console.log(e)
					}
				},
			error : function(err) {
				console.log(err)
			}
		});
	}

	function loadNodeServerPingStatus() {
		var assetid = $("#assetNameForSpc").val();
		var rackid = $("#rackNameForSpc").val();
		var hasNodeServer =  $("#hasNodeServer").val();
		if("true" != hasNodeServer) {
			return;
		}
		var pingtarget = $("#pingtarget").val();
		if("" == pingtarget) {
			return;
		}
		$.ajax({
			url : '/reparo/assets/'+rackid+'/'+assetid+'/ping/' + pingtarget,
			processData : false,
			contentType : false,
			type : 'GET',
			dataType : 'JSON',
			cache : false,
			success : function(data) {
				try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
							var result = data.result.result;
							// console.log(data.result)
							for (var i = 0; i < result.length; i++) {
								// console.log(result[i]);
								var pingstatus = result[i]['pingstatus'];
								if("true" == pingstatus) {
									$(".node_server_ping_up").removeClass("hidden");
									$(".node_server_ping_up").show();
									
									$(".node_server_ping_down").addClass("hidden");
									$(".node_server_ping_down").hide();
								} else {
									$(".node_server_ping_down").removeClass("hidden");
									$(".node_server_ping_down").show();
									
									$(".node_server_ping_up").addClass("hidden");
									$(".node_server_ping_up").hide();
								}
								break;
							}
						} else {
							// console.log(status)
						}
					} catch (e) {
						console.log(e)
					}
				},
			error : function(err) {
				console.log(err)
			}
		});
	}
	
	function loadLomPingStatus() {
		var assetid = $("#assetNameForSpc").val();
		var rackid = $("#rackNameForSpc").val();
		var lomIpExisted =  $("#lomIpExisted").val();
		if("true" != lomIpExisted) {
			return;
		}
		var lomIp = $("#lomIp").val();
		$.ajax({
			url : '/reparo/assets/'+rackid+'/'+assetid+'/ping/' + lomIp,
			processData : false,
			contentType : false,
			type : 'GET',
			dataType : 'JSON',
			cache : false,
			success : function(data) {
				try {
					var status = data.status;
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
							var result = data.result.result;
							// console.log(data.result)
							for (var i = 0; i < result.length; i++) {
								// console.log(result[i]);
								var pingstatus = result[i]['pingstatus'];
								if("true" == pingstatus) {
									$(".lom_ping_up").removeClass("hidden");
									$(".lom_ping_up").show();
									
									$(".lom_ping_down").addClass("hidden");
									$(".lom_ping_down").hide();
								} else {
									$(".lom_ping_down").removeClass("hidden");
									$(".lom_ping_down").show();
									
									$(".lom_ping_up").addClass("hidden");
									$(".lom_ping_up").hide();
								}
								loadMetricsAlert(pingstatus)
								break;
							}
						} else {
							// console.log(status)
						}
					} catch (e) {
						console.log(e)
					}
				},
			error : function(err) {
				console.log(err)
			}
		});
	}
	
	function loadSerialNumber() {
		var assetid = $("#assetNameForSpc").val();
		var rackid = $("#rackNameForSpc").val();
		$.ajax({
			url : '/reparo/assets/'+rackid+'/'+assetid+'/serialnumber',
			processData : false,
			contentType : false,
			type : 'GET',
			dataType : 'JSON',			
			cache : false,
			success : function(data) {
				try {
					var status = data.status;					
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
							var result = data.result.result;
							for (var i = 0; i < result.length; i++) {
								var serialcheck = result[i]['serialcheck'];
								if("Match" == serialcheck) {
									$(".serial_getting").addClass("hidden");
									$(".serial_getting").hide();											
									$(".serial_unknown").addClass("hidden");
									$(".serial_unknown").hide();											
									$(".serial_match").removeClass("hidden");
									$(".serial_match").show();									
									$(".serial_unmatch").addClass("hidden");
									$(".serial_unmatch").hide();
									
								}else if("Unmatch" == serialcheck) {
									$(".serial_getting").addClass("hidden");
									$(".serial_getting").hide();											
									$(".serial_unknown").addClass("hidden");
									$(".serial_unknown").hide();					
									$(".serial_unmatch").removeClass("hidden");
									$(".serial_unmatch").show();
									$(".serial_match").addClass("hidden");
									$(".serial_match").hide();
								}else {
									$(".serial_getting").addClass("hidden");
									$(".serial_getting").hide();											
									$(".serial_unknown").removeClass("hidden");
									$(".serial_unknown").show();					
									$(".serial_unmatch").addClass("hidden");
									$(".serial_unmatch").hide();
									$(".serial_match").addClass("hidden");
									$(".serial_match").hide();
								}								
								break;
							}
						} else {
							// console.log(status)
						}
					
						// load bmc test
			    		console.log('start to load spc..');
			    		try {
			    			if ($("#spcStatusTable").length > 0) {
			    				load();
			    				console.log('load spc finised');
			    			}
			    		} catch (e) {
			    			console.log(e)
			    		}
			    		
						// load minios						
			            try {
			                if ($("#miniOsStatusTable").length > 0) {
			                       loadInMiniOS();
			       					console.log('load minios finised');
	
			                }
			            } catch (e) {
			                console.log(e)
			            }
					} catch (e) {
						// load bmc test
			    		console.log('start to load spc..');
			    		try {
			    			if ($("#spcStatusTable").length > 0) {
			    				load();
			    				console.log('load spc finised');
			    			}
			    		} catch (e) {
			    			console.log(e)
			    		}
			    		
						// load minios
			            try {
			                if ($("#miniOsStatusTable").length > 0) {
			                       loadInMiniOS();
			       					console.log('load minios finised');

			                }
			            } catch (e) {
			                console.log(e)
			            }
						console.log(e)
					}
				},
			error : function(err) {
				console.log(err)
				// load bmc test
	    		console.log('start to load spc..');
	    		try {
	    			if ($("#spcStatusTable").length > 0) {
	    				load();
	    				console.log('load spc finised');
	    			}
	    		} catch (e) {
	    			console.log(e)
	    		}
			    		
				// load minios
	            try {
	                if ($("#miniOsStatusTable").length > 0) {
	                       loadInMiniOS();
	       					console.log('load minios finised');
	
	                }
	            } catch (e) {
	                console.log(e)
	            }
			}
		});
	}
	
	function loadPowerStatus() {
		var assetid = $("#assetNameForSpc").val();
		var rackid = $("#rackNameForSpc").val();
		$.ajax({
			url : '/reparo/assets/'+rackid+'/'+assetid+'/powerstatus',
			processData : false,
			contentType : false,			
			type : 'GET',
			dataType : 'JSON',
			cache : false,
			success : function(data) {
				try {
					var isCoreUserForTenants = $("#isCoreUserForTenants").val();
					var status = data.status;					
					if ("OK" == status.status
							&& data.result.totalNum > 0) {
							var result = data.result.result;
							for (var i = 0; i < result.length; i++) {
								var powerstatus = result[i]['powerstatus'];
								if("On" == powerstatus) {
									$(".powerstatus_getting").addClass("hidden");
									$(".powerstatus_getting").hide();											
									$(".powerstatus_unknown").addClass("hidden");
									$(".powerstatus_unknown").hide();											
									$(".powerstatus_on").removeClass("hidden");
									$(".powerstatus_on").show();									
									$(".powerstatus_off").addClass("hidden");
									$(".powerstatus_off").hide();
									$(".poweron_link").addClass("hidden");
									$(".poweron_link").hide();
									
									// load serial number         
						    		try {
						    			loadSerialNumber();
						    		} catch (e) {
						    			console.log(e)
						    		}
						    		
								}else if("Off" == powerstatus) {
									$(".powerstatus_getting").addClass("hidden");
									$(".powerstatus_getting").hide();											
									$(".powerstatus_unknown").addClass("hidden");
									$(".powerstatus_unknown").hide();					
									$(".powerstatus_off").removeClass("hidden");
									$(".powerstatus_off").show();
									if(isCoreUserForTenants == "true") {
										$(".poweron_link").removeClass("hidden");
										$(".poweron_link").show();		
									}else{
										$(".poweron_link").addClass("hidden");
										$(".poweron_link").hide();
									}
									$(".powerstatus_on").addClass("hidden");
									$(".powerstatus_on").hide();
									
									// load serial number         
						    		try {
						    			loadSerialNumber();
						    		} catch (e) {
						    			console.log(e)
						    		}
								}else {
									$(".powerstatus_getting").addClass("hidden");
									$(".powerstatus_getting").hide();											
									$(".powerstatus_off").addClass("hidden");
									$(".powerstatus_off").hide();					
									$(".powerstatus_unknown").removeClass("hidden");
									$(".powerstatus_unknown").show();																		
									$(".powerstatus_on").addClass("hidden");
									$(".powerstatus_on").hide();
									$(".poweron_link").addClass("hidden");
									$(".poweron_link").hide();
									
									$(".serial_getting").addClass("hidden");
									$(".serial_getting").hide();											
									$(".serial_unknown").removeClass("hidden");
									$(".serial_unknown").show();					
									$(".serial_unmatch").addClass("hidden");
									$(".serial_unmatch").hide();
									$(".serial_match").addClass("hidden");
									$(".serial_match").hide();
									
									// load minios
						            try {
						                if ($("#miniOsStatusTable").length > 0) {
						                       loadInMiniOS();
						       					console.log('load minios finised');

						                }
						            } catch (e) {
						                console.log(e)
						            }
						            
						         	// load bmc test
						    		console.log('start to load spc..');
						    		try {
						    			if ($("#spcStatusTable").length > 0) {
						    				load();
						    				console.log('load spc finised');
						    			}
						    		} catch (e) {
						    			console.log(e)
						    		}
									
								}								
								break;
							}
							
						} else {
							$(".powerstatus_getting").addClass("hidden");
							$(".powerstatus_getting").hide();											
							$(".powerstatus_off").addClass("hidden");
							$(".powerstatus_off").hide();					
							$(".powerstatus_unknown").removeClass("hidden");
							$(".powerstatus_unknown").show();																		
							$(".powerstatus_on").addClass("hidden");
							$(".powerstatus_on").hide();
							$(".poweron_link").addClass("hidden");
							$(".poweron_link").hide();
							
							$(".serial_getting").addClass("hidden");
							$(".serial_getting").hide();											
							$(".serial_unknown").removeClass("hidden");
							$(".serial_unknown").show();					
							$(".serial_unmatch").addClass("hidden");
							$(".serial_unmatch").hide();
							$(".serial_match").addClass("hidden");
							$(".serial_match").hide();
							// console.log(status)
							
							// load minios
				            try {
				                if ($("#miniOsStatusTable").length > 0) {
				                       loadInMiniOS();
				       					console.log('load minios finised');
				
				                }
				            } catch (e) {
				                console.log(e)
				            }
				            
				         	// load bmc test
				    		console.log('start to load spc..');
				    		try {
				    			if ($("#spcStatusTable").length > 0) {
				    				load();
				    				console.log('load spc finised');
				    			}
				    		} catch (e) {
				    			console.log(e)
				    		}
							
						}
					
						
			    		
					} catch (e) {
						$(".powerstatus_getting").addClass("hidden");
						$(".powerstatus_getting").hide();											
						$(".powerstatus_off").addClass("hidden");
						$(".powerstatus_off").hide();					
						$(".powerstatus_unknown").removeClass("hidden");
						$(".powerstatus_unknown").show();																		
						$(".powerstatus_on").addClass("hidden");
						$(".powerstatus_on").hide();
						$(".poweron_link").addClass("hidden");
						$(".poweron_link").hide();
						
						$(".serial_getting").addClass("hidden");
						$(".serial_getting").hide();											
						$(".serial_unknown").removeClass("hidden");
						$(".serial_unknown").show();					
						$(".serial_unmatch").addClass("hidden");
						$(".serial_unmatch").hide();
						$(".serial_match").addClass("hidden");
						$(".serial_match").hide();
						console.log(e)
						
						// load minios
			            try {
			                if ($("#miniOsStatusTable").length > 0) {
			                       loadInMiniOS();
			       					console.log('load minios finised');
			
			                }
			            } catch (e) {
			                console.log(e)
			            }
			            
			         	// load bmc test
			    		console.log('start to load spc..');
			    		try {
			    			if ($("#spcStatusTable").length > 0) {
			    				load();
			    				console.log('load spc finised');
			    			}
			    		} catch (e) {
			    			console.log(e)
			    		}
					}
					
					
				},
			error : function(err) {
				$(".powerstatus_getting").addClass("hidden");
				$(".powerstatus_getting").hide();											
				$(".powerstatus_off").addClass("hidden");
				$(".powerstatus_off").hide();					
				$(".powerstatus_unknown").removeClass("hidden");
				$(".powerstatus_unknown").show();																		
				$(".powerstatus_on").addClass("hidden");
				$(".powerstatus_on").hide();
				$(".poweron_link").addClass("hidden");
				$(".poweron_link").hide();
				
				$(".serial_getting").addClass("hidden");
				$(".serial_getting").hide();											
				$(".serial_unknown").removeClass("hidden");
				$(".serial_unknown").show();					
				$(".serial_unmatch").addClass("hidden");
				$(".serial_unmatch").hide();
				$(".serial_match").addClass("hidden");
				$(".serial_match").hide();
				console.log(err)
				
				// load minios
	            try {
	                if ($("#miniOsStatusTable").length > 0) {
	                       loadInMiniOS();
	       					console.log('load minios finised');
	
	                }
	            } catch (e) {
	                console.log(e)
	            }
	            
	         	// load bmc test
	    		console.log('start to load spc..');
	    		try {
	    			if ($("#spcStatusTable").length > 0) {
	    				load();
	    				console.log('load spc finised');
	    			}
	    		} catch (e) {
	    			console.log(e)
	    		}
			}
		});
	}
	
	function loadMetricsAlert(pingstatus){
		
		var assetid = $("#assetNameForSpc").val();
		$.ajax({
			url : '/reparo/v2/heatmap/assetalert/'+assetid+"?types=sensor",
			processData : false,
			contentType : false,
			type : 'GET',
			dataType : 'html',
			cache : false,
			success : function(data){
				$("#assetbasisinfo").after(data);
                //load_power_data();
			},
			error : function(err){
				console.log(err);
			}
		});
	}

	
	function checkPortStatus(target, checkTriggerClass, checkResultClass) {
		var checkTrigger = '.'+ checkTriggerClass;
		var checkResult = '.'+ checkResultClass;
		var checkResultContainer = '.'+ checkResultClass+'-container';
		$.ajax({
		    type:"GET",
		    url :"/reparo/v2/networking/port/status/" + target,
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	//$(checkTrigger).hide();
		    	$(checkResultContainer).removeClass('hidden');
		    	$(checkResultContainer).show();
		    	$(checkResult).html('<pre><i class="icon-refresh" style="margin-right: 5px;"></i>Checking ...</pre>');
		    },
		    success:function(data){
		    	console.log(data);
		    	if(data.status.statusCode == 200) {
		    		$(checkResult).html(syntaxJson(syntaxJsonString(data.result.result[0].status)));
		    	} else {
		    		$(checkResult).html(syntaxJson(data.status.message));
		    		//$(checkTrigger).show();
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	;
		    },
		    error: function(){
		    	$(checkResult).html(syntaxJson("Faild to check port status, please retry later."));
		    	//$(checkTrigger).show();
		    }
		 });
	}
	
	
	
	function checkSaltStatus(target, checkTriggerClass, checkResultClass) {
		var checkTrigger = '.'+ checkTriggerClass;
		var checkResult = '.'+ checkResultClass;
		var checkResultContainer = '.'+ checkResultClass+'-container';
		$.ajax({
		    type:"GET",
		    url :"/reparo/v2/networking/salt/status/" + target,
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	//$(checkTrigger).hide();
		    	$(checkResultContainer).removeClass('hidden');
		    	$(checkResultContainer).show();
		    	$(checkResult).html('<pre><i class="icon-refresh" style="margin-right: 5px;"></i>Checking ...</pre>');
		    },
		    success:function(data){
		    	console.log(data);
		    	if(data.status.statusCode == 200) {
		    		$(checkResult).html(syntaxJson(syntaxJsonString(data.result.result[0].status)));
		    	} else {
		    		$(checkResult).html(syntaxJson(data.status.message));
		    		//$(checkTrigger).show();
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	;
		    },
		    error: function(){
		    	$(checkResult).html(syntaxJson("Faild to check salt status, please retry later."));
		    	//$(checkTrigger).show();
		    }
		 });
	}
	
	function bouncePort(target, checkTriggerClass, checkResultClass) {
		//alert(target);
		var checkTrigger = '.'+ checkTriggerClass;
		var checkResult = '.'+ checkResultClass;
		var checkResultContainer = '.'+ checkResultClass+'-container';
		$.ajax({
		    type:"GET",
		    url :"/reparo/v2/networking/port/bounce/" + target,
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	//$(checkTrigger).hide();
		    	$(checkResultContainer).removeClass('hidden');
		    	$(checkResultContainer).show();
		    	$(checkResult).html('<pre><i class="icon-refresh" style="margin-right: 5px;"></i>Bouncing ...</pre>');
		    },
		    success:function(data){
		    	console.log(data);
		    	if(data.status.statusCode == 200) {
		    		$(checkResult).html(syntaxJson(syntaxJsonString(data.result.result[0].status)));
		    	} else {
		    		$(checkResult).html(syntaxJson(data.status.message));
		    		//$(checkTrigger).show();
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	;
		    },
		    error: function(){
		    	$(checkResult).html(syntaxJson("Faild to bounce port, please retry later."));
		    	//$(checkTrigger).show();
		    }
		 });
	}
	
	
	function checkRedfishStatus(target, checkTriggerClass, checkResultClass) {
		var checkTrigger = '.'+ checkTriggerClass;
		var checkResult = '.'+ checkResultClass;
		var checkResultContainer = '.'+ checkResultClass+'-container';
		$.ajax({
		    type:"GET",
		    url :"/reparo/v2/networking/redfish/status/" + target,
		    data: null,
		    contentType: "application/json",
		    beforeSend:function(){
		    	//$(checkTrigger).hide();
		    	$(checkResultContainer).removeClass('hidden');
		    	$(checkResultContainer).show();
		    	$(checkResult).html('<pre><i class="icon-refresh" style="margin-right: 5px;"></i>Checking ...</pre>');
		    },
		    success:function(data){
		    	console.log(data);
		    	if(data.status.statusCode == 200) {
		    		$(checkResult).html(syntaxJson(syntaxJsonString(data.result.result[0].status)));
		    	} else {
		    		$(checkResult).html(syntaxJson(data.status.message));
		    		//$(checkTrigger).show();
		    	}
		    },
		    complete: function(XMLHttpRequest, textStatus){
		    	;
		    },
		    error: function(){
		    	$(checkResult).html(syntaxJson("Faild to check redfish status."));
		    	//$(checkTrigger).show();
		    }
		 });
	}
	
	function closePortStatus(container_div, checkTriggerClass) {
		try {
	    	$("."+container_div).addClass("hidden");
	        $("."+container_div).hide();
	        $('.'+ checkTriggerClass).show();
	    } catch(e) {
	    	console.log(e)
	    }
	}
	
	function syntaxJson(data) {
		try {
			var json = JSON.parse(data);
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return "<pre>"+json+"</pre>";
			}
		} catch (e) {
		}
		return "<pre>"+data+"</pre>";
	}
	
	function syntaxJsonString(data) {
		try {
			var json = data;
			if (typeof json != 'object') {
				json = JSON.parse(data);
			}
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return json;
			}
		} catch (e) {
		}
		return data;
	}
	
	function restartvms() {
		if (confirm("Are you sure you want to restart all the selected vm's?")) {
			var checkedVals = $('input[name=targets]:checked').map(function() {
			    return this.value;
			}).get();
			if (checkedVals == "") {
				alert('Please select atleast one vm to reboot');
				return false;
			}
			var url = "/reparo/serviceInstances/reboot/"+ checkedVals.join(",") + "?type=vm";
			window.location.href = url;
		}
	}
	
	function movetosacheck(vmassetid, vmrackid) {
		if (confirm("Are you sure you want to move to SACHECK all the selected vm's?")) {
			var checkedVals = $("input[name=targets]:checked").map(function () {
				return this.value;
			}).get().join(",");
			if (checkedVals == "") {
				alert("Please select atleast one vm to move to SACHECK");
				return false;
			}
			$('body').addClass('loading');
			var url = "/reparo/serviceInstances/bulkadminstatus/"+ checkedVals + "?type=vm&vmrackid="+vmrackid+"&vmassetid="+vmassetid+"&action=SACHECK";
			window.location.href = url;
		}
	}
	
	$('#select-all').click(function(event) { 
        if (this.checked) {
           // Iterate each checkbox
           $("#vms-div-table tr:visible").find("input[name='targets']:not(:disabled)").each(function(){
               this.checked = true;  
           });
        } else {
	       	$("#vms-div-table tr:visible").find("input[name='targets']:not(:disabled)").each(function(){
	               this.checked = false;
	        });
        }
    });
</script>
<script type="text/javascript">//<![CDATA[
	console.log('start to trackapp...');
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062650, 
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
            console.log('trackapp finished.');
            
            console.log('start to load...');
        	var msg = '<%=successMsg%>';
        	if((msg.indexOf("updated:") != -1) || (msg.indexOf("No restricted") != -1)) {
        		handleSuccess(msg);
        	}
        	console.log('msg is '+msg);
        	
         	
    		console.log('start to load logical tr day...');
    		// load warrant date
            try {
                loadWarrantyEndDay();
                console.log('load logical tr day finised');
            } catch (e) {
                console.log(e)
            }
    		console.log('start to load minios...');
         	

    		//load cloud native
    		try{
    		    if($('#isCloudNative').length>0){
                    loadCloudNative();
                }
            }catch(e){
    		    console.log(e)
            }

    		// ironic node network info
    		try {
    			loadIronicNode();
    		} catch (e) {
    			console.log(e)
    		}

    		// Ping
    		try {
    			loadNodeServerPingStatus();
    		} catch (e) {
    			console.log(e)
    		}
    		
    		// VMs
    		try {
    			loadVMs();
    		} catch (e) {
    			console.log(e)
    		}

    		// Tenants
    		try {
    			loadTenants();
    		} catch (e) {
    			console.log(e)
    		}
    		
    		// Sherlock Health
    		try {
    			loadSherlockHealth();
    		} catch (e) {
    			console.log(e)
    		}
    		
    		// Lom Ping
    		try {
    			loadLomPingStatus();
    		} catch (e) {
    			console.log(e)
    		}
    		
    		// load power status         
    		try {
    			loadPowerStatus();
    		} catch (e) {
    			console.log(e)
    		}
    		
    		
    		    		
    		
        });
    
//]]>
</script>
<div class="resultdata">
<%

EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
if (result == null) {
%>
    <b>Asset not found.</b>
<% 
} else {
	String contact = StringUtils.isNotBlank((String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))
			? (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)
			: "Default to be ticket owner";
    Entity asset = result.getSingle();

    String[] categoryList = new String[] { "CPU SKU: Count", "CPU SKU: Model", "CPU SKU: Other",
			"CPU: CATERR/IERR", "CPU: Other", "CPU: Overtemp", "Disk SKU: Logical Count", "Disk SKU: Other",
			"Disk SKU: Physical Count", "Disk SKU: Total Size Mismatch", "Disk: Other",
			"Disk: Read or I/O Errors", "Disk: SMART Short Self Test Failed", "Disk: SMART Tripped",
			"Fan: Fault", "Fan: Other", "Firmware SKU: BIOS Version", "Firmware SKU: BMC Version",
			"Firmware SKU: Raid Controller Version", "Firmware: Chassis Version", "Firmware: Other",
			"Logical: CMS Issue", "Logical: Imaging Failed", "Logical: Network API Issue",
			"Logical: OS Configuration Issue", "Logical: Other", "Logical: PXE to MiniOS Failed",
			"Logical: Reparo Issue", "Logical: SPC / DHCP Issue", "Memory SKU: Other",
			"Memory SKU: Total Memory", "Memory: Corrected Errors Over Threshold", "Memory: Other",
			"Memory: Uncorrected Errors", "Network: Cabling Issue", "Network: Other",
			"Network: Subnet Mismatch", "Network: Throughput", "Network: Unreachable via IPMI",
			"Network: Unreachable via SSH", "NIC SKU: Count", "NIC SKU: Other", "NIC SKU: Speed",
			"NIC: Management Link Down", "NIC: Other Link Down", "NIC: Prod Link Down", "NIC: RX/TX Errors",
			"Other SKU: Mismatch", "Other: Chassis Issue", "Other: Environmental / Temperature Issue",
			"Other: Hardware Issue", "Other: Performance Testing Failed", "Other: Server Unstable",
			"Other: Underperforming", "Other: User Specified", "Ping: Management Unpingable",
			"Ping: Other Unpingable", "Ping: Prod Unpingable", "Power: Cabling Issue", "Power: Other",
			"Power: Powered Down Unexpectedly", "Power: Won't Power Off", "Power: Won't Power On",
			"PSU: Logicl Fault Detected", "PSU: Other", "PSU: Visual Fault Light", "Raid SKU: Controller Model",
			"Raid SKU: Raid Level", "Raid: Configuration Issue", "Raid: Controller Battery",
			"Raid: Failed Cache Module", "Raid: Other" };
    
    String tkt = null;
    if (asset.contains(StateConstants.TICKET)) { 
        tkt = asset.get(StateConstants.TICKET);
    } else if (asset.contains(StateConstants.RACKTICKET)) {
        tkt = asset.get(StateConstants.RACKTICKET); 
    }
    boolean allowBreakfix = (tkt == null || 
    !TicketIndex.hasTicketType(asset, BuildTickets.TYPE_BREAKFIX));
    String isUEFI =  null;
    if (asset.contains(StateConstants.EFI)) { 
    	isUEFI = asset.get(StateConstants.EFI);
    }
    Entity phyServer = asset.getSingleChild("phy_server");
    pageContext.setAttribute("asset", asset);
    pageContext.setAttribute("tickets", asset.getChildren("tickets"));
    pageContext.setAttribute("chassistickets", asset.getChildren("chassistickets"));
    pageContext.setAttribute("racktickets", asset.getChildren("racktickets"));
    pageContext.setAttribute("messages", asset.getChildren("messages"));
    if (phyServer != null) {
        pageContext.setAttribute("server", phyServer);
    }
    Entity metrics = asset.getSingleChild("metrics");
    if(null != metrics){
    	pageContext.setAttribute("metrics",metrics);
    }
    
    String lomip = asset.contains(StateConstants.LOMIP) ?
        asset.get(StateConstants.LOMIP) : asset.get(StateConstants.BMC_IPADDRESS);
    String lomipCmsMatch = asset.contains(StateConstants.LOMIPCMSMATCH) ?
                asset.get(StateConstants.LOMIPCMSMATCH) : "true";
    StringBuilder customersAffected = new StringBuilder();
    StringBuilder servicesAffected = new StringBuilder();
    
    Boolean isCloudNativeAsset = "true".equalsIgnoreCase(asset.get(StateConstants.CLOUD_NATIVE));
    Boolean isCloudAsset = StringUtils.equalsIgnoreCase(StateConstants.OPENSTRATUS_RESERVED_RESOURCE,
			asset.get(StateConstants.RESERVED_RESOURCE));
    String assetFqdn=asset.get(StateConstants.FQDN);
%>
    <%@include file="helpers/assetheader.jsp"%>
    <input type="hidden" value=<%=asset.getName()%> id="assetNameForSpc">
    <input type="hidden" value=<%="ironic".equalsIgnoreCase(asset.get(StateConstants.OWNER))%> id="managedByIronic">
    <input type="hidden" value=<%="tess".equalsIgnoreCase(asset.get(StateConstants.OWNER))%> id="managedByTess">
    <input type="hidden" value=<%=asset.get(StateConstants.RACKID)%> id="rackNameForSpc">
    <input type="hidden" value=<%="true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))%> id="isCoreUserForTenants">
    <input type="hidden" value=<%="true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))%> id="isAdminUserForTenants">
    <input type="hidden" value=<%="true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))%> id="isSuperUserForTenants">
    <input type="hidden" value='<%=PaasContext.getProperty("cms.rest.uri")%>' id="cmsRestUriForTenants">
    <input type="hidden" value='<%=PaasContext.getProperty("odb.rest.uri")%>' id="odbRestUriForTenants">
    <input type="hidden" value='<%=(phyServer != null)%>' id="hasNodeServer">
    <input type="hidden" value='<%=(StringUtils.isNotBlank(lomip))%>' id="lomIpExisted">
    <input type="hidden" value='<%=lomip%>' id="lomIp">
    <input type="hidden" value='<%=assetFqdn%>' id="fqdnForCloudNativeCheck">
    
    <div class="span11 box" style="margin:4px" id="assetbasisinfo">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-briefcase"></i> Asset
            <span style="float:right">
            <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) { %>
                <a title="Edit Asset in CMS" href="/reparo/cms/Asset/<%=asset.getName()%>"><small><i class="icon-edit"></i>edit<sup>asset</sup></small></a> &nbsp;
                <a title="Edit Asset in CMS" href="/reparo/cms/AssetServer/Serial-<%=asset.get(StateConstants.SERIAL)%>"><small><i class="icon-edit"></i>edit<sup>server</sup></small></a> &nbsp;
            <% } %>
            </span>
        </div>
        <div class="box-table">
            <div class="content-inner">
            <table class="table table-condensed">
            <tr><td nowrap class="span3"><b>Health Status</b></td><td>
                <% if ("Healthy".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
                    <span class="alert-success">Healthy</span>
                <% } else if (StringUtils.isBlank(asset.get(StateConstants.HEALTHSTATUS))) { %>
                    <span class="alert-info">Unknown</span>
                <% } else if ("OnProbation".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
                    <span class="alert-info">OnProbation</span>
                <% } else if ("Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
                    <span class="alert-error">Maintenance</span>
                <% } else { %>
                    <span class="alert-error"><%=asset.get(StateConstants.HEALTHSTATUS)%></span>
                <% } %>

                <% if (!"Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
                    &nbsp; &nbsp; &nbsp; &nbsp; <i class="icon-wrench"></i> <a href="#maintenance" data-toggle="modal">Mark Hardware Maintenance</a>
                <% } %>
                <% if (allowBreakfix) { %>
					&nbsp; &nbsp; &nbsp; &nbsp; <a href="#openticket" data-toggle="modal"><i class="icon-tag"></i> Open Breakfix</a>
				<% } %>
                &nbsp; &nbsp; &nbsp; &nbsp; <a href="#opensiteticket" data-toggle="modal"><i class="icon-tag"></i> Open Sites</a><br/>
            </td>
            <tr><td nowrap class="span3"><b>Power Status</b></td><td>
            	<span class="powerstatus_getting">Checking...</span>
        		<span class="hidden alert-success powerstatus_on"><i class="icon-thumbs-up"></i> On</span>
                <span class="hidden alert-error powerstatus_off"><i class="icon-thumbs-down"></i> Off</span>
                <span class="hidden alert-info powerstatus_unknown">Unknown</span>
                <span class="hidden poweron_link">&nbsp; &nbsp; &nbsp; &nbsp; <i class="icon-wrench"></i> <a href="#poweron" data-toggle="modal">Power On</a></span>                               
           		<% if (StringUtils.equalsIgnoreCase(isUEFI,"true")) { %>&nbsp;&nbsp;<span class="alert-info">UEFI</span><% } %></td>
           
            </tr>
            <tr><td><b>Manufacturer</b></td>
                <td><%=StringUtils.defaultString(asset.get(StateConstants.MANUFACTURER))%></td></tr>
            <tr><td><b>Model</b></td>
                <td><%=StringUtils.defaultString(asset.get(StateConstants.MODEL))%></td></tr>
            <tr><td><b>SKU</b></td>
                <td><a href="/reparo/tools/skueditor/<%=asset.get(StateConstants.SKU)%>" ><%=StringUtils.defaultString(asset.get(StateConstants.SKU))%></a>
                <% if (asset.contains(StateConstants.SKU) &&
                    "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                    &nbsp; &nbsp; &nbsp; <small>*test profile:
                    <%=IaasManager.getInstance().getProfileNameAndVersion(asset.get(StateConstants.SKU))%>
                    </small></span>
                <% } %>
                </td></tr>
            <tr><td><b>Serial</b></td>
                <td><%=StringUtils.defaultString(asset.get(StateConstants.SERIAL))%></td></tr>
            <tr><td><b>Tag</b></td>
            	<td><%=StringUtils.defaultString(asset.get(StateConstants.TAG))%></td></tr>
            <% if (!StringUtils.isBlank(asset.get(StateConstants.GROUP))) { %>
                <tr><td><b>Group</b></td>
                    <td><%=StringUtils.defaultString(asset.get(StateConstants.GROUP))%></td></tr>
            <% } %>
            <tr><td><b>COS</b></td>
                <td><%=StringUtils.defaultString(asset.get(StateConstants.CLASS_OF_SERVICE))%>
                &nbsp; &nbsp; &nbsp;
                <small>* Capability: <%=StringUtils.defaultString(asset.get(StateConstants.RESOURCECAPABILITY))%></small></td></tr>
            <tr><td><b>LOM IP</b></td><td>
                <% if (!StringUtils.isBlank(lomip)) { %>
                    <%=lomip%> &nbsp; 
                    <% if (asset.contains(StateConstants.PINGSTATUS)) { %>
                        <% if ("true".equals(asset.get(StateConstants.PINGSTATUS))) { %>
                           <span class="alert-success"><i class="icon-thumbs-up"></i> ping</span>
                        <% } else { %>
                            <span class="alert-error"><i class="icon-thumbs-down"></i> no ping</span>
                        <% } %>
                    <% } %>
                    <span class="hidden alert-success lom_ping_up"><i class="icon-thumbs-up"></i> ping</span>
                    <span class="hidden alert-error lom_ping_down"><i class="icon-thumbs-down"></i> no ping</span>
                    &nbsp;
                    <% if (asset.contains(StateConstants.LOMIPCMSMATCH)) { %>
                        <% if ("true".equals(asset.get(StateConstants.LOMIPCMSMATCH))) { %>
                           <span class="alert-success"><i class="icon-thumbs-up"></i> cms match</span>
                        <% } else { %>
                            <span class="alert-error"><i class="icon-thumbs-down"></i> lomip mismatch cms vs dhcp</span>
                        <% } %>
                    <% } %>
                    &nbsp;
                    <span class="serial_getting">Checking Serial...</span>
        			<span class="hidden alert-success serial_match"><i class="icon-thumbs-up"></i> s/n match</span>
                	<span class="hidden alert-error serial_unmatch"><i class="icon-thumbs-down"></i> s/n not match</span>
                	<span class="hidden alert-info serial_unknown"> s/n unavailable</span>
                    &nbsp;
                    <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                        <a class="btn btn-mini" rel="popover"  data-content="This will attempt to login to lom with your credentials. Use ssh to lom on asset diagnostics page to login with console/cloudmgr user" href="/reparo/smartProxyApi/smartProxyConsole/<%=asset.getName()%>">SSH to LOM</a>
                        <img class="new-feature" start="2019-01-10"  style='height: 32px;length: 64px' src="/img/<%=PaasContext.getBuildId()%>/ui-new-feature.png" />
                    <%} %>
                <% } else { %>
                    <small><i>No LOM IP in CMS.</i></small>
                <% } %>
                &nbsp; &nbsp;
                <% if (!StringUtils.isBlank(asset.get(StateConstants.MAC))) { %>
                 	&nbsp; <a target=_blank href="/reparo/smartProxyApi/dhcp/search/lomip/<%=asset.get(StateConstants.RACKID)%>/<%=asset.get(StateConstants.MAC)%>?output=json"><i class="icon-check" style="margin-right:2px"></i>Check DHCP</a>
                 	&nbsp; <a class="lom-port-status-checking" href="javascript:{}" onclick="checkPortStatus('<%=asset.get(StateConstants.MAC)%>', 'lom-port-status-checking', 'lom-port-status-checking-result')"><i class="icon-check" style="margin-right:2px"></i>Check Port</a>
                 	&nbsp; <a class="lom-port-bouncing" href="javascript:{}" onclick="bouncePort('<%=asset.get(StateConstants.MAC)%>', 'lom-port-bouncing', 'lom-port-bouncing-result')"><i class="icon-check" style="margin-right:2px"></i>Bounce Port</a>
                 	<% if (StringUtils.containsIgnoreCase(asset.get(StateConstants.SKU),"G9")) { %> &nbsp; <a class="redfish-status-checking" href="javascript:{}" onclick="checkRedfishStatus('<%=lomip%>', 'redfish-status-checking', 'redfish-status-checking-result')"><i class="icon-check" style="margin-right:2px"></i>Check Redfish</a><% } %>                 	
                 	<div class="lom-port-status-checking-result-container hidden">
	                 	<span style="float:right">
			 				<button type="button" class="close" style="font-size:36px;margin-top:8px;margin-right:8px" onclick="closePortStatus('lom-port-status-checking-result-container', 'lom-port-status-checking')">&times;</button>
						</span>
                 		<div class="lom-port-status-checking-result"></div>
                 	</div>
                 	<div class="lom-port-bouncing-result-container hidden">
	                 	<span style="float:right">
			 				<button type="button" class="close" style="font-size:36px;margin-top:8px;margin-right:8px" onclick="closePortStatus('lom-port-bouncing-result-container', 'lom-port-bouncing')">&times;</button>
						</span>
                 		<div class="lom-port-bouncing-result"></div>
                 	</div>
                 	<div class="redfish-status-checking-result-container hidden">
	                 	<span style="float:right">
			 				<button type="button" class="close" style="font-size:36px;margin-top:8px;margin-right:8px" onclick="closePortStatus('redfish-status-checking-result-container', 'redfish-status-checking')">&times;</button>
						</span>
                 		<div class="redfish-status-checking-result"></div>
                 	</div>
                <% } else { %>
                    <small><i>No MAC in CMS.</i></small>
                <% } %>
            </td></tr>
            <tr><td><b>Rack</b></td>
                <td><a href="/reparo/racks/<%=ServletUtils.urlEncode(asset.get(StateConstants.RACKID))%>"><%=asset.get(StateConstants.RACKID)%></a>
                <% if (asset.contains(StateConstants.RACKTICKET)) { %>
                    <% pageContext.setAttribute("ticket", asset.get(StateConstants.RACKTICKET)); %>
                    <%@include file="helpers/ticket.jsp"%>
                <% } %>
            </td></tr>
            <tr><td><b>Resource</b></td>
                <td><%=StringUtils.defaultString(asset.get(StateConstants.RESERVED_RESOURCE))%></td></tr>
            <tr><td><b>Capacity States</b></td>
                <td><%=StringUtils.defaultString(asset.get(StateConstants.CAPACITY_STATES))%> <%=StringUtils.defaultString(asset.get(StateConstants.CAPACITY_SUBSTATES))%></td></tr>
            <tr><td><b>Notification</b></td>
                <td>
                    <table class="table table-condensed" style="margin-bottom:4px">
                    <tr valign=top><td nowrap>Account</td>
                        <td><%=StringUtils.defaultString(asset.get(StateConstants.ACCOUNT_LABEL))%></td>
                        <td><%=ServletUtils.formatEmail(asset.get(StateConstants.ACCOUNT_DL))%></td>
                    </tr>
                    <% if ((phyServer != null) && (phyServer.get("hasVMs") != "true")) { %>
                        <% servicesAffected.append(phyServer.get(StateConstants.RESERVED_RESOURCE)).append(' '); %>
                        <% if (phyServer.contains(StateConstants.ACCOUNT_LABEL)) { %>
                            <% servicesAffected.append(phyServer.get(StateConstants.ACCOUNT_LABEL)); %>
                            <% ServletUtils.appendEmail(customersAffected, phyServer.get(StateConstants.ACCOUNT_DL)); %>
                            <tr valign=top><td nowrap>Server Owner</td>
                                <td><%=phyServer.get(StateConstants.ACCOUNT_LABEL)%></td>
                                <td><%=ServletUtils.formatEmail(phyServer.get(StateConstants.ACCOUNT_DL))%></td>
                            </tr>
                        <% } %>
                        <% if (phyServer.contains("contact")) { %>
                            <% ServletUtils.appendEmail(customersAffected, phyServer.get("contact")); %>
                            <% ServletUtils.appendEmail(customersAffected, phyServer.get("teamdl")); %>
                            <tr valign=top><td nowrap>Server Contact</td>
                                <td><%=phyServer.get("contact")%></td>
                                <td><%=ServletUtils.formatEmail(phyServer.get("contact"))%>
                                <%=ServletUtils.formatEmail(phyServer.get("teamdl"))%></td>
                            </tr>
                        <% } %>
                        <% if (!StringUtils.isBlank(PaasContext.getProperty("computetype." + phyServer.get("computetype") + ".email"))) { %>
                            <% ServletUtils.appendEmail(customersAffected, PaasContext.getProperty("computetype." + phyServer.get("computetype") + ".email")); %>
                            <tr valign=top><td nowrap>Compute Support</td>
                                <td><%=PaasContext.getProperty("computetype." + phyServer.get("computetype") + ".name")%></td>
                                <td><%=ServletUtils.formatEmail(PaasContext.getProperty("computetype." + phyServer.get("computetype") + ".email"))%></td>
                            </tr>
                        <% } %>
                    <% } %>
                    </table>
                </td></tr>
            <tr><td><b>Fault Domain</b></td>
                <td><%=StringUtils.defaultString(asset.get(StateConstants.FAULTDOMAIN))%></td></tr>
            <% if(asset.contains(StateConstants.OWNER) && !StringUtils.isBlank(asset.get(StateConstants.OWNER))) { %>
            <tr><td><b>Owner</b></td>
                <td><%=StringUtils.defaultString(asset.get(StateConstants.OWNER))%></td></tr>
            <% } %>
            <% if(asset.contains(StateConstants.ZONE) && !StringUtils.isBlank(asset.get(StateConstants.ZONE))) { %>
            <tr><td><b>Availability Zone</b></td>
                <td><%=StringUtils.defaultString(asset.get(StateConstants.ZONE))%></td></tr>
            <% } %>
            <tr><td><b>Bootstrapped</b></td>
                <td><%=StringUtils.defaultString(asset.get(StateConstants.MODIFIED))%></td></tr>
            <tr><td><b>Updated</b></td>
                <td><%=StringUtils.defaultString(asset.get("updated"))%></td></tr>
            <tr><td><b>Logical Techrefresh Date</b></td>
                <td nowrap class="value"><a data-toggle="tooltip" id = "warrantydate"><i class="icon-refresh" style="margin-right: 10px;"></i><span>get logical techrefresh date..</span></a></td></tr>
            <% if (!StringUtils.isBlank(asset.get(StateConstants.HEALTH))) { %>
                <tr><td><b>Health</b></td>
                    <td><%=StringEscapeUtils.escapeHtml(StringUtils.defaultString(asset.get(StateConstants.HEALTH)))%></td></tr>
            <% } %>
            <%  String skuhistory = PaasContext.getProperty("asset.userdata.sku", "sku_history");
            	if (asset.contains(skuhistory) && !StringUtils.isBlank(asset.get(skuhistory))) { %>
            <tr><td><b>SKU Change History</b></td>
            <td>
            	<table class="table table-condensed" style="margin-bottom:4px">
            		<tr valign=top>
            			<td nowrap>previous SKU</td>
            			<td nowrap>unbootstrapped date</td>
            		</tr>
            	<%
            		String skuhistoryData = (String) asset.get(skuhistory);
            		JSONArray array = JSONArray.fromObject(skuhistoryData);
            		if (array!=null && !array.isEmpty()){
            			for (int i=0; i<array.size(); i++) {
            				JSONObject item = (JSONObject) array.get(i);
            	%>
            		<tr valign=top>
            			<td nowrap><%=StringUtils.defaultString(item.getString("sku"))%></td>
            			<td nowrap><%=StringUtils.defaultString(item.getString("date"))%></td>
            		</tr>
            	<%
            			}
            		}
            	%>
           		</table>
            </td></tr>
            <td></td></tr>
            <% } %>
            <% if(asset.contains(StateConstants.SPC_STATUS_EXISTS)){
            	
            	JSONArray spcs = JSONArray.fromObject(asset.get(StateConstants.SPC_STATUS_EXISTS));

              %>
           	<tr><td><b>SPC Status</b></td>
           	<td>
           	<table class="table table-condensed" style="margin-bottom:4px;" id="spcStatusTable">
           	    <tr valign=top>
           			<th nowrap>spc</th>
           			<th nowrap>bmc test through spc</th>
           		</tr>
           		<%for (int item = 0 ; item < spcs.size(); item++){ 
           		   String spc = spcs.getString(item);
           		   String spcId = StringUtils.join(spc.split("\\."), "-");
           		 %>
          			<tr class="item">
          			   <td nowrap class="key"><%=spc%></td>
          			   <td nowrap class="value"><a data-toggle="tooltip" id = "spc-<%=spcId%>"><i class="icon-refresh" style="margin-right: 10px;"></i><span>get bmc test result..</span></a></td>
          			<tr>
          	    <%} %>
           		
           	</table>
           	</td>
           	
           	</tr>
           	
           	<%} %>
            
            <tr><td><b>miniOS status</b></td>
            <td>
            <table class="table table-condensed" style="margin-bottom:4px;" id="miniOsStatusTable">
                <tr valign=top>
                    <th nowrap>in minios</th>
                    <th nowrap>minios ip</th>
                    <th></th>
                </tr>
                    <tr class="item">
                       <td nowrap class="value"><a data-toggle="tooltip" id = "miniosstatus"><i class="icon-refresh" style="margin-right: 10px;"></i><span>get minios status..</span></a></td>
                       <td nowrap class="value"><a data-toggle="tooltip" id = "miniosip"><i class="icon-refresh" style="margin-right: 10px;"></i><span>get minios ip..</span></a></td>
                       <td nowrap class="value2">
                        <a class="eth0-port-status-checking" href="javascript:{}" onclick="checkPortStatus('<%=asset.get(StateConstants.ETHMAC)%>', 'eth0-port-status-checking', 'eth0-port-status-checking-result')"><i class="icon-check" style="margin-right:2px"></i>Check Port Status</a>
                 		<div class="eth0-port-status-checking-result-container hidden">
	                 	<span style="float:right">
			 				<button type="button" class="close" style="font-size:36px;margin-top:8px;margin-right:8px" onclick="closePortStatus('eth0-port-status-checking-result-container', 'eth0-port-status-checking')">&times;</button>
						</span>
                 		<div class="eth0-port-status-checking-result"></div>
                 		</div>
                 		<br/> 
                 		<a class="minios-salt-status-checking" href="javascript:{}" onclick="checkSaltStatus('<%=asset.getName()%>', 'minios-salt-status-checking', 'minios-salt-status-checking-result')"><i class="icon-check" style="margin-right:2px"></i>Check Salt</a>
						<div class="minios-salt-status-checking-result-container hidden">
	                 	<span style="float:right">
			 				<button type="button" class="close" style="font-size:36px;margin-top:8px;margin-right:8px" onclick="closePortStatus('minios-salt-status-checking-result-container', 'minios-salt-status-checking')">&times;</button>
						</span>
                 		<div class="minios-salt-status-checking-result"></div>
                 		</div>
                 		
                 	   </td>
                    </tr>                
            </table>
            </td>
            
            </tr>
            
            <tr class="hidden ironic-vrf-node">
				<td><b>Ironic Node</b></td>
				<td>
					<table class="table table-condensed" style="margin-bottom: 4px;"
						id="ironic-vrf-node-table">
						<tbody>
						</tbody>
					</table>
				</td>
			</tr>

			<%
			if (isCloudAsset) {
			%>
                <tr class="cloud-native-node">
                    <td><b>Cloud Native</b></td>
                    <td nowrap class="value" id="isCloudNative"><i class="icon-refresh" style="margin-right: 10px;"></i><span>checking if asset is cloud native..</span> </td>
                </tr>
			<% } %>
            </table>
            </div>
        </div>
    </div>
    <%-- <%@include file="helpers/metricsalert.jsp" %> --%>
    
    <% if (phyServer != null) { 
    	Boolean hasTenants = (phyServer.get("hasVMs") != null && "true".equals(phyServer.get("hasVMs"))) &&
			StringUtils.equalsIgnoreCase(StateConstants.COMPUTETYPE_OPENSTRATUS, phyServer.get(StateConstants.COMPUTETYPE));
    	String pingtarget = "";
    	if(phyServer.get("pingtarget") != null && StringUtils.isNotBlank(phyServer.get("pingtarget"))) {
    		pingtarget = phyServer.get("pingtarget");
    	}
    	
    	if(phyServer.contains("sherlockHealthCheck")) {
    		String serverType = phyServer.getType();
    		String serverName = phyServer.getName();
    		String fqdn = phyServer.get(StateConstants.FQDN);
    		String appServiceId = phyServer.get(StateConstants.APPSERVICE_ID);
    		%>
    		<input type="hidden" value='<%=serverType%>' id="sherlockHealthCheckServerType">
    		<input type="hidden" value='<%=serverName%>' id="sherlockHealthCheckServerName">
    		<input type="hidden" value='<%=fqdn%>' id="sherlockHealthCheckFqdn">
    		<input type="hidden" value='<%=appServiceId%>' id="sherlockHealthCheckAppService">
    		
    	<% } %>
       <%@include file="helpers/nodeserver.jsp"%>
       
       <input type="hidden" value='<%=phyServer.get("pingtarget")%>' id="pingtarget">
       <input type="hidden" value='<%=phyServer.get("hasVMs")%>' id="hasVMs">
       <input type="hidden" value='<%=phyServer.get("hasVMsCount")%>' id="hasVMsCount">
       <input type="hidden" value='<%=phyServer.get("sherlockHealthCheck")%>' id="sherlockHealthCheck">
       <% if (phyServer.get("hasVMs") != null && "true".equals(phyServer.get("hasVMs"))) { %>
          <div class="span11" style="margin:4px">
              <div class="box-header" style="background:#EFEFEF">
                  <i class="icon-th"></i> Virtual Machines
                  <span style="float:right">
                  <a href="#notifytenants" data-toggle="modal"><small><i class="icon-envelope"></i> Tenants</small></a> &nbsp; &nbsp;
                  </span>
              </div>
              
              <div class="box-table">
                  <div class="content-inner">
                  <table id="vms-div-table" class="table table-striped table-condensed"><thead>
                      <tr>
                          <% if (!StateServerUtil.isUnknownHypervisor(phyServer)) { %>
                              <th><input type="checkbox" name="multiselecttargets" id="select-all"></th>
                          <% } %>
                          <th>IP</th><th>FQDN</th><td>
                              <% if (!StateServerUtil.isUnknownHypervisor(phyServer)) { %>
                                  <div class="navcog">
									<ul class="nav nav-list">
									    <li class="dropdown">
									    <a class="btn dropdown-toggle" data-toggle="dropdown" href="">
									    <i class="icon-cog"></i> <b class="caret"></b></a>
									    <ul class="dropdown-menu pull-right">
									    	<% if (!"tess".equalsIgnoreCase(asset.get(StateConstants.OWNER))) { %>
									        <li><a onclick="restartvms()">Reboot VM's(soft)</a></li>
									    	<% } %>   
									        <li><a onclick="movetosacheck('<%=asset.getName()%>', '<%=asset.get("rackid")%>')">Move to SACHECK</a></li>
									    </ul></li>
									</ul>
								  </div>
                              <% } %>
                          </td><th>OS Profile</th>
                          <th>App</th><th>Arch</th><th>Admin Status</th><th>Ping</th></tr>
                  </thead>
                  <tbody>
                  	<tr><td colspan=8><a data-toggle="tooltip" id = "load_vms"><i class="icon-refresh" style="margin-right: 10px;"></i><span>Loading ...</span></a></td></tr>
                  </tbody></table>
                  </div>
              </div>
          </div>
       <% } %> <!-- vms -->
	        
	
		<!-- Tenants -->
        <input type="hidden" value='<%=hasTenants%>' id="hasTenants">
		<% if (hasTenants) { %>
		<div class="c3-tenants-div span11 box" style="margin: 4px">
			<div class="box-header" style="background: #EFEFEF">
				<i class="icon-th"></i> C3 Tenants
			</div>
			<div class="box-table">
				<div class="content-inner">
					<table class="table table-striped table-condensed" id="c3-tenants-div-table">
						<thead>
							<tr>
								<th>IP</th>
								<th>Server Name</th>
								<th>COS</th>
								<th>User</th>
								<th>Memory</th>
								<th>Disk</th>
								<th>VCPU</th>
								<th>Status</th>
								<th>Updated</th>
								<th></th>
							</tr>
						</thead>
						<tbody>
							<tr><td colspan='10'><a data-toggle="tooltip" id = "load_tenants"><i class="icon-refresh" style="margin-right: 10px;"></i><span>Loading ...</span></a></td></tr>
						</tbody>
					</table>
				</div>
			</div>
		</div>
		<% } %> <!-- tanents -->
	
		<%
				}
			%> <!-- phy server -->
    
    <%@include file="helpers/tickets.jsp"%>
    <%@include file="helpers/activity.jsp"%>
   
    
    <div class="modal fade hide" id="notifytenants">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Notify Tenants</h3>
        </div>
        <div class="modal-body">
        <table class="table table-condensed">
        <tr valign=top><td><b>Server</b></td>
            <td><%=asset.getName()%>
            <% if (phyServer != null) { %>
                <%=phyServer.get(StateConstants.FQDN)%> / <%=phyServer.get(StateConstants.IPADDRESS)%>
            <% } %>
            </td></tr>
        <tr valign=top><td><b>Customers</b></td>
            <td><span class="customers_affected_span"><%=customersAffected.toString()%></span></td></tr>
        <tr valign=top><td><b>Services</b></td>
            <td><span class="services_affected_span"><%=servicesAffected.toString()%></span></td></tr>
        </table>
        <input type="hidden" id="globalmessage" value="<%=successMsg%>"%>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Done</a>
        </div>
    </div>
</div>

<div class="modal fade hide" id="openticket">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Open Ticket</h3>
        </div>
        <div class="modal-body modal-body-auto">
        
        <font color="#990033" size="3"><b>
        <% if (StringUtils.equalsIgnoreCase(asset.get("showBreakfix"), "true")) { %>
             Ticket <%=asset.get("ticket")%> is already Open!<br/>
        <% } %> 
        Please note:</b></br></font> <span class="hidden alert-error tf_warning"> this asset will be scheduled for tech refresh within 1 month. Please only continue with breakfix if absolutely necessary.</span><br/>
        <font color="#990033" size="1">
        Cold Breakfix:</br>
		  <li>Server is already down or breakfix is OK to take down server for diagnostics and repair</br>
		  <li>This may cause data loss re-image or hard drive logical disk repair may happen</br>
		  <li>Admin Status in Normal or HV has VMs unmigrated are not allowed to open breakfix</br>
		Live Breakfix:</br>
		  <li>Server still on traffic but hot swappable component(PSU/HDD/FAN) is requested to be hot-swapped</br>
		  <li>Server still on traffic with some part failed and want breakfix to schedule downtime with you</br>
		  <li>Server still has unmigrated VMs and you would like to open breakfix without migrating</li></br>
        </font><br/>
        
        <form id="ticket-form" method="post" enctype="multipart/form-data">
        <select onchange='changesubtypeoption();' id="ticket-type" name="tickettype">
             <option value="<%=BuildTickets.TYPE_BREAKFIX%>" >Cold Breakfix</option>
             <option value="<%=BuildTickets.TYPE_LIVEBREAKFIX%>" selected>Live Breakfix</option>
        </select>
        <input id="ticket-rackid" type="hidden" name="rackid" value="<%=asset.get(StateConstants.RACKID)%>">
        <input id="ticket-assetid" type="hidden" name="assetid" value="<%=asset.getName()%>">
        <input id="ticket-assettag" type="hidden" name="assettag" value="<%=asset.get(StateConstants.TAG)%>">
        <input id="ticket-faults" type="hidden" name="faults" value="">
        <input id="ticket-rresource" type="hidden" name="rresource" value="<%=StringUtils.defaultString(asset.get(StateConstants.RESERVED_RESOURCE), "")%>">
        <% if (phyServer != null) { %>
            <input id="ticket-serverfqdn" type="hidden" name="serverfqdn" value="<%=phyServer.getName()%>">
            <input id="ticket-fqdn" type="hidden" name="fqdn" value="<%=phyServer.get("fqdn") %>">
        <% } %>
        <input id="ticket-cos" type="hidden" name="cos" value="<%=asset.get("classOfService")%>">
        <select id="ticket-subtype">
            <option value="DiskHotfix">Disk hot-fix</option>
		    <option value="FanHotfix">Fan hot-fix</option>
		    <option value="LOMHotfix">LOM hot-fix</option>
		    <option value="PSUHotfix">PSU hot-fix</option>
		    <option selected value="PreserveData">Preserve data only</option>
        </select><br/>
        <select id="ticket-category">
            <% for (String c : categoryList) {  %>
            	<option value="<%=c%>"><%=c%></option>
			<% } %>
		    <option selected value="Unknown">Unknown</option>
        </select>
        <select id="ticket-priority">	
           	<option value="Low">Low</option>
             <option value="Standard" selected>Standard</option>
             <option value="High">High</option>
             <option value="Urgent">Urgent</option>	
	    </select><br/>
        <b>Issue Detailed Description:</b><br/>
        <font color="#990033" size="1">(Please include all relevant logs/details that can help breakfix understand/identify your issue)<br/></font>
        <textarea id="ticket-title" rows="6" class="field span12" name="title"></textarea>
        
        <b>CC Users</b><br/>
        <input id="ticket-notify" type="text" class="input-xxlarge" name="cc" value=""><br/>
        
        <% if (phyServer != null && "NORMAL".equals(phyServer.get(StateConstants.ADMINSTATUS))) { %>
            <label class="checkbox inline">
              <input type="checkbox" name="serversacheck" id="serversacheck"> Move Server to SACHECK
            </label></br>
        <% } %>
        
        <% if ("HEALTHY".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) { %>
        <label class="checkbox inline">
              <input type="checkbox" name="assethealth" id="assetmaintenance"> Move server to Maintenance
        </label>
        <% } %>
        <% if (phyServer != null && StringUtils.containsIgnoreCase(all, contact)) { %>
        <label class="checkbox inline">
              <input type="checkbox" name="ignorevmcheck" id="ignorevmcheck"> Ignore VM Check
        </label>
        <% } %>
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="createTicket()">Create Ticket</a>
        </div>
    </div>

<div class="modal fade hide" id="opensiteticket">
    <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Open Ticket</h3>
    </div>
    <div class="modal-body modal-body-auto">
        <form id="site-ticket-form" method="post" enctype="multipart/form-data">
            <b>Ticket Title:</b><br/>
            <input id="site-ticket-title" type="text" class="field span12" name="title"><br/><br/>
            <b>Ticket Description:</b><br/>
            <textarea id="site-ticket-description" rows="6" class="field span12" name="description"></textarea>
            <input id="site-ticket-asset-id" type="hidden" name="assetid" value="<%=asset.getName()%>">
        </form>
    </div>
    <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="createSiteTicket()">Create Sites Ticket</a>
    </div>
</div>


    <script type="text/javascript">
    function changesubtypeoption() {
		if($('#ticket-type').val() == '<%=BuildTickets.TYPE_LIVEBREAKFIX%>') {
			$('#ticket-subtype')
		    .find('option')
		    .remove()
		    .end()
		    .append('<option value="DiskHotfix">Disk hot-fix</option>')
		    .append('<option value="FanHotfix">Fan hot-fix</option>')
		    .append('<option value="LOMHotfix">LOM hot-fix</option>')
		    .append('<option value="PSUHotfix">PSU hot-fix</option>')
		    .append('<option value="PreserveData">Preserve data only</option>')
		    .val('PreserveData').show();
			$('#serversacheck').prop('checked', false);
			$('#assetmaintenance').prop('checked', false);

		}else{
			$('#ticket-subtype')
		    .find('option')
		    .remove()
		    .end()
		    .append('<option value="Provision">Provisioning</option>')
		    .append('<option value="PostProvision">Post-provisioning</option>')
		    .append('<option value="WarmCache">Warm cache</option>')
		    .append('<option value="Validation">Validation</option>')
		    .append('<option value="Performance">Performance</option>')
		    .val('Validation').hide();	
			$('#serversacheck').prop('checked', true);
			$('#assetmaintenance').prop('checked', true);
		}		
		return true;
	}
        function updateCB(ss, method) {
            if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
                handleSuccess(ss.JSON.status.message);
            }
        }
        function createTicket() {
        	if($.trim($('#ticket-title').val()) == ''){
        		alert("Please input a proper title for this ticket");
        		$('#ticket-title').focus();
        		return;
        	}
        	
            $('#openticket').modal('hide'); 
            $("#btn-openticket").hide();
            handleSuccess("Opening ticket, please wait one moment...");
            SS.call("tickets/create",
                {   'type': $('#ticket-type').val(),
                    'rackid': $('#ticket-rackid').val(),
                    'assetid': $('#ticket-assetid').val(),
                    'assettag': $('#ticket-assettag').val(),
                    'fqdn': $('#ticket-fqdn').val(),
                    'nodeserverip': $('#ticket-serverfqdn').val(),
                    'subtype': $('#ticket-subtype').length ? $('#ticket-subtype option:selected').val() : "PreserveData",
                    'category': $('#ticket-category').length ? $('#ticket-category option:selected').val() : "Unknown",
                    'priority': $('#ticket-priority').val(),
                    'faults': $('#ticket-faults').val(),
                    'cos': $('#ticket-cos').val(),
                    'rresource': $('#ticket-rresource').val(),
                    'title': $('#ticket-title').val(),
                    'notify': $('#ticket-notify').val(),
                    'parentTicketId': $('#ticket-parentid').val(),
                    'movetosacheck' : $('#serversacheck').attr('checked'),
                    'movetomaintenance' : $('#assetmaintenance').attr('checked'),
                    'ignorevmcheck' : $('#ignorevmcheck').attr('checked'),
                    'description': $('#ticket-desc').val()
                },
                updateCB);
        }
    function createSiteTicket() {
        if($.trim($('#site-ticket-title').val()) == ''){
            alert("Please input a proper title for this ticket");
            $('#site-ticket-title').focus();
            return;
        }

        $('#opensiteticket').modal('hide');
        $("#btn-opensiteticket").hide();
        handleSuccess("Opening ticket, please wait one moment...");
        console.log('description: ', $('#site-ticket-description').val())
        SS.call("tools/createsiteserviceticket",
            {   'assetIDs': $('#site-ticket-asset-id').val(),
                'title': $('#site-ticket-title').val(),
                'description': $('#site-ticket-description').val(),
            },
            updateCB);
    }
        
        
    </script>
    <% } %>
<%@include file="../apifooter.jsp"%>



