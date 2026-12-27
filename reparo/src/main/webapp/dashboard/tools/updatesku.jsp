<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="java.util.ArrayList" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.List" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<style>
	.accordionfont{
		font-size:1em;
		font-family:Arial
		float:right;
	}
	.displayimage {
		float:right;
	}
</style>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <form method="post" action="/reparo/tools/updatesku" onsubmit="return validateForm()">
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		int size = 0;
		if (result == null) {
		%>
		No SKU information available
		<% } else { 
		 for(Entity res : result.getResult()) {
			 Entity skuconfig = result.getSingle();
			 String action = skuconfig.get("action");
			 if(action.equalsIgnoreCase("update")) { %>
			 <div class="box-header" style="background:#EFEFEF">
	            <i class="icon-barcode"></i> Update Sku - <%=skuconfig.getName()%>
	        </div>
	        <div class="box-table"><div class="content-inner">
	        <%} else {%>
	        <div class="box-header" style="background:#EFEFEF">
	            <i class="icon-barcode"></i> Clone Sku - <%=skuconfig.getName()%>
	        </div>
	        <div class="box-table"><div class="content-inner">
	        <%} %>
		 	<table id="sconfigtable" class="table table-striped table-condensed table-layout:fixed" cellpadding="0">
		 		<%if(action.equalsIgnoreCase("update")) { %>
				<tr class="info">
					<td class="accordionfont"><b>Sku Configuration</b></td> 
					<td>:</td>
					<td colspan="5" class="accordionfont"><input name="skuconfiguration" value="<%=StringUtils.defaultString(skuconfig.getName()) %>" type="hidden" /><%=StringUtils.defaultString(skuconfig.getName()) %></td>
				</tr>
				<%}else{ %>
				<tr class="info">
					<td class="accordionfont"><b>Sku Configuration</b></td> 
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" name="skuconfiguration"  required style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.getName()) %>"/></td>
				
				</tr>
				<%} %>
				<tr>
					<th class="accordionfont">BiosVersion</th> 
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" name="biosversions" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("biosversions")).replace("\"", "&quot;")  %>"/></td>
				
					</tr><tr>
					<th class="accordionfont">BmcVersion</th>
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" name="bmcversions" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("bmcversions")).replace("\"", "&quot;")  %>"/></td>
				</tr>
				<tr>
					<th class="accordionfont">RaidCtrlRaidLevel</th>
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" name="raidctrlraidlevels" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("raidctrlraidlevels")) %>"/></td>
				
					</tr><tr>
					<th class="accordionfont">RaidCtrlVersion</th>
					<td>:</td>
				 	<td colspan="5" class="accordionfont"><input type="text" name="raidctrlversions" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("raidctrlversions")).replace("\"", "&quot;")  %>"/></td>
				</tr>
				<% if(skuconfig.hasSingleChild("serverhwmodel")) {
						Entity serverhwmodel = skuconfig.getSingleChild("serverhwmodel");
						List<Entity> skulist = skuconfig.getChildren("skulist");
						List<Entity> serversku = new ArrayList<Entity>();
						if(skuconfig.getChildren("serversku") != null){
							serversku = skuconfig.getChildren("serversku");
						}
						if(action.equalsIgnoreCase("update")) { %>
						<tr class="info">
							<td class="accordionfont"><b>ServerHWModel</b></td> 
							<td>:</td>
							<td colspan="5" class="accordionfont"><input name="serverhwmodel" value="<%=StringUtils.defaultString(serverhwmodel.getName()) %>" type="hidden" /><%=StringUtils.defaultString(serverhwmodel.getName()) %></td>
						</tr>
						<%}else{ %>
						<tr class="info">
						<td class="accordionfont"><b>ServerHWModel</b></td> 
							<td>:</td>
							<td colspan="5" class="accordionfont"><input type="text" name="serverhwmodel" required style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.getName()) %>"/></td>
						
						</tr>
						<%} %>
						<tr>
							<th width="20%" class="accordionfont">LogicalDiskCount</th>
							<td width="3%">:</td>
							<td width="30%" class="accordionfont"><input type="text" name="logicaldiskCount" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("logicaldiskCount")) %>"/></td>
						
							<td width="4%" class="accordionfont"></td>
							<th width="15%" class="accordionfont" align="right">Manufacturer</th>
							<td width="3%">:</td>
							<td class="accordionfont"><input type="text" name="manufacturer" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("manufacturer")) %>"/></td>
						</tr>
						<tr>
							<th class="accordionfont">MetaDiskCount</th>
							<td>:</td>
							<td class="accordionfont"><input type="text" name="metadiskcount" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("metadiskcount")) %>"/></td>
						
							<td class="accordionfont"></td>
							<th class="accordionfont">RaidCtrlCount</th>
							<td>:</td>
						 	<td class="accordionfont"><input type="text" name="raidctrlcount" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("raidctrlcount")) %>"/></td>
						
						</tr>
						<tr>
							<th class="accordionfont">ProductName</th>
							<td>:</td>
							<td colspan="5" class="accordionfont"><input type="text" name="productname" style="position:relative;top:5px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("productname")) %>"/></td>
						</tr>
						<tr>
							<th class="accordionfont">Processors</th>
							<td>:</td>
							<td colspan="5" class="accordionfont"><input type="text" name="processors" style="position:relative;top:5px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("processors")).replace("\"", "&quot;") %>"/></td>
						</tr>
						<tr>
						 	<th class="accordionfont">RaidCtrlDevice</th>
						 	<td>:</td>
						 	<td colspan="5" class="accordionfont"><input type="text" name="raidctrldevice" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("raidctrldevice")).replace("\"", "&quot;") %>"/></td>
						</tr>
						<tr>
							<th class="accordionfont">NICSpeeds</th>
							<td>:</td>
							<td colspan="5" class="accordionfont"><input type="text" name="nicspeeds" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("nicspeeds")).replace("\"", "&quot;") %>"/></td>
						</tr>
				
						<tr class="info">
						<td class="accordionfont"><b>ServerSku</b></td>
						<td>:</td>
						<td>
							<select class="multiselect" name="ServerSku" id="ServerSku" multiple size="6">
			                    <% 
			                    for(Entity sku : skulist) { 
			                    	String value = "";
			                    	for(Entity srvsku : serversku) {
				                    	if(srvsku.getName().equalsIgnoreCase(sku.getName())) {
				                       	 	value = "selected=\"selected\"";
				                    	}
			                    	}
			                    %>
			                        <option value="<%=sku.getName()%>" <%=value%>><%=sku.getName()%></option>
			                    <% } %>	
			                </select></td>
			                <td><input class="btn btn-primary" style="position:relative;top:1px;width:150px" onclick="addServerSku()" value="Add ServerSku"></td>
			                <td colspan="3"><input class="btn btn-primary" style="position:relative;top:1px;width:150px" onclick="editserversku()" value="Edit ServerSku"></td>
			            </tr>
						<% List<Entity> newlyaddedserverskulist = skuconfig.getChildren("newskulist");
						if(newlyaddedserverskulist != null && newlyaddedserverskulist.size() > 0){%>
							<tr class="serversku">
							<td colspan="7">
								<table id="skutable" class="table table-striped table-condensed">
									<tr>
										<th class="accordionfont">SkuName</th>
										<th class="accordionfont">MemoryTotal</th>
										<th class="accordionfont">PhyProcessorCount</th>
										<th class="accordionfont">PhysicalDisksCount</th>
										<th class="accordionfont">ProcessorCount</th>
										<th class="accordionfont">NICCount</th>
										<th class="accordionfont">Action</th>
									</tr>
									<%for(Entity newsku : newlyaddedserverskulist) { %>
									<tr class="sku">
										<td class="accordionfont"><input type="text" name="skuname" style="position:relative;top:1px;height:12px;width:150px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.getName()) %>"/></td>
										<td class="accordionfont"><input type="text" name="memorytotal" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.get("memorytotal")) %>"/></td>
										<td class="accordionfont"><input type="text" name="phyprocessorcount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.get("phyprocessorcount")) %>"/></td>
										<td class="accordionfont"><input type="text" name="physicaldiskscount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.get("physicaldiskscount")) %>"/></td>
										<td class="accordionfont"><input type="text" name="processorcount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.get("processorcount")) %>"/></td>
										<td class="accordionfont"><input type="text" name="niccount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.get("niccount")) %>"/></td>
										<td>
											<!--  <input class="btn btn-primary" name="add" style="position:relative;top:1px;height:25px;width:25px" type="button" value="+" onclick="clonesku()">-->
											<input class="remove btn btn-danger" name="delete" style="position:relative;top:1px;height:25px;width:25px" type="button" value="-" >
										</td>
									</tr>
									<%} %>
								</table>
							</td>
							</tr>
						<%} else { %>
						<tr class="serversku" style="display: none;">
							<td colspan="7">
								<table id="skutable" class="table table-striped table-condensed">
									<tr>
										<th class="accordionfont">SkuName</th>
										<th class="accordionfont">MemoryTotal</th>
										<th class="accordionfont">PhyProcessorCount</th>
										<th class="accordionfont">PhysicalDisksCount</th>
										<th class="accordionfont">ProcessorCount</th>
										<th class="accordionfont">NICCount</th>
										<th class="accordionfont">Action</th>
									</tr>
									<tr class="sku">
										<td class="accordionfont"><input type="text" name="skuname" style="position:relative;top:1px;height:12px;width:150px;border:1px solid #ccc"/></td>
										<td class="accordionfont"><input type="text" name="memorytotal" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc"/></td>
										<td class="accordionfont"><input type="text" name="phyprocessorcount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc"/></td>
										<td class="accordionfont"><input type="text" name="physicaldiskscount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc"/></td>
										<td class="accordionfont"><input type="text" name="processorcount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc"/></td>
										<td class="accordionfont"><input type="text" name="niccount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc"/></td>
										<td>
											<!--  <input class="btn btn-primary" name="add" style="position:relative;top:1px;height:25px;width:25px" type="button" value="+" onclick="clonesku()">-->
											<input class="remove btn btn-danger" name="delete" style="position:relative;top:1px;height:25px;width:25px" type="button" value="-" >
										</td>
									</tr>
								</table>
							</td>
						</tr>
						<%} %>
				<% } %>
				<tr>
					<th class="accordionfont">Comments</th>
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" required name="comments" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("comments")) %>"/></td>
				</tr>
				<tr>
				<td>
				 <% if(action.equalsIgnoreCase("update")) { %>
					 <input class="btn btn-primary" name="skuaction" style="position:relative;top:1px;width:150px" type="submit" value="Update">
		        <%} else {%>
		        	 <input class="btn btn-primary" name="skuaction" style="position:relative;top:1px;width:150px" type="submit" value="Create">
		        <%} %>
				</td>
				<td></td>
				<td>
				<input class="btn btn-primary" style="position:relative;top:1px;width:150px" onclick="skulistview()" value="Cancel">
				</td>
				<td colspan = "4"></td>
				</tr>
			</table>

		 <%}} %>
        <input type=hidden name="serverskujson" value="default"/>
        <input type=hidden name="message" id="message" value="Success"/>	
        </form>
        </div>
        
    </div>
</div>

<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">
function skulistview(){
	$('body').addClass('loading');
	document.forms[0].method="GET";
 	document.forms[0].action="/reparo/tools/skueditor";
 	document.forms[0].submit();
}

function editserversku() {
	$('body').addClass('loading');
	document.forms[0].method="GET";
 	document.forms[0].action="/reparo/tools/serversku";
 	document.forms[0].submit();
}

function updatesku(){
	var beginStr = "{\"serversku\" :[";
	var endStr = "]}";
	var element="";
	$('#skutable td').find("input").each(function() {
		 if(this.name == "skuname") {
			 element = element + "{";
			 element = element + "\"" + this.name + "\":" + "\"" + this.value + "\", ";
		 } else if(this.name == "niccount") {
			element = element + "\"" + this.name + "\":" + "\"" + this.value + "\" "; 
			element = element + "},";
		 } else if(this.name == "add" || this.name == "delete") {
			 element = element;
		 } else {
			element = element + "\"" + this.name + "\":" + "\"" + this.value + "\", ";
	 	}
	});
	//remove last character ie ','
	element = element.replace(/.$/g, '');
    var jsonobj = beginStr+element+endStr;
    
    $('input[name=serverskujson]').val(jsonobj);
}

function addServerSku() {
	var isVisible = ($(".serversku").is(":visible"));
	if(isVisible) {
		clonesku();
	} else {
		$(".serversku").show();
	}
}

function clonesku() {
	var $tr    = $('.sku:last');
    var $clone = $tr.clone();
    $clone.find(':text').val('');
    $tr.after($clone);
}

$('#skutable').on('click', '.remove', function () {
	if($('#skutable tr').length == 2) {
		//blanks first row elements as we are not deleting, we are just hiding
		$('#skutable td').find("input").each(function() {
			if(this.name != "delete") {
				this.value = "";
			}
		});
		$(".serversku").hide();
	} else {
    	$(this).closest('tr').remove();
	}
});

function validateForm(){
	$('body').addClass('loading');
	updatesku();
	return validate();
}

function validate() {
    var msg = '';
	$('#sconfigtable tr').find("input").each(function() {
		if((this.name == "biosversions")|| (this.name == "bmcversions") || (this.name == "raidctrlversions") || (this.name == "nicspeeds")) {
			if(this.value.length > 0) {
				if(!IsJson(this.value)) {
					msg = msg + this.name + " is not a valid json object, ";
				}
			}
		}	
	});
	if(msg.length > 0) {
		$('body').removeClass('loading');
		handleError(msg);
		 $("html, body").scrollTop(0);
		return false;
	}
	return true;
}

function IsJson(str) {
    try {
        JSON.parse(str);
    } catch (e) {
        return false;
    }
    return true;
}
</script>
