<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.List" %>
<%@page import="java.util.ArrayList" %>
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
					String segmentationZone = "";
					if (segZoneEntity.contains("message")) {
						segmentationZone = segZoneEntity.getName();
					}
					String parentzone = null;
					if (segZoneEntity.contains("availabilityzone")) {
						parentzone = segZoneEntity.get("availabilityzone");
				  }
				%>
				<div class="box-header" style="background:#EFEFEF">
		            <i class="icon-asterisk"></i> Create Segmentation Zone
		        </div>
		        <div>
		        <table id="policytable" class="table table-condensed table-striped table-layout:fixed">
		        	<tr>
		        		<td class="accordionfont"><b>Segmentation Zone</b><font color="red">*</font></td>
		        		<td>:</td>
		        		<td colspan="5" class="accordionfont">
		        			<input type="text" id="segzonename" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=segmentationZone%>">
		        		</td>
		        	</tr>
		        	<%for(int i=1; i<2; i++) { 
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
		        			Entity policy = segZoneEntity.getChildren("segmentationpolicies").get(i-1);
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
		        	<tr class="info">
		        		<td class="accordionfont" colspan="7"><b>Segmentation Policy<%=i%></b>
		        		<input type="hidden" name="filterchildattr<%=i%>" id="filterchildattr<%=i%>" value="<%=childattr%>"/>
		        		<input type="hidden" name="subnet<%=i%>" value="<%=childattrval%>"/>
		        		</td>
		        	</tr>
		        	<tr>
		        		<th class="accordionfont">Segmentation Policy<font color="red">*</font></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont"><input type="text" id="policy<%=i%>" name="policy<%=i%>" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=policyname%>"/>
						</td>
					</tr>
					<tr>
		        		<th class="accordionfont">Type<font color="red">*</font></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont">
						<select name="type<%=i%>">
							<option>--select one--</option>
						    <%if (segZoneEntity.getChildren("types") != null) {
							    for (Entity policytype : segZoneEntity.getChildren("types")) {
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
							<div class="btn-group" id="filterchild<%=i%>">
							  <button type="button" class="btn btn-default <%=vrfactive%>" id="vrf">VRF</button>
							  <button type="button" class="btn btn-default <%=subnetactive%>"  id="subnets">Subnet</button>
							  <button type="button" class="btn btn-default <%=zoneactive%>" id="segmentationzone">Segmentation Zone</button>
							</div> 
						</td>
					</tr>
					<tr <%=segzonestyle%> class="segzone<%=i%>">
		        		<th class="accordionfont"></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont">
							<select name="segzone<%=i%>">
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
					<tr <%=subnetstyle%> class="subnet<%=i%>">
		        		<th class="accordionfont"></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont">
							<input type="text" name="subn<%=i%>" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" placeholder="10.87.199.0/24" value="<%=childattrval%>">&nbsp;&nbsp;<a onclick="addsubnet(<%=i%>)"><i class="icon-plus"></i></a>
																		&nbsp;&nbsp;<a onclick="removesubnet(this)"><i class="icon-minus"></i></a>		
						</td>
					</tr>
					<tr <%=vrfstyle %> class="vrfhide<%=i%>">
		        		<th class="accordionfont"></th> 
						<td>:</td>
						<td colspan="5" class="accordionfont">
							<select name="vrf<%=i%>">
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
									<option <%=selectedOption %>><%=vrf.getName() %></option>
								<% 	}
								 } %>
							</select>
						</td>
					</tr>
					<% } %>
		       		<tr>
		        		<td colspan="7">
							<input class="btn btn-primary" style="position:relative;top:1px;width:170px" onclick="addSegmentationZone()" value="Create">
						</td>
		        	</tr>
		        </table>
		        </div>
		        <input type="hidden" id="parentavailabilityzone" value="<%=parentzone %>" />
		        <% } %>
				</form>
			</div>
        </div>
	</div>
</div>
<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">
$('#filterchild1 button').click(function() {
	$(this).addClass('active');
    $(this).siblings().removeClass('active');
    var selectedtype = $(this).attr('id');
    $(".segzone1").hide();
	$(".subnet1").hide();
	$(".vrfhide1").hide();
   var selectedtype = $(this).attr('id');
	   if (selectedtype == "segmentationzone") {
		   $(".segzone1").show();
	   } else if(selectedtype == "subnets"){
		   $(".subnet1").show();
	   } else if(selectedtype == "vrf") {
		   $(".vrfhide1").show();
	   }
	   
	//set the selected value in hidden field
	$('input[name=filterchildattr1]').val(selectedtype);
});

/*$('#filterchild2 button').click(function() {
	$(this).addClass('active');
    $(this).siblings().removeClass('active');
    var selectedtype = $(this).attr('id');
    $(".segzone2").hide();
	$(".subnet2").hide();
	$(".vrfhide2").hide();
   var selectedtype = $(this).attr('id');
	   if (selectedtype == "segmentationzone") {
		   $(".segzone2").show();
	   } else if(selectedtype == "subnets"){
		   $(".subnet2").show();
	   } else if(selectedtype == "vrf") {
		   $(".vrfhide2").show();
	   }
	   
	//set the selected value in hidden field
	$('input[name=filterchildattr2]').val(selectedtype);
});

$('#filterchild3 button').click(function() {
	$(this).addClass('active');
    $(this).siblings().removeClass('active');
    var selectedtype = $(this).attr('id');
    $(".segzone3").hide();
	$(".subnet3").hide();
	$(".vrfhide3").hide();
   var selectedtype = $(this).attr('id');
	   if (selectedtype == "segmentationzone") {
		   $(".segzone3").show();
	   } else if(selectedtype == "subnets"){
		   $(".subnet3").show();
	   } else if(selectedtype == "vrf") {
		   $(".vrfhide3").show();
	   }
	   
	//set the selected value in hidden field
	$('input[name=filterchildattr3]').val(selectedtype);
});

$('#filterchild4 button').click(function() {
	$(this).addClass('active');
    $(this).siblings().removeClass('active');
    var selectedtype = $(this).attr('id');
    $(".segzone4").hide();
	$(".subnet4").hide();
	$(".vrfhide4").hide();
   var selectedtype = $(this).attr('id');
	   if (selectedtype == "segmentationzone") {
		   $(".segzone4").show();
	   } else if(selectedtype == "subnets"){
		   $(".subnet4").show();
	   } else if(selectedtype == "vrf") {
		   $(".vrfhide4").show();
	   }
	   
	//set the selected value in hidden field
	$('input[name=filterchildattr4]').val(selectedtype);
});*/

function addSegmentationZone() {
	$('body').addClass('loading');
	combinesubnets();
	var segzone = $('#segzonename').val();
	var availzone = $('#parentavailabilityzone').val();
	var url = "/reparo/zoneeditor/segmentationzone/"+segzone+"/availabilityzone/"+availzone; 
	document.forms["SegmentationForm"].method = "POST";
	document.forms["SegmentationForm"].action = url;
	document.forms["SegmentationForm"].submit();
}

function combinesubnets() {
	for (var i=1; i<2; i++) {
		var subnetval = "";
		var child = "filterchildattr"+i;
		var childvalue = $("#"+child+"").val();
		if (childvalue == 'subnets') {
			$('#policytable td').find("input").each(function() {
				var subid = 'subn'+i;
				if (this.name == subid) {
					if(subnetval.length == 0) {
						subnetval = this.value;
					} else {
						subnetval = subnetval + "," + this.value;
					}
				}
			});
			hiddensubnetname = 'subnet'+i;
			$('input[name='+hiddensubnetname+']').val(subnetval);
		}
	}
}

function addsubnet(i) {
	var subnet = "subnet"+i;
	var $tr    = $('.'+subnet+':last');
    var $clone = $tr.clone();
    $clone.find(':text').val('');
    $tr.after($clone);
}

function removesubnet(obj) {
	$(obj).closest('tr').remove();
};
</script>
