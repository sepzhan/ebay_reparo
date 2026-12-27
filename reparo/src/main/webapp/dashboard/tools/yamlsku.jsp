<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="java.util.ArrayList" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>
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
        <form id="sku-form" method="post" action="/reparo/tools/updatesku" onsubmit="return validateForm()">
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
			 String updatedFields = null;
			 String payload = null;
			 if (skuconfig.contains("updatedFields")) {
				 updatedFields = skuconfig.get("updatedFields");
			 }
			 if (skuconfig.contains("payload")) {
				 payload = skuconfig.get("payload");
			 }
			 String serverskumatched = null;
			 if (skuconfig.contains("serverskumatched")) {
				 serverskumatched = skuconfig.get("serverskumatched");
			 }
			 if(action.equalsIgnoreCase("update")) { %>
			 <div class="box-header" style="background:#EFEFEF">
	            <i class="icon-barcode"></i> Update Sku with Facts.yaml - <%=skuconfig.getName()%>
	        </div>
	        <div class="box-table"><div class="content-inner">
	        <%} else {%>
	        <div class="box-header" style="background:#EFEFEF">
	            <i class="icon-barcode"></i> Create Sku from Facts.yaml
	        </div>
	        <div class="box-table"><div class="content-inner">
	        <%} %>
		 	<table id="sconfigtable" class="table table-striped table-condensed table-layout:fixed" cellpadding="0">
		 		<%if(action.equalsIgnoreCase("update")) { %>
				<tr class="info">
					<td class="accordionfont"><b>Sku Configuration</b></td> 
					<td>:</td>
					<td colspan="5" class="accordionfont"><input id="skuconfiguration" name="skuconfiguration" value="<%=StringUtils.defaultString(skuconfig.getName()) %>" type="hidden" /><%=StringUtils.defaultString(skuconfig.getName()) %></td>
				</tr>
				<%}else{ %>
				<tr class="info">
					<td class="accordionfont"><b>Sku Configuration</b></td> 
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" name="skuconfiguration"  required style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value=""/></td>
				
				</tr>
				<%} %>
				<tr>
					<th class="accordionfont">BiosVersion</th> 
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" id="biosversions" name="biosversions" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("biosversions")).replace("\"", "&quot;")  %>"/>
					<% if (skuconfig.contains("notindb-biosversions")) { %>
						<font color="red">* <%=skuconfig.get("notindb-biosversions") %></font>
					<% } %>
					</td>
					</tr><tr>
					<th class="accordionfont">BmcVersion</th>
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" id="bmcversions" name="bmcversions" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("bmcversions")).replace("\"", "&quot;")  %>"/>
					<% if (skuconfig.contains("notindb-bmcversions")) { %>
						<font color="red">* <%=skuconfig.get("notindb-bmcversions") %></font>
					<% } %>
					</td>
				</tr>
				<tr>
					<th class="accordionfont">RaidCtrlRaidLevel</th>
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" id="raidctrlraidlevels" name="raidctrlraidlevels" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("raidctrlraidlevels")) %>"/>
					<% if (skuconfig.contains("notindb-raidctrlraidlevels")) {%>
						<font color="red">* <%=skuconfig.get("notindb-raidctrlraidlevels") %></font>
					<% } %>
					</td>
					</tr><tr>
					<th class="accordionfont">RaidCtrlVersion</th>
					<td>:</td>
				 	<td colspan="5" class="accordionfont"><input type="text" id="raidctrlversions" name="raidctrlversions" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("raidctrlversions")).replace("\"", "&quot;")  %>"/>
				 	<%if(skuconfig.contains("notindb-raidctrlversions")) { %>
				 		<font color="red">* <%=skuconfig.get("notindb-raidctrlversions") %></font>
				 	<%} %>
				 	</td>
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
							<td colspan="5" class="accordionfont"><input type="text" name="serverhwmodel" required style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value=""/></td>
						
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
							<td colspan="5" class="accordionfont"><input type="text" id="processors" name="processors" style="position:relative;top:5px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("processors")).replace("\"", "&quot;") %>"/>
							<%if (skuconfig.contains("notindb-processors"))  {%>
								<font color="red">* <%=skuconfig.get("notindb-processors")%></font>
							<% } %>
							</td>
							</tr>
						<tr>
						 	<th class="accordionfont">RaidCtrlDevice</th>
						 	<td>:</td>
						 	<td colspan="5" class="accordionfont"><input type="text" id="raidctrldevice" name="raidctrldevice" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("raidctrldevice")).replace("\"", "&quot;") %>"/>
							<%if(skuconfig.contains("notindb-raidctrldevice")) { %>
							<font color="red">* <%=skuconfig.get("notindb-raidctrldevice") %></font>
							<% } %>
							</td>
						</tr>
						<tr>
							<th class="accordionfont">NICSpeeds</th>
							<td>:</td>
							<td colspan="5" class="accordionfont"><input type="text" id="nicspeeds" name="nicspeeds" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("nicspeeds")).replace("\"", "&quot;") %>"/>
							<% if(skuconfig.contains("notindb-nicspeeds")) { %>
								<font color="red">* <%=skuconfig.get("notindb-nicspeeds")%></font>
							<% } %>
							</td>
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
			                <td colspan="4"><input class="btn btn-primary" style="position:relative;top:1px;width:150px" onclick="addServerSku()" value="Add ServerSku"></td>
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
										<td class="accordionfont"><input type="text" required name="skuname" style="position:relative;top:1px;height:12px;width:150px;border:1px solid #ccc" value=""/></td>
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
				<tr class=actionbuttons>
				<td>
				 <% if(action.equalsIgnoreCase("update") && 
						 AuthManager.getInstance().isSKUEditor((String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
					 <input class="btn btn-primary" name="skuaction" style="position:relative;top:1px;width:150px" type="submit" value="Update">
		        <%} else if(AuthManager.getInstance().isSKUEditor((String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) {%>
		        	 <input class="btn btn-primary" name="skuaction" style="position:relative;top:1px;width:150px" type="submit" value="Create">
		        <%} %>
				</td>
				<td></td>
				<td class="ignore">
				<% if(action.equalsIgnoreCase("update")) { %>
				<!--<input class="btn btn-primary" style="position:relative;top:1px;width:250px" onclick="newSkuFromPayload()" value="Ignore update, Create new SKU">-->
				<% } %>
				</td>
				<td colspan = "4"></td>
				</tr>
			</table>
			<input type=hidden id="updatedfields" value=<%=updatedFields%> />
			<input type=hidden id="actionitem" value=<%=action%> />
			<input type=hidden id="payload" name="payload" value=<%=payload%> />
			<input type=hidden id="serverskumatched" name="serverskumatched" value=<%=serverskumatched%> />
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

$(document).ready(function () {
	var list = $('#updatedfields').val();
	var actionitem = $('#actionitem').val();
	var serverskumatch = $('#serverskumatched').val();
	var docurl = document.URL;
	if (list.indexOf("null") != -1) {
		if(actionitem.indexOf('update') != -1) {
			var skuname = $('#skuconfiguration').val();
			if (serverskumatch.indexOf('true') != -1) {
				$('#sconfigtable .actionbuttons').hide();
				handleSuccess("Payload matches perfectly with SKU - " + skuname);
			} else {
				$('.ignore').hide();
				handleError("SkuConfiguration and ServerHWModel match found with SKU - " + skuname + ", but need to add new ServerSku to match payload");
			}
		}
		if (actionitem.indexOf('create') != -1) {
				if (docurl.indexOf('payloadsku') != -1) {
					handleError("Please provide new SkuConfiguration name,"+
							"ServerHWModel name, ServerSku name and Comments to create a new SKU.");
				} else {
				handleError("Payload did not match with the existing SKU's. Please provide new SkuConfiguration name,"+
					"ServerHWModel name, ServerSku name and Comments to create a new SKU.");
			}
		}
	} else if (list) {
		var skuname = $('#skuconfiguration').val();
		handleError(skuname + " - sku needs to be updated to match payload. Fields that need to be updated are highlighted.");
		highlightUpdatedFields(list);
	} 
});

function highlightUpdatedFields(list) {
	$(document).ready(function () {
        $('#sconfigtable td').find("input").each(function () {
        	if (this.id && list.indexOf(this.id) != -1) {
            	$(this).css('background-color', 'tan'); 
        	}
        });
    });
}

function newSkuFromPayload() {
	 handleSuccess("Initiating new payload sku, please wait one moment...");
     $('body').addClass('loading');
     var url = "/reparo/tools/payloadsku/";
     $("#sku-form").attr("action", url); 
     $("#sku-form").attr("type", "POST");
     $("#sku-form").submit();
}
</script>
