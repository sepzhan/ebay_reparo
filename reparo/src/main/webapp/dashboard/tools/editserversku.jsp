<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="java.net.URLEncoder" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<style>
.selected {
	background-color: #E6E6FA !important; 
	border:2px solid #ccc;
}
</style>
<div>
	<div class="span11 box" style="margin: 4px">
		<form name="skuform">	
		<%EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		String msg = it.getStatus().getMessage();
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		int size = 0;
		if (result == null) {
		%>
		No ServerSku information available
		<% } else {%>
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-retweet"></i> Edit Server Sku
		</div>
			<table id="sstable" class="table table-striped table-condensed">
			<tr>
		      <th>ServerSku</th>
		      <th>MemoryTotal</th>
		      <th>NICCount</th>
		      <th>PhyProcessorCount</th>
		      <th>PhysicalDisksCount</th>
		      <th>ProcessorCount</th>
		      <th>Action</th>
		    </tr>
			<%
			for (Entity serversku : result.getResult()) {
				String skuname = serversku.getName();
			%>
			<tr id="row_<%=skuname%>">
				<th id="sku_<%=skuname%>contenteditable="false"><b><%=StringUtils.defaultString(serversku.getName()) %></b></th>
				<td id="memory_<%=skuname %>"><%=StringUtils.defaultString(serversku.get("memorytotal"))%></td>
				<td id="nic_<%=skuname%>"><%=StringUtils.defaultString(serversku.get("niccount"))%></td>
				<td id="phy_<%=skuname%>"><%=StringUtils.defaultString(serversku.get("phyprocessorcount")) %></td>
				<td id="disk_<%=skuname%>"><%=StringUtils.defaultString(serversku.get("physicaldiskscount")) %></td>
				<td id="pro_<%=skuname%>"><%=StringUtils.defaultString(serversku.get("processorcount")) %></td>
				<td id="edit_<%=serversku.getName()%>">
					<a title="Edit Sku" id="<%=skuname%>" onclick="editview(this)"><i class="icon-edit"></i><small>Edit</small></a>
				</td>
				<td id="update_<%=skuname%>" style="display: none;">
					<a title="Edit Sku" id="a_<%=skuname%>" onclick="updateserversku(this)"><i class="icon-edit"></i><small>Update</small></a>
				</td>
			</tr>
			<% } %>
			</table>
			<input type=hidden name="serversku" value=""/>
			<input type=hidden id="globalmessage" value="<%=msg%>" />
			<% } %>
		</form>
	</div>
</div>
<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">
$(window).on("load",function() { 
	var msg = $('#globalmessage').val();
	if(msg.indexOf("Success") != -1) {
		handleSuccess(msg);
	}
});
function editview(row) {
	var rowid = row.id;
	//make the row content editable
	$("#row_"+rowid).get(0).contentEditable = "true";
	//highlight the row
	$(row).parent().parent().children('td').each(function() {
	 	$(this).addClass("selected");
	});
	//hide all the edit buttons
	$('#sstable td').each(function() {
		if(this.id.indexOf("edit") != -1) {
			$(this).hide();
		}
	});
	//show the update button
	$("#update_"+rowid).show();
}

function updateserversku(row) {
	var incorrectInput = [];
	var sku = row.id.split("a_")[1];
	var niccount = $("#nic_"+sku).html();
	var phyprocessorcount = $("#phy_"+sku).html();
	var phydiskcount = $("#disk_"+sku).html();
	var processorcount = $("#pro_"+sku).html();
	var serverskuObj = new Object();
	serverskuObj.serverSku = sku;
	serverskuObj.memorytotal = $("#memory_"+sku).html();
	if (($.isNumeric(niccount))) {
		serverskuObj.niccount = niccount;
	} else {
		incorrectInput.push("NICCount");
	}
	
	if ($.isNumeric(phyprocessorcount)) {
		serverskuObj.phyprocessorcount = phyprocessorcount;
	} else {
		incorrectInput.push("PhyProcessorCount");
	}
	
	if ($.isNumeric(phydiskcount)) {
		serverskuObj.physicaldiskscount = phydiskcount;
	} else {
		incorrectInput.push("PhysicalDisksCount");
	}
	
	if ($.isNumeric(processorcount)) {
		serverskuObj.processorcount = processorcount;
	} else {
		incorrectInput.push("ProcessorCount");
	}
	
	if (incorrectInput.length === 0) {
		var serversku = JSON.stringify(serverskuObj);
		$('input[name=serversku]').val(serversku);
		$('body').addClass('loading');
		
		document.forms["skuform"].method = "POST";
		document.forms["skuform"].action = "/reparo/tools/updateserversku/";
		document.forms["skuform"].submit();
	} else {
		$(window).scrollTop(0);
		handleError("Please provide valid numeric value for " + incorrectInput);
		hideContainer('SuccessPanelDiv');
	}
}
</script>