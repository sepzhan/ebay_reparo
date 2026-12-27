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
		font-size:0.9em;
		font-family:Arial
	}
	.icon-success {
		color: #5CB85C;
	}
</style>

<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-table">
	        <div class="content-inner">
		        <form name="PolicyForm">
		        <%
				EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		        EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
				Entity segPolicyEntity = result.getFirst();
				if (segPolicyEntity == null) {
				%>
				No Segmentation Policy information available
				<% } else {
				%>
				<div class="box-header" style="background:#EFEFEF">
		            <i class="icon-asterisk"></i> Edit Segmentation Policy - <%=segPolicyEntity.getName() %>
		        </div>
		        	<table class="table table-condensed table-stripped table-layout:fixed">
		        		<tr>
		        			<td class="accordionfont"><b>Segmentation Policy</b></td>
		        			<td><input type="hidden" name="subnetlist" value="default"/></td>
		        			<td colspan="5" class="accordionfont"><%=segPolicyEntity.getName() %></td>
		        		</tr>
		        		<tr>
		        			<td class="accordionfont"><b>Type</b></td>
		        			<td></td>
		        			<td colspan="5" class="accordionfont"><%=StringUtils.defaultString(segPolicyEntity.get("type")) %></td>
		        		</tr>
		        		<tr class="subnet">
		        			<td class="accordionfont"><b><%=StringUtils.defaultString(segPolicyEntity.get("segmentationname")) %></b></td>
		        			<td></td>
		        			<td colspan="5" class="accordionfont">
		        			<%if("subnets".equalsIgnoreCase(segPolicyEntity.get("segmentationname"))) { %>
		        			 	<input type="text" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(segPolicyEntity.get("segmentationval")) %>"/>&nbsp;&nbsp;&nbsp;&nbsp;
		        			<a onclick="addsubnet()"><i class="icon-plus"></i></a>&nbsp;&nbsp;<a onclick="removesubnet(this)"><i class="icon-minus"></i></a>
		        			<% } else {%>
		        				<%=StringUtils.defaultString(segPolicyEntity.get("segmentationval")) %>
		        			<% } %>
		        			</td>
		        		</tr>
		        		<tr>
		        			<%if("subnets".equalsIgnoreCase(segPolicyEntity.get("segmentationname"))) { %>
		        				<td colspan="7" class="updatepolicy">
									<input class="btn btn-primary" style="position:relative;top:1px;width:225px" id="<%=segPolicyEntity.getName() %>" value="Update Segmentation Policy">
								</td>
		        			<% } %>
		        		</tr>
		        	</table>
		        <div>
		        
		        </div>
				<% } %>
				</form>
			</div>
        </div>
	</div>
</div>
<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">
function addsubnet() {
	var subnet = "subnet";
	var $tr    = $('.'+subnet+':last');
    var $clone = $tr.clone();
    $clone.find(':text').val('');
    $tr.after($clone);
}

function removesubnet(obj) {
	$(obj).closest('tr').remove();
};

//function to update segmentation policy
$(".updatepolicy input").live("click", function () {
    $('body').addClass('loading');
    combinesubnet();
    var policy = $(this).attr('id');
    if (policy != null && policy.length > 0) {
        document.forms["PolicyForm"].method = "POST";
		document.forms["PolicyForm"].action = "/reparo/zoneeditor/segmentationpolicy/"+policy+"/update";
		document.forms["PolicyForm"].submit();
    }
});

function combinesubnet() {
	var sublist = "";
	$(".subnet").find("input").each(function() {
		if (sublist.length == 0) {
			sublist = this.value;
		} else {
			sublist = sublist + "," + this.value;
		}
	});
	$('input[name=subnetlist]').val(sublist);
}
</script>
