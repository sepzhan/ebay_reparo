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
	.accordionfont{
		font-size:0.9em;
		font-family:Arial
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
				if (result == null) {
				%>
				Segmentation Zone information is missing
				<%} else {
					Entity segZoneEntity = result.getFirst();
					String policyname = "";
	        		String type = null;
	        		String childattr = "";
	        		String childattrval = "";
	        		String vrfactive = "";
	        		String subnetactive = "";
	        		String zoneactive = "";
	        		String vrfstyle ="style=\"display: none;\"";
	        		String segzonestyle = "style=\"display: none;\"";
	        		String subnetstyle = "style=\"display: none;\"";
	        		if (segZoneEntity.contains("message")) {
						Entity policy = segZoneEntity.getChildren("segmentationpolicies").get(0);
						if (policy != null) {
		        			policyname = policy.getName().equalsIgnoreCase("default") ? "" : policy.getName();
		        			if (policy.contains("type")) {
		        				type = policy.get("type");
		        			}
		        			if (policy.contains("childattrid")) {
		        				childattr = policy.get("childattrid");
		        				if ("VRF".equalsIgnoreCase(childattr)) {
		        					vrfactive = "active";
		        					vrfstyle ="style=\"display: show;\"";
		        				} else if ("Subnets".equalsIgnoreCase(childattr)) {
		        					subnetactive = "active";
		        					subnetstyle = "style=\"display: show;\"";
		        				} else if ("segmentationzone".equalsIgnoreCase(childattr)) {
		        					zoneactive = "active";
		        					segzonestyle = "style=\"display: show;\"";
		        				}
		        			}
		        			if (policy.contains("childattrval")) {
		        				childattrval = policy.get("childattrval");
		        			}
	        			}
	        		}
					
				%>
				<div class="box-header" style="background:#EFEFEF">
		            <i class="icon-asterisk"></i> Create Segmentation Policy
		        </div>
		        <div>
		        <table class="table table-condensed table-striped table-layout:fixed">
		        	<tr>
		        		<th class="accordionfont">Segmentation Policy<font color="red">*</font></th> 
						<td>:
						<input type="hidden" name="filterchildattr1" value="<%=childattr%>"/>
		        		<input type="hidden" name="subnetlist" value="<%=childattrval%>"/>
		        		</td>
						<td colspan="5" class="accordionfont"><input type="text" name="policy1" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=policyname %>"/>
						</td>
					</tr>
					<tr>
		        		<th class="accordionfont">Type<font color="red">*</font></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont">
						`	<select name="type1">
							<option>--select one--</option>
						    <%if (segZoneEntity.getChildren("PolicyTypes") != null) {
							    for (Entity policytype : segZoneEntity.getChildren("PolicyTypes")) {
							    	String selectedOption = "";
							    	if (type != null) {
							    	    if (type.equalsIgnoreCase(policytype.getName())) {
							    	    	selectedOption = "selected=\"selected\"";
							    	    }
							    	}
							  %>
							    <option value="<%=policytype.getName() %>" <%=selectedOption%>><%=policytype.getName() %></option>
							    <% }
						    } %>
					    </select>
						</td>
					</tr>
					<tr>
		        		<th class="accordionfont">Child Attribute<font color="red">*</font></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont">
							<div class="btn-group" id="filterchild">
							  <button type="button" class="btn btn-default <%=vrfactive %>" id="vrf">VRF</button>
							  <button type="button" class="btn btn-default <%=subnetactive %>" id="subnets">Subnet</button>
							  <button type="button" class="btn btn-default <%=zoneactive %>" id="segmentationzone">Segmentation Zone</button>
							</div>
						</td>
					</tr>
		       		<tr <%=segzonestyle %> class="segzone">
		        		<th class="accordionfont"></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont">
							<select name="segzone1">
								<option>--select one--</option>
								<%if (segZoneEntity.getChildren("segzones") != null) { 
									List<Entity> segzonelist = segZoneEntity.getChildren("segzones");
									for (Entity segzone : segzonelist) {
										String selectedOption = "";
								    	if (childattrval != null) {
								    	    if (childattrval.equalsIgnoreCase(segzone.getName())) {
								    	    	selectedOption = "selected=\"selected\"";
								    	    }
								    	}
								%>
									<option <%=selectedOption%>><%=segzone.getName() %></option>
								<% 	}
								 } %>
							</select>
						</td>
					</tr>
					<tr <%=subnetstyle %> class="subnet">
		        		<th class="accordionfont"></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont">
							<input type="text" name="subnet1" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" placeholder="10.87.199.0/24" value="<%=childattrval%>">&nbsp;&nbsp;<a onclick="addsubnet()"><i class="icon-plus"></i></a>
																		&nbsp;&nbsp;<a onclick="removesubnet(this)"><i class="icon-minus"></i></a>		
						</td>
					</tr>
					<tr <%=vrfstyle%> class="vrfhide">
		        		<th class="accordionfont"></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont">
							<select name="vrf1">
								<option>--select one--</option>
								<%if (segZoneEntity.getChildren("vrfs") != null) { 
									List<Entity> vrflist = segZoneEntity.getChildren("vrfs");
									for (Entity vrf : vrflist) {
										String selectedOption = "";
								    	if (childattrval != null) {
								    	    if (childattrval.equalsIgnoreCase(vrf.getName())) {
								    	    	selectedOption = "selected=\"selected\"";
								    	    }
								    	}
								%>
									<option <%=selectedOption%>><%=vrf.getName() %></option>
								<% 	}
								 } %>
							</select>
						</td>
					</tr>
					<tr>
		        		<td colspan="7" class="createpolicy">
							<input class="btn btn-primary" style="position:relative;top:1px;width:170px" id="<%=segZoneEntity.get("segmentationzone") %>" value="Create Policy">
						</td>
		        	</tr>
					<% } %>
		        </table>
		        </div>
				</form>
			</div>
        </div>
	</div>
</div>
<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">
$('#filterchild button').click(function() {
	$(this).addClass('active');
    $(this).siblings().removeClass('active');
    var selectedtype = $(this).attr('id');
    $(".segzone").hide();
	$(".subnet").hide();
	$(".vrfhide").hide();
   
	   if (selectedtype == "segmentationzone") {
		   $(".segzone").show();
	   } else if(selectedtype == "subnets"){
		   $(".subnet").show();
	   } else if(selectedtype == "vrf") {
		   $(".vrfhide").show();
	   }
	   
	//set the selected value in hidden field
	$('input[name=filterchildattr1]').val(selectedtype);
});

function addsubnet() {
	var $tr = $('.subnet:last');
    var $clone = $tr.clone();
    $clone.find(':text').val('');
    $tr.after($clone);
}

function removesubnet(obj) {
	$(obj).closest('tr').remove();
};

//function to update segmentation policy
$(".createpolicy input").live("click", function () {
    $('body').addClass('loading');
    combinesubnet();
    var zone = $(this).attr('id');
    if (zone != null && zone.length > 0) {
    	document.forms["PolicyForm"].method = "POST";
		document.forms["PolicyForm"].action = "/reparo/zoneeditor/addpolicytozone/segmentationzone/"+zone;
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
