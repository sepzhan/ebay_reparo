<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.List" %>
<%@page import="java.net.URLEncoder" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<script>
	$(function() {
		$("#accordion").accordion({autoHeight: false, active:false, collapsible:true, heightStyle: "content"});
	});
</script>
<style>
	.accordionfont{
		font-size:0.85em;
		font-family:Arial
	}
	a:hover {
	 	cursor:pointer;
	 	text-decoration: none
	}
</style>

<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-asterisk"></i> Availability Zones
            <span style="float:right">
            	<a title="Add Availabilit Zone" href="javascript:addAvailabilityZone()"><i class="icon-plus"></i><small>&nbsp;Create Availability Zone</small></a>
            </span>
        </div>
        <div class="box-table">
	        <div class="content-inner">
		        <form>
		        <%
				EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		        String successMsg = it.getStatus().getMessage();
				EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
				Entity zoneEntity = result.getFirst();
				boolean isEditable = false;
				if("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU)) || "ibolotin".equalsIgnoreCase(it.getUser())) {
					isEditable = true;
				}
				if (zoneEntity.getChildren("AvailabilityZones") == null) {
				%>
				No Availability Zone information available
				<% } else {
					List<Entity> aZoneList = zoneEntity.getChildren("AvailabilityZones");
				%>
					<div id="accordion">
						<% for(Entity availabilitzone : aZoneList) {%>
							<font size="1" face="Arial">
		                    <%=StringUtils.defaultString(availabilitzone.getName()) %>
		                    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU)) || "tmk".equalsIgnoreCase(it.getUser())) { %> 
			                <% } %>
							</font>
							<div>
								<table class="table table-condensed table-striped table-layout:fixed">
									<tr class="info">
										<td class="accordionfont"><b>Availability Zone</b></td> 
										<td></td>
										<td colspan="5" class="accordionfont"><%=StringUtils.defaultString(availabilitzone.getName()) %>
		                                </td>
		                        	</tr>
		                        	<tr>
		                        		<td class="accordionfont"><b>Region</b></td>
		                        		<td></td>
		                        		<td colspan="5" class="accordionfont"><%=StringUtils.defaultString(availabilitzone.get("region")) %>
		                        	</tr>
		                        	<% if (availabilitzone.getChildren("SegmentationZones") != null) {
		                        	List<Entity> segZonesList = availabilitzone.getChildren("SegmentationZones");
		                        	int i = 1;
		                        	for (Entity segZone : segZonesList) { %>
		                        	<tr>
		                        		<% if ( i ==1) { %>
		                        			<td class="accordionfont"><b>SegmentationZones</b></td>
		                        		<% i++;} else {%>
		                        			<td class="accordionfont"><b></b></td>
		                        		<% } %>
		                        		<td></td>
		                        		<td colspan="5" class="accordionfont"><span class="viewzone"><a style="color:CornflowerBlue" id="<%=StringUtils.defaultString(segZone.getName()) %>"><%=StringUtils.defaultString(segZone.getName()) %></a></span>
		                        		<% if (isEditable) { %> 
						                <span style="float:right;" class="removesegzone">
					                		<a title="Remove AvailabilityZone" style="color:CornflowerBlue" id="<%=StringUtils.defaultString(segZone.getName()) %>"><i class="icon-remove"></i><small>Delete</small></a> &nbsp;
						                </span>
						                <span style="float:right;" class="editsegzone">
					                		<a title="Update AvailabilityZone" style="color:CornflowerBlue" id="<%=StringUtils.defaultString(segZone.getName()) %>"><i class="icon-edit"></i><small>Edit</small></a> &nbsp;
					                	</span>
			                			<% } %>
		                        		</td>
		                        	</tr>
		                        	<% }
		                        	}%>
		                        	<%if (isEditable) { %>
		                        	<tr>
						        		<td colspan="7" class="accordionfont">
											<input class="btn btn-primary addsegzone" style="position:relative;top:1px;width:225px" id="<%=availabilitzone.getName() %>" value="Create & Add Segmentation Zone">
										</td>
						        	</tr>
						        	<% } %>
								</table>
							</div>
						<% } %>
					</div>
					
					<div class="modal fade" id="addzone">
						<div class="modal-dialog">
							<div class="modal-content">
								<div class="modal-header">
									<button type="button" class="close" data-dismiss="modal" aria-hidden="true"></button>
									<h4 class="modal-title">Create Availability Zone</h4>
								</div>
								<div class="modal-body">
									<table class="table table-condensed table-striped table-layout:fixed">
										<tr>
											<td class="accordionfont"><b>Availability Zone</b><font color="red">*</font></td>
											<td></td>
											<td colspan="5" class="accordionfont"><input type="text" id="avialabilityzone" style="position:relative;top:1px;height:12px;width:210px;border:1px solid #ccc" value=""/>
											</td>
										</tr>
										<tr>
											<td class="accordionfont"><b>Region</b><font color="red">*</font></td> 
											<td></td>
											<td colspan="5" class="accordionfont">
												<select id="availabilityregion">
												    <option>--select one--</option>
												    <% if(zoneEntity.getChildren("Region") != null) { 
												   	   		List<Entity> regionList = zoneEntity.getChildren("Region");
												   	   		for (Entity region : regionList) {
												   	%>
												    			<option><%=region.getName() %></option>
												    <% }
												    } %>
											    </select>
			                                </td>
										</tr>
									</table>
								</div>
								<div class="modal-footer">
									<button type="button" class="btn btn-default" data-dismiss="modal">Cancel</button>
									<%if(isEditable) { %>
										<button type="button" class="btn btn-primary" onclick="availabilityzone()">Create Availability Zone</button>
									<% } %>
								</div>
							</div>
						</div>
					</div>
				<%} %>
				
				 <input type=hidden id="globalmessage" value="<%=successMsg%>" />
				</form>
			</div>
        </div>
	</div>
</div>
<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">
function addAvailabilityZone() {
	$('#addzone').modal('show');
}

$(".editsegzone a").live("click", function () {
	$('body').addClass('loading');
	var segzone = $(this).attr('id');
	document.forms[0].method = "GET";
	document.forms[0].action = "/reparo/zoneeditor/segmentationzone/" + segzone + "/action/edit";
	document.forms[0].submit();
});

$(".viewzone a").live("click", function () {
	$('body').addClass('loading');
	var segzone = $(this).attr('id');
	document.forms[0].method = "GET";
	document.forms[0].action = "/reparo/zoneeditor/segmentationzone/" + segzone + "/action/view";
	document.forms[0].submit();
});

$(".removesegzone a").live("click", function (){
	$('body').addClass('loading');
	var segzone = $(this).attr('id');
	document.forms[0].method = "GET";
	document.forms[0].action = "/reparo/zoneeditor/segmentationzone/" + segzone + "/action/delete";
	document.forms[0].submit();
});

$(".addsegzone").click(function() {
	$('body').addClass('loading');
	var azone = this.id;
	var url = "/reparo/zoneeditor/segmentationzone/availabilityzone/"+azone;
	document.forms[0].method = "GET";
	document.forms[0].action = url;
	document.forms[0].submit();
});

function availabilityzone() {
	var zone = $('#avialabilityzone').val();
	var region = $('#availabilityregion').val();
	if (zone.length == 0 || region.length != 3) {
		alert("Please provide Availability Zone/Region");
	} else {
		$('#addzone').modal('hide');
		$('body').addClass('loading');
		var url = "/reparo/zoneeditor/availabilityzone/"+ zone +"/"+region;
	    document.forms[0].method = "POST";
		document.forms[0].action = url;
		document.forms[0].submit();
	}
}

$( window).on("load",function() { 
	var msg = $('#globalmessage').val();
	if(msg.indexOf("Success") != -1) {
	handleSuccess(msg);
	}
});
</script>