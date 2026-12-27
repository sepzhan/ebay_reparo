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
<style>
	.accordionfont {
		font-size:0.9em;
		font-family:Arial
	}
</style>

<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-table">
	        <div class="content-inner">
		        <form name="SegmentationForm">
		        <%
				EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		        EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
				if (result == null) {
				%>
				Availability Zone information is missing
				<%} else {
					Entity segZoneEntity = result.getFirst();
					String action = "view";
					if(segZoneEntity.contains("action")) {
						if ("edit".equalsIgnoreCase(segZoneEntity.get("action")) && ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU)) 
								|| "ibolotin".equalsIgnoreCase(it.getUser()))) {
							action = segZoneEntity.get("action");
						}
					}
				%>
				<div class="box-header" style="background:#EFEFEF">
		            <i class="icon-asterisk"></i> Edit Segmentation Zone - <%=segZoneEntity.getName() %>
		        </div>
		        <div>
		        <table id="segzonetable" class="table table-condensed table-striped table-layout:fixed">
		        	<tr>
		        		<td class="accordionfont"><b>Segmentation Zone</b></td>
		        		<td>:</td>
		        		<td colspan="5" class="accordionfont"><%=segZoneEntity.getName()%></td>
		        	</tr>
		        	<% if(segZoneEntity.getChildren("segmentationpolicy") != null) {
		        			int i=1;
		        	       for (Entity policy : segZoneEntity.getChildren("segmentationpolicy")) {	
		        	%>
		        		<tr class="info">
		        			<td class="accordionfont" colspan="7"><b>Segmentation Policy<%=i%></b>
		        				<% if ("edit".equalsIgnoreCase(action)) { %>
		        				<span style="float:right;" class="deletesegpolicy">
			                		<a title="Delete Segmentation Policy"  id="<%=StringUtils.defaultString(policy.getName()) %>"><i class="icon-remove"></i><small><b>Delete</b></small></a>
				                </span>
				                <% } %>
		        			</td>
		        		</tr>
			        	<tr>
			        		<th class="accordionfont">Segmentation Policy</th> 
							<td>:</td>
							<td colspan="5" class="accordionfont"><%=policy.getName() %>
							</td>
						</tr>
						<tr>
			        		<th class="accordionfont">Type</th> 
							<td>:</td>
							<td colspan="5" class="accordionfont">
							<% if (policy.contains("type")) { %>
								<%=policy.get("type") %>
							<% } %>
							</td>
						</tr>
						<tr>
			        		<th class="accordionfont">Child Attribute</th> 
							<td>:</td>
							<td colspan="5" class="accordionfont">
								<% String childattrid = "";
								   String childattrval = "";
								   String vrfactive ="";
								   String segzoneactive = "";
								   String subnetactive = "";
									
								if (policy.contains("childattrname")) {
									childattrid = policy.get("childattrname");
									if ("vrf".equalsIgnoreCase(childattrid)) {
										vrfactive = "active";
									}
									if ("segmentationzone".equalsIgnoreCase(childattrid)) {
										segzoneactive = "active";
									}
									if ("subnets".equalsIgnoreCase(childattrid)) {
										subnetactive = "active";
									}
								}
								if (policy.contains("childattrvalue")) {
									childattrval = policy.get("childattrvalue");
								}
								%>
								<div class="btn-group" id="filterchild<%=i%>" data-toggle="buttons">
								  <button type="button" class="btn btn-default <%=vrfactive %>" id="vrf">VRF</button>
								  <button type="button" class="btn btn-default <%=subnetactive %>" id="subnets">Subnet</button>
								  <button type="button" class="btn btn-default <%=segzoneactive %>" id="segmentationzone">Segmentation Zone</button>
								</div>
							</td>
						</tr>
						<tr>
						<th></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont" ><%=childattrval %>
						<%if("subnets".equalsIgnoreCase(childattrid) && "edit".equalsIgnoreCase(action)) { %>
						<span style="float:right;" class="editsubnet">
							<a title="Edit Subnet" id="<%=policy.getName()%>"><i class="icon-edit"></i><small><b>Edit</b></small></a> 
						</span>
						<% } %>
						</td>
						</tr>
		        			
		        	<%   i++;  }
		        		} 
		        	%>
		        	<% if ("edit".equalsIgnoreCase(action)) { %>
		       		<tr>
		        		<td colspan="7" class="addpolicy">
							<input class="btn btn-primary" style="position:relative;top:1px;width:170px" id="<%=segZoneEntity.getName()%>" value="Add Segmentation Policy">
						</td>
		        	</tr>
		        	<% } %>
		        </table>
		        </div>
		        
		        <% } %>
				</form>
			</div>
        </div>
	</div>
</div>
<%@include file="../../apifooter.jsp"%>

<script type="text/javascript">
//function to delete segmentation policy
$(".deletesegpolicy a").live("click", function () {
    $('body').addClass('loading');
    var policy = $(this).attr('id');
    if (policy != null && policy.length > 0) {
        document.forms["SegmentationForm"].method = "POST";
		document.forms["SegmentationForm"].action = "/reparo/zoneeditor/segmentationpolicy/"+policy+"/delete";
		document.forms["SegmentationForm"].submit();
    }
});

//function to go the edit page of segmentation policy
$(".editsubnet a").live("click", function () {
    $('body').addClass('loading');
    var policy = $(this).attr('id');
    if (policy != null && policy.length > 0) {
        document.forms["SegmentationForm"].method = "GET";
		document.forms["SegmentationForm"].action = "/reparo/zoneeditor/segmentationpolicy/"+policy;
		document.forms["SegmentationForm"].submit();
    }
});

$(".addpolicy input").live("click", function () {
    $('body').addClass('loading');
    var zone = $(this).attr('id');
    if (zone != null && zone.length > 0) {
        document.forms["SegmentationForm"].method = "GET";
		document.forms["SegmentationForm"].action = "/reparo/zoneeditor/addpolicytozone/segmentationzone/"+zone;
		document.forms["SegmentationForm"].submit();
    }
});
</script>
