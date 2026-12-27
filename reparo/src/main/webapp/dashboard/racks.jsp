<%@page import="java.util.ArrayList"%>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>

<%@include file="../header.jsp"%>
<%@include file="helpers/rackcog.jsp"%>
<style>
/* Base class */
.bs-docs-example {
	position: relative;
	margin: 0 0 20px 0;
	padding: 30px 0px 0px 10px;
	*padding-top: 19px;
	background-color: #fff;
	border: 1px solid #ddd;
	-webkit-border-radius: 4px;
	-moz-border-radius: 4px;
	border-radius: 4px;
}

/* Echo out a label for the example */
.bs-docs-example:after {
	position: absolute;
	top: -1px;
	left: -1px;
	padding: 3px 7px;
	font-size: 12px;
	font-weight: bold;
	background-color: #f5f5f5;
	border: 1px solid #ddd;
	color: #9da0a4;
	-webkit-border-radius: 4px 0 4px 0;
	-moz-border-radius: 4px 0 4px 0;
	border-radius: 4px 0 4px 0;
}

.bs-docs-example.add-more-rack-container:after {
	content: "Predefine More Racks";
}

.bs-docs-description {
	position: relative;
	margin: 0 0 20px 0;
	padding: 10px 10px 10px 10px;
	*padding-top: 19px;
	background-color: #fff;
	border: 1px solid #ddd;
	-webkit-border-radius: 4px;
	-moz-border-radius: 4px;
	border-radius: 4px;
}

.predefine-table-tr-highlight {
   background-color: #E0F0D9;
}
.predefine-table-tr-highlight td{
   background-color: #E0F0D9;
}
</style>


<jsp:include page="navbar.jsp">
<jsp:param name="header" value="racks" />
</jsp:include>

<script type="text/javascript">
    <% String filter = request.getParameter("filter");
	    if(StringUtils.equalsIgnoreCase(filter, "cloud")) {
    %>
    	$(".cloudracks-nav").addClass("active");
    	$(".racks-nav").removeClass("active");
    <% } %>
</script>

<div class="resultdata" id="main_result_data_div">

<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    <b>No Racks found.</b>
<% } else { 
	int indexedRackCount = result.countService("INDEXER");
	%>
    <span style="float:right">
    <% if (PaasContext.getProperty("stateserver.racks.blacklist") != null) { %>
        <a href="#" id="btn-blacklist">Blacklisted Racks&gt;&gt;</a> &nbsp; &nbsp; &nbsp;
    <% } %>
    </span>
    <% if (PaasContext.getProperty("stateserver.racks.blacklist") != null) { %>
        <div class="row-fluid blacklist-container hide">
        <%=PaasContext.getProperty("stateserver.racks.blacklist")%></small>
        </div>
    <% } %>
    
    <table id="rack-bar-data-table" class="table table-condensed table-nonfluid" style="margin-left:-5px;"><tbody><tr>
	    <td style="text-align:center"><b>Racks</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=indexedRackCount%></h4></div></td>
	    <% 
	    for (String datacenter : StateServer.getInstance().getAllRegions()) { 
	        int count = result.countEntities("datacenter", datacenter, "INDEXER");
	        if (count == 0) {
	            continue;
	        }
	    %>
	        <td style="text-align:center"><b><%=datacenter%></b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '<%=datacenter%>', ['Rack']);"><h4><%=count%></h4></div></td>
	    <% } %>
	    <td style="text-align:center"><b>Ticketed</b><br/><div class="btn btn-warning btn-small" onclick="$.uiTableFilter($('#dTable'), 'ticket', ['Rack']);"><h4><%=result.countContains(StateConstants.TICKET, "INDEXER")%></h4></div></td>
	    <td style="text-align:center"><b>Faulty</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'Maintenance', ['Health']);"><h4><%=result.countEntities(StateConstants.RACKSTATUS, "Maintenance", "INDEXER")%></h4></div></td>
	    
	    <td style="text-align:center"><b>Cloud Native</b> <span rel="tooltip" title="<p>What is Cloud Native?</p><p>Cloud Native means 100% cloud automation ready workload.</p>"><i class="fa fa-info-circle"></i></span> <br/><div class="btn btn-info btn-small" onclick="$.uiTableFilter($('#dTable'), 'CloudNative', ['Cloud Native']);"><h4><%=result.countEntities(StateConstants.CLOUD_NATIVE, "true", "INDEXER")%></h4></div></td>
	    <td style="text-align:center"><b>Predefined</b> <span rel="tooltip" title="<p>What is Predefined Cloud Native?</p><p>The rack is predefined as cloud native before onboard.</p>"><i class="fa fa-info-circle"></i></span>  <br/><div class="btn btn-info btn-small" onclick="showPredineConsole();"><h4><%=result.countEntities(StateConstants.CLOUD_NATIVE_STATUS, CloudNativeTagType.PREDEFINEDCLOUDNATIVE.name())%></h4></div></td>
	    </tr></tbody>
    </table>
    
    <div id="main_result_data_predefine_curtain_div" class="hidden">
		<div id="main_result_data_predefine_div">
		<span style="float:right">
		 	<button type="button" class="close" style="font-size:60px;margin-top:15px" onclick="closePredineConsole()">&times;</button>
		</span>
		
		<div>
			<h3>Predefined Cloud Native Racks</h3>
		</div>
		
		<div>
			<table id="dPredefinedCloudNativeTable" class="tablesorter table table-bordered table-striped table-condensed">
			    <thead><tr><th>Rack</th><th>Mfg</th><th style="width:80px"></th><th>Health</th>
			    <th>Mng</th><th>Unreg</th><th>Used</th><th>Free</th>
			    <th>Profile</th>
			    <th>Sku</th>
			    <th style="display:none">Sku Hidden</th>
			    
			    <th>Reserved Resource</th>
			    
			    <th style="display:none">Reserved Resource Hidden</th>
			    
			    <th>Cloud Native
			    	<span rel="tooltip" title="<p>What is Cloud Native?</p><p>Cloud Native means 100% cloud automation ready workload.</p>"><i class="fa fa-info-circle"></i></span>
			    </th>
			    
			    <th>Predefined
			    	<span rel="tooltip" title="<p>What is Predefined Cloud Native?</p><p>The rack is predefined as cloud native before onboard.</p>"><i class="fa fa-info-circle"></i></span>
			    </th>
			    
			    </tr></thead><tbody>
			    <%
			    {
			    //EntityResult reservedResources = StateServer.getInstance().getAllReservedResources(StateServer.SOURCE.DEFAULT);
			    //Collections.sort(reservedResources.getResult());
			    //pageContext.setAttribute("reservedResources", reservedResources);
			    //pageContext.setAttribute("allAvailabilityZones", StateServer.getInstance().getAllAvailabilityZones());
			    
			    for (Entity entity : result.getResult()) {
			    	
			    	if(!StringUtils.equalsIgnoreCase(entity.getService(), "INDEXER") && !StringUtils.equalsIgnoreCase(entity.getService(), "CMS")) {
			    		continue;
			    	}
			    	
			    	String hCloudNativeStatus = entity.get(StateConstants.CLOUD_NATIVE_STATUS);
			        Boolean hIsPredefinedCloudNative = StringUtils.equalsIgnoreCase(hCloudNativeStatus, CloudNativeTagType.PREDEFINEDCLOUDNATIVE.name());
			        if(!hIsPredefinedCloudNative) {
			        	continue;
			        }
			        
			        Boolean isRackBootstrapped = (entity.contains("managed") && (Integer.parseInt(entity.get("managed")) > 0));
			        
			        // pageContext.setAttribute("rack", entity);
			        if (entity.contains("ticket")) {
			            pageContext.setAttribute("ticket", entity.get("ticket"));
			        }
			        String rackstatus = entity.contains(StateConstants.RACKSTATUS) ?
			            entity.get(StateConstants.RACKSTATUS) :
			                entity.contains(StateConstants.ADMINSTATUS) ?
			                    entity.get(StateConstants.ADMINSTATUS) : entity.get(StateConstants.HEALTH_STATE);
			                    
			            Boolean isPredefinedCloudNative = StringUtils.equalsIgnoreCase(entity.get(StateConstants.CLOUD_NATIVE_STATUS), CloudNativeTagType.PREDEFINEDCLOUDNATIVE.name());
			            
			        String divId = entity.getName().replaceAll(":", "_");
			    %>
			        <tr class="predefine-table-tr predefine-table-tr-<%=StringUtils.replace(entity.getName(), ":", "-")%>"><td nowrap>
			            <a href="/reparo/racks/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.getName()%></a>
			            <% if (entity.contains("ticket")) { %>
			                <span style="display:none">ticket</span>
			                <%@include file="helpers/ticket.jsp"%>
			            <% } %>
			        </td>			        
			        <td><small><%=StringUtils.defaultString(entity.get(StateConstants.MANUFACTURER))%></small></td>
			        <td>

						<div class="navcog"><ul class="nav nav-list">
					        <li class="dropdown" id="<%=entity.getName()%>">
					        <a class="btn dropdown-toggle" data-toggle="dropdown" href="#<%=entity.getName()%>">
					        <i class="icon-cog"></i> <b class="caret"></b></a>
					        <ul class="dropdown-menu">
					        <li><a target=_blank href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=entity.getName()%>">CMS Browser</a></li>
							<!-- <li role="presentation"><a href="#bs-docs-example-add-more" role="menuitem" tabindex="-1" onclick="showAddMoreRackSpace()">Predefine More Racks</a></li> -->
					        <li role="presentation" class="divider"></li>
					        <% if (!isRackBootstrapped && !hIsPredefinedCloudNative) { %>
					            <li><a href="#cloud-native-predefine-modal" data-toggle="modal">Predefine as Cloud Native</a></li>
					        <% } else if (hIsPredefinedCloudNative) { %>
					            <li><a href="#cloud-native-unpredefine-modal" data-toggle="modal" title='<%=entity.getName()%>' onclick='populateUnPredefinedCloudRackId(this.title)'>Remove from Predefined Cloud Native</a></li>
					        <% } else {%>
					            <li class="disabled">Predefine as Cloud Native</li>
					        <% }%>

					        </ul></li>
					    </ul></div>
			        
			        
			        </td>
			        <td nowrap>
			            <% if (!entity.contains("servers")) { %>
			                <button class="btn btn-mini btn-danger disabled">
			                <i class="icon-thumbs-down icon-white"></i></button>
			            <% } else if ("ServingTraffic".equalsIgnoreCase(rackstatus) ||
			                "Healthy".equalsIgnoreCase(rackstatus) || 
			                "NORMAL".equalsIgnoreCase(rackstatus)) { %> 
			                <button class="btn btn-mini btn-success disabled">
			                <i class="icon-thumbs-up icon-white"></i></button>
			            <% } else { %>
			                <span style="display:none">Maintenance</span>
			                <button class="btn btn-mini btn-danger disabled">
			                <i class="icon-thumbs-down icon-white"></i></button>
			            <% } %>
			            <a href="/reparo/assets/<%=ServletUtils.urlEncode(entity.getName())%>">Assets</a>
			        </td>
			        <% if (entity.contains("servers")) { %>
			            <td style="text-align:right"><%=entity.get("managed")%></td>
			            <td style="text-align:right"><%=entity.get("unregistered")%></td>
			            <td style="text-align:right"><%=entity.get("used")%></td>
			            <td style="text-align:right"><%=entity.get("free")%></td>
			        <% } else { %>
			           <%--- <td colspan=4><span class="alert-error">No assets in rack.</span></td>  --%>
			            <td style="text-align:right"><span class="alert-error"><%="0"%></span></td>
			            <td style="text-align:right"><span class="alert-error"><%="0"%></span></td>
			            <td style="text-align:right"><span class="alert-error"><%="0"%></span></td>
			            <td style="text-align:right"><span class="alert-error"><%="0"%></span></td>
			        <% } %>
			        <td><small><%=StringUtils.defaultString(entity.get("rackprofile"))%></small></td>
			        <td><small><%=StringUtils.replace(StringUtils.defaultString(entity.get(StateConstants.SKU)), ",", "<br/>")%></small></td>
			        <td style="display:none"><small><%=StringUtils.remove(StringUtils.defaultString(entity.get(StateConstants.SKU)), " ")%></small></td>
			        <%--<td><span class="alert-error"><small><%=entity.get(StateConstants.RACKHEALTHSTATE)%></small></span></td>--%>
			        
			        <td><small><%=StringUtils.replace(StringUtils.defaultString(entity.get(StateConstants.RESERVED_RESOURCE)), ",", "<br/>")%></small></td>
			        <td style="display:none"><small><%=StringUtils.remove(StringUtils.defaultString(entity.get(StateConstants.RESERVED_RESOURCE)), " ")%></small></td>
			        <td nowrap>
			         	<% if ("true" == entity.get(StateConstants.CLOUD_NATIVE)) { %>
			                <button class="btn btn-mini btn-success disabled">
			                <i class="icon-thumbs-up icon-white"></i></button>
			                <span style="display:none">CloudNative</span>
			            <% } %>
			            <% if ("true" == entity.get(StateConstants.CLOUD_RACK)) { %>
			            	<span style="display:none">CloudRack</span>
			            <% } %>
			         <small><%=StringUtils.defaultString(entity.get(StateConstants.CLOUD_NATIVE))%></small></td>
			        
			        <td nowrap>
			         	<% if (isPredefinedCloudNative) { %>
			                <button class="btn btn-mini btn-success disabled">
			                <i class="icon-thumbs-up icon-white"></i></button>
			                <span style="display:none">PredefinedCloudNative</span>
			            <% } %>
			         <small><%=isPredefinedCloudNative%></small></td>
			         
			        </tr>
			    <% } } %>
			    </tbody>
			 </table>
		  </div>

		  
		  <div>
		  
		    <!-- <button class="btn showAddMoreRackSpaceBtn" type="button"
				onclick="showAddMoreRackSpace()"
				style="margin-bottom: 10px; padding-left: 15px; padding-right: 15px;">Try
				it out</button> -->

			<div class="bs-docs-example add-more-rack-container add-more-rack-space"
				id="bs-docs-example-add-more-rack">
				<div class="worker-task-mock-inputs-div">
					<!-- <div style="margin: 0px 0 10px 0; padding: 0px 0px 5px 0px;">
						<span class="label">Enter the necessary inputs</span> <span
							class="label add-more-rack-name hidden">Enter the necessary
							inputs</span>
					</div> -->
					<div>
						<textarea id="adding-rack-id-location" rows="1" class="span6" style="margin-top:10px" placeholder="Enter Rack Location or Id. i.e. LVS01-01-400-1605 or PHX:PHX02:03-250:01:02"></textarea>
						&nbsp;&nbsp;
						<button class="btn btn-primary predefine-rack-btn" onclick="startPredefineRack()">Predefine</button>
					</div>
					
					
				</div>
				<!-- <div style="padding: 0px 0px 5px 0px;">
					<hr />
					<span class="label">Result</span>
				</div>
				<div class="predefine-rack-result"></div> -->
			</div>
			
			
		  
		  </div>
		  
		  <div>
		  <%
		  
			  List<Entity> cloudNativeRackMessages = new ArrayList<Entity>();
			  for (Entity entity : result.getResult()) {
				if(!StringUtils.equalsIgnoreCase(entity.getService(), "MESSAGING")) {
					continue;
			    }
				cloudNativeRackMessages.add(entity);
			  }
			  pageContext.setAttribute("messages", cloudNativeRackMessages);
			  %>
			  <%@include file="helpers/activity.jsp"%>
		  
		  </div>
		
		</div>
	</div>
	
	<div class="modal fade hide" id="cloud-native-unpredefine-modal">
        <div class="modal-header">
	        <a class="close" data-dismiss="modal">&times;</a>
	        <h4>Remove from Predefined Cloud Native Racks - <span class="cloud-native-unpredefine-modal-rack-id"></span></h4>
        </div>
        <div class="modal-body">
            <i class="icon-bell"></i>
            <span>This rack will be removed from Predefined Cloud Native racks, are you sure?</span>
	        
        </div>
		<div class="modal-footer">
			    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
			    <button class="btn btn-primary" onclick="removeFromPredefinedCloudRacks()">Remove</button>
		</div>
	</div>
    
    <script type="text/javascript">
    	var msgIndex = 1;
    	var lastMsg = "";
    	var errMsgIndex = 1;
    	var lastErrMsg = "";
		function showPredineConsole() {
			$("#main_result_data_div").css({"position": "relative"});
			$("#main_result_data_predefine_curtain_div").css({"width": "100%",
			  "height": "100%",
			  "position": "absolute",
			  "top": 0,
			  "left": 0,
			  "z-index":1,
			  "background": "rgba(255, 255, 255, 1.0)"
			});

			$("#main_result_data_predefine_div").css({"width": "100%",
				  "height": "100%",
				  /* "padding":"38px 0 0 24px", */
				  /* "border":"solid red 1px", */
				  "position": "absolute",
				  "top": 0,
				  "left": 0,
				  "z-index":2
			});
			
			$("#main_result_data_predefine_curtain_div").removeClass("hidden");
	        $("#main_result_data_predefine_curtain_div").show();
	        $("#rack-bar-data-table").addClass("hidden");
	        $("#rack-bar-data-table").hide();

	        // $("#racks-container").addClass("hidden");
	        // $("#racks-container").hide();
		};
		
		function closePredineConsole() {
			try {
		    	$("#main_result_data_predefine_curtain_div").addClass("hidden");
		        $("#main_result_data_predefine_curtain_div").hide();
		        
		        $("#rack-bar-data-table").removeClass("hidden");
		        $("#rack-bar-data-table").show();
		        
		        // $("#racks-container").removeClass("hidden");
		        // $("#racks-container").show();
		        
		        hideContainer('ErrorPanelDiv');
		        hideContainer('SuccessPanelDiv');
		    } catch(e) {
		    	console.log(e)
		    }
		}
		
		function startPredefineRack() {
			var rackInfo = $("#adding-rack-id-location").val().trim();
			console.log("Adding rack: " + rackInfo);
			
			$(".predefine-rack-btn").text("Loading...");
			$(".predefine-rack-btn").attr("disabled",true);
			$("#adding-rack-id-location").attr("disabled",true);
			$.ajax({
			    type:"POST",
			    url:"/reparo/v2/cloudnative/rack/"+rackInfo+"/PREDEFINEDCLOUDNATIVE?output=json",
			    data: null,
			    contentType: "application/json",
			    beforeSend:function(){
			    },
			    success:function(data){
			    	if(data.status.statusCode == 200) {
			    		var rackDetailInfo;
			    		for(var index in data.result.result) {
			    			if(data.result.result[index]._type == "Rack") {
			    				rackDetailInfo = data.result.result[index];
			    			}
			    		}
			    		var rackId = rackDetailInfo._name;
			    		var td_rackId = "<td nowrap><a href='https://cmsbrowser.vip.stratus.ebay.com/browser/repo/cmsdb/branch/main/reparo/racks/" + rackId+"'>"+rackDetailInfo._name+"</a></td>";
			    		var td_manufacturer = "<td><small>"+getDefaultString(rackDetailInfo.manufacturer)+"</small></td>";
			    		
			    		var td_cog = "<td> <div class='navcog'><ul class='nav nav-list'>" +
									        "<li class='dropdown' id='"+rackId+"'>" +
									        "<a class='btn dropdown-toggle' data-toggle='dropdown' href='"+rackId+"'>" +
									        "<i class='icon-cog'></i> <b class='caret'></b></a>" +
									        "<ul class='dropdown-menu'>" +
									        "<li><a target=_blank href='https://cmsbrowser.vip.stratus.ebay.com/browser/repo/cmsdb/branch/main/search?query="+rackId+"'>CMS Browser</a></li>" +
									        "<li role='presentation' class='divider'></li>" +
									        "<li><a href='#cloud-native-unpredefine-modal' data-toggle='modal' title='"+rackId+"' onclick='populateUnPredefinedCloudRackId(this.title)'>Remove from Predefined Cloud Native</a></li>"+
									        "</ul></li>" +
									    "</ul></div>" +
							        "</td>";
						var td_assets = "<td nowrap><a href='/reparo/assets/"+rackId+"'>Assets</a></td>";
						var td_servers = "";
						if(rackDetailInfo.servers != null && rackDetailInfo.servers != undefined && rackDetailInfo.servers != 0) {
							td_servers = "<td style='text-align:right'>"+rackDetailInfo.managed+"</td>" +
							"<td style='text-align:right'>"+rackDetailInfo.unregistered+"</td>" +
							"<td style='text-align:right'>"+rackDetailInfo.used+"</td>" +
							"<td style='text-align:right'>"+rackDetailInfo.free+"</td>";
						} else {
							// 
							td_servers = "<td style='text-align:right'><span class='alert-error'>0</span></td>" +
							"<td style='text-align:right'><span class='alert-error'>0</span></td>" +
							"<td style='text-align:right'><span class='alert-error'>0</span></td>" +
							"<td style='text-align:right'><span class='alert-error'>0</span></td>";
						}
						var td_rackprofile = "<td><small>"+getDefaultString(rackDetailInfo.rackprofile)+"</small></td>";
						var td_sku = "<td><small>"+getDefaultString(rackDetailInfo.sku)+"</small></td>";
						var td_reservedResource = "<td><small>"+getDefaultString(rackDetailInfo.reservedResource)+"</small></td>";
						var td_cloudnative = "<td><small>"+getDefaultString(rackDetailInfo.cloudnative)+"</small></td>";
						var td_predefinedCloudnative = "<td><small><button class='btn btn-mini btn-success disabled'><i class='icon-thumbs-up icon-white'></i></button>true</small></td>";
						var td_load = "<td><i class='fa fa-battery-0'></i>&nbsp;<small>0%</small></td>";
						
						var tr_rack = "<tr class='predefine-table-tr predefine-table-tr-"+rackId.replace(/:/g,"-")+"'>" + td_rackId + td_manufacturer + td_cog + td_assets + td_servers + td_rackprofile + td_sku + td_reservedResource + 
								td_cloudnative + td_predefinedCloudnative + td_load + "</tr>";
						
						$(".predefine-table-tr-"+rackId.replace(/:/g,"-")).remove();
						
						$("#dPredefinedCloudNativeTable").find("tbody").append(tr_rack);
						$(".predefine-table-tr").each(function() {
							try {
								$(this).removeClass("predefine-table-tr-highlight");
							} catch(e) {
								console.log(e.message);
							}
						});
						$(".predefine-table-tr-"+rackId.replace(/:/g,"-")).addClass("predefine-table-tr-highlight");

			    		var curMessage = data.status.message;
			    		if(lastMsg == curMessage) {
			    			msgIndex +=1;
			    			curMessage = "<span class='label'>&nbsp;"+msgIndex+"&nbsp;</span>&nbsp;" + curMessage;
			    		} else {
			    			msgIndex = 1;
			    			lastMsg = curMessage;
			    		}
			    		handleSuccess(curMessage);
			    		hideContainer('ErrorPanelDiv');
			    		lastErrMsg = "";
			    	} else {
			    		var curErrorMessage = data.status.message;
			    		if(lastErrMsg == curErrorMessage) {
			    			errMsgIndex +=1;
			    			curErrorMessage = "<span class='label'>&nbsp;"+errMsgIndex+"&nbsp;</span>&nbsp;" + curErrorMessage;
			    		} else {
			    			errMsgIndex = 1;
			    			lastErrMsg = curErrorMessage;
			    		}
			    		handleError(curErrorMessage);
			    		hideContainer('SuccessPanelDiv');
			    		lastMsg = "";
			    		// console.log(data.status.exceptionStack);
			    	}
			    	// $(".predefine-rack-result").html(syntaxJson(syntaxJsonString(data)));
			    },
			    complete: function(XMLHttpRequest, textStatus){
			    	// console.log(textStatus);
			    	// console.log(XMLHttpRequest.responseText);
			    	$(".predefine-rack-btn").text("Predefine");
			    	$(".predefine-rack-btn").attr("disabled",false);
			    	$("#adding-rack-id-location").attr("disabled",false);
			    },
			    error: function(){
			    }
			 });
		}
		
		function populateUnPredefinedCloudRackId(rackId) {
			$(".cloud-native-unpredefine-modal-rack-id").text(rackId);
		}
		
		function removeFromPredefinedCloudRacks() {
			var rackId = $(".cloud-native-unpredefine-modal-rack-id").text();
			console.log("Removing rack: " + rackId);
			
			$.ajax({
			    type:"POST",
			    url:"/reparo/v2/cloudnative/rack/"+rackId+"/UNPREDEFINEDCLOUDNATIVE?output=json",
			    data: null,
			    contentType: "application/json",
			    beforeSend:function(){
			    },
			    success:function(data){
			    	if(data.status.statusCode == 200) {
						$(".predefine-table-tr-"+rackId.replace(/:/g,"-")).remove();
			    		var curMessage = data.status.message;
			    		handleSuccess(curMessage);
			    		hideContainer('ErrorPanelDiv');
			    	} else {
			    		var curErrorMessage = data.status.message;
			    		handleError(curErrorMessage);
			    		hideContainer('SuccessPanelDiv');
			    		// console.log(data.status.exceptionStack);
			    	}
			    	// $(".predefine-rack-result").html(syntaxJson(syntaxJsonString(data)));
			    },
			    complete: function(XMLHttpRequest, textStatus){
			    	// console.log(textStatus);
			    	// console.log(XMLHttpRequest.responseText);
			    },
			    error: function(){
			    }
			 });
			
			$('#cloud-native-unpredefine-modal').modal('hide');
		}
		
		function getDefaultString(val) {
			return val == undefined ? "" : val;
		}
		
		function parseJson(data) {
			try {
				return JSON.parse(data);
			} catch (e) {
			}
			return null;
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

	</script>
    
    <div class="row-fluid" style="margin-left:-20px;margin-bottom:20px">
		<div class="container-fluid content-box-main">
		    <div class="span4 box">
				<div class="box-header">
					<i class="icon-align-justify"></i>
					Reserved Resource Distribution (Top 20)
				</div>
				<div class="box-content" id="toprrchat" style="height:300px;"></div>
			</div>
			<div class="span4 box">
				<div class="box-header">
					<i class="icon-align-justify"></i>
					SKU Distribution (Top 20)
				</div>
				<div class="box-content" id="topskuchat" style="height:300px;"></div>
			</div>
			<div class="span4 box">
				<div class="box-header">
					<i class="icon-align-justify"></i>
					AZ Distribution (Top 20)
				</div>
				<div class="box-content" id="topazchat" style="height:300px;"></div>
			</div>
			<%-- <div class="span6 box">
				<div class="box-header">
					<i class="icon-align-justify"></i>
					Reserved Resource Distribution
				</div>
				<div class="box-content">
					<div class="content-inner">
						<div class="adoption">
							
							<div class="left" style="width:100%;border-right:none;box-shadow:none;"><div><%=result.getTotalNum()%></div>
								<p>Racks</p>
							</div>
							
						</div>
						<div id="rackchart" style="height:250px;"></div>
		               </div>
		           </div>
			</div> --%>
	 	</div>
	</div>
	
	<script type="text/javascript">
	    // Load
	    loadRackResourceDistributionChats();
	    function loadRackResourceDistributionChats() {
	    	// Reserved Resource
	    	try {
		    	var topRRs = <%=result.getMetadata() == null ? "{}" :result.getMetadata().get("topRRs")%>
			    generateRackInfoNew('toprrchat', topRRs, function(event) {
		        	$.uiTableFilter($('#dTable'), event.point.name.replace(/\s+/g, ""), ['Reserved Resource Hidden'], null, true);
		        });
		    } catch(e) {
		    	console.log(e)
		    }

		    // SKU
		    try {
		    	var topSkus = <%=result.getMetadata() == null ? "{}" :result.getMetadata().get("topSkus")%>
		    	//alert(JSON.stringify(topSkus));
			    generateRackInfoNew('topskuchat', topSkus, function(event) {
		        	$.uiTableFilter($('#dTable'), event.point.name.replace(/\s+/g, ""), ['Sku Hidden'], null, true);
		        });
		    } catch(e) {
		    	console.log(e)
		    }
		    
		 	// AZ
		    try {
		    	var topAZs = <%=result.getMetadata() == null ? "{}" :result.getMetadata().get("topAZs")%>
		    	//alert(JSON.stringify(topAZs));
			    generateRackInfoNew('topazchat', topAZs, function(event) {
		        	$.uiTableFilter($('#dTable'), event.point.name.replace(/\s+/g, ""), ['AZ'], null, true);
		        });
		    } catch(e) {
		    	console.log(e)
		    }
	    }

	    function generateRackInfoNew(chart, topResources, eventClickFn) {
	    	var topResourceArr = new Array();
	    	for(var r in topResources){
	    		var pair = {}
	    		pair["count"] = topResources[r];
	    		pair["r"] = r;
	    		topResourceArr.push(pair);
	    	}

	    	var pieData = new Array();
	    	for(var i=0;i<topResourceArr.length && i < 20;i++) {
	    		var resourceItem = new Array();
	    		resourceItem.push(topResourceArr[i].r);
	    		resourceItem.push(topResourceArr[i].count);
	    		pieData.push(resourceItem);
	    	}
	        var chartColors = ['#66CC66', '#F89406', '#ff0000', '#0000cc'];
	        generateRackPie('', chart, pieData, chartColors, eventClickFn);
	    }

	    function generateRackPie(title, area, chartData, chartColors, eventClickFn) {
	        chart = new Highcharts.Chart({
	            chart: {
	                renderTo: area,
	                spacingTop: 0,
	                spacingBottom: 0,
	                plotBackgroundColor: null,
	                plotBorderWidth: null,
	                plotShadow: false
	            },
	            credits: {
	                enabled: false
	              },
	            title: { text: title },
	            tooltip: {
	                formatter: function() {
	                    return '<b>'+ this.point.name +'</b>: '+ Highcharts.numberFormat(this.percentage, 0) +' %';
	                }
	            },
	            plotOptions: {
	                pie: {
	                    allowPointSelect: true,
	                    cursor: 'pointer',
	                    events : {
	                    	click: function(event) {
	                    		eventClickFn(event);
	                        }
	                    },
	                    dataLabels: {
	                        enabled: true,
	                        color: '#000000',
	                        connectorColor: '#000000',
	                        formatter: function() {
	                            return '<b>'+ this.point.name +'</b>: '+ this.y;
	                        }
	                    }
	                }
	            },
	            colors: chartColors,
	            series: [{
	                type: 'pie',
	                name: title,
	                data: chartData
	            }]
	        });
	    }
	</script>

	<div id="racks-container">
		<div id="racks-loading-div"><div id="racks-loading-progress-div"><span class="racks-loading-progress"><small>0/<%=indexedRackCount%></small></span></div></div>
		<script type="text/javascript">
			function showLoadingProgress() {
				$("#racks-container").css({"position": "relative"});
				$("#racks-loading-div").css({"width": "100%",
				  "height": "100%",
				  "position": "absolute",
				  "top": 0,
				  "left": 0,
				  "z-index":1,
				  "background": "rgba(255, 255, 255, 0.8)"
				  /* "background": "rgba(255, 255, 255, 0.8) url('/img/load.gif') no-repeat 50% 200px" */
				});

				$("#racks-loading-progress-div").css({"width": "100px",
					  "height": "100px",
					  "padding":"38px 0 0 24px",
					  /* "border":"solid red 1px", */
					  "position": "absolute",
					  "top": "100px",
					  "left": "46%",
					  "z-index":2,
					  "background": "rgba(255, 255, 255, 0.1) url('/img/load.gif') no-repeat 0 0"
				});

				var totalLines = <%=indexedRackCount%>;
				var currentLines = 0;
				var intervalId = setInterval(function(){
					try {
						currentLines = $("#dTable").find("tr").length;
						$(".racks-loading-progress").html("<small>" + ((currentLines>2)?(currentLines - 2):0) + "/" + totalLines + "</small>");

						console.log(currentLines + "/" + totalLines);
						if(currentLines >= totalLines) {
							clearInterval(intervalId);
							console.log("clearInterval: " + (currentLines - 2) + "/" + totalLines);
						}
					} catch(e) {
						try {
							clearInterval(intervalId);
							console.log("clearInterval due to exception: " + e);
						} catch(e2) {
						}
					}
				},1000);
			};

			try {
				showLoadingProgress();
			} catch(e) {}
		</script>
		
    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>Rack</th><th>AZ</th><th>Mfg</th><th>Health</th>
    <th>Mng</th><th>Unreg</th><th>Used</th><th>Free</th>
    <th>Profile</th>
    <th>Sku</th>
    <th style="display:none">Sku Hidden</th>
    
    <th>Reserved Resource</th>
    
    <th style="display:none">Reserved Resource Hidden</th>
    
    <th>Cloud Native
    	<span rel="tooltip" title="<p>What is Cloud Native?</p><p>Cloud Native means 100% cloud automation ready workload.</p>"><i class="fa fa-info-circle"></i></span>
    </th>
    
    <%-- <th>Predefined
    	<span rel="tooltip" title="<p>What is Predefined Cloud Native?</p><p>The rack is predefined as cloud native before onboard.</p>"><i class="fa fa-info-circle"></i></span>
    </th> --%>
    
    </tr></thead><tbody>

    <% EntityResult reservedResources = StateServer.getInstance().getAllReservedResources(StateServer.SOURCE.DEFAULT);
    Collections.sort(reservedResources.getResult());
    pageContext.setAttribute("reservedResources", reservedResources);
    pageContext.setAttribute("allAvailabilityZones", StateServer.getInstance().getAllAvailabilityZones());
    pageContext.setAttribute("fromPage", "/racks");
    for (Entity entity : result.getResult()) {
    	if(!StringUtils.equalsIgnoreCase(entity.getService(), "INDEXER")) {
    		continue;
    	}
        pageContext.setAttribute("rack", entity);
        if (entity.contains("ticket")) {
            pageContext.setAttribute("ticket", entity.get("ticket"));
        }
        String rackstatus = entity.contains(StateConstants.RACKSTATUS) ?
            entity.get(StateConstants.RACKSTATUS) :
                entity.contains(StateConstants.ADMINSTATUS) ?
                    entity.get(StateConstants.ADMINSTATUS) : entity.get(StateConstants.HEALTH_STATE);
                    
            Boolean isPredefinedCloudNative = StringUtils.equalsIgnoreCase(entity.get(StateConstants.CLOUD_NATIVE_STATUS), CloudNativeTagType.PREDEFINEDCLOUDNATIVE.name());
    %>
        <tr><td nowrap>
            <a href="/reparo/racks/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.getName()%></a>
            <% if (entity.contains("ticket")) { %>
                <span style="display:none">ticket</span>
                <%@include file="helpers/ticket.jsp"%>
            <% } %>
        </td>
        <td><small><%=StringUtils.defaultString(entity.get(StateConstants.AVAILABLITYZONE))%></small></td>
        <td><small><%=StringUtils.defaultString(entity.get(StateConstants.MANUFACTURER))%></small></td>
        <td nowrap>
            <% if (!entity.contains("servers")) { %>
                <button class="btn btn-mini btn-danger disabled">
                <i class="icon-thumbs-down icon-white"></i></button>
            <% } else if ("ServingTraffic".equalsIgnoreCase(rackstatus) ||
                "Healthy".equalsIgnoreCase(rackstatus) || 
                "NORMAL".equalsIgnoreCase(rackstatus)) { %> 
                <button class="btn btn-mini btn-success disabled">
                <i class="icon-thumbs-up icon-white"></i></button>
            <% } else { %>
                <span style="display:none">Maintenance</span>
                <button class="btn btn-mini btn-danger disabled">
                <i class="icon-thumbs-down icon-white"></i></button>
            <% } %>
            <a href="/reparo/assets/<%=ServletUtils.urlEncode(entity.getName())%>">Assets</a>
        </td>
        <% if (entity.contains("servers")) { %>
            <td style="text-align:right"><%=entity.get("managed")%></td>
            <td style="text-align:right"><%=entity.get("unregistered")%></td>
            <td style="text-align:right"><%=entity.get("used")%></td>
            <td style="text-align:right"><%=entity.get("free")%></td>
        <% } else { %>
           <%--- <td colspan=4><span class="alert-error">No assets in rack.</span></td>  --%>
            <td style="text-align:right"><span class="alert-error"><%="0"%></span></td>
            <td style="text-align:right"><span class="alert-error"><%="0"%></span></td>
            <td style="text-align:right"><span class="alert-error"><%="0"%></span></td>
            <td style="text-align:right"><span class="alert-error"><%="0"%></span></td>
        <% } %>
        <td><small><%=StringUtils.defaultString(entity.get("rackprofile"))%></small></td>
        <td><small><%=StringUtils.replace(StringUtils.defaultString(entity.get(StateConstants.SKU)), ",", "<br/>")%></small></td>
        <td style="display:none"><small><%=StringUtils.remove(StringUtils.defaultString(entity.get(StateConstants.SKU)), " ")%></small></td>
        <%--<td><span class="alert-error"><small><%=entity.get(StateConstants.RACKHEALTHSTATE)%></small></span></td>--%>
        
        <td><small><%=StringUtils.replace(StringUtils.defaultString(entity.get(StateConstants.RESERVED_RESOURCE)), ",", "<br/>")%></small></td>
        <td style="display:none"><small><%=StringUtils.remove(StringUtils.defaultString(entity.get(StateConstants.RESERVED_RESOURCE)), " ")%></small></td>
        <td nowrap>
         	<% if ("true" == entity.get(StateConstants.CLOUD_NATIVE)) { %>
                <button class="btn btn-mini btn-success disabled">
                <i class="icon-thumbs-up icon-white"></i></button>
                <span style="display:none">CloudNative</span>
            <% } %>
            <% if ("true" == entity.get(StateConstants.CLOUD_RACK)) { %>
            	<span style="display:none">CloudRack</span>
            <% } %>
         <small><%=StringUtils.defaultString(entity.get(StateConstants.CLOUD_NATIVE))%></small></td>
        
        <%-- <td nowrap>
         	<% if (isPredefinedCloudNative) { %>
                <button class="btn btn-mini btn-success disabled">
                <i class="icon-thumbs-up icon-white"></i></button>
                <span style="display:none">PredefinedCloudNative</span>
            <% } %>
         <small><%=isPredefinedCloudNative%></small></td> --%>
        </tr>
    <% } %>
    </tbody>
    <tfoot>
        <tr class="summary">
        <td colspan=4>Rack Assets Summary</td>
        <td id="mngcount" style="text-align:right !important"></td>
        <td id="unregcount" style="text-align:right !important"></td>
        <td id="usedcount" style="text-align:right !important"></td>
        <td id="freecount" style="text-align:right !important"></td>
        <td colspan=7></td>
        </tr>
    </tfoot>
    </table>
    
    </div>
    
    <script type="text/javascript">
	    $("#mngcount").html(REPAROUTIL.sumOfColumns("dTable", 5, true));
	    $("#unregcount").html(REPAROUTIL.sumOfColumns("dTable", 6, true));
	    $("#usedcount").html(REPAROUTIL.sumOfColumns("dTable", 7, true));
	    $("#freecount").html(REPAROUTIL.sumOfColumns("dTable", 8, true));
    </script>
<% } %>
</div>
<script type="text/javascript">
	$(document).ready(function() {
		try {
			$("#dTable").tablesorter({sortList: [[0,0]]});
			$("#dPredefinedCloudNativeTable").tablesorter({sortList: [[0,0]]});
		} catch(e) {
		   	console.log(e)
		}

	    try {
	    	$("#racks-loading-div").addClass("hidden");
	        $("#racks-loading-div").hide();
	    } catch(e) {
	    	console.log(e)
	    }

	    $('#btn-blacklist').click(function(event) {
	        event.preventDefault();
	        $(".blacklist-container").toggle();
	    });
	    $("[rel=tooltip]").tooltipster({contentAsHTML: true});
	});

</script>
<%@include file="../apifooter.jsp"%>

